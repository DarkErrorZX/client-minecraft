use crate::fail::{Res, broken};
use crate::net::{self, Ctx, Hash, Job, hex};
use serde_json::{Map, Value, json};
use sha2::{Digest, Sha512};
use std::fs;
use std::io::Read;
use std::path::{Path, PathBuf};

const MAX: usize = 256 << 20;

/// Un zip obisnuit, fara Zip64.
pub struct Zip<'a> {
    zip: &'a [u8],
    entries: Vec<(String, usize)>,
}
/// Un .mrpack.
pub struct Pack<'a> {
    pub version: String,
    pub minecraft: String,
    pub loader: String,
    pub index: Value,
    zip: Zip<'a>,
}

fn int(b: &[u8], at: usize, n: usize) -> Res<usize> {
    let s = b.get(at..at + n).ok_or_else(|| broken("Pachet taiat"))?;
    Ok(s.iter().rev().fold(0, |a, x| a << 8 | *x as usize))
}

impl<'a> Zip<'a> {
    pub fn read(zip: &'a [u8]) -> Res<Zip<'a>> {
        let end = (0..zip.len().saturating_sub(21)).rev().take(65558).find(|&i| zip[i..].starts_with(b"PK\x05\x06")).ok_or_else(|| broken("Nu este un pachet"))?;
        let (mut p, mut entries) = (int(zip, end + 16, 4)?, Vec::new());
        for _ in 0..int(zip, end + 10, 2)? {
            if int(zip, p, 4)? != 0x02014b50 {
                return Err(broken("Pachet stricat"));
            }
            let n = int(zip, p + 28, 2)?;
            let name = std::str::from_utf8(zip.get(p + 46..p + 46 + n).ok_or_else(|| broken("Pachet taiat"))?).map_err(|_| broken("Nume stricat"))?;
            if !name.ends_with('/') {
                entries.push((name.to_string(), p));
            }
            p += 46 + n + int(zip, p + 30, 2)? + int(zip, p + 32, 2)?;
        }
        Ok(Zip { zip, entries })
    }

    pub fn data(&self, name: &str) -> Res<Vec<u8>> {
        let (z, p) = (self.zip, self.entries.iter().find(|e| e.0 == name).ok_or_else(|| broken(format!("Lipseste {name}")))?.1);
        let (method, size, full, at) = (int(z, p + 10, 2)?, int(z, p + 20, 4)?, int(z, p + 24, 4)?, int(z, p + 42, 4)?);
        let s = at + 30 + int(z, at + 26, 2)? + int(z, at + 28, 2)?;
        let raw = z.get(s..s + size).filter(|_| full <= MAX).ok_or_else(|| broken("Pachet taiat"))?;
        let mut out = Vec::with_capacity(full);
        match method {
            0 => out.extend_from_slice(raw),
            8 => {
                flate2::read::DeflateDecoder::new(raw).take(full as u64 + 1).read_to_end(&mut out).map_err(|e| broken(e.to_string()))?;
            }
            _ => return Err(broken("Compresie necunoscuta")),
        }
        if out.len() == full { Ok(out) } else { Err(broken("Pachet stricat")) }
    }
}

impl<'a> Pack<'a> {
    pub fn read(zip: &'a [u8]) -> Res<Pack<'a>> {
        let mut pack = Pack { version: String::new(), minecraft: String::new(), loader: String::new(), index: Value::Null, zip: Zip::read(zip)? };
        pack.index = serde_json::from_slice(&pack.zip.data("modrinth.index.json")?)?;
        let word = |v: &Value| v.as_str().filter(|s| !s.is_empty() && s.bytes().all(|c| c.is_ascii_alphanumeric() || b"._+-".contains(&c)) && !s.contains("..")).map(str::to_string).ok_or_else(|| broken("Pachet necunoscut"));
        pack.version = word(&pack.index["versionId"])?;
        pack.minecraft = word(&pack.index["dependencies"]["minecraft"])?;
        pack.loader = word(&pack.index["dependencies"]["fabric-loader"])?;
        Ok(pack)
    }

    fn overrides(&self) -> impl Iterator<Item = (&str, &str)> {
        self.zip.entries.iter().filter_map(|(n, _)| Some((n.as_str(), n.strip_prefix("overrides/").or_else(|| n.strip_prefix("client-overrides/"))?)))
    }

    /// Numele fisierelor .jar din pachet.
    pub fn mods(&self) -> Vec<String> {
        let files = self.index["files"].as_array().into_iter().flatten().filter_map(|f| f["path"].as_str());
        files.chain(self.overrides().map(|(_, r)| r)).filter_map(|p| p.strip_prefix("mods/")).filter(|p| p.ends_with(".jar")).map(str::to_string).collect()
    }

    /// Pune modurile pachetului si scoate ce a pus o versiune mai veche. Modurile adaugate de jucator raman.
    pub fn sync(&self, game: &Path, state: &Path, c: &Ctx) -> Res<()> {
        let (mut jobs, mut keep) = (Vec::new(), Map::new());
        for f in self.index["files"].as_array().into_iter().flatten() {
            if f["env"]["client"] == "unsupported" {
                continue;
            }
            let (Some(rel), Some(url), Some(sha)) = (f["path"].as_str(), f["downloads"][0].as_str(), f["hashes"]["sha512"].as_str()) else { return Err(broken("Pachet necunoscut")) };
            let j = Job::new(url, inside(game, rel)?, f["fileSize"].as_u64(), Hash::Sha512(sha.into())).checked();
            jobs.push(j);
            keep.insert(rel.into(), sha.into());
        }
        net::download("mods", jobs, c)?;
        for (name, rel) in self.overrides() {
            c.alive()?;
            let (to, jar) = (inside(game, rel)?, rel.starts_with("mods/"));
            if !jar && to.exists() {
                continue; // setarile jucatorului raman ale lui
            }
            let data = self.zip.data(name)?;
            let sha = hex(&Sha512::digest(&data));
            if !(to.exists() && Hash::Sha512(sha.clone()).matches(&to)) {
                write(&to, &data)?;
            }
            if jar {
                keep.insert(rel.into(), sha.into());
            }
        }
        if let Some(old) = read_json(state)["files"].as_object() {
            for rel in old.keys().filter(|r| !keep.contains_key(*r)) {
                if let Ok(p) = inside(game, rel) {
                    let _ = fs::remove_file(p);
                }
            }
        }
        write(state, json!({ "version": self.version, "files": keep }).to_string().as_bytes())
    }
}

pub fn read_json(p: &Path) -> Value {
    fs::read(p).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or(Value::Null)
}

/// Scrie intai alaturi, apoi schimba numele, ca un fisier sa nu ramana pe jumatate.
pub fn write(to: &Path, data: &[u8]) -> Res<()> {
    if let Some(d) = to.parent() {
        fs::create_dir_all(d)?;
    }
    let mut part = to.to_path_buf().into_os_string();
    part.push(".part");
    fs::write(&part, data)?;
    Ok(fs::rename(&part, to)?)
}

/// Cale din pachet -> cale in folderul jocului. Nimic in afara lui si doar in folderele cunoscute.
pub fn inside(root: &Path, rel: &str) -> Res<PathBuf> {
    let p: Vec<&str> = rel.split('/').collect();
    let bad = p.len() < 2 || !["mods", "config", "resourcepacks", "shaderpacks"].contains(&p[0]) || rel.contains(['\\', ':', '\0']) || p.iter().any(|x| x.is_empty() || *x == "." || *x == "..");
    if bad { Err(broken(format!("Cale nepermisa: {rel}"))) } else { Ok(p.iter().fold(root.to_path_buf(), |a, x| a.join(x))) }
}

pub fn newer(a: &str, b: &str) -> bool {
    let n = |s: &str| s.split('.').map(|x| x.parse().unwrap_or(0)).chain([0, 0, 0]).take(3).collect::<Vec<u32>>();
    n(a) > n(b)
}

pub struct Release {
    pub version: String,
    pub job: Option<Job>,
}

/// Ultima versiune publicata pe GitHub: (pachet, launcher).
/// Ce este pe GitHub: (pachetul de moduri, launcherul).
pub fn latest(repo: &str, pack: &Path, kit: &Path, c: &Ctx) -> Res<(Option<Release>, Option<Release>)> {
    let r = net::json(&format!("https://api.github.com/repos/{repo}/releases/latest"), None, 1, c)?;
    let find = |a: &str, b: &str, to: &Path| {
        r["assets"].as_array()?.iter().find_map(|x| {
            let v = x["name"].as_str()?.strip_prefix(a)?.strip_suffix(b)?;
            if v.is_empty() || !v.bytes().all(|c| c.is_ascii_digit() || c == b'.') {
                return None;
            }
            // Fara amprenta de la GitHub nu inlocuim nimic.
            let job = x["digest"].as_str().and_then(|d| d.strip_prefix("sha256:")).zip(x["browser_download_url"].as_str()).map(|(h, u)| Job::new(u, to.into(), x["size"].as_u64(), Hash::Sha256(h.into())));
            Some(Release { version: v.into(), job })
        })
    };
    Ok((find("MayaCraft-Client-", ".mrpack", pack), find("MayaCraft-Launcher-Setup-", ".exe", kit)))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::atomic::AtomicBool;

    /// Zip cu fisiere necomprimate, cat pentru un pachet de proba.
    fn zip(files: &[(&str, &str)]) -> Vec<u8> {
        let (mut z, mut dir) = (Vec::new(), Vec::new());
        let n = |v: usize, l: usize| [v.to_le_bytes(), [0; 8]].concat()[..l].to_vec();
        for (name, data) in files {
            let sizes = [n(0, 4), n(data.len(), 4), n(data.len(), 4), n(name.len(), 2), n(0, 2)].concat();
            dir.extend([b"PK\x01\x02".to_vec(), n(20, 2), n(20, 2), n(0, 8), sizes.clone(), n(0, 10), n(z.len(), 4), name.as_bytes().to_vec()].concat());
            z.extend([b"PK\x03\x04".to_vec(), n(20, 2), n(0, 8), sizes, name.as_bytes().to_vec(), data.as_bytes().to_vec()].concat());
        }
        let at = z.len();
        z.extend(&dir);
        z.extend([b"PK\x05\x06".to_vec(), n(0, 4), n(files.len(), 2), n(files.len(), 2), n(dir.len(), 4), n(at, 4), n(0, 2)].concat());
        z
    }
    fn index(v: &str) -> String {
        json!({"versionId": v, "files": [], "dependencies": {"minecraft": "26.4.1", "fabric-loader": "0.20.1"}}).to_string()
    }

    #[test]
    fn update_keeps_what_the_player_added() {
        let d = std::env::temp_dir().join(format!("maya-pack-{}", std::process::id()));
        let (game, state, stop) = (d.join("joc"), d.join("s.json"), AtomicBool::new(false));
        let c = Ctx { stop: &stop, full: false, step: &|_, _, _| {} };
        let (a, b) = (index("1.0.0"), index("1.0.1"));
        Pack::read(&zip(&[("modrinth.index.json", &a), ("overrides/mods/maya-1.jar", "unu"), ("overrides/config/x.json", "pachet")])).unwrap().sync(&game, &state, &c).unwrap();
        fs::write(game.join("mods/al-meu.jar"), "meu").unwrap();
        fs::write(game.join("config/x.json"), "schimbat").unwrap();
        let z = zip(&[("modrinth.index.json", &b), ("overrides/mods/maya-2.jar", "doi"), ("overrides/config/x.json", "pachet")]);
        let p = Pack::read(&z).unwrap();
        p.sync(&game, &state, &c).unwrap();
        assert!(!game.join("mods/maya-1.jar").exists() && game.join("mods/maya-2.jar").exists() && game.join("mods/al-meu.jar").exists());
        assert_eq!(fs::read_to_string(game.join("config/x.json")).unwrap(), "schimbat");
        assert_eq!((p.mods(), read_json(&state)["version"].as_str()), (vec!["maya-2.jar".to_string()], Some("1.0.1")));
        fs::remove_dir_all(d).unwrap();
    }

    #[test]
    fn bad_packs_are_refused() {
        for bad in ["../x", "mods/../../x", "mods", "/mods/x", "mods/C:x", "mods\\x", "altceva/x", "mods//x"] {
            assert!(inside(Path::new("r"), bad).is_err(), "{bad}");
        }
        let i = index("1.0.0");
        let z = zip(&[("modrinth.index.json", &i), ("overrides/mods/a.jar", "abc")]);
        for n in 0..z.len() {
            let _ = Pack::read(&z[..n]).and_then(|p| p.zip.data("overrides/mods/a.jar"));
        }
        assert!(Pack::read(b"nimic").is_err() && Pack::read(&zip(&[("modrinth.index.json", &index("../1"))])).is_err());
        assert!(net::allowed("https://cdn.modrinth.com/x").is_ok());
        for bad in ["http://cdn.modrinth.com/x", "https://cdn.modrinth.com.rau.ro/x", "https://cdn.modrinth.com@rau.ro/x", "https://rau.ro/cdn.modrinth.com"] {
            assert!(net::allowed(bad).is_err(), "{bad}");
        }
        assert!(newer("2.10.0", "2.9.9") && !newer("2.6.1", "2.6.1"));
    }
}
