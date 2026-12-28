use crate::fail::{Fail, Res, broken};
use crate::pack::{read_json, write};
use serde_json::{Value, json};
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};
use std::{env, fs};

const FILES: [&str; 2] = ["launcher_profiles.json", "launcher_profiles_microsoft_store.json"];

pub fn home() -> PathBuf {
    let dir = |k: &str| PathBuf::from(env::var_os(k).unwrap_or_default());
    if cfg!(windows) { dir("APPDATA").join(".minecraft") } else if cfg!(target_os = "macos") { dir("HOME").join("Library/Application Support/minecraft") } else { dir("HOME").join(".minecraft") }
}

fn iso() -> String {
    let s = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0, |d| d.as_secs()) as i64;
    let (z, t) = (s / 86400 + 719468, s % 86400);
    let doe = z % 146097;
    let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    format!("{:04}-{m:02}-{:02}T{:02}:{:02}:{:02}.000Z", yoe + z / 146097 * 400 + (m <= 2) as i64, doy - (153 * mp + 2) / 5 + 1, t / 3600, t / 60 % 60, t % 60)
}

/// Adauga profilul MayaCraft in Minecraft Launcher, fara sa atinga celelalte profiluri.
pub fn add_profile(dir: &Path, fabric: &Value, game: &Path, gb: u32) -> Res<()> {
    let files: Vec<PathBuf> = FILES.iter().map(|f| dir.join(f)).filter(|f| f.exists()).collect();
    if files.is_empty() {
        return Err(Fail("NOLAUNCHER", dir.display().to_string()));
    }
    let id = fabric["id"].as_str().ok_or_else(|| broken("Fabric"))?;
    write(&dir.join("versions").join(id).join(format!("{id}.json")), fabric.to_string().as_bytes())?;
    fs::create_dir_all(game)?;
    for f in files {
        let mut d = read_json(&f);
        if !d.is_object() {
            return Err(Fail("OTHER", format!("Nu pot citi {}", f.display())));
        }
        let backup = f.with_extension("json.mayacraft-backup");
        if !backup.exists() {
            fs::copy(&f, backup)?;
        }
        if !d["profiles"].is_object() {
            d["profiles"] = json!({});
        }
        let p = &mut d["profiles"]["mayacraft-client"];
        let created = p["created"].as_str().map_or_else(iso, str::to_string);
        *p = json!({"created": created, "lastUsed": iso(), "name": "MayaCraft", "type": "custom", "icon": "Grass", "lastVersionId": id,
            "gameDir": game.to_string_lossy(), "javaArgs": format!("-Xmx{gb}G -XX:+UseZGC -XX:+UseCompactObjectHeaders")});
        write(&f, serde_json::to_string_pretty(&d)?.as_bytes())?;
    }
    Ok(())
}

/// Porneste Minecraft Launcher. false = nu l-am gasit si trebuie deschis de mana.
pub fn start() -> bool {
    let run = |c: &Path, a: &[&str]| Command::new(c).args(a).stdin(Stdio::null()).stdout(Stdio::null()).stderr(Stdio::null()).spawn().is_ok();
    if cfg!(target_os = "macos") {
        return run(Path::new("open"), &["-a", "Minecraft"]);
    }
    if !cfg!(windows) {
        return run(Path::new("minecraft-launcher"), &[]);
    }
    let var = |k: &str| env::var_os(k).map(PathBuf::from);
    if let Some(p) = ["ProgramFiles(x86)", "ProgramFiles"].iter().filter_map(|k| var(k)).map(|p| p.join("Minecraft Launcher").join("MinecraftLauncher.exe")).find(|p| p.exists()) {
        return run(&p, &[]);
    }
    let store = var("LOCALAPPDATA").is_some_and(|p| p.join("Packages").join("Microsoft.4297127D64EC6_8wekyb3d8bbwe").exists());
    store && run(Path::new("explorer.exe"), &["shell:AppsFolder\\Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft"])
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn keeps_other_profiles() {
        let d = env::temp_dir().join(format!("maya-official-{}", std::process::id()));
        fs::create_dir_all(&d).unwrap();
        let fab = json!({"id": "fabric-loader-1-2"});
        assert_eq!(add_profile(&d, &fab, &d.join("joc"), 4).unwrap_err().0, "NOLAUNCHER");
        let f = d.join(FILES[0]);
        fs::write(&f, r#"{"profiles":{"alt":{"name":"Al meu"}},"settings":{"x":1},"version":3}"#).unwrap();
        add_profile(&d, &fab, &d.join("joc"), 4).unwrap();
        add_profile(&d, &fab, &d.join("joc"), 6).unwrap();
        let v = read_json(&f);
        assert_eq!((&v["profiles"]["alt"]["name"], &v["settings"]["x"]), (&json!("Al meu"), &json!(1)));
        assert_eq!(v["profiles"]["mayacraft-client"]["lastVersionId"], "fabric-loader-1-2");
        assert!(v["profiles"]["mayacraft-client"]["javaArgs"].as_str().unwrap().contains("-Xmx6G"));
        assert!(!fs::read_to_string(f.with_extension("json.mayacraft-backup")).unwrap().contains("mayacraft-client"));
        assert!(iso().starts_with("20") && iso().len() == 24);
        fs::remove_dir_all(d).unwrap();
    }
}
