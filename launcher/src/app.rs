use crate::auth::{Account, Auth};
use crate::fail::{Fail, Res};
use crate::net::Ctx;
use crate::pack::{self, Pack, newer, read_json, write};
use crate::{minecraft, net, official, sys};
use serde_json::json;
use std::fs;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering::Relaxed};
use std::sync::{Arc, Mutex, MutexGuard};
use std::time::{Duration, Instant};
use winit::event_loop::EventLoopProxy;

/// ID-ul aplicatiei Microsoft (Azure). Gol = jocul se porneste prin Minecraft Launcher, cu contul de acolo.
pub const CLIENT_ID: &str = "";
const REPO: &str = "DarkErrorZX/client-minecraft";
pub static PACK: &[u8] = include_bytes!(concat!(env!("OUT_DIR"), "/client.mrpack"));
const TEXTS: &str = include_str!("../assets/texte.txt");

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
}
pub struct App {
    pub max_gb: u32,
    root: PathBuf,
    state: Mutex<State>,
    stop: AtomicBool,
    auth: Auth,
    wake: EventLoopProxy<Event>,
}

pub fn text(ro: bool, key: &str) -> &'static str {
    TEXTS.lines().find_map(|l| l.strip_prefix(key)?.strip_prefix(" | ")?.split_once(" | ")).map_or("?", |(a, b)| if ro { a } else { b })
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
                account: None, progress: None, busy: false, signing: false, playing: false, installed: false, client: String::new(), minecraft: String::new(), note: None, mods: Vec::new(),
            }),
            stop: AtomicBool::new(false),
            auth: Auth::new(CLIENT_ID),
            wake,
            root,
        };
        if app.direct() {
            app.lock().account = fs::read(app.root.join("cont.bin")).ok().and_then(|b| sys::unlock(&b)).and_then(|b| Account::from_json(&b));
        }
        app.refresh();
        Arc::new(app)
    }

    pub fn direct(&self) -> bool {
        !CLIENT_ID.is_empty()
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
        let mut s = self.lock();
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
                    "NOLAUNCHER" => Some(("get", "official")),
                    "OTHER" => Some(("showLog", "log")),
                    _ => None,
                });
            }
        }
    }

    pub fn login(self: &Arc<Self>) {
        {
            let mut s = self.lock();
            if s.busy || s.signing || !self.direct() {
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
                None
            });
            app.finish(r);
            app.lock().signing = false;
            app.redraw();
        });
    }

    pub fn play(self: &Arc<Self>, full: bool) {
        {
            let mut s = self.lock();
            if s.busy || s.playing || s.signing || (self.direct() && s.account.is_none()) {
                return;
            }
            (s.busy, s.note, s.progress) = (true, None, Some(("update", 0, 0)));
        }
        self.stop.store(false, Relaxed);
        let app = self.clone();
        std::thread::spawn(move || {
            let r = app.run(full);
            app.finish(r);
            app.refresh();
            {
                let mut s = app.lock();
                (s.busy, s.progress) = (false, None);
            }
            app.redraw();
        });
    }

    /// Ia de pe GitHub un pachet mai nou, daca exista. Fara internet mergem cu ce avem.
    fn update(&self, c: &Ctx) {
        let tmp = self.root.join("client-nou.mrpack");
        let Ok((pack, launcher)) = pack::latest(REPO, &tmp, c) else { return };
        if launcher.is_some_and(|l| newer(&l.version, env!("CARGO_PKG_VERSION"))) {
            self.note(Kind::Info, "newLauncher", Some(("download", "releases")));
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

    fn run(self: &Arc<Self>, full: bool) -> Res<Option<&'static str>> {
        let last = Mutex::new((Instant::now(), ""));
        let step = |name, done, total| {
            let mut l = last.lock().unwrap();
            if l.1 != name || l.0.elapsed() > Duration::from_millis(80) {
                *l = (Instant::now(), name);
                self.lock().progress = Some((name, done, total));
                self.redraw();
            }
        };
        let c = Ctx { stop: &self.stop, full, step: &step };
        self.update(&c);
        c.alive()?;
        let (data, game, gb) = (self.root.join("minecraft"), self.game(), self.lock().gb);
        if self.direct() {
            let a = self.lock().account.clone().ok_or(Fail("EXPIRED", String::new()))?;
            let a = self.auth.fresh(&a)?;
            self.save_account(Some(a));
        }
        let state = self.root.join("pachet.json");
        let install = self.with_pack(|p| {
            if !self.direct() {
                let fab = minecraft::fabric(&data, &p.minecraft, &p.loader, &c)?;
                p.sync(&game, &state, &c)?;
                return Ok(Err(fab));
            }
            let i = minecraft::install(&data, &game, &p.minecraft, &p.loader, gb, &c)?;
            p.sync(&game, &state, &c)?;
            Ok(Ok(i))
        })?;
        c.alive()?;
        if full {
            return Ok(Some("okRepaired"));
        }
        step("start", 0, 0);
        let install = match install {
            Err(fab) => {
                official::add_profile(&official::home(), &fab, &game, gb)?;
                if !official::start() {
                    return Ok(Some("okOpen"));
                }
                // Lasam timp de citit mesajul, apoi launcherul se inchide si nu mai ocupa memorie.
                let app = self.clone();
                std::thread::spawn(move || {
                    std::thread::sleep(Duration::from_secs(20));
                    let s = app.lock();
                    if s.close && !s.busy {
                        let _ = app.wake.send_event(Event::Quit);
                    }
                });
                return Ok(Some("okOfficial"));
            }
            Ok(i) => i,
        };
        let a = self.lock().account.clone().ok_or(Fail("EXPIRED", String::new()))?;
        let mut child = minecraft::launch(&install, &minecraft::Player { name: &a.name, id: &a.id, token: &a.token }, &self.auth.client, &game, &self.root.join("jurnal-joc.txt"))?;
        self.lock().playing = true;
        let app = self.clone();
        std::thread::spawn(move || {
            // Cateva secunde ramanem sa vedem daca jocul cade la pornire, apoi launcherul se inchide de tot.
            let start = Instant::now();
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
            app.lock().playing = false;
            if code != 0 {
                app.note(Kind::Bad, "crash", Some(("showLog", "log")));
            }
            app.redraw();
        });
        Ok(None)
    }

    pub fn open(&self, what: &str) {
        let url = match what {
            "site" => "https://mayacraft.biz/",
            "discord" => "https://discord.gg/WFgXzdTuhj",
            "youtube" => "https://www.youtube.com/@darkerrorz",
            "tiktok" => "https://www.tiktok.com/@darkerrrorz",
            "buy" => "https://www.minecraft.net/store/minecraft-java-bedrock-edition-pc",
            "official" => "https://www.minecraft.net/download",
            "releases" => "https://github.com/DarkErrorZX/client-minecraft/releases",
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
