use crate::auth::{Account, Auth};
use crate::fail::{Fail, Res};
use crate::net::Ctx;
use crate::friends::{self, Change, Mojang};
use crate::minecraft::Goal;
use crate::pack::{self, Pack, Release, newer, read_json, write};
use crate::site::{All, SITE, Site, Start};
use crate::skin::{self, Look};
use crate::worlds::{self, Places, Shot};
use crate::{minecraft, net, sys};
use serde_json::json;
use std::fs;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering::Relaxed};
use std::sync::{Arc, Mutex, MutexGuard};
use std::time::{Duration, Instant};
use winit::event_loop::EventLoopProxy;

/// ID-ul aplicatiei Microsoft (Azure). Este public, nu este un secret.
const CLIENT_ID: &str = "4c8f81a2-95bb-44e9-9ea4-a7046d21486e";
const REPO: &str = "DarkErrorZX/client-minecraft";
pub static PACK: &[u8] = include_bytes!(concat!(env!("OUT_DIR"), "/client.mrpack"));
const TEXTS: &str = include_str!("../assets/texte.txt");

const VERSION: &str = env!("CARGO_PKG_VERSION");

pub enum Event {
    Redraw,
    Quit,
}
#[derive(Clone, Copy, PartialEq)]
pub enum Kind {
    Info,
    Good,
    Bad,
}
#[derive(Clone)]
pub struct Note {
    pub text: String,
    pub kind: Kind,
    /// Textul butonului si ce deschide.
    pub button: Option<(&'static str, &'static str)>,
}
pub struct Mod {
    pub file: String,
    pub on: bool,
    pub pack: bool,
}
pub struct State {
    pub gb: u32,
    pub ro: bool,
    /// Launcherul se inchide cat timp te joci.
    pub close: bool,
    pub account: Option<Account>,
    pub progress: Option<(&'static str, u64, u64)>,
    pub busy: bool,
    pub signing: bool,
    pub playing: bool,
    pub installed: bool,
    pub client: String,
    pub minecraft: String,
    pub note: Option<Note>,
    pub mods: Vec<Mod>,
    /// Cheia contului de pe site; None = nelegat.
    pub key: Option<String>,
    pub link: Option<Start>,
    /// Asteptam site-ul.
    pub wait: bool,
    /// None = inca nu am citit contul.
    pub host: Option<All>,
    /// Skinul si cosmeticele; None = mascota.
    pub look: Option<Arc<Look>>,
    /// Lista de prieteni; None = inca necitita.
    pub friends: Option<friends::List>,
    pub asking: bool,
    /// Fila cu lumi este deschisa; altfel nimic din ea nu ramane in memorie.
    pub looking: bool,
    pub places: Option<Arc<Places>>,
    pub shots: Option<Arc<Vec<Shot>>>,
    /// Secunde jucate, numarate de client.
    pub played: u64,
}
pub struct App {
    pub max_gb: u32,
    root: PathBuf,
    state: Mutex<State>,
    stop: AtomicBool,
    auth: Auth,
    site: Site,
    mojang: Mojang,
    /// Contul se innoieste o singura data, chiar daca il cer mai multe fire.
    session: Mutex<()>,
    wake: EventLoopProxy<Event>,
}

pub fn text(ro: bool, key: &str) -> &'static str {
    TEXTS.lines().find_map(|l| l.strip_prefix(key)?.strip_prefix(" | ")?.split_once(" | ")).map_or("?", |(a, b)| if ro { a } else { b })
}

fn base() -> String {
    #[cfg(feature = "proba")]
    if let Ok(u) = std::env::var("MAYA_SITE") {
        return u;
    }
    SITE.into()
}
/// Varianta din Store se actualizeaza de acolo.
fn upgrades() -> bool {
    cfg!(any(windows, feature = "proba")) && !sys::from_store()
}

fn unbase64(s: &str) -> Option<Vec<u8>> {
    const ABC: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let (mut out, mut a, mut n) = (Vec::new(), 0u32, 0);
    for b in s.trim_end_matches('=').bytes() {
        (a, n) = (a << 6 | ABC.iter().position(|x| *x == b)? as u32, n + 6);
        if n >= 8 {
            n -= 8;
            out.push((a >> n) as u8);
        }
    }
    Some(out)
}

impl App {
    pub fn new(wake: EventLoopProxy<Event>) -> Arc<App> {
        let root = sys::data_dir();
        let max_gb = ((sys::memory() >> 30) as u32).saturating_sub(2).clamp(2, 16);
        let s = read_json(&root.join("setari.json"));
        let app = App {
            max_gb,
            state: Mutex::new(State {
                gb: (s["gb"].as_u64().unwrap_or(4) as u32).clamp(2, max_gb),
                ro: s["lang"].as_str().map_or_else(sys::romanian, |l| l == "ro"),
                close: s["close"].as_bool().unwrap_or(true),
                account: None, progress: None, busy: false, signing: false, playing: false, installed: false, client: String::new(), minecraft: String::new(), note: None, mods: Vec::new(), key: None, link: None, wait: false, host: None, look: None, friends: None, asking: false, looking: false, places: None, shots: None, played: 0,
            }),
            stop: AtomicBool::new(false),
            auth: Auth::new(CLIENT_ID),
            site: Site { base: base() },
            mojang: Mojang::new(),
            session: Mutex::new(()),
            wake,
            root,
        };
        app.lock().account = fs::read(app.root.join("cont.bin")).ok().and_then(|b| sys::unlock(&b)).and_then(|b| Account::from_json(&b));
        app.lock().key = fs::read(app.root.join("site.bin")).ok().and_then(|b| sys::unlock(&b)).and_then(|b| String::from_utf8(b).ok());
        app.refresh();
        minecraft::clean_crashes(&app.game());
        let app = Arc::new(app);
        app.dress();
        app.check();
        app
    }

    /// Arata intai ce este salvat pe disc, apoi intreaba la Mojang daca skinul s-a schimbat.
    fn dress(self: &Arc<Self>) {
        let app = self.clone();
        std::thread::spawn(move || {
            let Some(id) = app.lock().account.as_ref().map(|a| a.id.clone()) else { return };
            let show = || {
                let l = Arc::new(Look::saved(&app.root, &app.game(), &id, |e| app.log(e)));
                let mut s = app.lock();
                // Intre timp jucatorul putea sa iasa din cont.
                if s.account.as_ref().is_some_and(|a| a.id == id) {
                    s.look = Some(l);
                }
                drop(s);
                app.redraw();
            };
            show();
            match skin::fetch(&app.root, &id) {
                Ok(true) => show(),
                Ok(false) => {}
                Err(e) => app.log(&e),
            }
        });
    }

    pub fn lock(&self) -> MutexGuard<'_, State> {
        self.state.lock().unwrap_or_else(|e| e.into_inner())
    }
    pub fn redraw(&self) {
        let _ = self.wake.send_event(Event::Redraw);
    }
    fn game(&self) -> PathBuf {
        self.root.join("joc")
    }
    pub fn save(&self) {
        let s = self.lock();
        let _ = write(&self.root.join("setari.json"), json!({"gb": s.gb, "lang": if s.ro { "ro" } else { "en" }, "close": s.close}).to_string().as_bytes());
    }
    pub fn note(&self, kind: Kind, key: &str, button: Option<(&'static str, &'static str)>) {
        let mut s = self.lock();
        s.note = Some(Note { text: text(s.ro, key).into(), kind, button });
    }
    fn log(&self, e: &Fail) {
        use std::io::Write;
        if let Ok(mut f) = fs::OpenOptions::new().create(true).append(true).open(self.root.join("erori.txt")) {
            let _ = writeln!(f, "{} {}", e.0, e.1);
        }
    }

    /// Lucreaza cu pachetul din launcher sau cu unul mai nou, descarcat.
    fn with_pack<T>(&self, work: impl FnOnce(&Pack) -> Res<T>) -> Res<T> {
        let own = Pack::read(PACK)?;
        let file = self.root.join("client.mrpack");
        if let Ok(b) = fs::read(&file) {
            match Pack::read(&b) {
                Ok(p) if newer(&p.version, &own.version) => return work(&p),
                _ => drop(fs::remove_file(&file)),
            }
        }
        work(&own)
    }

    /// Citeste de pe disc versiunea si modurile.
    pub fn refresh(&self) {
        let dir = self.game().join("mods");
        let state = read_json(&self.root.join("pachet.json"));
        let mine = |f: &str| state["files"].get(format!("mods/{f}")).is_some();
        let mut mods: Vec<Mod> = fs::read_dir(&dir).into_iter().flatten().flatten().filter_map(|f| {
            let n = f.file_name().into_string().ok()?;
            let on = n.ends_with(".jar");
            let file = n.strip_suffix(".oprit").unwrap_or(&n).to_string();
            file.ends_with(".jar").then(|| Mod { pack: on && mine(&file), on, file })
        }).collect();
        let r = self.with_pack(|p| {
            if !mods.iter().any(|m| m.pack) {
                mods.extend(p.mods().into_iter().map(|file| Mod { file, on: true, pack: true }));
            }
            Ok((p.version.clone(), p.minecraft.clone()))
        });
        mods.sort_by_key(|m| (!m.pack, m.file.to_lowercase()));
        let played = read_json(&self.game().join("config").join("mayacraft-cosmetice.json"))["seconds"].as_u64().unwrap_or(0);
        let mut s = self.lock();
        s.played = played;
        s.mods = mods;
        s.installed = state["version"].is_string();
        if let Ok((c, m)) = r {
            (s.client, s.minecraft) = (c, m);
        }
    }

    fn save_account(&self, a: Option<Account>) {
        let f = self.root.join("cont.bin");
        match a.as_ref().map(|a| sys::lock(a.to_json().as_bytes())) {
            Some(Some(b)) => drop(write(&f, &b)),
            _ => drop(fs::remove_file(&f)),
        }
        if a.is_none() {
            {
                let mut s = self.lock();
                (s.look, s.friends) = (None, None);
            }
            skin::forget(&self.root);
        }
        self.lock().account = a;
    }

    pub fn cancel(&self) {
        self.stop.store(true, Relaxed);
    }
    pub fn logout(&self) {
        self.save_account(None);
    }

    fn finish(&self, r: Res<Option<&'static str>>) {
        match r {
            Ok(Some(k)) => self.note(Kind::Good, k, None),
            Ok(None) => {}
            Err(e) if e.0 == "CANCEL" => {}
            Err(e) => {
                self.log(&e);
                if e.0 == "EXPIRED" {
                    self.save_account(None);
                }
                self.note(Kind::Bad, &format!("err.{}", e.0), match e.0 {
                    "NOTOWNED" => Some(("buy", "buy")),
                    "OTHER" => Some(("showLog", "log")),
                    _ => None,
                });
            }
        }
    }

    pub fn login(self: &Arc<Self>) {
        {
            let mut s = self.lock();
            if s.busy || s.signing {
                return;
            }
            (s.signing, s.note) = (true, None);
        }
        self.stop.store(false, Relaxed);
        let app = self.clone();
        std::thread::spawn(move || {
            let ro = app.lock().ro;
            let page = |ok| format!("<!doctype html><meta charset=utf-8><title>MayaCraft</title><body style=\"background:#0e1220;color:#fff;font:20px sans-serif;display:grid;place-items:center;height:95vh\"><p>{}</p>", text(ro, if ok { "pageOk" } else { "pageNo" }));
            let r = app.auth.login(sys::open, page, &app.stop).map(|a| {
                app.save_account(Some(a));
                app.dress();
                None
            });
            app.finish(r);
            app.lock().signing = false;
            app.redraw();
        });
    }

    /// Contul cu jeton bun.
    fn account(&self) -> Res<Account> {
        let _one = self.session.lock().unwrap_or_else(|e| e.into_inner());
        let a = self.lock().account.clone().ok_or(Fail("EXPIRED", String::new()))?;
        let n = self.auth.fresh(&a)?;
        // Intre timp jucatorul putea sa iasa din cont.
        let same = self.lock().account.as_ref().is_some_and(|x| x.id == a.id);
        if same && n.token != a.token {
            self.save_account(Some(n.clone()));
        }
        Ok(n)
    }

    /// Citeste lista de prieteni, dupa ce face schimbarea ceruta. `quiet` = fara mesaje, pentru citirile pornite singure.
    pub fn friends(self: &Arc<Self>, quiet: bool, change: Option<(String, Change)>) {
        let (game, playing) = {
            let mut s = self.lock();
            if s.account.is_none() || s.asking {
                return;
            }
            s.asking = true;
            if !quiet {
                s.note = None;
            }
            (s.minecraft.clone(), s.playing)
        };
        let app = self.clone();
        std::thread::spawn(move || {
            let sent = change.as_ref().is_some_and(|c| c.1 == Change::Add && c.0.len() < 32);
            let r = (|| {
                let a = app.account()?;
                if let Some((who, what)) = &change {
                    app.mojang.change(&a.token, &game, who, *what)?;
                }
                // Cat timp joci, starea ta o spune jocul; launcherul nu o strica.
                let mut l = app.mojang.list(&a.token, &game, !playing)?;
                app.mates(&a.id, &mut l);
                Ok((a.id, l))
            })();
            match r {
                Ok((id, mut l)) => {
                    let mut s = app.lock();
                    if playing && let Some(old) = &s.friends {
                        for f in &mut l.friends {
                            f.status = old.friends.iter().find(|o| o.id == f.id).map(|o| o.status.clone()).unwrap_or_default();
                        }
                        l.sort();
                    }
                    if s.account.as_ref().is_some_and(|a| a.id == id) {
                        s.friends = Some(l);
                    }
                    drop(s);
                    if sent {
                        app.note(Kind::Good, "okSent", None);
                    }
                }
                Err(e) => {
                    app.log(&e);
                    if !quiet {
                        app.note(Kind::Bad, &format!("err.{}", e.0), None);
                    }
                }
            }
            app.lock().asking = false;
            app.redraw();
        });
    }
    /// Serverele prietenilor, cu cheia facuta de joc si numai daca jucatorul a pornit optiunea acolo.
    fn mates(&self, id: &str, l: &mut friends::List) {
        let dir = self.game().join("config");
        if l.friends.is_empty() || read_json(&dir.join("mayacraft.json"))["friendServers"] != true {
            return;
        }
        let v = read_json(&dir.join("mayacraft-cosmetice-SECRET.json"));
        let mut owner = v["url"].as_str().unwrap_or("").split('#');
        if owner.next() != Some(&self.site.base) || owner.next().map(|i| i.replace('-', "")).as_deref() != Some(id) {
            return;
        }
        let key = v["key"].as_str().map(str::to_string).or_else(|| String::from_utf8(sys::unlock(&unbase64(v["sealed"].as_str()?)?)?).ok());
        let Some(key) = key else { return };
        let of: Vec<&str> = l.friends.iter().take(200).map(|f| f.id.as_str()).collect();
        match self.site.mates(id, &key, &of) {
            Ok(all) => {
                for (id, server) in all {
                    if let Some(f) = l.friends.iter_mut().find(|f| f.id == id) {
                        f.server = server;
                    }
                }
                l.sort();
            }
            Err(e) => self.log(&e),
        }
    }

    /// Citeste lumile, serverele si pozele cat timp fila este deschisa.
    pub fn look_around(self: &Arc<Self>, on: bool) {
        {
            let mut s = self.lock();
            (s.looking, s.places, s.shots) = (on, None, None);
        }
        if !on {
            return;
        }
        let app = self.clone();
        std::thread::spawn(move || {
            let game = app.game();
            let places = Arc::new(Places { worlds: worlds::worlds(&game), servers: worlds::servers(&game) });
            if app.lock().looking {
                app.lock().places = Some(places);
                app.redraw();
                let shots = Arc::new(worlds::shots(&game));
                let mut s = app.lock();
                if s.looking {
                    s.shots = Some(shots);
                }
                drop(s);
                app.redraw();
            }
        });
    }

    /// Versiunile noi: intai de pe site, iar ce lipseste de pe GitHub.
    fn newest(&self, c: &Ctx) -> (Option<Release>, Option<Release>) {
        let (pack, kit) = (self.root.join("client-nou.mrpack"), self.root.join("actualizare").join("MayaCraft-Launcher-Setup.exe"));
        let (p, l) = self.site.versions(&pack, &kit).unwrap_or_else(|e| {
            self.log(&e);
            (None, None)
        });
        if p.is_some() && l.is_some() {
            return (p, l);
        }
        let (gp, gl) = pack::latest(REPO, &pack, &kit, c).unwrap_or((None, None));
        (p.or(gp), l.or(gl))
    }
    /// La pornire: launcherul se actualizeaza singur, apoi vedem daca are cineva o cerere de prietenie pentru noi.
    fn check(self: &Arc<Self>) {
        let app = self.clone();
        std::thread::spawn(move || {
            if upgrades() {
                let mark = app.root.join("actualizare.json");
                let tried = read_json(&mark)["version"].as_str().unwrap_or("").to_string();
                if !tried.is_empty() && !newer(&tried, VERSION) {
                    let _ = fs::remove_file(&mark);
                    let _ = fs::remove_dir_all(app.root.join("actualizare"));
                    app.note(Kind::Good, "updated", None);
                    app.redraw();
                }
                let never = AtomicBool::new(false);
                let l = app.newest(&Ctx { stop: &never, full: false, step: &|_, _, _| {} }).1;
                if let Some(l) = l.filter(|l| newer(&l.version, VERSION)) {
                    // A incercat deja versiunea asta si nu a mers: nu o ia de la capat la fiecare pornire.
                    if l.version == tried || !app.upgrade_to(l) {
                        app.note(Kind::Info, "newLauncher", Some(("upgrade", "upgrade")));
                    }
                    app.redraw();
                }
            }
            app.friends(true, None);
        });
    }
    /// Butonul de actualizare.
    pub fn upgrade(self: &Arc<Self>) {
        self.lock().note = None;
        let app = self.clone();
        std::thread::spawn(move || {
            let never = AtomicBool::new(false);
            let l = app.newest(&Ctx { stop: &never, full: false, step: &|_, _, _| {} }).1;
            if !l.filter(|l| newer(&l.version, VERSION)).is_some_and(|l| app.upgrade_to(l)) {
                app.note(Kind::Info, "newLauncher", Some(("download", "client")));
            }
            app.redraw();
        });
    }
    /// Descarca kitul, il verifica si ii da locul. false = nu s-a putut acum.
    fn upgrade_to(self: &Arc<Self>, l: Release) -> bool {
        let Some(mut job) = l.job else { return false };
        {
            let mut s = self.lock();
            if s.busy || s.playing || s.signing {
                return false;
            }
            (s.busy, s.note, s.progress) = (true, None, Some(("upLauncher", 0, 0)));
        }
        self.stop.store(false, Relaxed);
        self.redraw();
        (job.exec, job.check) = (true, true);
        let kit = job.path.clone();
        let step = self.steps();
        let r = net::download("upLauncher", vec![job], &Ctx { stop: &self.stop, full: false, step: &step })
            .and_then(|_| write(&self.root.join("actualizare.json"), json!({"version": l.version}).to_string().as_bytes()))
            .and_then(|_| Ok(sys::install(&kit)?));
        match r {
            Ok(()) => {
                let _ = self.wake.send_event(Event::Quit);
                true
            }
            Err(e) => {
                self.log(&e);
                let mut s = self.lock();
                (s.busy, s.progress) = (false, None);
                false
            }
        }
    }
    /// Anunta progresul, dar nu mai des decat se vede pe ecran.
    fn steps(&self) -> impl Fn(&'static str, u64, u64) + Sync + '_ {
        let last = Mutex::new((Instant::now(), ""));
        move |name, done, total| {
            let mut l = last.lock().unwrap();
            if l.1 != name || l.0.elapsed() > Duration::from_millis(80) {
                *l = (Instant::now(), name);
                self.lock().progress = Some((name, done, total));
                self.redraw();
            }
        }
    }

    pub fn play(self: &Arc<Self>, full: bool, goal: Goal) {
        {
            let mut s = self.lock();
            if s.busy || s.playing || s.signing || s.account.is_none() {
                return;
            }
            (s.busy, s.note, s.progress) = (true, None, Some(("update", 0, 0)));
        }
        self.stop.store(false, Relaxed);
        let app = self.clone();
        std::thread::spawn(move || {
            let r = app.run(full, &goal);
            app.finish(r);
            app.refresh();
            {
                let mut s = app.lock();
                (s.busy, s.progress) = (false, None);
            }
            app.redraw();
        });
    }

    fn save_key(&self, k: Option<String>) {
        let f = self.root.join("site.bin");
        match k.as_ref().map(|k| sys::lock(k.as_bytes())) {
            Some(Some(b)) => drop(write(&f, &b)),
            _ => drop(fs::remove_file(&f)),
        }
        let mut s = self.lock();
        (s.key, s.host) = (k, None);
    }
    fn site_failed(&self, e: &Fail) {
        self.log(e);
        if e.0 == "UNLINKED" {
            self.save_key(None);
        }
        self.note(Kind::Bad, &format!("err.{}", e.0), None);
        // Site-ul explica singur de ce nu se poate.
        if e.0 == "SITE" && !e.1.is_empty()
            && let Some(n) = &mut self.lock().note
        {
            n.text = e.1.clone();
        }
    }

    /// Leaga launcherul de contul de pe site: omul confirma codul in browser.
    pub fn link(self: &Arc<Self>) {
        {
            let mut s = self.lock();
            if s.wait || s.link.is_some() || s.key.is_some() {
                return;
            }
            (s.wait, s.note) = (true, None);
        }
        let app = self.clone();
        std::thread::spawn(move || {
            let r = app.site.start("MayaCraft Launcher").and_then(|l| {
                {
                    let mut s = app.lock();
                    (s.link, s.wait) = (Some(l.clone()), false);
                }
                app.redraw();
                sys::open(&l.page);
                let start = Instant::now();
                loop {
                    for _ in 0..l.every * 4 {
                        std::thread::sleep(Duration::from_millis(250));
                        // Oprit, sau inlocuit de o cerere mai noua.
                        if app.lock().link.as_ref().is_none_or(|x| x.device != l.device) {
                            return Ok(None);
                        }
                    }
                    if start.elapsed() > Duration::from_secs(l.seconds) {
                        return Err(Fail("LATE", String::new()));
                    }
                    match app.site.poll(&l) {
                        Ok(None) => {}
                        Err(e) if e.0 == "SITENET" => {}
                        r => return r,
                    }
                }
            });
            let linked = match r {
                Ok(None) => return,
                Ok(k) => {
                    app.save_key(k);
                    true
                }
                Err(e) => {
                    app.site_failed(&e);
                    false
                }
            };
            {
                let mut s = app.lock();
                (s.link, s.wait) = (None, false);
            }
            app.redraw();
            if linked {
                app.reload();
                sys::raise();
            }
        });
    }
    pub fn stop_link(&self) {
        self.lock().link = None;
    }
    pub fn unlink(self: &Arc<Self>) {
        let key = self.lock().key.clone();
        self.save_key(None);
        let app = self.clone();
        std::thread::spawn(move || key.map(|k| app.site.logout(&k)));
    }

    /// O cerere catre site, pe alt fir; apoi contul se citeste din nou.
    fn ask(self: &Arc<Self>, done: Option<&'static str>, work: impl FnOnce(&Site, &str) -> Res<()> + Send + 'static) {
        let key = {
            let mut s = self.lock();
            let Some(k) = s.key.clone().filter(|_| !s.wait) else { return };
            (s.wait, s.note) = (true, None);
            k
        };
        let app = self.clone();
        std::thread::spawn(move || {
            let r = work(&app.site, &key).and_then(|_| app.site.all(&key));
            let mut watch = Vec::new();
            match r {
                Ok(mut all) => {
                    let mut s = app.lock();
                    watch = all.servers.iter().filter(|v| v.watch).take(40).map(|v| v.id).collect();
                    // Starea veche ramane pe ecran pana vine cea noua.
                    for v in &mut all.servers {
                        v.live = s.host.as_ref().and_then(|h| h.servers.iter().find(|o| o.id == v.id)).and_then(|o| o.live.clone());
                    }
                    s.host = Some(all);
                    drop(s);
                    if let Some(k) = done {
                        app.note(Kind::Good, k, None);
                    }
                }
                Err(e) => app.site_failed(&e),
            }
            app.lock().wait = false;
            app.redraw();
            for ids in watch.chunks(4) {
                std::thread::scope(|t| ids.iter().for_each(|id| drop(t.spawn(|| app.look(&key, *id)))));
            }
        });
    }
    /// Citeste starea unui server. Intoarce true cat timp porneste sau se opreste.
    fn look(&self, key: &str, id: u64) -> bool {
        let Ok(l) = self.site.live(key, id) else { return false };
        let moving = matches!(l.state.as_str(), "starting" | "stopping");
        if let Some(v) = self.lock().host.as_mut().and_then(|h| h.servers.iter_mut().find(|v| v.id == id)) {
            v.live = Some(l);
        }
        self.redraw();
        moving
    }
    pub fn reload(self: &Arc<Self>) {
        self.ask(None, |_, _| Ok(()));
    }
    pub fn renew(self: &Arc<Self>, id: u64) {
        self.ask(Some("okRenew"), move |s, k| s.renew(k, id));
    }
    pub fn pay(self: &Arc<Self>, id: u64) {
        self.ask(Some("okPaid"), move |s, k| s.pay(k, id));
    }
    pub fn power(self: &Arc<Self>, id: u64, signal: &'static str) {
        let key = {
            let mut s = self.lock();
            let Some(k) = s.key.clone().filter(|_| !s.wait) else { return };
            (s.wait, s.note) = (true, None);
            k
        };
        let app = self.clone();
        std::thread::spawn(move || {
            let r = app.site.power(&key, id, signal);
            let ok = r.is_ok();
            if let Err(e) = r {
                app.site_failed(&e);
            }
            app.lock().wait = false;
            app.redraw();
            // Urmarim serverul pana porneste sau se opreste, cel mult trei minute.
            for i in 0..if ok { 36 } else { 1 } {
                let moving = app.look(&key, id);
                if (!moving && i > 1) || app.lock().key.as_deref() != Some(&key) {
                    break;
                }
                std::thread::sleep(Duration::from_secs(if i < 2 { 2 } else { 5 }));
            }
        });
    }

    /// Ia un pachet mai nou, daca exista. Fara internet mergem cu ce avem.
    fn update(&self, c: &Ctx) {
        let tmp = self.root.join("client-nou.mrpack");
        let (pack, launcher) = self.newest(c);
        if upgrades() && launcher.is_some_and(|l| newer(&l.version, VERSION)) {
            self.note(Kind::Info, "newLauncher", Some(("upgrade", "upgrade")));
        }
        let have = self.lock().client.clone();
        if let Some(mut j) = pack.filter(|p| newer(&p.version, &have)).and_then(|p| p.job) {
            j.check = true;
            let ok = net::download("update", vec![j], c).is_ok() && fs::read(&tmp).is_ok_and(|b| Pack::read(&b).is_ok());
            if ok {
                let _ = fs::rename(&tmp, self.root.join("client.mrpack"));
            }
        }
    }

    fn run(self: &Arc<Self>, full: bool, goal: &Goal) -> Res<Option<&'static str>> {
        let step = self.steps();
        let c = Ctx { stop: &self.stop, full, step: &step };
        self.update(&c);
        c.alive()?;
        let (data, game, gb) = (self.root.join("minecraft"), self.game(), self.lock().gb);
        let (old, ready) = { let s = self.lock(); (s.account.clone(), s.installed) };
        let (a, offline) = match (self.account(), old) {
            (Err(e), Some(old)) if matches!(e.0, "NET" | "BUSY") && ready && !full && Auth::recent(&old) => (old, true),
            (r, _) => (r?, false),
        };
        let state = self.root.join("pachet.json");
        let install = self.with_pack(|p| {
            let i = minecraft::install(&data, &game, &p.minecraft, &p.loader, gb, &c)?;
            p.sync(&game, &state, &c)?;
            Ok(i)
        })?;
        c.alive()?;
        if full {
            return Ok(Some("okRepaired"));
        }
        step("start", 0, 0);
        let mut child = minecraft::launch(&install, &minecraft::Player { name: &a.name, id: &a.id, token: &a.token }, &self.auth.client, goal, &game, &self.root.join("jurnal-joc.txt"))?;
        self.lock().playing = true;
        if offline {
            self.note(Kind::Info, "offline", None);
        }
        let app = self.clone();
        std::thread::spawn(move || {
            // Cateva secunde ramanem sa vedem daca jocul cade la pornire, apoi launcherul se inchide de tot.
            let start = Instant::now();
            let game = app.game();
            let code = loop {
                match child.try_wait() {
                    Ok(Some(s)) => break s.code().unwrap_or(1),
                    Err(_) => break 0,
                    Ok(None) if start.elapsed() > Duration::from_secs(12) && app.lock().close => {
                        let _ = app.wake.send_event(Event::Quit);
                        return;
                    }
                    Ok(None) => std::thread::sleep(Duration::from_millis(500)),
                }
            };
            minecraft::clean_crashes(&game);
            app.lock().playing = false;
            // In joc se pot schimba skinul si cosmeticele.
            app.dress();
            app.refresh();
            if code != 0 {
                app.note(Kind::Bad, "crash", Some(("showLog", "log")));
            }
            app.redraw();
        });
        Ok(None)
    }

    pub fn open(&self, what: &str) {
        let url = match what {
            u if u.starts_with("https://") || u.starts_with(&self.site.base) => u,
            "site" => "https://mayacraft.biz/",
            "discord" => "https://discord.gg/WFgXzdTuhj",
            "youtube" => "https://www.youtube.com/@darkerrorz",
            "tiktok" => "https://www.tiktok.com/@darkerrrorz",
            "buy" => "https://www.minecraft.net/store/minecraft-java-bedrock-edition-pc",
            "client" => "https://mayacraft.biz/client",
            "shots" => return sys::open_dir(&self.game().join("screenshots")),
            "mods" => return sys::open_dir(&self.game().join("mods")),
            "log" => return sys::open_dir(&self.root),
            _ => return sys::open_dir(&self.game()),
        };
        sys::open(url);
    }

    pub fn add_mod(&self) {
        if let Some(f) = sys::pick_jar().filter(|f| f.extension().is_some_and(|e| e.eq_ignore_ascii_case("jar"))) {
            let dir = self.game().join("mods");
            if let Err(e) = fs::create_dir_all(&dir).and_then(|_| fs::copy(&f, dir.join(f.file_name().unwrap()))) {
                self.finish(Err(e.into()));
            }
            self.refresh();
        }
    }
    pub fn toggle_mod(&self, file: &str) {
        let on = self.game().join("mods").join(file);
        let off = self.game().join("mods").join(format!("{file}.oprit"));
        if let Err(e) = if on.exists() { fs::rename(&on, &off) } else { fs::rename(&off, &on) } {
            self.finish(Err(e.into()));
        }
        self.refresh();
    }
}

#[cfg(test)]
mod tests {
    #[test]
    fn base64_is_read() {
        assert_eq!(super::unbase64("TWF5YQ==").unwrap(), b"Maya");
        assert_eq!(super::unbase64("+/8=").unwrap(), [0xfb, 0xff]);
        assert!(super::unbase64("a b").is_none());
    }
}
