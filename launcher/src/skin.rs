//! Personajul 3D din prima fila: skinul contului, pelerina si cosmeticele purtate in joc, desenate direct in pixeli, fara placa video.
use crate::fail::{Fail, Res, broken};
use crate::net;
use crate::pack::{Zip, read_json, write};
use crate::paint::{Image, mix};
use serde_json::{Value, json};
use std::fs;
use std::io::Read;
use std::path::Path;

#[path = "shapes.rs"]
mod shapes;

/// Rotatie, marime si loc. Unitatea este pixelul de skin; y creste in jos, iar fata jucatorului este spre -z, ca in joc.
#[derive(Clone, Copy)]
struct M([[f32; 3]; 3], [f32; 3]);
impl M {
    fn turn(&self, v: [f32; 3]) -> [f32; 3] {
        std::array::from_fn(|i| self.0[i][0] * v[0] + self.0[i][1] * v[1] + self.0[i][2] * v[2])
    }
    fn mv(self, x: f32, y: f32, z: f32) -> M {
        let d = self.turn([x, y, z]);
        M(self.0, std::array::from_fn(|i| self.1[i] + d[i]))
    }
    /// Roteste axa a spre axa b.
    fn rot(mut self, a: usize, b: usize, deg: f32) -> M {
        let (s, c) = deg.to_radians().sin_cos();
        for r in &mut self.0 {
            (r[a], r[b]) = (r[a] * c + r[b] * s, r[b] * c - r[a] * s);
        }
        self
    }
    fn rx(self, d: f32) -> M {
        self.rot(1, 2, d)
    }
    fn ry(self, d: f32) -> M {
        self.rot(2, 0, d)
    }
    fn rz(self, d: f32) -> M {
        self.rot(0, 1, d)
    }
    fn scale(mut self, x: f32, y: f32, z: f32) -> M {
        for r in &mut self.0 {
            *r = [r[0] * x, r[1] * y, r[2] * z];
        }
        self
    }
}

#[derive(Clone)]
struct Quad {
    tex: usize,
    /// x, y, z, u, v
    at: [[f32; 5]; 4],
    n: [f32; 3],
    color: u32,
    glow: bool,
    /// Lumina de sus pe toate fetele.
    even: bool,
    clear: bool,
    /// Se vede doar din fata.
    cull: bool,
    /// Aripa stanga sau dreapta.
    side: i32,
}

/// Fata unei cutii: colturile (sus-stanga, jos-stanga, jos-dreapta, sus-dreapta) si zona ei din textura.
fn face(tex: usize, p: [[f32; 3]; 4], uv: [f32; 4], n: [f32; 3]) -> Quad {
    let q = [[uv[0], uv[1]], [uv[0], uv[3]], [uv[2], uv[3]], [uv[2], uv[1]]];
    Quad { tex, at: std::array::from_fn(|i| [p[i][0], p[i][1], p[i][2], q[i][0], q[i][1]]), n, color: 0xFFFFFF, glow: false, even: false, clear: false, cull: false, side: 0 }
}
/// Cele sase fete: fata, spate, -x, +x, sus, jos; uv spune zona fiecareia.
fn cube(tex: usize, a: [f32; 3], b: [f32; 3], uv: [[f32; 4]; 6]) -> [Quad; 6] {
    let ([x0, y0, z0], [x1, y1, z1]) = (a, b);
    [
        face(tex, [[x0, y0, z0], [x0, y1, z0], [x1, y1, z0], [x1, y0, z0]], uv[0], [0.0, 0.0, -1.0]),
        face(tex, [[x1, y0, z1], [x1, y1, z1], [x0, y1, z1], [x0, y0, z1]], uv[1], [0.0, 0.0, 1.0]),
        face(tex, [[x0, y0, z1], [x0, y1, z1], [x0, y1, z0], [x0, y0, z0]], uv[2], [-1.0, 0.0, 0.0]),
        face(tex, [[x1, y0, z0], [x1, y1, z0], [x1, y1, z1], [x1, y0, z1]], uv[3], [1.0, 0.0, 0.0]),
        face(tex, [[x0, y0, z1], [x0, y0, z0], [x1, y0, z0], [x1, y0, z1]], uv[4], [0.0, -1.0, 0.0]),
        face(tex, [[x0, y1, z1], [x0, y1, z0], [x1, y1, z0], [x1, y1, z1]], uv[5], [0.0, 1.0, 0.0]),
    ]
}
/// Cutie cu textura desfasurata ca la skinuri; (u, v) este coltul ei, k cati pixeli de textura are un pixel de skin.
fn part(tex: usize, at: [f32; 3], size: [f32; 3], u: f32, v: f32, grow: f32, k: f32, mirror: bool) -> [Quad; 6] {
    let [w, h, d] = size;
    let r = |x: f32, y: f32, w: f32, h: f32| [(u + x) * k, (v + y) * k, (u + x + w) * k, (v + y + h) * k];
    let uv = [r(d, d, w, h), r(2.0 * d + w, d, w, h), r(0.0, d, d, h), r(d + w, d, d, h), r(d, 0.0, w, d), r(d + w, 0.0, w, d)];
    let mut q = cube(tex, at.map(|c| c - grow), std::array::from_fn(|i| at[i] + size[i] + grow), uv);
    if mirror {
        for q in &mut q {
            q.n[0] = -q.n[0];
            for p in &mut q.at {
                p[0] = 2.0 * at[0] + w - p[0];
            }
        }
    }
    q
}

struct Texture {
    tick: usize,
    frames: Vec<Image>,
    order: Vec<usize>,
}
impl Texture {
    fn at(&self, t: f32) -> &Image {
        &self.frames[self.order[(t * 20.0) as usize / self.tick % self.order.len()]]
    }
}
fn still(i: Image) -> Texture {
    Texture { tick: 1, frames: vec![i], order: vec![0] }
}

struct Worn {
    slot: String,
    kind: String,
    name: String,
    /// Culoarea raritatii, pentru lumina de sub aura.
    color: u32,
    /// Locul lui modele.png in texturi, daca are ceva facut din cod.
    art: Option<usize>,
    parts: Vec<Vec<Quad>>,
    flap: u8,
    hinge: f32,
    bottom: f32,
}

/// Cum arata jucatorul, gata de desenat.
pub struct Look {
    skin: Image,
    slim: bool,
    old: bool,
    cape: Option<Texture>,
    textures: Vec<Texture>,
    worn: Vec<Worn>,
}

impl Look {
    pub fn mascot() -> Look {
        let skin = Image::read(include_bytes!("../assets/mascota.png"), 64).expect("imagine din program");
        Look { skin, slim: false, old: false, cape: None, textures: Vec::new(), worn: Vec::new() }
    }
    fn new(png: &[u8], slim: bool) -> Option<Look> {
        let mut skin = Image::read(png, 64).filter(|i| i.w == 64 && (i.h == 64 || i.h == 32))?;
        let old = skin.h == 32;
        // Ca in joc, corpul nu poate fi transparent; la skinurile vechi, o palarie plina peste tot inseamna ca nu exista.
        let blank = old && (0..16).all(|y| (32..64).all(|x| skin.px[y * 64 + x] >> 24 == 255));
        for y in 0..skin.h {
            for x in 0..64 {
                let base = if y < 16 { x < 32 } else if y < 32 { true } else { y >= 48 && (16..48).contains(&x) };
                let p = &mut skin.px[y * 64 + x];
                if base {
                    *p |= 0xFF000000;
                } else if blank && y < 16 {
                    *p = 0;
                }
            }
        }
        Some(Look { skin, slim: slim && !old, old, cape: None, textures: Vec::new(), worn: Vec::new() })
    }
    /// Fata, cu palaria deasupra, ca poza de profil.
    pub fn face(&self) -> Image {
        let px = (0..64).map(|i| {
            let (x, y) = (i % 8, i / 8);
            let (a, b) = (self.skin.px[(y + 8) * 64 + x + 8], self.skin.px[(y + 8) * 64 + x + 40]);
            0xFF000000 | mix(a, b, b >> 24)
        }).collect();
        Image { w: 8, h: 8, px }
    }
    fn wears(&self, slot: &str) -> bool {
        self.worn.iter().any(|w| w.slot == slot)
    }

    /// Ultima infatisare salvata pentru cont, impreuna cu ce poarta in joc.
    pub fn saved(dir: &Path, game: &Path, id: &str, log: impl Fn(&Fail)) -> Look {
        let own = read_json(&dir.join("skin.json"));
        let file = |n: &str| fs::read(dir.join(n)).ok().filter(|_| own["id"] == id);
        let mut l = file("skin.png").and_then(|b| Look::new(&b, own["slim"] == true)).unwrap_or_else(Look::mascot);
        l.cape = file("pelerina.png").and_then(|b| Image::read(&b, 2048)).filter(|i| i.w == i.h * 2 && i.w >= 64).map(still);
        if let Err(e) = l.dress(game) {
            l.worn.clear();
            log(&e);
        }
        l
    }

    /// Citeste din clientul instalat modelele cosmeticelor purtate.
    fn dress(&mut self, game: &Path) -> Res<()> {
        let worn = read_json(&game.join("config/mayacraft-cosmetice.json"));
        let Some(worn) = worn["worn"].as_object().filter(|w| !w.is_empty()) else { return Ok(()) };
        let jar = fs::read_dir(game.join("mods"))?.flatten().map(|f| f.path()).find(|p| p.file_name().and_then(|n| n.to_str()).is_some_and(|n| n.starts_with("mayacraft-client-") && n.ends_with(".jar")));
        let jar = fs::read(jar.ok_or_else(|| broken("Clientul nu este instalat"))?)?;
        let zip = Zip::read(&jar)?;
        let (list, pics) = ("assets/mayacraft/cosmetice", "assets/mayacraft/textures/cosmetice");
        let catalog = String::from_utf8(zip.data(&format!("{list}/catalog.txt"))?).map_err(|e| broken(e.to_string()))?;
        let mut models: Option<(Vec<u8>, Image)> = None;
        let mut sprites: Option<(Vec<String>, Image)> = None;
        let mut art = None;
        for id in worn.values().filter_map(Value::as_str) {
            let Some(c) = catalog.lines().map(|l| l.split(" | ").collect::<Vec<_>>()).find(|c| c.len() >= 7 && c[0] == id) else { continue };
            let draw: Vec<&str> = c[5].split(' ').collect();
            let [kind, name, ..] = draw[..] else { continue };
            let color = match (kind, c[2]) { ("model", _) => 0xFF9A2E, (_, "RARE") => 0x5AB4FF, (_, "EPIC") => 0xC07CFF, (_, "LEGENDARY") => 0xFF8A4A, (_, "LIMITED") => 0x74E45A, _ => 0xC4CCD8 };
            let mut w = Worn { slot: c[1].into(), kind: kind.into(), name: name.into(), color, art: None, parts: Vec::new(), flap: 0, hinge: 0.0, bottom: if kind == "model" { 7.5 } else { 5.7 } };
            if kind == "model" || w.slot == "AURA" {
                if art.is_none() {
                    let i = Image::read(&zip.data(&format!("{pics}/modele.png"))?, 128).filter(|i| i.w == 128 && i.h >= 32).ok_or_else(|| broken("Materiale stricate"))?;
                    art = Some(self.textures.len());
                    self.textures.push(still(i));
                }
                w.art = art;
            }
            match kind {
                "pelerina" => {
                    let n = draw.get(2).and_then(|n| n.parse::<usize>().ok()).unwrap_or(1).clamp(1, 64);
                    let frame = |i: usize| Image::read(&zip.data(&format!("{pics}/pelerina_{name}{}.png", if n > 1 { format!("_{i}") } else { String::new() }))?, 2048).filter(|i| i.w == i.h * 2 && i.w >= 64).ok_or_else(|| broken("Pelerina stricata"));
                    self.cape = Some(Texture { tick: 2, frames: (0..n).map(frame).collect::<Res<_>>()?, order: (0..n).collect() });
                    continue;
                }
                "or3d" => {
                    if models.is_none() {
                        let mut bin = Vec::new();
                        flate2::read::GzDecoder::new(&zip.data(&format!("{list}/modele3d.bin"))?[..]).take(64 << 20).read_to_end(&mut bin)?;
                        models = Some((bin, Image::read(&zip.data(&format!("{pics}/modele3d.png"))?, 4096).ok_or_else(|| broken("Modele stricate"))?));
                    }
                    let (bin, art) = models.as_ref().unwrap();
                    self.model(&mut w, bin, art, name)?;
                }
                // Formele facute din cod in client nu au un model de citit; le deseneaza shapes.rs.
                "model" => {}
                _ => {
                    if sprites.is_none() {
                        let names = String::from_utf8_lossy(&zip.data(&format!("{list}/or.txt"))?).lines().map(str::to_string).collect();
                        sprites = Some((names, Image::read(&zip.data(&format!("{pics}/or.png"))?, 1024).ok_or_else(|| broken("Desene stricate"))?));
                    }
                    let (names, art) = sprites.as_ref().unwrap();
                    let (fit, depth, head) = match kind {
                        "sus" => (10.0, 3.0, false),
                        "floare" => (12.0, 1.4, false),
                        "cruce" => (9.0, 0.8, false),
                        "masca" => (9.4, 1.6, false),
                        "cap" => (10.4, 10.2, true),
                        "coarne" => (6.5, 2.2, false),
                        "arma" => (18.0, 1.4, false),
                        "scut" => (12.0, 1.8, false),
                        "mana" => (12.0, 1.3, false),
                        "balon" => (12.0, 4.5, false),
                        "orbita" => (6.8, 1.7, false),
                        "cub" => (8.5, 6.5, true),
                        "fluture" => (11.0, 0.8, false),
                        _ => continue,
                    };
                    for name in &draw[1..] {
                        let i = names.iter().position(|n| n == name).ok_or_else(|| broken(format!("Desen necunoscut: {name}")))?;
                        let pic = art.cut(i % 32 * 16, i / 32 * 16, 16, 16).ok_or_else(|| broken("Desene stricate"))?;
                        let halves: &[(usize, usize)] = if kind == "fluture" { &[(0, 8), (8, 16)] } else { &[(0, 16)] };
                        for h in halves {
                            w.parts.push(sprite(&pic, self.textures.len(), fit, depth, *h, head, kind == "orbita"));
                        }
                        self.textures.push(still(pic));
                    }
                    if kind == "cub" && name == "slime" {
                        w.flap = 1;
                    }
                }
            }
            if !w.parts.is_empty() || kind == "model" {
                self.worn.push(w);
            }
        }
        Ok(())
    }

    /// Un model din modele3d.bin (scris de tools/make_or.py); pastreaza doar bucatile lui din textura.
    fn model(&mut self, w: &mut Worn, bin: &[u8], art: &Image, name: &str) -> Res<()> {
        let mut b = Bin(bin);
        b.int(4)?;
        let mut textures = Vec::new();
        for _ in 0..b.int(2)? {
            let tick = b.int(1)?.max(1);
            let n = b.int(2)?;
            let at = (0..n).map(|_| Ok((b.int(2)?, b.int(2)?))).collect::<Res<Vec<_>>>()?;
            let n = b.int(2)?;
            textures.push((tick, at, (0..n).map(|_| b.int(1)).collect::<Res<Vec<_>>>()?));
        }
        for _ in 0..b.int(2)? {
            let n = b.int(2)?;
            let mine = b.take(n)? == name.as_bytes();
            let flap = b.int(1)? as u8;
            let (hinge, bottom) = (b.float()?, b.float()?);
            let (solid, clear) = (b.int(2)?, b.int(2)?);
            if !mine {
                b.take((solid + clear) * 50)?;
                continue;
            }
            (w.flap, w.hinge, w.bottom) = (flap, hinge, bottom);
            let mut quads = Vec::with_capacity(solid + clear);
            for i in 0..solid + clear {
                let (tex, flags, color) = (b.int(2)?, b.int(1)?, b.int(4)? as u32);
                let n = b.take(3)?;
                let n = std::array::from_fn(|i| n[i] as i8 as f32 / 127.0);
                let mut at = [[0.0; 5]; 4];
                for v in at.iter_mut().flat_map(|p| p.iter_mut().enumerate()) {
                    let x = b.int(2)?;
                    *v.1 = if v.0 < 3 { x as u16 as i16 as f32 / 128.0 } else { x as f32 / 256.0 };
                }
                quads.push(Quad { tex, at, n, color: color & 0xFFFFFF, glow: flags & 1 != 0, even: flags & 2 != 0, clear: i >= solid, cull: true, side: if flags & 4 != 0 { -1 } else if flags & 8 != 0 { 1 } else { 0 } });
            }
            let mut have: Vec<(usize, usize)> = Vec::new();
            for q in &quads {
                if have.iter().any(|h| h.0 == q.tex) {
                    continue;
                }
                let size = |k: usize| quads.iter().filter(|o| o.tex == q.tex).flat_map(|o| o.at.iter().map(move |p| p[k])).fold(1.0, f32::max).ceil() as usize;
                let (tick, at, order) = textures.get(q.tex).ok_or_else(|| broken("Modele stricate"))?;
                let frames = at.iter().map(|&(u, v)| art.cut(u, v, size(3), size(4))).collect::<Option<Vec<_>>>().ok_or_else(|| broken("Modele stricate"))?;
                if order.is_empty() || order.iter().any(|o| *o >= frames.len()) {
                    return Err(broken("Modele stricate"));
                }
                have.push((q.tex, self.textures.len()));
                self.textures.push(Texture { tick: *tick, frames, order: order.clone() });
            }
            for q in &mut quads {
                q.tex = have.iter().find(|h| h.0 == q.tex).unwrap().1;
            }
            w.parts.push(quads);
            return Ok(());
        }
        Err(broken(format!("Model necunoscut: {name}")))
    }
}

/// Numere din fisierul scris de Java, cu octetul mare primul.
struct Bin<'a>(&'a [u8]);
impl<'a> Bin<'a> {
    fn take(&mut self, n: usize) -> Res<&'a [u8]> {
        let (a, b) = self.0.split_at_checked(n).ok_or_else(|| broken("Modele taiate"))?;
        self.0 = b;
        Ok(a)
    }
    fn int(&mut self, n: usize) -> Res<usize> {
        Ok(self.take(n)?.iter().fold(0, |a, b| a << 8 | *b as usize))
    }
    fn float(&mut self) -> Res<f32> {
        Ok(f32::from_bits(self.int(4)? as u32))
    }
}

/// Desen de 16x16 cu grosime, centrat pe partea lui plina, ca Brush.sprite din client.
fn sprite(i: &Image, tex: usize, fit: f32, depth: f32, (from, to): (usize, usize), head: bool, glow: bool) -> Vec<Quad> {
    let full = |x: i32, y: i32| (0..16).contains(&x) && (0..16).contains(&y) && i.px[(y * 16 + x) as usize] >> 24 >= 128;
    let on: Vec<(i32, i32)> = (0..256).map(|p| (p % 16, p / 16)).filter(|p| full(p.0, p.1)).collect();
    if on.is_empty() {
        return Vec::new();
    }
    let edge = |f: fn(&(i32, i32)) -> i32| (on.iter().map(f).min().unwrap(), on.iter().map(f).max().unwrap() + 1);
    let ((x0, x1), (y0, y1)) = (edge(|p| p.0), edge(|p| p.1));
    let k = fit / (x1 - x0).max(y1 - y0) as f32;
    let (cx, cy, z) = ((x0 + x1) as f32 / 2.0, (y0 + y1) as f32 / 2.0, depth / 2.0);
    let (a, b) = (x0.max(from as i32), x1.min(to as i32));
    let mut out = Vec::new();
    let mut add = |p: [[f32; 3]; 4], uv: [f32; 4], n: [f32; 3], color: u32| {
        let p = p.map(|[x, y, z]| [(x - cx) * k, (y - cy) * k, z]);
        out.push(Quad { color, glow, ..face(tex, p, uv, n) });
    };
    let (fa, fb, fy0, fy1) = (a as f32, b as f32, y0 as f32, y1 as f32);
    add([[fa, fy0, -z], [fa, fy1, -z], [fb, fy1, -z], [fb, fy0, -z]], [fa, fy0, fb, fy1], [0.0, 0.0, -1.0], 0xFFFFFF);
    if !head {
        add([[fa, fy0, z], [fa, fy1, z], [fb, fy1, z], [fb, fy0, z]], [fa, fy0, fb, fy1], [0.0, 0.0, 1.0], 0xFFFFFF);
    }
    for y in y0..y1 {
        let mut first = None;
        for x in (a..b).filter(|x| full(*x, y)) {
            let first = *first.get_or_insert(x) as f32;
            let (l, t) = (x as f32, y as f32);
            let (r, d, uv) = (l + 1.0, t + 1.0, [l, t, l + 1.0, t + 1.0]);
            if x == a || !full(x - 1, y) {
                add([[l, t, z], [l, d, z], [l, d, -z], [l, t, -z]], uv, [-1.0, 0.0, 0.0], 0xDDDDDD);
            }
            if x == b - 1 || !full(x + 1, y) {
                add([[r, t, -z], [r, d, -z], [r, d, z], [r, t, z]], uv, [1.0, 0.0, 0.0], 0xDDDDDD);
            }
            if !full(x, y - 1) {
                add([[l, t, z], [l, t, -z], [r, t, -z], [r, t, z]], uv, [0.0, -1.0, 0.0], 0xFFFFFF);
            }
            if !full(x, y + 1) {
                add([[l, d, -z], [l, d, z], [r, d, z], [r, d, -z]], uv, [0.0, 1.0, 0.0], 0xBBBBBB);
            }
            if head {
                add([[r, t, z], [r, d, z], [l, d, z], [l, t, z]], [first, t, first + 1.0, t + 1.0], [0.0, 0.0, 1.0], 0xE8E8E8);
            }
        }
    }
    out
}

/// Insula cu zapada de sub picioare; texturile sunt facute aici.
fn island() -> (Vec<Quad>, Vec<Image>) {
    let noise = |x: u32, y: u32, k: u32| (x.wrapping_mul(374761393) ^ y.wrapping_mul(668265263) ^ k.wrapping_mul(2246822519)).wrapping_mul(1274126177) >> 24;
    let paint = |f: &dyn Fn(u32, u32) -> u32| Image { w: 32, h: 32, px: (0..1024).map(|i| 0xFF000000 | f(i % 32, i / 32)).collect() };
    let snow = |x, y| mix(0xF4F9FF, 0xC9DAEE, noise(x, y, 1) / 2);
    let dirt = |x, y| mix(0x7A5638, 0x4E3422, noise(x, y, 2) / 32 * 32);
    let stone = |x, y| mix(0x7C8393, 0x4B5162, noise(x, y, 3) / 32 * 32);
    let images = vec![
        paint(&snow),
        paint(&|x, y| if y < 1 + noise(x, 0, 4) / 100 { snow(x, y) } else { dirt(x, y) }),
        paint(&|x, y| if y < 1 + noise(x, 0, 5) / 90 { dirt(x, y) } else { stone(x, y) }),
        paint(&stone),
    ];
    let mut q = Vec::new();
    for (top, side, r, y, h) in [(0, 1, 10.0, 24.0, 4.0), (2, 2, 7.0, 28.0, 4.0), (3, 3, 3.5, 32.0, 3.0)] {
        let (w, cap) = (2.0 * r, [0.0, 0.0, 2.0 * r, 2.0 * r]);
        let mut c = cube(side, [-r, y, -r], [r, y + h, r], [[0.0, 0.0, w, h], [5.0, 0.0, 5.0 + w, h], [9.0, 0.0, 9.0 + w, h], [12.0, 0.0, 12.0 + w, h], cap, cap]);
        c[4].tex = top;
        c.iter_mut().for_each(|q| q.cull = true);
        q.extend(c);
    }
    (q, images)
}

#[derive(Clone, Copy, PartialEq, Debug)]
enum Move {
    Wave,
    Cheer,
    Dance,
    Spin,
}
impl Move {
    fn length(self) -> f32 {
        match self { Move::Wave => 2.4, Move::Cheer => 2.7, Move::Dance => 4.2, Move::Spin => 1.0 }
    }
}
/// Unghiuri in grade: x, y, z pentru fiecare brat si picior (dreapta, apoi stanga).
#[derive(Clone, Copy, Default)]
struct Pose {
    arms: [[f32; 3]; 2],
    legs: [[f32; 3]; 2],
    head: [f32; 3],
    lift: f32,
    lean: f32,
    roll: f32,
    yaw: f32,
}
impl Pose {
    fn all(&mut self) -> impl Iterator<Item = &mut f32> {
        let Pose { arms, legs, head, lift, lean, roll, yaw } = self;
        arms.iter_mut().flatten().chain(legs.iter_mut().flatten()).chain(head.iter_mut()).chain([lift, lean, roll, yaw])
    }
    fn blend(mut self, mut to: Pose, k: f32) -> Pose {
        for (a, b) in self.all().zip(to.all()) {
            *a += (*b - *a) * k;
        }
        self
    }
    fn idle(t: f32) -> Pose {
        let (z, x) = (3.0 + 2.5 * (t * 1.8).cos(), 3.0 * (t * 1.35).sin());
        Pose { arms: [[x, 0.0, z], [-x, 0.0, -z]], head: [1.5 * (t * 1.1).sin(), 0.0, 0.0], ..Pose::default() }
    }
    fn run(t: f32) -> Pose {
        let (c, s) = ((t * 11.0).cos() * 58.0, (t * 11.0).sin());
        Pose { arms: [[-c, 0.0, 6.0], [c, 0.0, -6.0]], legs: [[c * 0.9, 0.0, 0.0], [-c * 0.9, 0.0, 0.0]], lift: -1.8 * s.abs(), lean: 9.0, yaw: 32.0, ..Pose::default() }
    }
    fn of(m: Move, t: f32) -> Pose {
        let hop = |k: f32| -((t * k).sin().abs());
        match m {
            Move::Wave => Pose { arms: [[0.0, 0.0, 148.0 + 20.0 * (t * 11.0).sin()], [0.0, 0.0, -6.0]], head: [-4.0, 0.0, 7.0], ..Pose::default() },
            Move::Cheer => Pose { arms: [[0.0, 0.0, 152.0 + 14.0 * (t * 14.0).sin()], [0.0, 0.0, -152.0 - 14.0 * (t * 14.0).sin()]], legs: [[0.0, 0.0, 8.0], [0.0, 0.0, -8.0]], head: [-14.0, 0.0, 0.0], lift: 6.0 * hop(7.0), ..Pose::default() },
            Move::Dance => {
                let (a, b) = ((t * 7.5).sin(), (t * 7.5).cos());
                Pose { arms: [[-70.0 + 45.0 * a, 0.0, 25.0], [-70.0 - 45.0 * a, 0.0, -25.0]], legs: [[18.0 * a, 0.0, 5.0], [-18.0 * a, 0.0, -5.0]], head: [6.0 * b, 0.0, 9.0 * a], lift: 1.6 * hop(7.5), roll: 5.0 * a, yaw: 16.0 * b, ..Pose::default() }
            }
            Move::Spin => {
                let k = (t / Move::Spin.length()).clamp(0.0, 1.0);
                Pose { arms: [[0.0, 0.0, 75.0], [0.0, 0.0, -75.0]], lift: -26.0 * k * (1.0 - k), yaw: 360.0 * k * k * (3.0 - 2.0 * k), ..Pose::default() }
            }
        }
    }
}

/// Personajul viu: tine minte unde se uita, cum e rasucit si ce gest face, plus panza pe care este desenat.
pub struct Hero {
    pub yaw: f32,
    head: (f32, f32),
    run: f32,
    gesture: Option<(Move, f32)>,
    next: f32,
    played: usize,
    last: f32,
    island: (Vec<Quad>, Vec<Image>),
    px: Vec<u32>,
    z: Vec<f32>,
    size: (usize, usize),
    /// Mijlocul ecranului si cati pixeli are o unitate.
    eye: (f32, f32, f32),
}
/// Cat de departe este ochiul; mai mic inseamna perspectiva mai puternica.
const FAR: f32 = 150.0;
const WHITE: Image = Image { w: 0, h: 0, px: Vec::new() };

impl Hero {
    pub fn new() -> Hero {
        Hero { yaw: 24.0, head: (0.0, 0.0), run: 0.0, gesture: None, next: 1.2, played: 0, last: 0.0, island: island(), px: Vec::new(), z: Vec::new(), size: (0, 0), eye: (0.0, 0.0, 1.0) }
    }
    /// Elibereaza panza cat timp personajul nu se vede.
    pub fn rest(&mut self) {
        (self.px, self.z, self.size) = (Vec::new(), Vec::new(), (0, 0));
    }
    /// Urmatorul gest incepe la cadrul care vine; primul este un salut.
    pub fn play(&mut self) {
        self.next = 0.0;
    }

    /// Deseneaza in dreptunghiul de w x h pixeli care incepe la (x, y). mouse este in aceiasi pixeli, sau None.
    #[allow(clippy::too_many_arguments)]
    pub fn draw(&mut self, look: &Look, out: &mut [u32], stride: usize, (x, y, w, h): (usize, usize, usize, usize), fine: usize, mouse: Option<(f32, f32)>, t: f32, running: bool) {
        let dt = (t - self.last).clamp(0.0, 0.1);
        self.last = t;
        let near = |k: f32| 1.0 - (-dt * k).exp();
        self.run += (running as u8 as f32 - self.run) * near(6.0);
        if t >= self.next && !running {
            let all = [Move::Wave, Move::Cheer, Move::Dance, Move::Spin];
            let m = all[self.played % all.len()];
            self.played += 1;
            self.gesture = Some((m, t));
            self.next = t + m.length() + 13.0;
        }
        let mut pose = Pose::idle(t);
        if let Some((m, at)) = self.gesture {
            let (p, left) = (t - at, m.length() - (t - at));
            if left <= 0.0 || running {
                self.gesture = None;
            } else {
                // Piruetta se termina exact unde a inceput, deci nu se amesteca la rasucire.
                let k = (p.min(left) / 0.2).clamp(0.0, 1.0);
                let to = Pose::of(m, p);
                pose = Pose { yaw: if m == Move::Spin { to.yaw } else { to.yaw * k }, ..pose.blend(to, k) };
            }
        }
        pose = pose.blend(Pose::run(t), self.run);

        let size = (w * fine, h * fine);
        if self.size != size {
            (self.px, self.z, self.size) = (vec![0; size.0 * size.1], vec![0.0; size.0 * size.1], size);
        }
        self.px.fill(0);
        self.z.fill(0.0);
        // Baloanele si palariile inalte au nevoie de loc deasupra capului.
        let tall = if look.wears("BALLOON") { 74.0 } else if look.wears("HAT") { 55.0 } else { 50.0 };
        let wide = if look.wears("PET") { 48.0 } else if look.wears("BACK") || look.wears("AURA") { 44.0 } else { 36.0 };
        let unit = (size.1 as f32 / tall).min(size.0 as f32 / wide);
        // Insula are 11 unitati sub talpi, plus marginea din fata vazuta de sus.
        self.eye = (size.0 as f32 / 2.0, size.1 as f32 - unit * 14.5, unit);

        let yaw = self.yaw + pose.yaw + 3.0 * (t * 0.6).sin();
        let turned = yaw.to_radians().cos();
        let (tx, ty) = match mouse {
            Some((mx, my)) if turned > 0.2 && self.run < 0.5 => {
                let (dx, dy) = (mx - x as f32 - w as f32 / 2.0, my - y as f32 - (self.eye.1 - 28.0 * unit) / fine as f32);
                let k = unit / fine as f32;
                (-(dx / (k * 38.0)).atan().to_degrees() - yaw, (dy / (k * 45.0)).atan().to_degrees())
            }
            _ => (0.0, 0.0),
        };
        self.head.0 += (tx.clamp(-60.0, 60.0) - self.head.0) * near(7.0);
        self.head.1 += (ty.clamp(-35.0, 35.0) - self.head.1) * near(7.0);

        let float = (t * 1.1).sin() * 0.5;
        let view = M([[1.0, 0.0, 0.0], [0.0, 1.0, 0.0], [0.0, 0.0, 1.0]], [0.0, float, 0.0]).rx(13.0).mv(0.0, -24.0, 0.0);
        let ground = std::mem::take(&mut self.island);
        for q in &ground.0 {
            self.quad(&view.ry(self.yaw * 1.0), q, &ground.1[q.tex]);
        }
        self.island = ground;
        let root = view.ry(yaw).mv(0.0, 24.0 + pose.lift, 0.0).rx(pose.lean).rz(pose.roll).mv(0.0, -24.0, 0.0);
        self.body(look, &root, &pose, t);

        // Fiecare pixel din fereastra este media celor fine x fine de pe panza; fine este 1 sau 2.
        let n = (fine * fine) as u32;
        for py in 0..h {
            for px in 0..w {
                let i = py * fine * size.0 + px * fine;
                let lines = [&self.px[i..i + fine], &self.px[i + (fine - 1) * size.0..][..fine]];
                let lines = &lines[..fine];
                if lines.iter().all(|l| l.iter().all(|p| *p == 0)) {
                    continue;
                }
                let first = lines[0][0];
                if first >> 24 == 255 && lines.iter().all(|l| l.iter().all(|p| *p == first)) {
                    out[(y + py) * stride + x + px] = first & 0xFFFFFF;
                    continue;
                }
                let (mut a, mut c) = (0, [0u32; 3]);
                for p in lines.iter().flat_map(|l| l.iter()) {
                    a += p >> 24;
                    (0..3).for_each(|k| c[k] += (p >> (16 - 8 * k) & 255) * (p >> 24));
                }
                let d = &mut out[(y + py) * stride + x + px];
                *d = mix(*d, (c[0] / a) << 16 | (c[1] / a) << 8 | c[2] / a, a / n);
            }
        }
    }

    fn body(&mut self, l: &Look, root: &M, p: &Pose, t: f32) {
        let joint = |x: f32, y: f32, a: [f32; 3]| root.mv(x, y, 0.0).rz(a[2]).ry(a[1]).rx(a[0]);
        let head = joint(0.0, 0.0, [p.head[0] + self.head.1, p.head[1] + self.head.0, p.head[2]]);
        let (ra, la) = (joint(-5.0, 2.0, p.arms[0]), joint(5.0, 2.0, p.arms[1]));
        let (rl, ll) = (joint(-1.9, 12.0, p.legs[0]), joint(1.9, 12.0, p.legs[1]));
        let aw = if l.slim { 3.0 } else { 4.0 };
        // Loc, colt, marime, (u, v), (u, v) pentru stratul de deasupra, cat este de umflat.
        let limb = [4.0, 12.0, 4.0];
        let arm = [aw, 12.0, 4.0];
        type Part<'a> = (&'a M, [f32; 3], [f32; 3], (f32, f32), Option<(f32, f32)>, f32, bool);
        let new = |uv| (!l.old).then_some(uv);
        let parts: [Part; 6] = [
            (&head, [-4.0, -8.0, -4.0], [8.0, 8.0, 8.0], (0.0, 0.0), Some((32.0, 0.0)), 0.5, false),
            (root, [-4.0, 0.0, -2.0], [8.0, 12.0, 4.0], (16.0, 16.0), new((16.0, 32.0)), 0.25, false),
            (&ra, [1.0 - aw, -2.0, -2.0], arm, (40.0, 16.0), new((40.0, 32.0)), 0.25, false),
            (&la, [-1.0, -2.0, -2.0], arm, if l.old { (40.0, 16.0) } else { (32.0, 48.0) }, new((48.0, 48.0)), 0.25, l.old),
            (&rl, [-2.0, 0.0, -2.0], limb, (0.0, 16.0), new((0.0, 32.0)), 0.25, false),
            (&ll, [-2.0, 0.0, -2.0], limb, if l.old { (0.0, 16.0) } else { (16.0, 48.0) }, new((0.0, 48.0)), 0.25, l.old),
        ];
        for (m, at, size, uv, over, grow, mirror) in parts {
            // Picioarele se ating pe mijloc: putin mai subtiri, ca fetele lor sa nu clipeasca.
            for q in part(0, at, size, uv.0, uv.1, if size == limb { -0.01 } else { 0.0 }, 1.0, mirror) {
                self.quad(m, &Quad { cull: true, ..q }, &l.skin);
            }
            if let Some(uv) = over {
                for q in part(0, at, size, uv.0, uv.1, grow, 1.0, false) {
                    self.quad(m, &q, &l.skin);
                }
            }
        }
        let wings = l.worn.iter().any(|w| w.slot == "BACK" && w.kind == "or3d");
        if let Some(c) = l.cape.as_ref().filter(|_| !wings) {
            let i = c.at(t);
            let lean = 12.0 + 4.0 * (t * 1.4).sin() + self.run * (38.0 + 6.0 * (t * 11.0).sin());
            let m = root.mv(0.0, 0.0, 2.3).rx(lean).ry(180.0);
            for q in part(0, [-5.0, 0.0, -1.0], [10.0, 16.0, 1.0], 0.0, 0.0, 0.0, i.w as f32 / 64.0, false) {
                self.quad(&m, &q, i);
            }
        }
        // Intai ce este plin, apoi partile transparente.
        for clear in [false, true] {
            for w in &l.worn {
                let m = match w.slot.as_str() { "HAT" => &head, "HAND" => &la, _ => root };
                self.worn(l, w, m, t, clear);
            }
        }
    }

    /// Aceleasi locuri si miscari ca in Shapes.java din client.
    fn worn(&mut self, l: &Look, w: &Worn, m: &M, t: f32, clear: bool) {
        let balloon = [-11.0 + 1.4 * (t * 0.9).sin(), -21.0 + 1.2 * (t * 1.7).sin(), 5.0 + (t * 0.8).cos()];
        let pet = || m.mv(13.0 + (t * 0.9).sin(), -5.0 + 1.6 * (t * 2.1).sin(), 4.0 + (t * 0.9).cos()).ry(14.0 * (t * 0.8).sin()).rz(5.0 * (t * 2.1).sin());
        if let Some(art) = w.art.filter(|_| !clear).map(|i| l.textures[i].at(t)) {
            if w.slot == "AURA" {
                shapes::halo(self, art, m, w.color, t);
            }
            if w.kind == "model" {
                shapes::model(self, art, m, &w.name, balloon, t);
            }
        }
        let mut group = |m: M, i: usize, side: Option<i32>| {
            for q in w.parts[i].iter().filter(|q| q.clear == clear && side.is_none_or(|s| s == q.side)) {
                self.quad(&m, q, l.textures[q.tex].at(t));
            }
        };
        match w.kind.as_str() {
            "sus" => group(m.mv(0.0, -12.6, 0.0), 0, None),
            "floare" => group(m.mv(0.0, -8.7, 0.0).rx(90.0), 0, None),
            "cruce" => {
                group(m.mv(0.0, -12.4, 0.0).ry(45.0), 0, None);
                group(m.mv(0.0, -12.4, 0.0).ry(135.0), 0, None);
            }
            "masca" => group(m.mv(0.0, -4.2, -5.0), 0, None),
            "cap" => group(m.mv(0.0, -4.2, 0.0), 0, None),
            "coarne" => [1.0, -1.0].into_iter().for_each(|s| group(m.scale(s, 1.0, 1.0).mv(6.2, -8.6, 0.0), 0, None)),
            "arma" => group(m.mv(0.0, 5.5, 3.4), 0, None),
            "scut" => group(m.mv(0.0, 6.0, 3.4), 0, None),
            "mana" => group(m.mv(1.0, 8.5, -4.5).ry(90.0), 0, None),
            "balon" => group(m.mv(balloon[0], balloon[1], balloon[2]).rz(4.0 * (t * 1.3).sin()).ry(25.0 * (t * 0.7).sin()), 0, None),
            "orbita" => (0..6).for_each(|i| {
                let k = i as f32;
                group(m.ry(t * 45.0 + k * 60.0).mv(0.0, 8.0 + 4.0 * (t * 1.6 + k * 2.1).sin(), -13.5).ry(32.0 * (t * 1.3 + k * 1.7).sin()).rz(10.0 * (t * 2.0 + k).sin()), i % w.parts.len(), None)
            }),
            "cub" => {
                let k = if w.flap == 1 { 0.1 * (t * 5.0).sin() } else { 0.0 };
                group(pet().scale(1.0 + k, 1.0 - k, 1.0 + k), 0, None);
            }
            "fluture" => {
                let flap = 38.0 + 34.0 * (t * 11.0).sin();
                group(pet().rx(35.0).ry(flap), 0, None);
                group(pet().rx(35.0).ry(-flap), 1, None);
            }
            "model" => {}
            _ => {
                let m = match w.slot.as_str() {
                    "BALLOON" => m.mv(balloon[0], balloon[1], balloon[2]).rz(4.0 * (t * 1.3).sin()).ry(18.0 * (t * 0.7).sin()),
                    "PET" => pet(),
                    _ => *m,
                };
                group(m, 0, Some(0));
                for s in [1, -1].into_iter().filter(|_| w.flap > 0) {
                    let (k, back) = (s as f32, if w.flap == 1 { 2.5 } else { 0.0 });
                    let at = m.mv(k * w.hinge, 0.0, back);
                    let at = if w.flap == 1 { at.ry(-k * (9.0 + 11.0 * (t * 2.6).sin())) } else { at.rz(k * 16.0 * (t * 6.0).sin()) };
                    group(at.mv(-k * w.hinge, 0.0, -back), 0, Some(s));
                }
            }
        }
        if w.slot == "BALLOON" && !clear {
            let mid = [(balloon[0] - 5.0) / 2.0 - 0.8, (balloon[1] + 10.0) / 2.0 + 1.5, balloon[2] / 2.0];
            self.line(m, [-5.5, 9.0, 0.0], mid);
            self.line(m, mid, [balloon[0], balloon[1] + w.bottom - 0.5, balloon[2]]);
        }
    }
    fn line(&mut self, m: &M, a: [f32; 3], b: [f32; 3]) {
        for d in [[0.2, 0.0, 0.0], [0.0, 0.0, 0.2]] {
            let at = |p: [f32; 3], k: f32| std::array::from_fn(|i| p[i] + d[i] * k);
            let q = Quad { even: true, color: 0xF4EDE0, ..face(0, [at(a, -1.0), at(b, -1.0), at(b, 1.0), at(a, 1.0)], [0.0; 4], [0.0; 3]) };
            self.quad(m, &q, &WHITE);
        }
    }

    fn quad(&mut self, m: &M, q: &Quad, i: &Image) {
        let n = m.turn(q.n);
        let long = (n[0] * n[0] + n[1] * n[1] + n[2] * n[2]).sqrt().max(1e-6);
        // Lumina vine din stanga sus, din fata.
        let light = |n: [f32; 3]| 0.56 + 0.52 * (n[0] * -0.35 + n[1] * -0.62 + n[2] * -0.70).max(0.0);
        let lit = (if q.glow { 1.0 } else if q.even { light([0.0, -1.0, 0.0]).max(0.92) } else { light(n.map(|c| c / long)) }).min(1.0);
        let shade: [u32; 3] = std::array::from_fn(|k| ((q.color >> (16 - 8 * k) & 255) as f32 * lit * 256.0 / 255.0) as u32);
        let (cx, cy, unit) = self.eye;
        // x, y pe panza, 1/departare, u, v. Fetele sunt mici, deci textura se poate intinde drept, fara o impartire la fiecare pixel.
        let v = q.at.map(|p| {
            let d = m.turn([p[0], p[1], p[2]]);
            let k = FAR / (FAR + d[2] + m.1[2]).max(1.0);
            [cx + (d[0] + m.1[0]) * k * unit, cy + (d[1] + m.1[1]) * k * unit, k, p[3], p[4]]
        });
        if q.cull {
            // Fata care priveste in alta parte nu se deseneaza.
            let d = m.turn([q.at[0][0], q.at[0][1], q.at[0][2]]);
            let to = [d[0] + m.1[0], d[1] + m.1[1], d[2] + m.1[2] + FAR];
            if n[0] * to[0] + n[1] * to[1] + n[2] * to[2] > 0.0 {
                return;
            }
        }
        // Un pixel de la margine nu are voie sa ia culoarea fetei vecine din textura.
        let range = |k: usize| q.at.iter().map(|p| p[k]).fold((f32::MAX, f32::MIN), |a, b| (a.0.min(b), a.1.max(b)));
        let inner = |(a, b): (f32, f32), m: usize| {
            let top = (m.max(1) * 65536 - 1) as i32;
            let a = ((a * 65536.0) as i32).clamp(0, top);
            (a, ((b * 65536.0) as i32 - 1).clamp(a, top))
        };
        let (us, vs) = (inner(range(3), i.w), inner(range(4), i.h));
        // Stratul de deasupra este de obicei gol pe multe fete: acelea nu mai costa nimic.
        let texels = |r: (i32, i32)| (r.0 >> 16) as usize..(r.1 >> 16) as usize + 1;
        if i.w > 0 && texels(vs).all(|y| i.px[y * i.w..][texels(us)].iter().all(|p| p >> 24 < 8)) {
            return;
        }
        let shaded = |p: u32| (0..3).fold(0, |a, k| a << 8 | ((p >> (16 - 8 * k) & 255) * shade[k] >> 8).min(255));
        let (w, h) = self.size;
        for [a, b, c] in [[v[0], v[1], v[2]], [v[0], v[2], v[3]]] {
            let area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
            if area.abs() < 1e-3 {
                continue;
            }
            let low = |k: usize, m: usize| (a[k].min(b[k]).min(c[k]).max(0.0) as usize).min(m);
            let high = |k: usize, m: usize| (a[k].max(b[k]).max(c[k]).ceil().max(0.0) as usize).min(m);
            let (x0, x1) = (low(0, w), high(0, w));
            // Cat creste ponderea fiecarui colt la un pixel spre dreapta; de aici stim direct ce bucata din rand este inauntru.
            let (sb, sc) = ((c[1] - a[1]) / area, -(b[1] - a[1]) / area);
            let step = [-sb - sc, sb, sc];
            for y in low(1, h)..high(1, h) {
                let py = y as f32 + 0.5;
                let kb = ((0.5 - a[0]) * (c[1] - a[1]) - (py - a[1]) * (c[0] - a[0])) / area;
                let kc = ((b[0] - a[0]) * (py - a[1]) - (b[1] - a[1]) * (0.5 - a[0])) / area;
                let k0 = [1.0 - kb - kc, kb, kc];
                let (mut from, mut to) = (x0 as f32, x1 as f32);
                for k in 0..3 {
                    if step[k] > 1e-9 {
                        from = from.max((-k0[k] / step[k]).ceil());
                    } else if step[k] < -1e-9 {
                        to = to.min((-k0[k] / step[k]).floor() + 1.0);
                    } else if k0[k] < 0.0 {
                        to = 0.0;
                    }
                }
                let line = |i: usize| (k0[0] * a[i] + k0[1] * b[i] + k0[2] * c[i], step[0] * a[i] + step[1] * b[i] + step[2] * c[i]);
                let ((n0, dn), (u0, du), (v0, dv)) = (line(2), line(3), line(4));
                let (from, to) = (from.max(0.0) as usize, (to.max(0.0) as usize).min(x1));
                if from >= to {
                    continue;
                }
                // Un pixel de skin acopera multi pixeli de ecran: culoarea se socoteste doar cand se schimba.
                let fixed = |v: f32| (v * 65536.0) as i32;
                let start = from as f32;
                let (mut u, mut v, du, dv) = (fixed(u0 + du * start), fixed(v0 + dv * start), fixed(du), fixed(dv));
                let mut near = n0 + dn * start;
                let (mut last, mut alpha, mut color) = (usize::MAX, 255, shaded(0xFFFFFFFF));
                let row = y * w;
                for (px, z) in self.px[row + from..row + to].iter_mut().zip(&mut self.z[row + from..row + to]) {
                    let (n, tu, tv) = (near, u, v);
                    (near, u, v) = (near + dn, u.wrapping_add(du), v.wrapping_add(dv));
                    if n <= *z {
                        continue;
                    }
                    if i.w > 0 {
                        let at = (tv.clamp(vs.0, vs.1) >> 16) as usize * i.w + (tu.clamp(us.0, us.1) >> 16) as usize;
                        if at != last {
                            last = at;
                            let p = i.px[at];
                            (alpha, color) = (p >> 24, shaded(p));
                        }
                    }
                    if alpha < if q.clear { 8 } else { 26 } {
                        continue;
                    }
                    if q.clear {
                        let old = *px;
                        *px = if old >> 24 == 0 { alpha << 24 | color } else { (old & 0xFF000000) | mix(old, color, alpha) };
                    } else {
                        (*px, *z) = (0xFF000000 | color, n);
                    }
                }
            }
        }
    }
}

// ---------- skinul de la Mojang ----------

fn base64(s: &str) -> Option<Vec<u8>> {
    let (mut out, mut acc, mut bits) = (Vec::new(), 0u32, 0);
    for c in s.trim_end_matches('=').bytes() {
        let v = match c { b'A'..=b'Z' => c - b'A', b'a'..=b'z' => c - b'a' + 26, b'0'..=b'9' => c - b'0' + 52, b'+' | b'-' => 62, b'/' | b'_' => 63, _ => return None };
        (acc, bits) = (acc << 6 | v as u32, bits + 6);
        if bits >= 8 {
            bits -= 8;
            out.push((acc >> bits) as u8);
        }
    }
    Some(out)
}
/// Adresa skinului, daca are brate subtiri, si adresa pelerinei. Din raspuns se ia doar numele texturii, gazda este cea stiuta.
fn textures(profile: &Value) -> Option<(Option<String>, bool, Option<String>)> {
    let p = profile["properties"].as_array()?.iter().find(|p| p["name"] == "textures")?;
    let v: Value = serde_json::from_slice(&base64(p["value"].as_str()?)?).ok()?;
    let url = |k: &str| {
        let hash = v["textures"][k]["url"].as_str()?.rsplit_once("/texture/")?.1;
        (!hash.is_empty() && hash.len() <= 64 && hash.bytes().all(|b| b.is_ascii_hexdigit())).then(|| format!("https://textures.minecraft.net/texture/{hash}"))
    };
    Some((url("SKIN"), v["textures"]["SKIN"]["metadata"]["model"] == "slim", url("CAPE")))
}
/// Descarca skinul si pelerina contului langa setari. Spune daca s-a schimbat ceva.
pub fn fetch(dir: &Path, id: &str) -> Res<bool> {
    let profile: Value = serde_json::from_slice(&net::bytes(&format!("https://sessionserver.mojang.com/session/minecraft/profile/{id}"), 1 << 20)?)?;
    let (skin, slim, cape) = textures(&profile).ok_or_else(|| broken("Profil fara texturi"))?;
    let now = json!({"id": id, "slim": slim, "skin": skin, "cape": cape});
    if read_json(&dir.join("skin.json")) == now {
        return Ok(false);
    }
    let get = |u: Option<String>| u.map(|u| net::bytes(&u, 1 << 20)).transpose();
    let (skin, cape) = (get(skin)?, get(cape)?);
    // Fisierul care spune al cui este skinul se scrie ultimul: intrerupt la mijloc, totul se ia din nou.
    let _ = fs::remove_file(dir.join("skin.json"));
    for (name, data) in [("skin.png", skin), ("pelerina.png", cape)] {
        match data {
            Some(d) => write(&dir.join(name), &d)?,
            None => drop(fs::remove_file(dir.join(name))),
        }
    }
    write(&dir.join("skin.json"), now.to_string().as_bytes())?;
    Ok(true)
}
pub fn forget(dir: &Path) {
    for n in ["skin.json", "skin.png", "pelerina.png"] {
        let _ = fs::remove_file(dir.join(n));
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn shot(l: &Look, yaw: f32, t: f32, run: bool) -> Vec<u32> {
        let mut h = Hero::new();
        h.yaw = yaw;
        let mut out = vec![0x203040; 200 * 260];
        for i in 0..40 {
            out.fill(0x203040);
            h.draw(l, &mut out, 200, (0, 0, 200, 260), 2, None, t + i as f32 * 0.05, run);
        }
        out
    }

    #[test]
    fn front_and_back_show_the_right_side() {
        let mut l = Look::mascot();
        // Fata capului rosie, ceafa albastra.
        for y in 8..16 {
            l.skin.px[y * 64 + 8..y * 64 + 16].fill(0xFFFF0000);
            l.skin.px[y * 64 + 24..y * 64 + 32].fill(0xFF0000FF);
            l.skin.px[y * 64 + 32..y * 64 + 64].fill(0);
        }
        let count = |px: &[u32], f: fn(u32) -> bool| px.iter().filter(|p| f(**p)).count();
        let (red, blue): (fn(u32) -> bool, fn(u32) -> bool) = (|p| p >> 16 > 120 && p & 0xFFFF == 0, |p| p & 255 > 120 && p >> 8 == 0);
        let (front, back) = (shot(&l, 0.0, 6.0, false), shot(&l, 180.0, 6.0, false));
        assert!(count(&front, red) > 300 && count(&front, blue) == 0);
        assert!(count(&back, blue) > 300 && count(&back, red) == 0);
    }

    #[test]
    fn stays_inside_and_moves() {
        let l = Look::mascot();
        let mut h = Hero::new();
        let mut out = vec![1; 300 * 300];
        for i in 0..200 {
            // Si marimi foarte mici, si toate gesturile.
            h.play();
            let (w, hh) = (1 + i, 1 + i * 2 % 250);
            h.draw(&l, &mut out, 300, (300 - w, 300 - hh, w, hh), 1 + i % 2, Some((i as f32 * 9.0, 40.0)), i as f32 * 0.3, i % 50 > 40);
        }
        assert_eq!(out[0], 1);
        assert_ne!(shot(&l, 20.0, 3.0, false), shot(&l, 20.0, 3.4, true));
    }

    #[test]
    fn bad_skins_are_refused() {
        let png = |w: usize, h: usize| {
            let mut b = Vec::new();
            image::RgbaImage::new(w as u32, h as u32).write_to(&mut std::io::Cursor::new(&mut b), image::ImageFormat::Png).unwrap();
            b
        };
        assert!(Look::new(b"nu este o imagine", false).is_none());
        assert!(Look::new(&png(63, 64), false).is_none());
        assert!(Look::new(&png(3000, 3000), false).is_none());
        let l = Look::new(&png(64, 32), true).unwrap();
        assert!(l.old && !l.slim && l.skin.px[8 * 64 + 8] >> 24 == 255);
        shot(&l, 30.0, 2.0, false);
        assert!(!Look::new(&png(64, 64), true).unwrap().old);
    }

    #[test]
    fn only_mojang_textures() {
        let of = |url: &str| {
            let v = json!({"textures": {"SKIN": {"url": url, "metadata": {"model": "slim"}}}}).to_string();
            let mut s = String::new();
            for c in v.as_bytes().chunks(3) {
                let n = (0..3).fold(0u32, |a, i| a << 8 | *c.get(i).unwrap_or(&0) as u32);
                (0..=c.len()).for_each(|i| s.push(b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"[(n >> (18 - 6 * i) & 63) as usize] as char));
            }
            textures(&json!({"properties": [{"name": "textures", "value": s}]})).unwrap()
        };
        assert_eq!(of("http://textures.minecraft.net/texture/abc123"), (Some("https://textures.minecraft.net/texture/abc123".into()), true, None));
        assert_eq!(of("http://alt.site/texture/abc123").0.unwrap(), "https://textures.minecraft.net/texture/abc123");
        assert_eq!(of("http://textures.minecraft.net/texture/../x").0, None);
        assert!(textures(&json!({"properties": []})).is_none());
        assert_eq!(base64("aGVq").unwrap(), b"hej");
        assert_eq!(base64("aGU=").unwrap(), b"he");
        assert!(base64("a*b").is_none());
    }

    /// cargo test --release -- --ignored --nocapture cat_costa
    #[test]
    #[ignore = "masoara timpul"]
    fn cat_costa() {
        let (l, mut h, mut out) = (Look::mascot(), Hero::new(), vec![0; 360 * 430]);
        let start = std::time::Instant::now();
        for i in 0..500 {
            h.draw(&l, &mut out, 360, (0, 0, 360, 430), 2, None, i as f32 * 0.04, false);
        }
        println!("{:?} pe cadru", start.elapsed() / 500);
    }

    /// Imbraca personajul cu fiecare cosmetic din clientul construit.
    #[test]
    fn every_cosmetic_can_be_drawn() {
        let Some(jar) = fs::read_dir("../build/libs").into_iter().flatten().flatten().map(|f| f.path()).find(|p| p.to_string_lossy().ends_with(concat!("client-", "2.12.0", ".jar"))) else { return };
        let dir = std::env::temp_dir().join(format!("maya-skin-{}", std::process::id()));
        fs::create_dir_all(dir.join("mods")).unwrap();
        fs::create_dir_all(dir.join("config")).unwrap();
        fs::copy(&jar, dir.join("mods/mayacraft-client-1.jar")).unwrap();
        let data = fs::read(&jar).unwrap();
        let catalog = String::from_utf8(Zip::read(&data).unwrap().data("assets/mayacraft/cosmetice/catalog.txt").unwrap()).unwrap();
        // Toate odata, ca jarul sa se citeasca o singura data.
        let all: serde_json::Map<String, Value> = catalog.lines().filter(|l| !l.starts_with('#') && l.contains(" | ")).enumerate().map(|(i, l)| (i.to_string(), l.split(" | ").next().unwrap().into())).collect();
        fs::write(dir.join("config/mayacraft-cosmetice.json"), json!({"worn": all}).to_string()).unwrap();
        let mut l = Look::mascot();
        l.dress(&dir).unwrap();
        let made = catalog.lines().filter(|l| l.contains(" | pelerina ")).count();
        assert_eq!(l.worn.len(), all.len() - made);
        assert!(l.cape.is_some());
        let mut h = Hero::new();
        let mut out = vec![0; 80 * 100];
        h.draw(&l, &mut out, 80, (0, 0, 80, 100), 1, None, 3.0, false);
        // Un jar taiat sau un model stricat nu opreste launcherul.
        fs::write(dir.join("mods/mayacraft-client-1.jar"), &data[..data.len() / 2]).unwrap();
        assert!(Look::mascot().dress(&dir).is_err());
        assert!(Look::saved(&dir, &dir, "0", |_| {}).worn.is_empty());
        fs::remove_dir_all(dir).unwrap();
    }
}
