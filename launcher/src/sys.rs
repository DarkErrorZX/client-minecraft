//! Ce difera intre Windows si restul: memorie, criptare, deschis pagini si alegerea fisierelor.
use std::path::{Path, PathBuf};

#[cfg(windows)]
mod imp {
    use super::*;
    use std::os::windows::ffi::{OsStrExt, OsStringExt};
    use std::ptr::{null, null_mut};
    use windows_sys::Win32::Foundation::LocalFree;
    use windows_sys::Win32::Security::Cryptography::{CRYPT_INTEGER_BLOB, CryptProtectData, CryptUnprotectData};
    use windows_sys::Win32::System::SystemInformation::{GlobalMemoryStatusEx, MEMORYSTATUSEX};
    use windows_sys::Win32::UI::Controls::Dialogs::{GetOpenFileNameW, OFN_FILEMUSTEXIST, OFN_NOCHANGEDIR, OPENFILENAMEW};
    use windows_sys::Win32::UI::Shell::ShellExecuteW;
    use windows_sys::Win32::UI::WindowsAndMessaging::SW_SHOWNORMAL;

    fn wide(s: impl AsRef<std::ffi::OsStr>) -> Vec<u16> {
        s.as_ref().encode_wide().chain([0]).collect()
    }
    pub fn memory() -> u64 {
        // SAFETY: structura este a noastra si are marimea completata.
        unsafe {
            let mut m: MEMORYSTATUSEX = std::mem::zeroed();
            m.dwLength = size_of::<MEMORYSTATUSEX>() as u32;
            GlobalMemoryStatusEx(&mut m);
            m.ullTotalPhys
        }
    }
    pub fn open(what: &str) {
        let (v, w) = (wide("open"), wide(what));
        // SAFETY: siruri terminate cu zero care traiesc pana dupa apel.
        unsafe { ShellExecuteW(null_mut(), v.as_ptr(), w.as_ptr(), null(), null(), SW_SHOWNORMAL) };
    }
    /// Cripteaza sau decripteaza cu cheia utilizatorului Windows.
    fn dpapi(data: &[u8], lock: bool) -> Option<Vec<u8>> {
        let i = CRYPT_INTEGER_BLOB { cbData: data.len() as u32, pbData: data.as_ptr() as *mut u8 };
        let mut o = CRYPT_INTEGER_BLOB { cbData: 0, pbData: null_mut() };
        // SAFETY: intrarea traieste pe durata apelului; iesirea o copiem si o eliberam o singura data.
        unsafe {
            let ok = if lock { CryptProtectData(&i, null(), null(), null(), null(), 1, &mut o) } else { CryptUnprotectData(&i, null_mut(), null(), null(), null(), 1, &mut o) };
            if ok == 0 || o.pbData.is_null() {
                return None;
            }
            let v = std::slice::from_raw_parts(o.pbData, o.cbData as usize).to_vec();
            LocalFree(o.pbData as _);
            Some(v)
        }
    }
    pub fn lock(d: &[u8]) -> Option<Vec<u8>> {
        dpapi(d, true)
    }
    pub fn unlock(d: &[u8]) -> Option<Vec<u8>> {
        dpapi(d, false)
    }
    pub fn pick_jar() -> Option<PathBuf> {
        let (filter, mut buf) = (wide("Fabric mod (*.jar)\0*.jar\0"), vec![0u16; 4096]);
        // SAFETY: tampoanele traiesc pana dupa apel, iar marimile sunt cele reale.
        unsafe {
            let mut o: OPENFILENAMEW = std::mem::zeroed();
            o.lStructSize = size_of::<OPENFILENAMEW>() as u32;
            o.lpstrFilter = filter.as_ptr();
            o.lpstrFile = buf.as_mut_ptr();
            o.nMaxFile = buf.len() as u32;
            o.Flags = OFN_FILEMUSTEXIST | OFN_NOCHANGEDIR;
            (GetOpenFileNameW(&mut o) != 0).then(|| std::ffi::OsString::from_wide(&buf[..buf.iter().position(|c| *c == 0).unwrap_or(0)]).into())
        }
    }
    /// Bibliotecile se incarca doar din Windows, nu din folderul in care a fost descarcat programul.
    pub fn harden() {
        use windows_sys::Win32::System::LibraryLoader::{LOAD_LIBRARY_SEARCH_SYSTEM32, SetDefaultDllDirectories};
        // SAFETY: functie fara pointeri.
        unsafe { SetDefaultDllDirectories(LOAD_LIBRARY_SEARCH_SYSTEM32) };
    }
    pub fn raise() {
        use windows_sys::Win32::UI::WindowsAndMessaging::{FindWindowW, SW_RESTORE, SetForegroundWindow, ShowWindow};
        let t = wide(crate::TITLE);
        // SAFETY: titlul traieste pana dupa apel, iar fereastra gasita se verifica.
        unsafe {
            let w = FindWindowW(null(), t.as_ptr());
            if !w.is_null() {
                ShowWindow(w, SW_RESTORE);
                SetForegroundWindow(w);
            }
        }
    }
    /// Instalat din Microsoft Store: actualizarile vin de acolo.
    pub fn from_store() -> bool {
        use windows_sys::Win32::Foundation::APPMODEL_ERROR_NO_PACKAGE;
        // SAFETY: cerem doar lungimea, fara tampon.
        unsafe { windows_sys::Win32::Storage::Packaging::Appx::GetCurrentPackageFullName(&mut 0, null_mut()) != APPMODEL_ERROR_NO_PACKAGE }
    }
    /// Pentru programele din Store, Windows ascunde ce se scrie in APPDATA si il sterge la dezinstalare, cu tot cu lumi.
    pub fn data_dir() -> PathBuf {
        PathBuf::from(std::env::var_os(if from_store() { "USERPROFILE" } else { "APPDATA" }).unwrap_or_default()).join("MayaCraft Launcher")
    }
    /// Ora de pe ceasul calculatorului.
    pub fn hour() -> u32 {
        // SAFETY: structura goala, umpluta de Windows.
        unsafe {
            let mut t = std::mem::zeroed();
            windows_sys::Win32::System::SystemInformation::GetLocalTime(&mut t);
            t.wHour as u32
        }
    }
    pub fn romanian() -> bool {
        // SAFETY: functie fara argumente.
        unsafe { windows_sys::Win32::Globalization::GetUserDefaultUILanguage() & 0x3ff == 0x18 }
    }
}

#[cfg(not(windows))]
mod imp {
    use super::*;
    pub fn memory() -> u64 {
        std::fs::read_to_string("/proc/meminfo").ok().and_then(|s| s.split_whitespace().nth(1)?.parse::<u64>().ok()).unwrap_or(8 << 20) << 10
    }
    pub fn open(what: &str) {
        let _ = std::process::Command::new(if cfg!(target_os = "macos") { "open" } else { "xdg-open" }).arg(what).spawn();
    }
    /// Fara criptare de la sistem nu pastram contul pe disc.
    pub fn lock(d: &[u8]) -> Option<Vec<u8>> {
        cfg!(feature = "proba").then(|| d.to_vec())
    }
    pub fn unlock(d: &[u8]) -> Option<Vec<u8>> {
        lock(d)
    }
    pub fn pick_jar() -> Option<PathBuf> {
        None
    }
    pub fn harden() {}
    pub fn raise() {}
    pub fn from_store() -> bool {
        false
    }
    pub fn data_dir() -> PathBuf {
        std::env::var_os("MAYACRAFT_HOME").map_or_else(|| PathBuf::from(std::env::var_os("HOME").unwrap_or_default()).join(".mayacraft-launcher"), PathBuf::from)
    }
    pub fn hour() -> u32 {
        (std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0, |d| d.as_secs()) / 3600 % 24) as u32
    }
    pub fn romanian() -> bool {
        std::env::var("LANG").is_ok_and(|l| l.starts_with("ro"))
    }
}
pub use imp::*;

/// Porneste kitul fara ferestre: asteapta sa se inchida launcherul, il inlocuieste si il porneste la loc.
pub fn install(kit: &Path) -> std::io::Result<()> {
    let mut c = std::process::Command::new(kit);
    c.args(["/S", "/PORNESTE"]);
    if let Some(d) = kit.parent() {
        c.current_dir(d);
    }
    c.spawn().map(drop)
}
pub fn open_dir(p: &Path) {
    let _ = std::fs::create_dir_all(p);
    open(&p.to_string_lossy());
}

#[cfg(all(test, windows))]
mod tests {
    #[test]
    fn account_is_encrypted_by_windows() {
        let b = super::lock(b"jeton secret").unwrap();
        assert!(!b.windows(5).any(|w| w == b"jeton"));
        assert_eq!(super::unlock(&b).unwrap(), b"jeton secret");
        assert!(super::unlock(b"stricat").is_none());
        assert!(super::memory() > 1 << 30);
    }
}
