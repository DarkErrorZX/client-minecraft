use std::{env, fs, path::Path};

/// Pune in program pachetul clientului: MAYACRAFT_PACK sau cel mai nou din ../dist.
fn main() {
    println!("cargo:rerun-if-changed=resurse.rc");
    println!("cargo:rerun-if-changed=../dist");
    println!("cargo:rerun-if-env-changed=MAYACRAFT_PACK");
    embed_resource::compile("resurse.rc", embed_resource::NONE).manifest_optional().unwrap();
    let version = |p: &Path| p.file_stem()?.to_str()?.strip_prefix("MayaCraft-Client-").map(|v| v.split('.').map(|n| n.parse::<u32>().unwrap_or(0)).collect::<Vec<_>>());
    let newest = || fs::read_dir("../dist").ok()?.flatten().map(|f| f.path()).filter(|p| p.extension().is_some_and(|e| e == "mrpack") && version(p).is_some()).max_by_key(|p| version(p));
    let pack = env::var_os("MAYACRAFT_PACK").map(Into::into).or_else(newest).expect("Fa intai pachetul clientului (tools/pack.py) in dist/");
    fs::copy(&pack, Path::new(&env::var_os("OUT_DIR").unwrap()).join("client.mrpack")).unwrap();
}
