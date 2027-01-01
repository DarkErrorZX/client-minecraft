use crate::fail::{Fail, Res, broken, net};
use serde_json::Value;
use sha1::{Digest, Sha1};
use sha2::{Sha256, Sha512};
use std::collections::HashSet;
use std::fs::{self, File};
use std::io::{Read, Write};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering::Relaxed};
use std::sync::{Mutex, OnceLock};
use std::time::Duration;

/// De aici se descarca fisiere. Orice alta gazda este refuzata, chiar daca o cere un fisier descarcat.
const HOSTS: [&str; 13] = [
    "piston-meta.mojang.com", "piston-data.mojang.com", "launchermeta.mojang.com", "libraries.minecraft.net", "resources.download.minecraft.net",
    "maven.fabricmc.net", "meta.fabricmc.net", "cdn.modrinth.com", "api.github.com", "github.com",
    "sessionserver.mojang.com", "textures.minecraft.net", "mayacraft.biz",
];

pub fn allowed(url: &str) -> Res<()> {
    let host = url.strip_prefix("https://").and_then(|u| u.split('/').next()).unwrap_or("");
    let trial = cfg!(any(test, feature = "proba")) && url.starts_with("http://127.0.0.1:");
    if HOSTS.contains(&host) || trial { Ok(()) } else { Err(broken(format!("Gazda nepermisa: {url}"))) }
}

#[cfg(not(feature = "proba"))]
fn roots() -> ureq::tls::RootCerts {
    ureq::tls::RootCerts::PlatformVerifier
}
#[cfg(feature = "proba")]
fn roots() -> ureq::tls::RootCerts {
    let pem = fs::read(std::env::var_os("MAYA_CA").unwrap()).unwrap();
    let all: Vec<_> = ureq::tls::parse_pem(&pem).filter_map(|i| if let Ok(ureq::tls::PemItem::Certificate(c)) = i { Some(c) } else { None }).collect();
    ureq::tls::RootCerts::from(all)
}

pub fn agent() -> &'static ureq::Agent {
    static A: OnceLock<ureq::Agent> = OnceLock::new();
    A.get_or_init(|| {
        let tls = ureq::tls::TlsConfig::builder().provider(ureq::tls::TlsProvider::Rustls).root_certs(roots()).build();
        ureq::Agent::config_builder()
            .tls_config(tls)
            .http_status_as_error(false)
            // Nici macar o redirectionare nu are voie sa coboare la http; probele folosesc servere locale.
            .https_only(!cfg!(any(test, feature = "proba")))
            .user_agent("MayaCraft-Launcher")
            .timeout_connect(Some(Duration::from_secs(20)))
            .timeout_recv_response(Some(Duration::from_secs(30)))
            .timeout_recv_body(Some(Duration::from_secs(900)))
            .max_idle_connections_per_host(12)
            .build()
            .into()
    })
}

#[derive(Clone)]
/// Fara amprenta nu se descarca nimic.
pub enum Hash {
    Sha1(String),
    Sha256(String),
    Sha512(String),
}
enum Hasher {
    Sha1(Sha1),
    Sha256(Sha256),
    Sha512(Sha512),
}
impl Hash {
    fn start(&self) -> Hasher {
        match self {
            Hash::Sha1(_) => Hasher::Sha1(Sha1::new()),
            Hash::Sha256(_) => Hasher::Sha256(Sha256::new()),
            Hash::Sha512(_) => Hasher::Sha512(Sha512::new()),
        }
    }
    fn is(&self, h: Hasher) -> bool {
        match (self, h) {
            (Hash::Sha1(a), Hasher::Sha1(h)) => *a == hex(&h.finalize()),
            (Hash::Sha256(a), Hasher::Sha256(h)) => *a == hex(&h.finalize()),
            (Hash::Sha512(a), Hasher::Sha512(h)) => *a == hex(&h.finalize()),
            _ => false,
        }
    }
    pub fn matches(&self, file: &Path) -> bool {
        let (Ok(mut f), mut h, mut b) = (File::open(file), self.start(), [0u8; 16384]) else { return false };
        loop {
            match f.read(&mut b) {
                Ok(0) => return self.is(h),
                Ok(n) => h.add(&b[..n]),
                Err(_) => return false,
            }
        }
    }
}
impl Hasher {
    fn add(&mut self, d: &[u8]) {
        match self {
            Hasher::Sha1(h) => h.update(d),
            Hasher::Sha256(h) => h.update(d),
            Hasher::Sha512(h) => h.update(d),
        }
    }
}
pub fn hex(b: &[u8]) -> String {
    b.iter().map(|x| format!("{x:02x}")).collect()
}

#[derive(Clone)]
pub struct Job {
    pub url: String,
    pub path: PathBuf,
    pub size: Option<u64>,
    pub hash: Hash,
    /// Verifica amprenta de fiecare data, nu doar marimea.
    pub check: bool,
    pub exec: bool,
}
impl Job {
    pub fn new(url: impl Into<String>, path: PathBuf, size: Option<u64>, hash: Hash) -> Job {
        Job { url: url.into(), path, size, hash, check: size.is_none(), exec: false }
    }
    /// Pentru tot ce se executa: un jar sau o biblioteca schimbata pe disc se descarca din nou.
    pub fn checked(mut self) -> Job {
        self.check = true;
        self
    }
    fn good(&self, full: bool) -> bool {
        let Ok(m) = fs::metadata(&self.path) else { return false };
        m.is_file() && self.size.is_none_or(|s| s == m.len()) && (!(full || self.check) || self.hash.matches(&self.path))
    }
}

/// Ce are nevoie orice descarcare: oprire, verificare completa si anuntul progresului.
pub struct Ctx<'a> {
    pub stop: &'a AtomicBool,
    pub full: bool,
    pub step: &'a (dyn Fn(&'static str, u64, u64) + Sync),
}
impl Ctx<'_> {
    pub fn alive(&self) -> Res<()> {
        if self.stop.load(Relaxed) { Err(Fail("CANCEL", String::new())) } else { Ok(()) }
    }
    fn wait(&self, tries: u64) -> Res<()> {
        for _ in 0..tries * 8 {
            self.alive()?;
            std::thread::sleep(Duration::from_millis(100));
        }
        Ok(())
    }
}

pub fn json(url: &str, sha1: Option<&str>, tries: u64, c: &Ctx) -> Res<Value> {
    small(url, tries, c, |text| {
        if sha1.is_some_and(|h| h != hex(&Sha1::digest(text))) {
            return Err(broken(format!("Amprenta gresita: {url}")));
        }
        Ok(serde_json::from_slice(text)?)
    })
}
/// Amprenta SHA-512 publicata langa un fisier din depozitul Fabric.
pub fn sha512(url: &str, c: &Ctx) -> Res<String> {
    small(url, 3, c, |text| {
        let h = String::from_utf8_lossy(text).trim().to_ascii_lowercase();
        if h.len() == 128 && h.bytes().all(|b| b.is_ascii_hexdigit()) { Ok(h) } else { Err(broken(format!("Amprenta lipsa: {url}"))) }
    })
}
/// Un fisier mic, fara amprenta: cine il cere trebuie sa verifice singur ce a primit.
pub fn bytes(url: &str, max: u64) -> Res<Vec<u8>> {
    allowed(url)?;
    let mut r = agent().get(url).call().map_err(net)?;
    if r.status() != 200 {
        return Err(net(format!("HTTP {} {url}", r.status())));
    }
    r.body_mut().with_config().limit(max).read_to_vec().map_err(net)
}
fn small<T>(url: &str, tries: u64, c: &Ctx, read: impl Fn(&[u8]) -> Res<T>) -> Res<T> {
    allowed(url)?;
    let once = || -> Result<T, (Fail, bool)> {
        let mut r = agent().get(url).header("Accept", "application/json").call().map_err(|e| (net(e), true))?;
        let s = r.status().as_u16();
        if s != 200 {
            return Err((net(format!("HTTP {s} {url}")), s >= 500));
        }
        let text = r.body_mut().with_config().limit(32 << 20).read_to_vec().map_err(|e| (net(e), true))?;
        read(&text).map_err(|e| (e, true))
    };
    for i in 1.. {
        c.alive()?;
        match once() {
            Ok(v) => return Ok(v),
            Err((e, again)) if !again || i >= tries => return Err(e),
            Err(_) => c.wait(i)?,
        }
    }
    unreachable!()
}

fn fetch(j: &Job, c: &Ctx, done: &AtomicU64, tick: &dyn Fn()) -> Res<()> {
    allowed(&j.url)?;
    if let Some(d) = j.path.parent() {
        fs::create_dir_all(d)?;
    }
    let mut part = j.path.clone().into_os_string();
    part.push(".part");
    let part = PathBuf::from(part);
    let once = |got: &mut u64| -> Res<()> {
        let mut r = agent().get(&j.url).call().map_err(net)?;
        if r.status().as_u16() != 200 {
            return Err(net(format!("HTTP {} {}", r.status().as_u16(), j.url)));
        }
        let (mut from, mut to, mut h, mut b) = (r.body_mut().as_reader(), File::create(&part)?, j.hash.start(), vec![0u8; 32768]);
        loop {
            c.alive()?;
            let n = from.read(&mut b).map_err(net)?;
            if n == 0 {
                break;
            }
            // Un raspuns mai mare decat trebuie nu umple discul.
            if *got + n as u64 > j.size.unwrap_or(256 << 20) {
                return Err(net(format!("Fisier prea mare: {}", j.url)));
            }
            to.write_all(&b[..n])?;
            h.add(&b[..n]);
            *got += n as u64;
            done.fetch_add(n as u64, Relaxed);
            tick();
        }
        drop(to);
        if j.size.is_some_and(|s| s != *got) || !j.hash.is(h) {
            return Err(net(format!("Fisier incomplet sau stricat: {}", j.url)));
        }
        fs::rename(&part, &j.path)?;
        #[cfg(unix)]
        if j.exec {
            use std::os::unix::fs::PermissionsExt;
            fs::set_permissions(&j.path, fs::Permissions::from_mode(0o755))?;
        }
        Ok(())
    };
    for i in 1.. {
        let mut got = 0;
        let Err(e) = once(&mut got) else { return Ok(()) };
        done.fetch_sub(got, Relaxed);
        let _ = fs::remove_file(&part);
        c.alive()?;
        if i >= 4 || e.0 != "NET" {
            return Err(e);
        }
        c.wait(i)?;
    }
    unreachable!()
}

/// Ruleaza `work` pe mai multe fire; prima greseala le opreste pe toate.
fn pool<T: Sync>(items: &[T], threads: usize, work: impl Fn(&T) -> Res<()> + Sync) -> Res<()> {
    let (next, failed) = (AtomicUsize::new(0), Mutex::new(None));
    std::thread::scope(|s| {
        for _ in 0..threads.min(items.len()) {
            let run = || {
                while let Some(it) = items.get(next.fetch_add(1, Relaxed)) {
                    if let Err(e) = work(it) {
                        failed.lock().unwrap().get_or_insert(e);
                        next.store(items.len(), Relaxed);
                    }
                }
            };
            let _ = std::thread::Builder::new().stack_size(256 << 10).spawn_scoped(s, run);
        }
    });
    failed.into_inner().unwrap().map_or(Ok(()), Err)
}

/// Aduce doar fisierele lipsa sau gresite.
pub fn download(name: &'static str, jobs: Vec<Job>, c: &Ctx) -> Res<()> {
    let mut seen = HashSet::new();
    let jobs: Vec<Job> = jobs.into_iter().filter(|j| seen.insert(j.path.clone())).collect();
    drop(seen);
    let need = Mutex::new(Vec::new());
    pool(&jobs, 8, |j| {
        c.alive()?;
        if !j.good(c.full) {
            need.lock().unwrap().push(j.clone());
        }
        Ok(())
    })?;
    drop(jobs);
    let need = need.into_inner().unwrap();
    let total = need.iter().filter_map(|j| j.size).sum();
    let done = AtomicU64::new(0);
    let tick = || (c.step)(name, done.load(Relaxed), total);
    tick();
    pool(&need, 12, |j| fetch(j, c, &done, &tick))
}
