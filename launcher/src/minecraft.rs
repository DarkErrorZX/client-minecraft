use crate::fail::{Fail, Res, broken};
use crate::net::{self, Ctx, Hash, Job};
use crate::pack::{read_json, write};
use serde_json::Value;
use std::collections::HashSet;
use std::fs::{self, File};
use std::path::{Component, Path, PathBuf};
use std::process::{Child, Command, Stdio};

const OS: &str = if cfg!(windows) { "windows" } else if cfg!(target_os = "macos") { "osx" } else { "linux" };
const MANIFEST: &str = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
const RUNTIMES: &str = "https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json";

fn platform() -> &'static str {
    match (OS, std::env::consts::ARCH) {
        ("windows", "x86_64") => "windows-x64",
        ("windows", "aarch64") => "windows-arm64",
        ("osx", "x86_64") => "mac-os",
        ("osx", _) => "mac-os-arm64",
        _ => "linux",
    }
}

#[cfg(windows)]
fn os_version() -> String {
    use windows_sys::Win32::System::SystemInformation::OSVERSIONINFOW;
    // SAFETY: structura este a noastra si are marimea completata, cum cere functia.
    unsafe {
        let mut v: OSVERSIONINFOW = std::mem::zeroed();
        v.dwOSVersionInfoSize = size_of::<OSVERSIONINFOW>() as u32;
        windows_sys::Wdk::System::SystemServices::RtlGetVersion(&mut v);
        format!("{}.{}.{}", v.dwMajorVersion, v.dwMinorVersion, v.dwBuildNumber)
    }
}
#[cfg(not(windows))]
fn os_version() -> String {
    "0".into()
}

fn in_range(v: &str, r: &Value) -> bool {
    let n = |s: &str| s.split('.').map(|x| x.parse().unwrap_or(0)).collect::<Vec<u32>>();
    r["min"].as_str().is_none_or(|m| n(v) >= n(m)) && r["max"].as_str().is_none_or(|m| n(v) < n(m))
}

/// Regulile Mojang: ultima care se potriveste hotaraste. Nu folosim nicio functie optionala (demo, rezolutie).
fn allows(rules: &Value) -> bool {
    let Some(rules) = rules.as_array() else { return true };
    let mut ok = false;
    for r in rules {
        let o = &r["os"];
        let miss = o["name"].as_str().is_some_and(|n| n != OS)
            || o["arch"].as_str().is_some_and(|a| a != if cfg!(target_arch = "aarch64") { "arm64" } else { "x64" })
            || (o["versionRange"].is_object() && !in_range(&os_version(), &o["versionRange"]))
            || r["features"].as_object().is_some_and(|f| f.values().any(|v| v == true));
        if !miss {
            ok = r["action"] == "allow";
        }
    }
    ok
}
fn args(list: &Value) -> Vec<String> {
    let mut out = Vec::new();
    for a in list.as_array().into_iter().flatten() {
        let v = if a.is_string() { a } else if allows(&a["rules"]) { &a["value"] } else { continue };
        out.extend(v.as_str().map(str::to_string));
        out.extend(v.as_array().into_iter().flatten().filter_map(|x| x.as_str().map(str::to_string)));
    }
    out
}

/// Cale relativa care ramane in folder.
fn safe(root: &Path, rel: &str) -> Res<PathBuf> {
    let p = Path::new(rel);
    if rel.is_empty() || rel.contains(['\\', ':']) || !p.components().all(|c| matches!(c, Component::Normal(_))) {
        return Err(broken(format!("Cale nepermisa: {rel}")));
    }
    Ok(p.components().fold(root.to_path_buf(), |a, c| a.join(c)))
}
fn maven(name: &str) -> Option<String> {
    let s: Vec<&str> = name.split(':').collect();
    let (g, a, v) = (s.first()?, s.get(1)?, s.get(2)?);
    Some(format!("{}/{a}/{v}/{a}-{v}{}.jar", g.replace('.', "/"), s.get(3).map(|c| format!("-{c}")).unwrap_or_default()))
}
fn text<'a>(v: &'a Value, k: &str) -> Res<&'a str> {
    v[k].as_str().ok_or_else(|| broken(format!("Lipseste {k}")))
}
fn job(v: &Value, to: PathBuf) -> Res<Job> {
    Ok(Job::new(text(v, "url")?, to, v["size"].as_u64(), Hash::Sha1(text(v, "sha1")?.into())).checked())
}

/// Din cache; daca lipseste, se descarca si se pastreaza. Asa jocul porneste si fara internet.
fn cached(file: PathBuf, fresh: bool, get: impl FnOnce() -> Res<Value>) -> Res<Value> {
    if !fresh {
        let v = read_json(&file);
        if !v.is_null() {
            return Ok(v);
        }
    }
    let v = get()?;
    write(&file, v.to_string().as_bytes())?;
    Ok(v)
}

/// Fabric nu trimite amprenta incarcatorului in profil. Pentru versiunea din pachet o stim de aici.
const LOADER: (&str, &str) = ("net.fabricmc:fabric-loader:0.20.1", "3a9ac4c7ff484c0cd962d54f685dd5384f4120b5acb9c377b92d20c08242ad0480a1fa7ddfa7d2a1ba2b4c2d297465e954a900bee8ace57caadc55a17a5657e0");

/// Pune amprentele care lipsesc. true = profilul s-a schimbat.
fn stamp(profile: &mut Value, get: impl Fn(&str) -> Res<String>) -> Res<bool> {
    let mut changed = false;
    for l in profile["libraries"].as_array_mut().into_iter().flatten().filter(|l| !l["sha1"].is_string() && !l["sha512"].is_string()) {
        let name = text(l, "name")?;
        let hash = if name == LOADER.0 {
            LOADER.1.into()
        } else {
            get(&format!("{}/{}.sha512", text(l, "url")?.trim_end_matches('/'), maven(name).ok_or_else(|| broken(name))?))?
        };
        l["sha512"] = hash.into();
        changed = true;
    }
    Ok(changed)
}

pub fn fabric(dir: &Path, mc: &str, loader: &str, c: &Ctx) -> Res<Value> {
    let file = dir.join("versions").join(format!("fabric-{loader}-{mc}.json"));
    let mut v = cached(file.clone(), c.full, || net::json(&format!("https://meta.fabricmc.net/v2/versions/loader/{mc}/{loader}/profile/json"), None, 3, c))?;
    safe(dir, text(&v, "id")?)?;
    if stamp(&mut v, |url| net::sha512(url, c))? {
        write(&file, v.to_string().as_bytes())?;
    }
    Ok(v)
}

pub struct Install {
    pub java: PathBuf,
    argv: Vec<String>,
}

/// Descarca Minecraft, Fabric si Java si pregateste optiunile de pornire.
pub fn install(dir: &Path, game: &Path, mc: &str, loader: &str, gb: u32, c: &Ctx) -> Res<Install> {
    (c.step)("version", 0, 0);
    let vanilla = cached(dir.join("versions").join(format!("{mc}.json")), c.full, || {
        let all = net::json(MANIFEST, None, 3, c)?;
        let v = all["versions"].as_array().into_iter().flatten().find(|v| v["id"] == mc).ok_or_else(|| broken(format!("Nu exista Minecraft {mc}")))?;
        net::json(text(v, "url")?, v["sha1"].as_str(), 3, c)
    })?;
    let fab = fabric(dir, mc, loader, c)?;

    let (mut jobs, mut have, mut classpath) = (Vec::new(), HashSet::new(), Vec::new());
    let mut lib = |name: &str, path: PathBuf, j: Job| {
        let s: Vec<&str> = name.split(':').collect();
        // Fabric are intaietate cand aduce alta versiune a aceleiasi biblioteci.
        if have.insert((s[0].to_string(), s.get(1).unwrap_or(&"").to_string(), s.get(3).unwrap_or(&"").to_string())) {
            classpath.push(path.to_string_lossy().into_owned());
            jobs.push(j);
        }
    };
    let libs = dir.join("libraries");
    for l in fab["libraries"].as_array().into_iter().flatten() {
        let name = text(l, "name")?;
        let rel = maven(name).ok_or_else(|| broken(name))?;
        let to = safe(&libs, &rel)?;
        let hash = match l["sha512"].as_str() {
            Some(h) => Hash::Sha512(h.into()),
            None => Hash::Sha1(text(l, "sha1")?.into()),
        };
        lib(name, to.clone(), Job::new(format!("{}/{rel}", text(l, "url")?.trim_end_matches('/')), to, l["size"].as_u64(), hash).checked());
    }
    for l in vanilla["libraries"].as_array().into_iter().flatten() {
        let a = &l["downloads"]["artifact"];
        if a.is_object() && allows(&l["rules"]) {
            let to = safe(&libs, text(a, "path")?)?;
            lib(text(l, "name")?, to.clone(), job(a, to)?);
        }
    }
    let client = dir.join("versions").join(format!("{mc}.jar"));
    classpath.push(client.to_string_lossy().into_owned());
    jobs.push(job(&vanilla["downloads"]["client"], client)?);
    let log = &vanilla["logging"]["client"];
    let mut log_arg = None;
    if log.is_object() {
        let to = safe(&dir.join("assets").join("log_configs"), text(&log["file"], "id")?)?;
        log_arg = Some(text(log, "argument")?.replace("${path}", &to.to_string_lossy()));
        jobs.push(job(&log["file"], to)?);
    }
    net::download("game", jobs, c)?;

    let ai = &vanilla["assetIndex"];
    let index = cached(safe(&dir.join("assets").join("indexes"), &format!("{}.json", text(ai, "id")?))?, c.full, || net::json(text(ai, "url")?, ai["sha1"].as_str(), 3, c))?;
    let mut jobs = Vec::new();
    for o in index["objects"].as_object().into_iter().flat_map(|m| m.values()) {
        let h = text(o, "hash")?;
        if h.len() != 40 || !h.bytes().all(|b| b.is_ascii_hexdigit()) {
            return Err(broken("Index stricat"));
        }
        jobs.push(Job::new(format!("https://resources.download.minecraft.net/{}/{h}", &h[..2]), dir.join("assets").join("objects").join(&h[..2]).join(h), o["size"].as_u64(), Hash::Sha1(h.into())));
    }
    drop(index);
    net::download("assets", jobs, c)?;
    let java = java(dir, text(&vanilla["javaVersion"], "component")?, c)?;

    let natives = dir.join("natives");
    for n in ["java", "jna", "lwjgl", "netty"] {
        fs::create_dir_all(natives.join(n))?;
    }
    fs::create_dir_all(game)?;
    let vars = [
        ("${version_name}", text(&fab, "id")?.to_string()), ("${version_type}", "release".into()), ("${game_directory}", game.to_string_lossy().into()),
        ("${assets_root}", dir.join("assets").to_string_lossy().into()), ("${assets_index_name}", text(ai, "id")?.into()), ("${natives_directory}", natives.to_string_lossy().into()),
        ("${launcher_name}", "MayaCraft".into()), ("${launcher_version}", env!("CARGO_PKG_VERSION").into()), ("${classpath}", classpath.join(if cfg!(windows) { ";" } else { ":" })),
    ];
    let fill = |a: String| vars.iter().fold(a, |a, (k, v)| if a.contains(k) { a.replace(k, v) } else { a });
    let mut argv = vec![format!("-Xmx{gb}G")];
    argv.extend(args(&vanilla["arguments"]["default-user-jvm"]).into_iter().filter(|a| !["ErgoHeapSizeLimit", "MaxRAMPercentage", "AlwaysPreTouch"].iter().any(|x| a.contains(x))));
    argv.extend(log_arg);
    argv.extend(args(&vanilla["arguments"]["jvm"]).into_iter().chain(args(&fab["arguments"]["jvm"])).map(fill));
    argv.push(text(&fab, "mainClass")?.into());
    argv.extend(args(&vanilla["arguments"]["game"]).into_iter().chain(args(&fab["arguments"]["game"])).map(fill));
    Ok(Install { java, argv })
}

fn java(dir: &Path, component: &str, c: &Ctx) -> Res<PathBuf> {
    let root = safe(&dir.join("runtime"), component)?;
    let files = cached(root.with_extension("json"), c.full, || {
        let all = net::json(RUNTIMES, None, 3, c)?;
        let m = &all[platform()][component][0]["manifest"];
        if m.is_null() {
            return Err(Fail("PLATFORM", platform().into()));
        }
        Ok(net::json(text(m, "url")?, m["sha1"].as_str(), 3, c)?["files"].take())
    })?;
    let files = files.as_object().ok_or_else(|| broken("Java"))?;
    let mut jobs = Vec::new();
    for (rel, f) in files {
        let to = safe(&root, rel)?;
        match f["type"].as_str() {
            Some("directory") => fs::create_dir_all(to)?,
            Some("file") => {
                let mut j = job(&f["downloads"]["raw"], to)?;
                j.exec = f["executable"] == true;
                jobs.push(j);
            }
            _ => {}
        }
    }
    net::download("java", jobs, c)?;
    #[cfg(unix)]
    for (rel, f) in files.iter().filter(|(_, f)| f["type"] == "link") {
        let (to, target) = (safe(&root, rel)?, text(f, "target")?);
        if target.starts_with('/') || target.matches("..").count() >= rel.matches('/').count() + 1 {
            return Err(broken(format!("Legatura nepermisa: {target}")));
        }
        if fs::symlink_metadata(&to).is_err() {
            fs::create_dir_all(to.parent().unwrap())?;
            std::os::unix::fs::symlink(target, to)?;
        }
    }
    Ok(match OS {
        "windows" => root.join("bin").join("javaw.exe"),
        "osx" => root.join("jre.bundle/Contents/Home/bin/java"),
        _ => root.join("bin/java"),
    })
}

pub struct Player<'a> {
    pub name: &'a str,
    pub id: &'a str,
    pub token: &'a str,
}

/// Unde ajunge jucatorul imediat dupa pornire.
#[derive(Clone, PartialEq, Default, Debug)]
pub enum Goal {
    #[default]
    Menu,
    Server(String),
    /// Folderul lumii.
    World(String),
}

/// Porneste jocul separat de launcher. Iesirea merge intr-un fisier, ca sa se vada de ce a cazut.
pub fn launch(i: &Install, p: &Player, client_id: &str, goal: &Goal, game: &Path, log: &Path) -> Res<Child> {
    let vars = [("${auth_player_name}", p.name), ("${auth_uuid}", p.id), ("${auth_access_token}", p.token), ("${auth_xuid}", ""), ("${clientid}", client_id)];
    let out = File::create(log)?;
    let mut c = Command::new(&i.java);
    c.args(i.argv.iter().map(|a| vars.iter().find(|v| v.0 == a).map_or(a.as_str(), |v| v.1)));
    match goal {
        Goal::Menu => {}
        Goal::Server(a) => drop(c.args(["--quickPlayMultiplayer", a])),
        Goal::World(w) => drop(c.args(["--quickPlaySingleplayer", w])),
    }
    // Optiuni Java puse in sistem de alt program: ar putea incarca orice cod in joc, langa contul jucatorului.
    for k in ["JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS", "CLASSPATH"] {
        c.env_remove(k);
    }
    c.current_dir(game).stdin(Stdio::null()).stdout(out.try_clone()?).stderr(out);
    #[cfg(unix)]
    std::os::unix::process::CommandExt::process_group(&mut c, 0);
    Ok(c.spawn()?)
}

/// Cand Java cade, scrie in folderul jocului toata linia de pornire, cu tot cu jeton. Oamenii trimit fisierele astea altora.
pub fn clean_crashes(game: &Path) {
    for f in fs::read_dir(game).into_iter().flatten().flatten() {
        let name = f.file_name().to_string_lossy().into_owned();
        if name.starts_with("hs_err_pid") && name.ends_with(".log")
            && let Ok(b) = fs::read(f.path())
            && let Some(clean) = without_token(&String::from_utf8_lossy(&b))
        {
            let _ = write(&f.path(), clean.as_bytes());
        }
    }
}
fn without_token(s: &str) -> Option<String> {
    const KEY: &str = "--accessToken ";
    const GONE: &str = "[sters]";
    let mut parts = s.split(KEY);
    let mut out = parts.next()?.to_string();
    let mut changed = false;
    for p in parts {
        let end = p.find(char::is_whitespace).unwrap_or(p.len());
        changed |= &p[..end] != GONE;
        out += &format!("{KEY}{GONE}{}", &p[end..]);
    }
    changed.then_some(out)
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn crash_files_lose_the_token() {
        let s = "java_command: X --username Ana --accessToken eyJ.abc-1 --version 1\nCommand Line: --accessToken eyJ.abc-1\n";
        let c = without_token(s).unwrap();
        assert!(!c.contains("eyJ") && c.contains("--username Ana") && c.contains(" --version 1\n"));
        assert!(without_token(&c).is_none() && without_token("nimic").is_none());
    }
    #[test]
    fn every_library_gets_a_hash() {
        let url = "https://maven.fabricmc.net/";
        let mut v = json!({"libraries": [{"name": LOADER.0, "url": url}, {"name": "a.b:c:1", "url": url}, {"name": "d:e:1", "url": url, "sha1": "x"}]});
        assert!(stamp(&mut v, |u| { assert_eq!(u, "https://maven.fabricmc.net/a/b/c/1/c-1.jar.sha512"); Ok("h".into()) }).unwrap());
        assert_eq!((v["libraries"][0]["sha512"].as_str(), v["libraries"][1]["sha512"].as_str()), (Some(LOADER.1), Some("h")));
        assert!(!stamp(&mut v, |_| unreachable!()).unwrap());
    }

    /// Instalarea adevarata, de pe serverele Mojang. Se cere anume: MAYA_DIR=... cargo test -- --ignored
    #[test]
    #[ignore]
    fn installs_and_starts() {
        let d = PathBuf::from(std::env::var_os("MAYA_DIR").unwrap());
        let stop = std::sync::atomic::AtomicBool::new(false);
        let c = Ctx { stop: &stop, full: false, step: &|_, _, _| {} };
        let i = install(&d.join("minecraft"), &d.join("joc"), "26.4.1", "0.20.1", 3, &c).unwrap();
        crate::pack::Pack::read(crate::app::PACK).unwrap().sync(&d.join("joc"), &d.join("pachet.json"), &c).unwrap();
        let id = "0".repeat(32);
        let p = launch(&i, &Player { name: "Proba", id: &id, token: "0" }, "", &Goal::Menu, &d.join("joc"), &d.join("joc.txt")).unwrap();
        fs::write(d.join("pid"), p.id().to_string()).unwrap();
    }

    #[test]
    fn rules() {
        assert!(allows(&Value::Null));
        assert!(allows(&json!([{"action": "allow", "os": {"name": OS}}])));
        assert!(!allows(&json!([{"action": "allow", "os": {"name": "alt"}}])));
        assert!(!allows(&json!([{"action": "allow", "features": {"is_demo_user": true}}])));
        assert!(in_range("10.0.22631", &json!({"min": "10.0.17134"})) && !in_range("10.0.22631", &json!({"max": "10.0.17134"})));
    }

    #[test]
    fn paths_stay_inside() {
        let r = Path::new("x");
        assert_eq!(safe(r, "a/b.jar").unwrap(), r.join("a").join("b.jar"));
        for bad in ["../a", "a/../../b", "/etc/x", "C:/x", "a\\b", ""] {
            assert!(safe(r, bad).is_err(), "{bad}");
        }
        assert_eq!(maven("org.ow2.asm:asm:9.1:nat").unwrap(), "org/ow2/asm/asm/9.1/asm-9.1-nat.jar");
    }
}
