use std::io::ErrorKind;

/// Cod (cheia `err.COD` din texte.txt) si detaliul care ajunge in jurnal.
#[derive(Debug, Clone)]
pub struct Fail(pub &'static str, pub String);
pub type Res<T> = Result<T, Fail>;

pub fn broken(s: impl Into<String>) -> Fail {
    Fail("BROKEN", s.into())
}
pub fn net(s: impl ToString) -> Fail {
    Fail("NET", s.to_string())
}
impl From<std::io::Error> for Fail {
    fn from(e: std::io::Error) -> Self {
        let code = match e.kind() {
            ErrorKind::StorageFull => "DISK",
            ErrorKind::PermissionDenied | ErrorKind::ResourceBusy => "LOCKED",
            _ if cfg!(windows) && matches!(e.raw_os_error(), Some(32 | 33)) => "LOCKED",
            _ => "OTHER",
        };
        Fail(code, e.to_string())
    }
}
impl From<serde_json::Error> for Fail {
    fn from(e: serde_json::Error) -> Self {
        broken(e.to_string())
    }
}
