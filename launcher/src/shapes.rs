//! Cosmeticele facute din cod in client (Shapes.java) si lumina aurelor; aceleasi numere, desenate din nou la fiecare cadru.
use super::{Hero, Image, M, Quad, cube, face};

/// Materialele din modele.png, cate un patrat de 16 pixeli.
#[derive(Clone, Copy)]
enum Tile {
    Smooth,
    Cloth,
    Fur,
    Metal,
    Wood,
    Light,
}
use Tile::*;

const GOLD: u32 = 0xFFC83C;

/// Culoare din curcubeu; h se repeta de la 0 la 1.
fn hue(h: f32) -> u32 {
    (0..3).fold(0, |c, i| {
        let k = ((h + [0.0, 2.0 / 3.0, 1.0 / 3.0][i]).rem_euclid(1.0) * 6.0 - 3.0).abs() - 1.0;
        c << 8 | ((0.25 + 0.75 * k.clamp(0.0, 1.0)) * 255.0) as u32
    })
}
fn shade(rgb: u32, k: f32) -> u32 {
    (0..3).fold(0, |c, i| c << 8 | ((rgb >> (16 - 8 * i) & 255) as f32 * k) as u32)
}

struct Pen<'a> {
    h: &'a mut Hero,
    art: &'a Image,
    m: M,
    glow: bool,
}
impl Pen<'_> {
    /// Deseneaza cu alt loc, apoi revine.
    fn at(&mut self, m: M, f: impl FnOnce(&mut Self)) {
        let old = std::mem::replace(&mut self.m, m);
        f(self);
        self.m = old;
    }
    fn block(&mut self, t: Tile, color: u32, a: [f32; 3], size: [f32; 3]) -> &mut Self {
        let u = t as usize as f32 * 16.0;
        let [w, h, d] = size.map(|s| s.clamp(1.0, 16.0));
        let uv = |x: f32, y: f32| [u, 0.0, u + x, y];
        for q in cube(0, a, std::array::from_fn(|i| a[i] + size[i]), [uv(w, h), uv(w, h), uv(d, h), uv(d, h), uv(w, d), uv(w, d)]) {
            self.h.quad(&self.m, &Quad { color, glow: self.glow, cull: true, ..q }, self.art);
        }
        self
    }
    fn line(&mut self, t: Tile, color: u32, thick: f32, a: [f32; 3], b: [f32; 3]) {
        let d: [f32; 3] = std::array::from_fn(|i| b[i] - a[i]);
        let long = d.iter().map(|c| c * c).sum::<f32>().sqrt().max(1e-4);
        let y = d.map(|c| c / long);
        // Orice directie in afara de cea a liniei e buna pentru latime.
        let s = if y[2].abs() < 0.9 { [0.0, 0.0, 1.0] } else { [1.0, 0.0, 0.0] };
        let cross = |a: [f32; 3], b: [f32; 3]| [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
        let x = cross(y, s);
        let n = x.iter().map(|c| c * c).sum::<f32>().sqrt();
        let x = x.map(|c| c / n);
        let z = cross(x, y);
        let base = self.m.mv(a[0], a[1], a[2]);
        let (x, y, z) = (base.turn(x), base.turn(y), base.turn(z));
        let r = thick / 2.0;
        self.at(M(std::array::from_fn(|i| [x[i], y[i], z[i]]), base.1), |p| {
            p.block(t, color, [-r, 0.0, -r], [thick, long, thick]);
        });
    }
    fn flame(&mut self, frame: usize, w: f32, h: f32) {
        let u = (3 + frame) as f32 * 16.0;
        let q = face(0, [[-w / 2.0, -h, 0.0], [-w / 2.0, 0.0, 0.0], [w / 2.0, 0.0, 0.0], [w / 2.0, -h, 0.0]], [u, 16.0, u + 16.0, 32.0], [0.0, 0.0, 1.0]);
        self.h.quad(&self.m, &Quad { glow: true, ..q }, self.art);
    }

    /// Balon cu aer cald, in fasii; fara culori = curcubeu care se misca.
    fn airship(&mut self, t: f32, colors: Option<[u32; 2]>) {
        for [r, y, h] in [[2.6, -10.2, 1.4], [4.6, -8.8, 1.8], [6.0, -7.0, 5.0], [4.8, -2.0, 1.8], [3.2, -0.2, 1.5], [1.9, 1.3, 1.0]] {
            let w = r * 2.0 / 5.0;
            for i in 0..5 {
                let c = colors.map_or_else(|| hue(t * 0.12 + i as f32 * 0.2), |c| c[i % 2]);
                self.block(Cloth, c, [-r + i as f32 * w, y, -r], [w, h, r * 2.0]);
            }
        }
        for (s, q) in [(1.0, 1.0), (1.0, -1.0), (-1.0, 1.0), (-1.0, -1.0)] {
            self.line(Smooth, 0x7A5230, 0.35, [s * 1.7, 2.2, q * 1.7], [s * 1.5, 5.0, q * 1.5]);
        }
        self.block(Wood, 0x9A6536, [-1.9, 4.6, -1.9], [3.8, 2.8, 3.8]).block(Wood, 0xC98F50, [-2.1, 4.4, -2.1], [4.2, 0.7, 4.2]);
        self.glow = true;
        self.block(Light, 0xFFB23E, [-0.6, 2.6 + 0.3 * (t * 15.0).sin(), -0.6], [1.2, 1.4, 1.2]);
        self.glow = false;
    }
}

/// Lumina de sub aura: un cerc pe jos si scantei care urca.
pub fn halo(h: &mut Hero, art: &Image, m: &M, color: u32, t: f32) {
    let p = &mut Pen { h, art, m: *m, glow: true };
    for i in 0..24 {
        let i = i as f32;
        let k = 0.45 + 0.55 * (t * 2.4 + i * std::f32::consts::PI / 6.0).sin().max(0.0);
        p.at(m.ry(t * 20.0 + i * 15.0), |p| {
            p.block(Light, shade(color, k), [-1.55, 23.5, -12.4], [3.1, 0.4, 0.9]);
        });
    }
    for i in 0..10 {
        let k = i as f32;
        let life = (t * 0.35 + k * 0.37).fract();
        let s = 1.5 * (5.0 * life).min(1.0) * (1.0 - life);
        p.at(m.ry(k * 137.5 + t * 16.0).mv(0.0, 23.0 - 30.0 * life, -11.0 - 1.5 * (t + k).sin()).ry(45.0).rz(45.0), |p| {
            p.block(Light, if i % 3 == 0 { 0xFFFFFF } else { color }, [-s / 2.0; 3], [s; 3]);
        });
    }
}

/// Numele necunoscute (dintr-un client mai nou) nu deseneaza nimic.
pub fn model(h: &mut Hero, art: &Image, m: &M, name: &str, balloon: [f32; 3], t: f32) {
    let m = *m;
    let p = &mut Pen { h, art, m, glow: false };
    match name {
        "trompeta" => p.at(m.mv(1.0, 9.0, -2.0), |p| {
            p.block(Metal, GOLD, [-0.5, -1.4, -9.0], [1.0, 1.0, 11.0]).block(Metal, GOLD, [-0.5, 1.2, -6.0], [1.0, 1.0, 6.4]).block(Metal, GOLD, [-0.5, -1.0, -6.4], [1.0, 3.0, 1.0]).block(Metal, GOLD, [-0.5, -1.0, -0.4], [1.0, 3.0, 1.0]);
            p.block(Metal, 0xFFDD78, [-1.2, -2.1, -10.6], [2.4, 2.4, 1.8]).block(Metal, 0xFFDD78, [-2.0, -2.9, -11.8], [4.0, 4.0, 1.3]).block(Metal, 0xF4F6FA, [-0.7, -1.6, 2.0], [1.4, 1.4, 1.0]);
            for i in 0..3 {
                let i = i as f32;
                p.block(Metal, 0xF4F6FA, [-0.4, -3.0 + 0.5 * (t * 7.0 + i * 2.0).sin().max(0.0), -4.6 + i * 1.4], [0.8, 1.8, 0.8]);
            }
        }),
        "elice" => {
            p.block(Cloth, 0x3A7BE0, [-4.4, -9.6, -4.4], [4.4, 3.2, 8.8]).block(Cloth, 0xE0483A, [0.0, -9.6, -4.4], [4.4, 3.2, 8.8]);
            p.block(Cloth, 0xF2C230, [-3.4, -10.4, -3.4], [6.8, 0.9, 6.8]).block(Cloth, 0xE0483A, [-3.6, -7.2, -7.6], [7.2, 0.8, 3.4]);
            p.block(Metal, 0xD8DCE4, [-0.4, -12.8, -0.4], [0.8, 2.6, 0.8]);
            p.at(m.mv(0.0, -13.0, 0.0).ry(t * 620.0), |p| {
                p.block(Smooth, 0xF2C230, [0.0, -0.3, -0.9], [5.4, 0.5, 1.8]).block(Smooth, 0x4CC26A, [-5.4, -0.3, -0.9], [5.4, 0.5, 1.8]).block(Smooth, 0xE0483A, [-0.7, -0.8, -0.7], [1.4, 1.2, 1.4]);
            });
        }
        "urechi_pisica" => {
            let twitch = (t * 9.0).sin().max(0.0) * if (t * 0.7).sin() > 0.8 { 14.0 } else { 0.0 };
            for s in [1.0, -1.0] {
                p.at(m.mv(s * 2.9, -8.0, -1.0).rz(s * (10.0 + if s > 0.0 { twitch } else { 0.0 })), |p| {
                    p.block(Fur, 0x3B3440, [-1.9, -1.4, -0.8], [3.8, 1.8, 1.6]).block(Fur, 0x3B3440, [-1.4, -2.7, -0.7], [2.8, 1.4, 1.4]).block(Fur, 0x3B3440, [-0.7, -3.9, -0.6], [1.4, 1.3, 1.2]);
                    p.block(Smooth, 0xF29BB4, [-1.1, -1.3, -1.0], [2.2, 1.5, 0.4]).block(Smooth, 0xF29BB4, [-0.6, -2.4, -0.9], [1.2, 1.2, 0.4]);
                });
            }
        }
        "casti" => {
            p.block(Smooth, 0x23242E, [-4.9, -9.4, -1.1], [9.8, 1.1, 2.2]);
            for s in [1.0, -1.0] {
                // Fara oglindire: cutiile pot fi puse direct pe partea lor.
                let x = |x: f32, w: f32| if s > 0.0 { x } else { -x - w };
                p.block(Smooth, 0x23242E, [x(4.3, 0.9), -9.2, -1.0], [0.9, 4.0, 2.0]).block(Smooth, 0x2E303C, [x(4.2, 1.6), -6.6, -2.2], [1.6, 4.6, 4.4]);
                p.glow = true;
                p.block(Light, hue(t * 0.25), [x(5.7, 0.5), -5.9, -1.5], [0.5, 3.2, 3.0]);
                p.glow = false;
            }
            p.block(Smooth, 0x23242E, [4.6, -3.0, -5.0], [0.5, 0.5, 3.4]);
            p.glow = true;
            p.block(Light, hue(t * 0.25 + 0.4), [3.6, -3.1, -5.6], [1.4, 0.8, 0.8]);
        }
        "aripi_neon" => {
            p.glow = true;
            let tips = [[13.0, -10.0], [16.0, -2.0], [14.0, 6.0], [9.0, 12.0]];
            for s in [1.0, -1.0] {
                p.at(m.mv(s * 1.2, 3.5, 2.8).ry(-s * (24.0 + 13.0 * (t * 2.1).sin())), |p| {
                    for (i, [x, y]) in tips.into_iter().enumerate() {
                        let (c, mid) = (hue(t * 0.2 + i as f32 * 0.09), [s * x * 0.55, y * 0.55 - 2.2, 0.0]);
                        p.line(Light, c, 0.7, [0.0; 3], mid);
                        p.line(Light, c, 0.6, mid, [s * x, y, 0.0]);
                        p.at(p.m.mv(s * x, y, 0.0).rz(45.0), |p| {
                            p.block(Light, 0xFFFFFF, [-0.7, -0.7, -0.6], [1.4, 1.4, 1.2]);
                        });
                        if i > 0 {
                            p.line(Light, hue(t * 0.2 + i as f32 * 0.09 + 0.05), 0.35, [s * tips[i - 1][0], tips[i - 1][1], 0.0], [s * x, y, 0.0]);
                        }
                    }
                });
            }
            p.block(Light, hue(t * 0.2), [-1.4, 2.0, 2.1], [2.8, 3.0, 1.0]);
        }
        "foc" => {
            for i in 0..20 {
                let (near, k) = (i >= 12, i as f32);
                let (w, h) = if near { (6.0, 6.5) } else { (8.4, 11.0) };
                let turn = if near { -t * 38.0 + k * 45.0 } else { t * 24.0 + k * 30.0 };
                p.at(m.ry(turn).mv(0.0, 24.0, if near { -9.0 } else { -12.5 }).rx(if near { 6.0 } else { -8.0 }), |p| p.flame((t * 9.0 + k * 1.7) as usize % 4, w, h + 1.8 * (t * 3.4 + k * 1.9).sin()));
            }
        }
        _ => {
            let colors = match name {
                "aerostat_galben" => Some([0xF5B82E, 0xFFF3C9]),
                "aerostat_albastru" => Some([0x2F7BD8, 0xE6F1FF]),
                "aerostat_verde" => Some([0x3FA544, 0xF1E7A8]),
                "aerostat_curcubeu" => None,
                _ => return,
            };
            p.at(m.mv(balloon[0], balloon[1], balloon[2]).rz(3.0 * (t * 1.3).sin()).ry(t * 14.0), |p| p.airship(t, colors));
        }
    }
}
