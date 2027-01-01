//! Ce are jucatorul deja in folderul jocului: lumi, servere salvate si poze. Se citesc doar cat timp fila este deschisa.
use crate::paint::Image;
use std::fs::{self, File};
use std::io::Read;
use std::path::{Path, PathBuf};
use std::time::UNIX_EPOCH;

pub struct World {
    pub folder: String,
    pub name: String,
    /// Secunde de la 1970.
    pub when: u64,
    pub icon: Option<Image>,
}
pub struct Shot {
    pub file: PathBuf,
    pub small: Image,
}
#[derive(Default)]
pub struct Places {
    pub worlds: Vec<World>,
    /// (nume, adresa)
    pub servers: Vec<(String, String)>,
}

/// Formatul de date al jocului, cat ne trebuie din el.
#[derive(Debug, PartialEq)]
enum Nbt {
    Num(i64),
    Text(String),
    List(Vec<Nbt>),
    Map(Vec<(String, Nbt)>),
    Other,
}
impl Nbt {
    fn get(&self, k: &str) -> Option<&Nbt> {
        if let Nbt::Map(m) = self { m.iter().find(|e| e.0 == k).map(|e| &e.1) } else { None }
    }
    fn text(&self, k: &str) -> Option<&str> {
        if let Some(Nbt::Text(s)) = self.get(k) { Some(s) } else { None }
    }
}
struct Reader<'a>(&'a [u8]);
impl<'a> Reader<'a> {
    fn take(&mut self, n: usize) -> Option<&'a [u8]> {
        let (a, b) = self.0.split_at_checked(n)?;
        self.0 = b;
        Some(a)
    }
    fn num(&mut self, n: usize) -> Option<i64> {
        let b = self.take(n)?;
        Some(b.iter().skip(1).fold(b[0] as i8 as i64, |a, x| a << 8 | *x as i64))
    }
    fn text(&mut self) -> Option<String> {
        let n = self.num(2)? as u16 as usize;
        Some(String::from_utf8_lossy(self.take(n)?).into_owned())
    }
    fn skip(&mut self, size: usize) -> Option<Nbt> {
        let n = usize::try_from(self.num(4)?).ok()?.checked_mul(size)?;
        self.take(n).map(|_| Nbt::Other)
    }
    fn value(&mut self, kind: u8, depth: u32) -> Option<Nbt> {
        if depth > 60 {
            return None;
        }
        Some(match kind {
            1 => Nbt::Num(self.num(1)?),
            2 => Nbt::Num(self.num(2)?),
            3 => Nbt::Num(self.num(4)?),
            4 => Nbt::Num(self.num(8)?),
            5 => self.take(4).map(|_| Nbt::Other)?,
            6 => self.take(8).map(|_| Nbt::Other)?,
            7 => self.skip(1)?,
            8 => Nbt::Text(self.text()?),
            9 => {
                let (k, n) = (self.take(1)?[0], self.num(4)?);
                // Elementele goale nu ocupa loc: nu lasam un numar mare sa tina calculatorul ocupat.
                if k == 0 {
                    return Some(Nbt::List(Vec::new()));
                }
                let mut v = Vec::new();
                for _ in 0..n {
                    v.push(self.value(k, depth + 1)?);
                }
                Nbt::List(v)
            }
            10 => {
                let mut m = Vec::new();
                loop {
                    let k = self.take(1)?[0];
                    if k == 0 {
                        break Nbt::Map(m);
                    }
                    let name = self.text()?;
                    m.push((name, self.value(k, depth + 1)?));
                }
            }
            11 => self.skip(4)?,
            12 => self.skip(8)?,
            _ => return None,
        })
    }
}
fn nbt(b: &[u8]) -> Option<Nbt> {
    let mut r = Reader(b);
    let kind = r.take(1)?[0];
    r.text()?;
    r.value(kind, 0)
}
/// Fisier cu limita de marime, arhivat sau nu.
fn load(p: &Path) -> Option<Nbt> {
    const MAX: u64 = 16 << 20;
    let mut b = Vec::new();
    File::open(p).ok()?.take(MAX).read_to_end(&mut b).ok()?;
    if b.starts_with(&[0x1f, 0x8b]) {
        let mut o = Vec::new();
        flate2::read::GzDecoder::new(&b[..]).take(MAX).read_to_end(&mut o).ok()?;
        b = o;
    }
    nbt(&b)
}
/// Nume scris de altcineva: fara coduri de culoare si semne ascunse.
fn clean(s: &str) -> String {
    let mut out = String::new();
    let mut c = s.chars();
    while let Some(x) = c.next() {
        if x == '§' {
            c.next();
        } else if !x.is_control() && !crate::site::hidden(x) {
            out.push(x);
        }
    }
    out.trim().chars().take(60).collect()
}
/// Adresa buna de dat jocului la pornire.
pub fn address(s: &str) -> Option<String> {
    let s = s.trim();
    let ok = (1..=120).contains(&s.len()) && !s.starts_with('-') && s.chars().all(|c| c.is_ascii_alphanumeric() || ".-_:[]".contains(c));
    ok.then(|| s.to_string())
}

fn modified(p: &Path) -> u64 {
    fs::metadata(p).and_then(|m| m.modified()).ok().and_then(|t| t.duration_since(UNIX_EPOCH).ok()).map_or(0, |d| d.as_secs())
}
fn small(b: &[u8], max: u32, w: usize, h: usize) -> Option<Image> {
    let i = Image::read(b, max)?;
    // Acopera toata miniatura, fara sa turteasca poza.
    let k = (i.w as f32 / w as f32).min(i.h as f32 / h as f32);
    let (x0, y0) = ((i.w as f32 - w as f32 * k) / 2.0, (i.h as f32 - h as f32 * k) / 2.0);
    let px = (0..w * h).map(|n| {
        let (x, y) = (x0 + (n % w) as f32 * k, y0 + (n / w) as f32 * k);
        i.area(x, y, x + k * 0.99, y + k * 0.99)
    }).collect();
    Some(Image { w, h, px })
}

pub fn worlds(game: &Path) -> Vec<World> {
    let mut all: Vec<World> = fs::read_dir(game.join("saves")).into_iter().flatten().flatten().filter_map(|d| {
        let (folder, file) = (d.file_name().into_string().ok()?, d.path().join("level.dat"));
        let time = modified(&file);
        if time == 0 {
            return None;
        }
        let n = load(&file);
        let data = n.as_ref().map(|n| n.get("Data").unwrap_or(n));
        let name = data.and_then(|d| d.text("LevelName")).map(clean).filter(|s| !s.is_empty()).unwrap_or_else(|| clean(&folder));
        let when = match data.and_then(|d| d.get("LastPlayed")) { Some(Nbt::Num(ms)) if *ms > 0 => *ms as u64 / 1000, _ => time };
        Some(World { folder, name, when, icon: None })
    }).collect();
    all.sort_by_key(|w| std::cmp::Reverse(w.when));
    all.truncate(8);
    for w in &mut all {
        w.icon = fs::read(game.join("saves").join(&w.folder).join("icon.png")).ok().and_then(|b| small(&b, 512, 64, 64));
    }
    all
}
pub fn servers(game: &Path) -> Vec<(String, String)> {
    let Some(Nbt::List(l)) = load(&game.join("servers.dat")).and_then(|n| if let Nbt::Map(m) = n { m.into_iter().find(|e| e.0 == "servers").map(|e| e.1) } else { None }) else { return Vec::new() };
    l.iter().filter(|s| s.get("hidden") != Some(&Nbt::Num(1))).filter_map(|s| {
        let ip = address(s.text("ip")?)?;
        Some((s.text("name").map(clean).filter(|n| !n.is_empty()).unwrap_or_else(|| ip.clone()), ip))
    }).take(12).collect()
}
/// Cele mai noi poze, una cate una, ca memoria sa tina o singura imagine mare.
pub fn shots(game: &Path) -> Vec<Shot> {
    let mut all: Vec<(u64, PathBuf)> = fs::read_dir(game.join("screenshots")).into_iter().flatten().flatten().map(|f| f.path()).filter(|p| p.extension().is_some_and(|e| e == "png")).map(|p| (modified(&p), p)).collect();
    all.sort_by(|a, b| b.cmp(a));
    all.into_iter().take(6).filter_map(|(_, file)| Some(Shot { small: small(&fs::read(&file).ok()?, 8192, 400, 225)?, file })).collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    fn text(s: &str) -> Vec<u8> {
        [&(s.len() as u16).to_be_bytes()[..], s.as_bytes()].concat()
    }
    fn tag(kind: u8, name: &str, body: &[u8]) -> Vec<u8> {
        [&[kind], &text(name)[..], body].concat()
    }

    #[test]
    fn worlds_and_servers_are_read() {
        let d = std::env::temp_dir().join(format!("maya-lumi-{}", std::process::id()));
        let world = |name: &str, level: &[u8]| {
            let w = d.join("saves").join(name);
            fs::create_dir_all(&w).unwrap();
            fs::write(w.join("level.dat"), level).unwrap();
        };
        let data = [tag(12, "x", &[0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 9]), tag(8, "LevelName", &text("§aLumea mea")), tag(4, "LastPlayed", &9_999_999_999_000i64.to_be_bytes()), vec![0]].concat();
        let level = tag(10, "", &[tag(10, "Data", &data), vec![0]].concat());
        let mut gz = flate2::write::GzEncoder::new(Vec::new(), flate2::Compression::fast());
        gz.write_all(&level).unwrap();
        world("a", &gz.finish().unwrap());
        world("Stricata", b"nimic");
        fs::create_dir_all(d.join("saves/goala")).unwrap();
        let w = worlds(&d);
        assert_eq!(w.iter().map(|w| (w.folder.as_str(), w.name.as_str())).collect::<Vec<_>>(), [("a", "Lumea mea"), ("Stricata", "Stricata")]);
        assert_eq!(w[0].when, 9_999_999_999);

        let one = |name: &str, ip: &str| [tag(8, "name", &text(name)), tag(8, "ip", &text(ip)), vec![0]].concat();
        let list = [vec![10, 0, 0, 0, 3], one("Unu", "play.mayacraft.biz"), one("Rau", "--username x"), one("", "1.2.3.4:25570")].concat();
        fs::write(d.join("servers.dat"), tag(10, "", &[tag(9, "servers", &list), vec![0]].concat())).unwrap();
        assert_eq!(servers(&d), [("Unu".to_string(), "play.mayacraft.biz".to_string()), ("1.2.3.4:25570".into(), "1.2.3.4:25570".into())]);
        for n in 0..level.len() {
            nbt(&level[..n]);
        }
        // Un milion de liste goale una in alta nu blocheaza si nu umple memoria.
        assert!(nbt(&[&[9, 0, 0][..], &[9, 0x7f, 0xff, 0xff, 0xff].repeat(100)].concat()).is_none());
        assert_eq!(nbt(&[9, 0, 0, 0, 0x7f, 0xff, 0xff, 0xff]), Some(Nbt::List(Vec::new())));
        fs::remove_dir_all(d).unwrap();
    }
}
