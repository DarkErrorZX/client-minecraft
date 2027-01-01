use crate::app::{App, Kind, text};
use crate::friends::{Change, Friend, name_ok};
use crate::minecraft::Goal;
use crate::paint::{Canvas, Fonts, Image, Rect, mix};
use crate::skin::{Hero, Look};
use crate::sys;
use std::sync::Arc;

const SIDE: f32 = 206.0;
const BAR: f32 = 84.0;
/// Cat din latimea primei file ramane pentru logo; restul este al personajului.
const LEFT: f32 = 0.6;
const TIPS: [&str; 6] = ["tip.1", "tip.2", "tip.3", "tip.4", "tip.5", "tip.6"];
const BG: u32 = 0x0B0E18;
const PANEL: u32 = 0x111524;
const BOX: u32 = 0x1A2036;
const DIM: u32 = 0xA3ADCA;
const GOLD: u32 = 0xFFC766;
const GREEN: u32 = 0x3C8527;
const RED: u32 = 0x8A2F2C;
const GREY: u32 = 0x4A4F61;
const WHITE: u32 = 0xFFFFFF;
pub const TABS: [&str; 7] = ["tabPlay", "tabWorlds", "tabFriends", "tabHost", "tabNews", "tabMods", "tabSet"];
const LINKS: [&str; 4] = ["site", "discord", "youtube", "tiktok"];
static ART: [&[u8]; 4] = [include_bytes!("../assets/fundal_1.webp"), include_bytes!("../assets/fundal_2.webp"), include_bytes!("../assets/fundal_3.webp"), include_bytes!("../assets/fundal_4.webp")];

#[derive(Clone, PartialEq)]
pub enum Act {
    Tab(usize),
    Account,
    Go,
    Open(&'static str),
    CloseNote,
    Repair,
    AddMod,
    Mod(String),
    Memory,
    Close,
    /// Personajul: click = gest, tras = rotit.
    Hero,
    Lang(bool),
    Link,
    StopLink,
    Unlink,
    Reload,
    Page(String),
    Power(u64, &'static str),
    Renew(u64),
    Pay(u64),
    /// Porneste jocul direct pe un server sau intr-o lume.
    Join(Goal),
    /// Trimite cererea catre numele scris.
    Add,
    Friend(String, Change),
    Friends,
    Shot(std::path::PathBuf),
}

pub struct Ui {
    app: Arc<App>,
    fonts: Fonts,
    icons: Vec<Image>,
    links: Vec<Image>,
    /// Fundalul deja asezat pentru marimea ferestrei, ca un cadru sa coste doar o copiere.
    back: Vec<u32>,
    back_size: (usize, usize),
    cards: Vec<Image>,
    hits: Vec<(Rect, Act)>,
    hero: Hero,
    mascot: Arc<Look>,
    /// Poza de profil, facuta o data pentru fiecare infatisare.
    face: Option<(Arc<Look>, Image)>,
    /// De unde a fost apucat personajul si daca a fost miscat.
    drag: Option<(f32, bool)>,
    pub mouse: (f32, f32),
    down: bool,
    slide: bool,
    focus: Option<Act>,
    /// Butonul apasat o data, care cere inca un click ca sa fie sigur.
    sure: Option<Act>,
    pub tab: usize,
    /// Numele scris in fila Prieteni.
    typed: String,
    scroll: f32,
    height: f32,
}

/// Marimea logoului intr-o fila de w x h; imaginea lui are 760 x 520.
fn logo_size(w: f32, h: f32) -> (f32, f32) {
    let lw = (w * LEFT - 40.0).min(470.0).min((h - 170.0) * 760.0 / 520.0);
    (lw, lw * 520.0 / 760.0)
}

impl Ui {
    pub fn new(app: Arc<App>) -> Ui {
        let load = |v: &[&[u8]]| v.iter().map(|b| Image::load(b)).collect();
        Ui {
            app,
            fonts: Fonts::new(),
            icons: load(&[include_bytes!("../assets/i_play.png"), include_bytes!("../assets/i_worlds.png"), include_bytes!("../assets/i_friends.png"), include_bytes!("../assets/i_host.png"), include_bytes!("../assets/i_news.png"), include_bytes!("../assets/i_mods.png"), include_bytes!("../assets/i_options.png")]),
            links: load(&[include_bytes!("../assets/i_site.png"), include_bytes!("../assets/i_discord.png"), include_bytes!("../assets/i_youtube.png"), include_bytes!("../assets/i_tiktok.png")]),
            back: Vec::new(), back_size: (0, 0), cards: Vec::new(), hits: Vec::new(), hero: Hero::new(), mascot: Arc::new(Look::mascot()), face: None, drag: None, mouse: (-1.0, -1.0), down: false, slide: false, focus: None, sure: None, tab: 0, typed: String::new(), scroll: 0.0, height: 0.0,
        }
    }

    /// Imaginea acopera zona, se intuneca in jos, iar logoul sta in stanga, langa personaj.
    fn backdrop(&mut self, w: usize, h: usize, s: f32) {
        self.back_size = (w, h);
        self.back = Vec::new();
        let days = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0, |d| d.as_secs() / 86400) as usize;
        let art = Image::load(ART[days % ART.len()]);
        let k = (art.w as f32 / w as f32).min(art.h as f32 / h as f32);
        let (ox, oy) = ((art.w as f32 - w as f32 * k) / 2.0, (art.h as f32 - h as f32 * k) / 2.0);
        let mut back = Vec::with_capacity(w * h);
        for y in 0..h {
            let dark = (y as f32 / h as f32 - 0.5).max(0.0) * 380.0;
            let v = oy + y as f32 * k;
            back.extend((0..w).map(|x| {
                let u = ox + x as f32 * k;
                mix(art.area(u, v, u + k * 0.99, v + k * 0.99) & 0xFFFFFF, BG, 24 + dark as u32)
            }));
        }
        drop(art);
        let logo = Image::load(include_bytes!("../assets/logo.png"));
        let (lw, lh) = logo_size(w as f32 / s, h as f32 / s);
        let r = Rect((w as f32 / s * LEFT - lw) / 2.0, (h as f32 / s - 60.0 - lh) * 0.42, lw, lh);
        Canvas { px: &mut back, w, h, s, fonts: &mut self.fonts, clip: Rect(0.0, 0.0, 1e5, 1e5) }.image(&logo, r, 255);
        self.back = back;
    }

    fn hot(&self, r: Rect, a: &Act) -> bool {
        r.has(self.mouse) || self.focus.as_ref() == Some(a)
    }

    pub fn draw(&mut self, px: &mut [u32], w: usize, h: usize, s: f32, time: f32) {
        let (fw, fh) = (w as f32 / s, h as f32 / s);
        let side = (SIDE * s).round() as usize;
        let art = (w.saturating_sub(side).max(1), h.saturating_sub((BAR * s).round() as usize).max(1));
        if self.tab == 0 && self.back_size != art {
            self.backdrop(art.0, art.1, s);
        }
        let app = self.app.clone();
        let st = app.lock();
        let t = |k: &str| text(st.ro, k);
        let mut hits: Vec<(Rect, Act)> = Vec::new();
        let mut fonts = std::mem::replace(&mut self.fonts, Fonts::new());
        px.fill(BG);
        if self.tab == 0 {
            for y in 0..art.1.min(h) {
                px[y * w + side.min(w)..(y + 1) * w].copy_from_slice(&self.back[y * art.0..(y + 1) * art.0]);
            }
        }
        let mut c = Canvas { px, w, h, s, fonts: &mut fonts, clip: Rect(0.0, 0.0, fw, fh) };

        // Bara din stanga.
        c.fill(Rect(0.0, 0.0, SIDE, fh), PANEL);
        c.fill(Rect(SIDE - 2.0, 0.0, 2.0, fh), 0x05070D);
        let r = Rect(0.0, 0.0, SIDE - 2.0, 66.0);
        let can = !st.busy && !st.playing && !st.signing;
        if can {
            if self.hot(r, &Act::Account) {
                c.fill(r, BOX);
            }
            hits.push((r, Act::Account));
        }
        let (who, sub) = match &st.account {
            Some(a) => (a.name.as_str(), t("signoutSub")),
            _ => (t("noAccount"), t(if st.signing { "signingSub" } else { "signinSub" })),
        };
        let mut tx = 14.0;
        if let Some(l) = st.look.as_ref().filter(|_| st.account.is_some()) {
            if !self.face.as_ref().is_some_and(|f| Arc::ptr_eq(&f.0, l)) {
                self.face = Some((l.clone(), l.face()));
            }
            c.fill(Rect(11.0, 13.0, 40.0, 40.0), 0x05070D);
            c.image(&self.face.as_ref().unwrap().1, Rect(13.0, 15.0, 36.0, 36.0), 255);
            tx = 60.0;
        }
        let size = if c.width(14.0, who) > SIDE - tx - 8.0 { 11.0 } else { 14.0 };
        c.text(size, tx, 14.0, WHITE, who);
        let size = if c.width(12.0, sub) > SIDE - tx - 8.0 { 10.0 } else { 12.0 };
        c.text(size, tx, 37.0, DIM, sub);
        c.fill(Rect(0.0, 66.0, SIDE - 2.0, 2.0), 0x05070D);
        for (i, k) in TABS.iter().enumerate() {
            let (r, a) = (Rect(0.0, 78.0 + 50.0 * i as f32, SIDE - 2.0, 48.0), Act::Tab(i));
            if self.tab == i || self.hot(r, &a) {
                c.fill(r, BOX);
            }
            if self.tab == i {
                c.fill(Rect(0.0, r.1, 4.0, r.3), GOLD);
            }
            c.image(&self.icons[i], Rect(16.0, r.1 + 8.0, 32.0, 32.0), 255);
            c.text(14.0, 62.0, r.1 + 16.0, if self.tab == i { GOLD } else { WHITE }, t(k));
            if let Some(n) = st.friends.as_ref().map(|f| f.incoming.len()).filter(|n| *n > 0 && *k == "tabFriends") {
                let b = Rect(SIDE - 36.0, r.1 + 13.0, 22.0, 22.0);
                c.fill(b, 0xD5605A);
                c.center(12.0, b, WHITE, &n.min(99).to_string());
            }
            hits.push((r, a));
        }
        for (i, k) in LINKS.iter().enumerate() {
            let (r, a) = (Rect(12.0 + 46.0 * i as f32, fh - 56.0, 42.0, 42.0), Act::Open(k));
            if self.hot(r, &a) {
                c.fill(r, BOX);
            }
            c.image(&self.links[i], r.grow(-7.0), 255);
            hits.push((r, a));
        }

        let (x, mw) = (SIDE, fw - SIDE);
        if self.tab == 0 {
            // Personajul sta in dreapta; jumatate din fulgi cad prin spatele lui, jumatate prin fata.
            let stage = Rect(x + mw * LEFT, 8.0, mw * (1.0 - LEFT), fh - BAR - 48.0);
            for i in 0..47 {
                if i == 23 {
                    let p = |v: f32| (v * s).round() as usize;
                    let look = st.look.as_ref().unwrap_or(&self.mascot);
                    let mouse = (self.mouse.0 >= 0.0).then_some((self.mouse.0 * s, self.mouse.1 * s));
                    let (hx, hy) = (p(stage.0).min(w), p(stage.1).min(h));
                    // Pe ecranele obisnuite desenam la marime dubla, ca marginile sa fie netede.
                    self.hero.draw(look, c.px, w, (hx, hy, p(stage.2).min(w - hx), p(stage.3).min(h - hy)), if s > 1.6 { 1 } else { 2 }, mouse, time, st.busy || st.playing);
                    continue;
                }
                c.clip = Rect(x, 0.0, mw, fh - BAR);
                let r = |k: u32| ((i as u32 + 1).wrapping_mul(2654435761).rotate_left(k * 7) % 1000) as f32 / 1000.0;
                let (fall, z) = (0.018 + r(2) * 0.05, if i % 3 == 0 { 3.0 } else { 2.0 });
                let fx = x + ((r(0) + (time * 0.4 + r(1) * 9.0).sin() * 0.008) * mw).clamp(0.0, mw);
                c.blend(Rect(fx.round(), ((r(1) + time * fall).fract() * (fh - BAR)).round(), z, z), WHITE, 150);
            }
            c.clip = Rect(0.0, 0.0, fw, fh);
            hits.push((stage, Act::Hero));
            // Salutul si un sfat, sub logo.
            let (lw, lh) = logo_size(mw, fh - BAR);
            let hello = t(match sys::hour() { 5..=10 => "morning", 11..=17 => "day", _ => "evening" });
            let hello = match &st.account { Some(a) => format!("{hello}, {}!", a.name), None => format!("{hello}!") };
            let tip = t(if st.account.is_none() { "tip.0" } else { TIPS[(time / 12.0) as usize % TIPS.len()] });
            let size = if c.width(18.0, &hello) > lw { 14.0 } else { 18.0 };
            let tips = c.wrap(12.0, lw - 30.0, tip);
            let box_h = 44.0 + 18.0 * tips.len() as f32;
            let b = Rect(x + (mw * LEFT - lw) / 2.0, (fh - BAR - 60.0 - lh) * 0.42 + lh + 10.0, lw, box_h);
            c.blend(b, BG, 170);
            c.center(size, Rect(b.0, b.1 + 8.0, b.2, 24.0), GOLD, &hello);
            for (i, l) in tips.iter().enumerate() {
                c.center(12.0, Rect(b.0, b.1 + 34.0 + 18.0 * i as f32, b.2, 18.0), WHITE, l);
            }
            // Numele, pe o placuta sub insula.
            let name = st.account.as_ref().map_or("MayaCraft", |a| a.name.as_str());
            let nw = c.width(13.0, name) + 22.0;
            let n = Rect((stage.0 + (stage.2 - nw) / 2.0).max(x + mw / 2.0 + 153.0), fh - BAR - 38.0, nw, 24.0);
            c.blend(n, 0x05070D, 190);
            c.center(13.0, n, WHITE, name);
            let y = fh - BAR;
            c.fill(Rect(x, y, mw, BAR), PANEL);
            c.fill(Rect(x, y, mw, 2.0), 0x05070D);
            let go = Rect(x + (mw - 290.0) / 2.0, y - 26.0, 290.0, 72.0);
            let side_w = go.0 - x - 34.0;
            let (a, b) = match st.progress {
                Some((k, d, n)) if n > 0 => (t(k).to_string(), format!("{} / {} MB", d >> 20, n.div_ceil(1 << 20))),
                Some((k, ..)) => (t(k).to_string(), "...".into()),
                None => (format!("MayaCraft {}", st.client), format!("Minecraft {} - Fabric", st.minecraft)),
            };
            let lines = c.wrap(13.0, side_w, &a);
            let mut ty = y + if lines.len() > 1 { 12.0 } else { 22.0 };
            for l in lines.iter().take(2) {
                c.text(13.0, x + 18.0, ty, WHITE, l);
                ty += 19.0;
            }
            let size = if c.width(12.0, &b) > side_w { 10.0 } else { 12.0 };
            c.text(size, x + 18.0, ty + 2.0, DIM, &b);
            let ram = format!("RAM {} GB", st.gb);
            let rw = c.width(12.0, &ram);
            // Timpul jucat, daca este de aratat.
            let hours = if st.played >= 3600 { format!("{} {} h", t("played"), st.played / 3600) } else { format!("{} {} min", t("played"), st.played / 60) };
            let hw = c.width(12.0, &hours);
            let two = st.played >= 60 && hw < side_w;
            c.text(12.0, fw - 18.0 - rw, y + if two { 24.0 } else { 34.0 }, DIM, &ram);
            if two {
                c.text(12.0, fw - 18.0 - hw, y + 44.0, DIM, &hours);
            }
            if let Some((_, d, n)) = st.progress {
                c.fill(Rect(x, y - 6.0, mw, 6.0), 0x05070D);
                c.fill(Rect(x, y - 6.0, mw * if n > 0 { d as f32 / n as f32 } else { 0.0 }, 6.0), GOLD);
            }
            let stop = st.busy || st.signing;
            let label = if stop { "cancel" } else if st.playing { "running" } else if st.account.is_none() { "signin" } else if st.installed { "play" } else { "install" };
            let (color, on) = if stop { (RED, true) } else if st.playing { (GREY, false) } else { (GREEN, true) };
            c.block(go, color, on && self.hot(go, &Act::Go));
            let size = if c.width(26.0, t(label)) < 260.0 { 26.0 } else { 20.0 };
            c.center(size, Rect(go.0 + 2.0, go.1 + 2.0, go.2, go.3 - 4.0), mix(color, 0, 140), t(label));
            c.center(size, Rect(go.0, go.1, go.2, go.3 - 4.0), WHITE, t(label));
            if on {
                hits.push((go, Act::Go));
            }
        } else {
            c.clip = Rect(x, 0.0, mw, fh);
            let (px, pw) = (x + 32.0, mw - 64.0);
            let mut y = 26.0 - self.scroll;
            c.text(26.0, px, y, GOLD, t(TABS[self.tab]));
            y += 50.0;
            let mut button = |c: &mut Canvas, r: Rect, k: &str, a: Act, color: u32, on: bool, ui: &Ui| {
                c.block(r, if on { color } else { GREY }, on && ui.hot(r, &a));
                c.center(13.0, Rect(r.0, r.1, r.2, r.3 - 2.0), if on { WHITE } else { DIM }, t(k));
                if on {
                    hits.push((r, a));
                }
            };
            let idle = !st.busy && !st.playing;
            match TABS[self.tab] {
                "tabWorlds" => {
                    let ready = idle && !st.signing && st.account.is_some();
                    match &st.places {
                        None => {
                            c.text(14.0, px, y, DIM, t("wait"));
                            y += 34.0;
                        }
                        Some(p) => {
                            if p.worlds.is_empty() && p.servers.is_empty() {
                                y = c.para(13.0, px, y, pw, DIM, t("noWorlds")) + 14.0;
                            } else if st.account.is_none() {
                                y = c.para(13.0, px, y, pw, DIM, t("signFirst")) + 14.0;
                            }
                            let now = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0, |d| d.as_secs());
                            let cw = (pw - 14.0) / 2.0;
                            let bw = c.width(13.0, t("enter")).max(c.width(13.0, t("join"))) + 26.0;
                            for (i, w) in p.worlds.iter().enumerate() {
                                let r = Rect(px + (cw + 14.0) * (i % 2) as f32, y + 74.0 * (i / 2) as f32, cw, 64.0);
                                c.fill(r, BOX);
                                let ic = Rect(r.0 + 8.0, r.1 + 8.0, 48.0, 48.0);
                                c.image(w.icon.as_ref().unwrap_or(&self.icons[1]), ic, 255);
                                let name = c.cut(14.0, cw - bw - 84.0, &w.name);
                                c.text(14.0, r.0 + 68.0, r.1 + 14.0, WHITE, &name);
                                let ago = match now.saturating_sub(w.when) / 86400 { 0 => t("today").to_string(), 1 => t("yesterday").into(), n => t("daysAgo").replace("{}", &n.to_string()) };
                                let ago = c.cut(12.0, cw - bw - 84.0, &ago);
                                c.text(12.0, r.0 + 68.0, r.1 + 36.0, DIM, &ago);
                                button(&mut c, Rect(r.0 + cw - bw - 10.0, r.1 + 16.0, bw, 32.0), "enter", Act::Join(Goal::World(w.folder.clone())), GREEN, ready, self);
                            }
                            y += 74.0 * p.worlds.len().div_ceil(2) as f32;
                            if !p.servers.is_empty() {
                                c.text(18.0, px, y + 8.0, GOLD, t("saved"));
                                y += 42.0;
                            }
                            for (name, ip) in &p.servers {
                                c.fill(Rect(px, y, pw, 48.0), BOX);
                                let left = c.cut(14.0, (pw - bw) * 0.5, name);
                                c.text(14.0, px + 14.0, y + 15.0, WHITE, &left);
                                let right = c.cut(12.0, (pw - bw) * 0.4, ip);
                                let rw = c.width(12.0, &right);
                                c.text(12.0, px + pw - bw - 26.0 - rw, y + 17.0, DIM, &right);
                                button(&mut c, Rect(px + pw - bw - 10.0, y + 8.0, bw, 32.0), "join", Act::Join(Goal::Server(ip.clone())), GREEN, ready, self);
                                y += 56.0;
                            }
                        }
                    }
                    if let Some(all) = &st.shots {
                        c.text(18.0, px, y + 8.0, GOLD, t("shots"));
                        let bw = c.width(13.0, t("openMods")) + 26.0;
                        button(&mut c, Rect(px + pw - bw, y, bw, 32.0), "openMods", Act::Open("shots"), 0x2B3452, true, self);
                        y += 44.0;
                        if all.is_empty() {
                            y = c.para(13.0, px, y, pw, DIM, t("noShots"));
                        }
                        let cw = (pw - 28.0) / 3.0;
                        let ch = cw * 9.0 / 16.0;
                        let mut open = Vec::new();
                        for (i, s) in all.iter().enumerate() {
                            let (r, a) = (Rect(px + (cw + 14.0) * (i % 3) as f32, y + (ch + 14.0) * (i / 3) as f32, cw, ch), Act::Shot(s.file.clone()));
                            c.fill(r.grow(2.0), if self.hot(r, &a) { GOLD } else { 0x05070D });
                            c.image(&s.small, r, 255);
                            open.push((r, a));
                        }
                        hits.extend(open);
                        y += (ch + 14.0) * all.len().div_ceil(3) as f32;
                    }
                }
                "tabFriends" => match (&st.account, &st.friends) {
                    (None, _) => {
                        y = c.para(14.0, px, y, pw, WHITE, t("friendsHelp")) + 14.0;
                        button(&mut c, Rect(px, y, 230.0, 44.0), "signin", Act::Go, GREEN, !st.busy && !st.signing, self);
                        y += 60.0;
                    }
                    (Some(_), None) => {
                        c.text(14.0, px, y, DIM, t(if st.asking { "wait" } else { "noFriendsData" }));
                        button(&mut c, Rect(px, y + 34.0, 180.0, 36.0), "reload", Act::Friends, GREEN, !st.asking, self);
                        y += 86.0;
                    }
                    (Some(_), Some(l)) => {
                        let on = !st.asking;
                        let (bw, rw) = (c.width(13.0, t("add")) + 30.0, c.width(13.0, t("reload")) + 26.0);
                        let field = Rect(px, y, pw - bw - rw - 20.0, 38.0);
                        c.fill(field, GOLD);
                        c.fill(field.grow(-2.0), 0x05070D);
                        if self.typed.is_empty() {
                            c.text(13.0, px + 14.0, y + 11.0, DIM, t("friendName"));
                        }
                        c.text(13.0, px + 14.0, y + 11.0, WHITE, &self.typed);
                        let at = px + 15.0 + c.width(13.0, &self.typed);
                        c.fill(Rect(if self.typed.is_empty() { px + 9.0 } else { at }, y + 9.0, 2.0, 20.0), GOLD);
                        button(&mut c, Rect(px + pw - bw - rw - 10.0, y, bw, 38.0), "add", Act::Add, GREEN, on && name_ok(&self.typed), self);
                        button(&mut c, Rect(px + pw - rw, y, rw, 38.0), "reload", Act::Friends, 0x2B3452, on, self);
                        y += 54.0;
                        let ready = idle && !st.signing;
                        let mut line = |c: &mut Canvas, y: f32, f: &Friend, sub: (&str, u32), all: Vec<(&'static str, Act, u32, bool)>| {
                            c.fill(Rect(px, y, pw, 50.0), BOX);
                            c.fill(Rect(px + 14.0, y + 20.0, 10.0, 10.0), sub.1);
                            let mut bx = px + pw - 10.0;
                            for (k, a, color, on) in all {
                                let bw = c.width(13.0, t(k)) + 26.0;
                                bx -= bw;
                                button(c, Rect(bx, y + 9.0, bw, 32.0), k, a, color, on, self);
                                bx -= 8.0;
                            }
                            c.text(14.0, px + 36.0, y + 9.0, WHITE, &f.name);
                            let s = c.cut(12.0, bx - px - 40.0, sub.0);
                            c.text(12.0, px + 36.0, y + 29.0, if sub.1 == GREY { DIM } else { sub.1 }, &s);
                        };
                        for f in &l.incoming {
                            line(&mut c, y, f, (t("wants"), GOLD), vec![("decline", Act::Friend(f.id.clone(), Change::Remove), 0x2B3452, on), ("accept", Act::Friend(f.id.clone(), Change::Add), GREEN, on)]);
                            y += 58.0;
                        }
                        for f in &l.friends {
                            let gone = Act::Friend(f.id.clone(), Change::Remove);
                            let mut all = vec![(if self.sure.as_ref() == Some(&gone) { "sure" } else { "remove" }, gone, 0x2B3452, on)];
                            let state = match f.status.as_str() { "PLAYING_SERVER" => "fr.server", "PLAYING_REALMS" => "fr.realms", "PLAYING_OFFLINE" => "fr.world", "PLAYING_HOSTED_SERVER" => "fr.hosted", _ if f.online() => "fr.online", _ => "fr.offline" };
                            let mut sub = t(state).to_string();
                            if !f.server.is_empty() {
                                sub = format!("{} {}", t("playsOn"), f.server);
                                all.push(("join", Act::Join(Goal::Server(f.server.clone())), GREEN, ready));
                            }
                            line(&mut c, y, f, (&sub, if f.online() || !f.server.is_empty() { 0x6CC349 } else { GREY }), all);
                            y += 58.0;
                        }
                        for f in &l.outgoing {
                            line(&mut c, y, f, (t("sent"), GREY), vec![("cancelAsk", Act::Friend(f.id.clone(), Change::Remove), 0x2B3452, on)]);
                            y += 58.0;
                        }
                        if l.friends.is_empty() && l.incoming.is_empty() && l.outgoing.is_empty() {
                            y = c.para(13.0, px, y, pw, WHITE, t("alone")) + 8.0;
                        }
                        y = c.para(12.0, px, y + 6.0, pw, DIM, t("friendsNote"));
                    }
                },
                "tabHost" => match (&st.key, &st.link, &st.host) {
                    (None, None, _) => {
                        y = c.para(14.0, px, y, pw, WHITE, t("hostHelp")) + 8.0;
                        y = c.para(13.0, px, y, pw, DIM, t("hostHow")) + 16.0;
                        button(&mut c, Rect(px, y, 230.0, 44.0), if st.wait { "wait" } else { "link" }, Act::Link, GREEN, !st.wait, self);
                        button(&mut c, Rect(px + 244.0, y, 230.0, 44.0), "register", Act::Page(format!("{}/register", crate::site::SITE)), 0x2B3452, true, self);
                        y += 60.0;
                    }
                    (None, Some(l), _) => {
                        y = c.para(14.0, px, y, pw, WHITE, t("linkHelp")) + 12.0;
                        let r = Rect(px, y, 300.0, 70.0);
                        c.fill(r, BOX);
                        c.center(32.0, r, GOLD, &l.code);
                        y += 88.0;
                        button(&mut c, Rect(px, y, 230.0, 40.0), "openPage", Act::Page(l.page.clone()), GREEN, true, self);
                        button(&mut c, Rect(px + 244.0, y, 150.0, 40.0), "cancel", Act::StopLink, RED, true, self);
                        y += 56.0;
                    }
                    (Some(_), _, None) => {
                        c.text(14.0, px, y, DIM, t(if st.wait { "wait" } else { "noData" }));
                        y += 34.0;
                        button(&mut c, Rect(px, y, 180.0, 36.0), "reload", Act::Reload, GREEN, !st.wait, self);
                        button(&mut c, Rect(px + 194.0, y, 180.0, 36.0), "unlink", Act::Unlink, 0x2B3452, !st.wait, self);
                        y += 52.0;
                    }
                    (Some(_), _, Some(h)) => {
                        let on = !st.wait;
                        let sure = |a: &Act, k: &'static str| if self.sure.as_ref() == Some(a) { "sure" } else { k };
                        // Butoane unul langa altul, cat textul lor.
                        let mut row = |c: &mut Canvas, x: f32, y: f32, all: Vec<(&'static str, Act, u32, bool)>| {
                            let mut bx = x;
                            for (k, a, color, on) in all {
                                // "Sigur?" pastreaza latimea butonului, ca al doilea click sa nu nimereasca vecinul.
                                let wide = match (k, &a) { ("sure", Act::Pay(_)) => "payCredit", ("sure", Act::Power(_, s)) => s, _ => k };
                                let bw = c.width(13.0, t(wide)).max(c.width(13.0, t(k))) + 26.0;
                                button(c, Rect(bx, y, bw, 32.0), k, a, color, on, self);
                                bx += bw + 8.0;
                            }
                        };
                        let who = if h.me.credit.is_empty() { h.me.name.clone() } else { format!("{} - {}: {}", h.me.name, t("credit"), h.me.credit) };
                        let who = c.cut(14.0, pw - 270.0, &who);
                        c.text(14.0, px, y + 8.0, WHITE, &who);
                        let bw = c.width(13.0, t("reload")) + c.width(13.0, t("unlink")) + 60.0;
                        row(&mut c, px + pw - bw, y, vec![("reload", Act::Reload, 0x2B3452, on), ("unlink", Act::Unlink, 0x2B3452, on)]);
                        y += 48.0;
                        if h.servers.is_empty() {
                            y = c.para(13.0, px, y, pw, DIM, t("noServers")) + 14.0;
                        }
                        for v in &h.servers {
                            c.fill(Rect(px, y, pw, 122.0), BOX);
                            let state = match (v.status.as_str(), v.live.as_ref().map(|l| l.state.as_str())) {
                                ("Suspended", _) | (_, Some("suspended")) => "st.suspended",
                                ("Pending", _) => "st.pending",
                                (_, Some("running")) => "st.running",
                                (_, Some("starting")) => "st.starting",
                                (_, Some("stopping")) => "st.stopping",
                                (_, Some("offline")) => "st.offline",
                                (_, Some("installing" | "restoring")) => "st.installing",
                                _ => "",
                            };
                            let color = match state { "st.running" => 0x6CC349, "st.offline" | "st.suspended" => 0xD5605A, _ => GOLD };
                            let mut right = if state.is_empty() { String::new() } else { t(state).to_string() };
                            if let Some((n, max)) = v.live.as_ref().and_then(|l| l.players).filter(|_| state == "st.running") {
                                right += &format!(" - {n}/{max}");
                            }
                            let rw = c.width(13.0, &right);
                            c.text(13.0, px + pw - 14.0 - rw, y + 13.0, color, &right);
                            let title = if v.label.is_empty() { v.name.clone() } else { format!("{} ({})", v.name, v.label) };
                            let title = c.cut(15.0, pw - rw - 50.0, &title);
                            c.text(15.0, px + 14.0, y + 11.0, WHITE, &title);
                            let address = v.live.as_ref().map_or("", |l| l.address.as_str());
                            let address = c.cut(13.0, pw - 28.0, address);
                            c.text(13.0, px + 14.0, y + 35.0, GOLD, &address);
                            let mut due = if v.due.is_empty() { String::new() } else { format!("{} {}", t("due"), v.due) };
                            if !v.price.is_empty() {
                                due += &format!("{}{}", if due.is_empty() { "" } else { " - " }, v.price);
                            }
                            c.text(12.0, px + 14.0, y + 56.0, DIM, &due);
                            let mut all = Vec::new();
                            if let Some(a) = Some(address.as_str()).filter(|_| state == "st.running" && st.account.is_some()).and_then(|_| crate::worlds::address(&v.live.as_ref()?.address)) {
                                all.push(("join", Act::Join(Goal::Server(a)), GREEN, idle && !st.signing));
                            }
                            if v.power {
                                let up = matches!(state, "st.running" | "st.starting" | "st.stopping");
                                if up {
                                    let (a, b) = (Act::Power(v.id, "stop"), Act::Power(v.id, "restart"));
                                    all.push((sure(&a, "stop"), a, RED, on && state != "st.stopping"));
                                    all.push((sure(&b, "restart"), b, 0x2B3452, on && state == "st.running"));
                                } else {
                                    all.push(("turnOn", Act::Power(v.id, "start"), GREEN, on && state == "st.offline"));
                                }
                            }
                            if v.renew {
                                all.push(("renew", Act::Renew(v.id), 0x2B3452, on));
                            }
                            all.push(("manage", Act::Page(v.page.clone()), 0x2B3452, true));
                            row(&mut c, px + 14.0, y + 80.0, all);
                            y += 132.0;
                        }
                        if !h.invoices.is_empty() {
                            c.text(18.0, px, y + 8.0, GOLD, t("invoices"));
                            y += 42.0;
                        }
                        for i in &h.invoices {
                            c.fill(Rect(px, y, pw, 98.0), BOX);
                            let rw = c.width(15.0, &i.left);
                            c.text(15.0, px + pw - 14.0 - rw, y + 11.0, GOLD, &i.left);
                            c.text(14.0, px + 14.0, y + 11.0, WHITE, &format!("#{}{}", i.number, if i.due.is_empty() { String::new() } else { format!(" - {} {}", t("due"), i.due) }));
                            let text = c.cut(12.0, pw - 28.0, &i.text);
                            c.text(12.0, px + 14.0, y + 34.0, DIM, &text);
                            let mut all = Vec::new();
                            if i.credit {
                                let a = Act::Pay(i.id);
                                all.push((sure(&a, "payCredit"), a, GREEN, on));
                            }
                            all.push(("paySite", Act::Page(i.page.clone()), 0x2B3452, true));
                            row(&mut c, px + 14.0, y + 56.0, all);
                            y += 108.0;
                        }
                        if !h.plans.is_empty() {
                            c.text(18.0, px, y + 8.0, GOLD, t("shop"));
                            y += 42.0;
                        }
                        for p in &h.plans {
                            c.fill(Rect(px, y, pw, 62.0), BOX);
                            let price = if p.price.is_empty() { t("free").to_string() } else if p.months > 0 { format!("{} / {} {}", p.price, p.months, t(if p.months == 1 { "month" } else { "months" })) } else { p.price.clone() };
                            let k = if p.open { "order" } else { "noStock" };
                            let bw = c.width(13.0, t(k)) + 26.0;
                            let rw = c.width(14.0, &price);
                            let name = c.cut(15.0, pw - bw - rw - 70.0, &p.name);
                            c.text(15.0, px + 14.0, y + 11.0, WHITE, &name);
                            c.text(14.0, px + pw - bw - rw - 28.0, y + 12.0, GOLD, &price);
                            let lines = c.cut(12.0, pw - bw - 50.0, &p.lines);
                            c.text(12.0, px + 14.0, y + 36.0, DIM, &lines);
                            row(&mut c, px + pw - bw - 14.0, y + 15.0, vec![(k, Act::Page(p.page.clone()), GREEN, p.open)]);
                            y += 72.0;
                        }
                    }
                },
                "tabNews" => {
                    if self.cards.is_empty() {
                        // Miniaturi mici, nu imaginile intregi.
                        self.cards = ART.iter().map(|b| {
                            let i = Image::load(b);
                            let (tw, th) = (480, 180);
                            let k = i.w as f32 / tw as f32;
                            let top = (i.h as f32 - th as f32 * k) / 2.0;
                            let px = (0..tw * th).map(|n| i.area((n % tw) as f32 * k, top + (n / tw) as f32 * k, (n % tw + 1) as f32 * k, top + (n / tw + 1) as f32 * k)).collect();
                            Image { w: tw, h: th, px }
                        }).collect();
                    }
                    let cw = (pw - 18.0) / 2.0;
                    let ih = cw * 180.0 / 480.0;
                    for (i, card) in self.cards.iter().enumerate() {
                        let r = Rect(px + (cw + 18.0) * (i % 2) as f32, y + (ih + 126.0) * (i / 2) as f32, cw, ih + 108.0);
                        c.fill(r.grow(2.0), 0x05070D);
                        c.fill(r, BOX);
                        c.image(card, Rect(r.0, r.1, cw, ih), 255);
                        c.text(15.0, r.0 + 14.0, r.1 + ih + 12.0, WHITE, t(&format!("news.{}", i + 1)));
                        c.para(12.0, r.0 + 14.0, r.1 + ih + 38.0, cw - 28.0, DIM, t(&format!("news.{}.text", i + 1)));
                    }
                    y += (ih + 126.0) * 2.0;
                }
                "tabMods" => {
                    y = c.para(13.0, px, y, pw, DIM, t("modsHelp")) + 12.0;
                    if cfg!(windows) {
                        button(&mut c, Rect(px, y, 190.0, 40.0), "addMods", Act::AddMod, GREEN, idle, self);
                    }
                    let bx = if cfg!(windows) { px + 204.0 } else { px };
                    button(&mut c, Rect(bx, y, 210.0, 40.0), "openMods", Act::Open("mods"), 0x2B3452, true, self);
                    y += 56.0;
                    for m in &st.mods {
                        c.fill(Rect(px, y, pw, 38.0), BOX);
                        let tag = t(if m.pack { "inPack" } else { "yours" });
                        let tw = c.width(12.0, tag);
                        let right = if m.pack { 14.0 } else { 110.0 };
                        let name = c.cut(13.0, pw - right - tw - 40.0, &m.file);
                        c.text(13.0, px + 14.0, y + 11.0, if m.on { WHITE } else { DIM }, &name);
                        c.text(12.0, px + pw - right - tw, y + 12.0, DIM, tag);
                        if !m.pack {
                            button(&mut c, Rect(px + pw - 96.0, y + 4.0, 90.0, 30.0), if m.on { "on" } else { "off" }, Act::Mod(m.file.clone()), if m.on { GREEN } else { 0x5A6078 }, idle, self);
                        }
                        y += 42.0;
                    }
                }
                _ => {
                    c.text(15.0, px, y, WHITE, t("ram"));
                    let lw = c.width(15.0, t("ram"));
                    c.text(15.0, px + lw + 14.0, y, GOLD, &format!("{} GB", st.gb));
                    let r = Rect(px, y + 30.0, pw.min(480.0), 20.0);
                    let k = (st.gb - 2) as f32 / (app.max_gb - 2).max(1) as f32;
                    c.fill(Rect(r.0, r.1 + 6.0, r.2, 8.0), 0x05070D);
                    c.fill(Rect(r.0, r.1 + 6.0, r.2 * k, 8.0), GREEN);
                    c.block(Rect(r.0 + (r.2 - 14.0) * k, r.1 - 2.0, 14.0, 24.0), 0x8A93B0, self.hot(r, &Act::Memory));
                    hits.push((r, Act::Memory));
                    y = c.para(12.0, px, y + 62.0, pw, DIM, t("ramHelp")) + 18.0;
                    let r = Rect(px, y, pw.min(560.0), 24.0);
                    let b = Rect(px, y, 22.0, 22.0);
                    c.fill(b, if self.hot(r, &Act::Close) { GOLD } else { DIM });
                    c.fill(b.grow(-2.0), 0x05070D);
                    if st.close {
                        c.fill(b.grow(-5.0), 0x6CC349);
                    }
                    c.text(13.0, px + 34.0, y + 4.0, WHITE, t("hide"));
                    hits.push((r, Act::Close));
                    y += 44.0;
                    c.text(13.0, px, y + 9.0, WHITE, t("lang"));
                    for (i, (ro, n)) in [(true, "Română"), (false, "English")].iter().enumerate() {
                        let (r, a) = (Rect(px + 90.0 + 124.0 * i as f32, y, 116.0, 34.0), Act::Lang(*ro));
                        c.block(r, if st.ro == *ro { GREEN } else { 0x2B3452 }, self.hot(r, &a));
                        c.center(13.0, Rect(r.0, r.1, r.2, r.3 - 2.0), WHITE, n);
                        hits.push((r, a));
                    }
                    y += 60.0;
                    let mut bx = px;
                    let ready = idle && !st.signing && st.account.is_some();
                    for (k, a, on) in [("repair", Act::Repair, ready), ("openGame", Act::Open("game"), true), ("openLog", Act::Open("log"), true)] {
                        let bw = c.width(13.0, t(k)) + 34.0;
                        if bx + bw > px + pw {
                            (bx, y) = (px, y + 48.0);
                        }
                        let r = Rect(bx, y, bw, 40.0);
                        c.block(r, if on { 0x2B3452 } else { GREY }, on && self.hot(r, &a));
                        c.center(13.0, Rect(r.0, r.1, r.2, r.3 - 2.0), if on { WHITE } else { DIM }, t(k));
                        if on {
                            hits.push((r, a));
                        }
                        bx += bw + 12.0;
                    }
                    y = c.para(12.0, px, y + 52.0, pw, DIM, t("repairHelp")) + 24.0;
                    y = c.para(12.0, px, y, pw, DIM, &format!("{} Launcher {}", t("legal"), env!("CARGO_PKG_VERSION")));
                }
            }
            self.height = y + self.scroll + 20.0;
            let max = (self.height - fh).max(0.0);
            self.scroll = self.scroll.clamp(0.0, max);
            if max > 0.0 {
                let bh = fh * fh / self.height;
                c.fill(Rect(fw - 8.0, 0.0, 8.0, fh), PANEL);
                c.fill(Rect(fw - 8.0, (fh - bh) * self.scroll / max, 8.0, bh), 0x39456B);
            }
            c.clip = Rect(0.0, 0.0, fw, fh);
        }

        if let Some(n) = &st.note {
            let nw = (mw - 40.0).min(620.0);
            let btn = n.button.map(|(k, to)| (t(k), to, c.width(13.0, t(k)) + 28.0));
            let tw = nw - 62.0 - btn.map_or(0.0, |b| b.2 + 16.0);
            let lines = c.wrap(13.0, tw, &n.text);
            let r = Rect(x + (mw - nw) / 2.0, 18.0, nw, (lines.len() as f32 * 19.5 + 26.0).max(62.0));
            c.fill(r, match n.kind { Kind::Bad => 0xD5605A, Kind::Good => 0x6CC349, Kind::Info => GOLD });
            c.fill(r.grow(-2.0), 0x171C2F);
            let mut ty = r.1 + (r.3 - lines.len() as f32 * 19.5) / 2.0 + 2.0;
            for l in &lines {
                c.text(13.0, r.0 + 18.0, ty, WHITE, l);
                ty += 19.5;
            }
            // Mesajul sta deasupra: clickurile pe el nu ajung dedesubt.
            hits.retain(|h| !(h.0.1 < r.1 + r.3 && h.0.0 >= SIDE));
            if let Some((label, to, bw)) = btn {
                let (b, a) = (Rect(r.0 + r.2 - bw - 40.0, r.1 + (r.3 - 36.0) / 2.0, bw, 36.0), Act::Open(to));
                c.block(b, GREEN, self.hot(b, &a));
                c.center(13.0, Rect(b.0, b.1, b.2, b.3 - 2.0), WHITE, label);
                hits.push((b, a));
            }
            let b = Rect(r.0 + r.2 - 32.0, r.1 + 6.0, 26.0, 26.0);
            c.center(16.0, b, if self.hot(b, &Act::CloseNote) { WHITE } else { DIM }, "x");
            hits.push((b, Act::CloseNote));
        }
        if let Some((r, _)) = self.focus.as_ref().and_then(|f| hits.iter().find(|h| h.1 == *f)) {
            for e in [Rect(r.0, r.1, r.2, 2.0), Rect(r.0, r.1 + r.3 - 2.0, r.2, 2.0), Rect(r.0, r.1, 2.0, r.3), Rect(r.0 + r.2 - 2.0, r.1, 2.0, r.3)] {
                c.fill(e, GOLD);
            }
        }
        self.hits = hits;
        self.fonts = fonts;
    }

    fn at_mouse(&self) -> Option<&(Rect, Act)> {
        self.hits.iter().rev().find(|h| h.0.has(self.mouse))
    }
    pub fn pointer(&self) -> bool {
        self.at_mouse().is_some()
    }
    fn slide_to_mouse(&mut self) {
        if let Some((r, _)) = self.hits.iter().find(|h| h.1 == Act::Memory) {
            let k = ((self.mouse.0 - r.0) / r.2).clamp(0.0, 1.0);
            self.app.lock().gb = 2 + (k * (self.app.max_gb - 2) as f32).round() as u32;
        }
    }
    pub fn moved(&mut self, p: (f32, f32)) {
        if let Some((from, moved)) = &mut self.drag
            && p.0 >= 0.0
            && (*moved || (p.0 - *from).abs() > 3.0)
        {
            self.hero.yaw -= (p.0 - *from) * 0.8;
            (*from, *moved) = (p.0, true);
        }
        self.mouse = p;
        if self.slide {
            self.slide_to_mouse();
        }
    }
    pub fn button(&mut self, down: bool) {
        self.focus = None;
        if down {
            self.drag = self.at_mouse().is_some_and(|h| h.1 == Act::Hero).then_some((self.mouse.0, false));
            self.slide = self.at_mouse().is_some_and(|h| h.1 == Act::Memory);
            if self.slide {
                self.slide_to_mouse();
            }
        } else if std::mem::take(&mut self.slide) {
            self.app.save();
        } else if self.drag.take().is_some_and(|d| d.1) {
            // A fost rotit, nu apasat.
        } else if self.down
            && let Some(a) = self.at_mouse().map(|h| h.1.clone())
        {
            self.act(a);
        }
        self.down = down;
    }
    pub fn wheel(&mut self, dy: f32) {
        self.scroll = (self.scroll - dy).max(0.0);
    }
    /// Tab trece prin butoane, sagetile schimba memoria, Enter sau spatiu apasa.
    pub fn next(&mut self, back: bool) {
        let n = self.hits.len();
        if n > 0 {
            let at = self.focus.as_ref().and_then(|f| self.hits.iter().position(|h| h.1 == *f));
            let i = match at { None if back => n - 1, None => 0, Some(i) => (i + if back { n - 1 } else { 1 }) % n };
            self.focus = Some(self.hits[i].1.clone());
        }
    }
    pub fn on_friends(&self) -> bool {
        TABS[self.tab] == "tabFriends"
    }
    /// Fila deschisa la prieteni se citeste singura din cand in cand.
    pub fn poll(&self) {
        self.app.friends(true, None);
    }
    /// Litere scrise in campul de nume; None = sterge una.
    pub fn typing(&mut self, t: Option<&str>) {
        if self.on_friends() {
            match t {
                None => drop(self.typed.pop()),
                Some(t) => self.typed.extend(t.chars().filter(|c| c.is_ascii_alphanumeric() || *c == '_').take(16 - self.typed.len())),
            }
        }
    }
    pub fn enter(&mut self) {
        if self.focus.is_none() && self.on_friends() {
            return self.act(Act::Add);
        }
        if let Some(a) = self.focus.clone().filter(|f| self.hits.iter().any(|h| h.1 == *f)) {
            self.act(a);
        }
    }
    pub fn arrow(&mut self, d: i32) {
        if self.focus == Some(Act::Memory) {
            {
                let mut s = self.app.lock();
                s.gb = (s.gb as i32 + d).clamp(2, self.app.max_gb as i32) as u32;
            }
            self.app.save();
        }
    }
    fn act(&mut self, a: Act) {
        let app = self.app.clone();
        // Oprirea scoate jucatorii, iar plata ia bani: cer doua clickuri.
        let friend = |id: &str| self.app.lock().friends.as_ref().is_some_and(|l| l.friends.iter().any(|f| f.id == id));
        if (matches!(a, Act::Pay(_) | Act::Power(_, "stop" | "restart")) || matches!(&a, Act::Friend(id, Change::Remove) if friend(id))) && self.sure.as_ref() != Some(&a) {
            self.sure = Some(a);
            return;
        }
        self.sure = None;
        match a {
            Act::Link => app.link(),
            Act::StopLink => app.stop_link(),
            Act::Unlink => app.unlink(),
            Act::Reload => app.reload(),
            Act::Page(u) => app.open(&u),
            Act::Power(id, s) => app.power(id, s),
            Act::Renew(id) => app.renew(id),
            Act::Pay(id) => app.pay(id),
            Act::Join(g) => {
                self.act(Act::Tab(0));
                app.play(false, g);
            }
            Act::Friends => app.friends(false, None),
            Act::Friend(id, what) => app.friends(false, Some((id, what))),
            Act::Add => {
                let free = !app.lock().asking;
                if free && name_ok(&self.typed) {
                    app.friends(false, Some((std::mem::take(&mut self.typed), Change::Add)));
                }
            }
            Act::Shot(f) => sys::open(&f.to_string_lossy()),
            Act::Open("upgrade") => app.upgrade(),
            Act::Tab(i) => {
                (self.tab, self.scroll) = (i, 0.0);
                // Tinem in memorie doar imaginile filei deschise.
                if i != 0 {
                    self.hero.rest();
                    (self.back, self.back_size) = (Vec::new(), (0, 0));
                }
                self.sure = None;
                if TABS[i] != "tabNews" {
                    self.cards = Vec::new();
                }
                app.look_around(TABS[i] == "tabWorlds");
                match TABS[i] {
                    "tabMods" => app.refresh(),
                    "tabHost" => app.reload(),
                    "tabFriends" => app.friends(true, None),
                    _ => {}
                }
            }
            Act::Account => if app.lock().account.is_some() { app.logout() } else { app.login() },
            Act::Go => {
                let (stop, login) = { let s = app.lock(); (s.busy || s.signing, s.account.is_none()) };
                if stop { app.cancel() } else if login { app.login() } else { app.play(false, Goal::Menu) }
            }
            Act::Open(k) => app.open(k),
            Act::CloseNote => app.lock().note = None,
            Act::Repair => {
                self.act(Act::Tab(0));
                app.play(true, Goal::Menu);
            }
            Act::AddMod => app.add_mod(),
            Act::Mod(f) => app.toggle_mod(&f),
            Act::Memory => {}
            Act::Hero => self.hero.play(),
            Act::Close => {
                { let mut s = app.lock(); s.close = !s.close; }
                app.save();
            }
            Act::Lang(ro) => {
                { let mut s = app.lock(); (s.ro, s.note) = (ro, None); }
                app.save();
            }
        }
    }
}
