use crate::fail::{Fail, Res};
use crate::net::{agent, hex};
use serde_json::{Value, json};
use sha2::{Digest, Sha256};
use std::io::{BufRead, BufReader, Read, Write};
use std::net::TcpListener;
use std::sync::atomic::{AtomicBool, Ordering::Relaxed};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

const SCOPE: &str = "XboxLive.signin offline_access";

/// Contul Microsoft. Parola se scrie doar pe pagina Microsoft, in browser; aici ajunge doar un jeton.
pub struct Auth {
    pub client: String,
    ms: String,
    xbl: String,
    xsts: String,
    mc: String,
}

#[derive(Clone)]
pub struct Account {
    pub name: String,
    pub id: String,
    pub token: String,
    pub refresh: String,
    pub until: u64,
}
impl Account {
    pub fn to_json(&self) -> String {
        json!({"name": self.name, "id": self.id, "token": self.token, "refresh": self.refresh, "until": self.until}).to_string()
    }
    pub fn from_json(b: &[u8]) -> Option<Account> {
        let v: Value = serde_json::from_slice(b).ok()?;
        let s = |k: &str| Some(v[k].as_str()?.to_string());
        Some(Account { name: s("name")?, id: s("id")?, token: s("token")?, refresh: s("refresh")?, until: v["until"].as_u64()? })
    }
}

fn now() -> u64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_secs())
}
fn enc(s: &str) -> String {
    s.bytes().map(|b| if b.is_ascii_alphanumeric() || b"-_.~".contains(&b) { (b as char).to_string() } else { format!("%{b:02X}") }).collect()
}
fn dec(s: &str) -> String {
    let (b, mut out, mut i) = (s.as_bytes(), Vec::new(), 0);
    while i < b.len() {
        match (b[i], s.get(i + 1..i + 3).and_then(|h| u8::from_str_radix(h, 16).ok())) {
            (b'%', Some(x)) => {
                out.push(x);
                i += 2;
            }
            (c, _) => out.push(if c == b'+' { b' ' } else { c }),
        }
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}
fn form(p: &[(&str, &str)]) -> String {
    p.iter().map(|(k, v)| format!("{k}={}", enc(v))).collect::<Vec<_>>().join("&")
}
fn base64url(d: &[u8]) -> String {
    const A: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    let mut o = String::new();
    for c in d.chunks(3) {
        let n = c.iter().fold(0u32, |a, b| a << 8 | *b as u32) << (8 * (3 - c.len()));
        (0..=c.len()).for_each(|i| o.push(A[(n >> (18 - 6 * i) & 63) as usize] as char));
    }
    o
}
/// Octeti aleatori de la sistem, prin generatorul folosit si de TLS.
fn secret() -> String {
    let mut b = [0u8; 32];
    getrandom::fill(&mut b).expect("generatorul sistemului");
    hex(&b)
}
fn fail(c: &'static str, d: impl ToString) -> Fail {
    Fail(c, d.to_string())
}

impl Auth {
    pub fn new(client: &str) -> Auth {
        Auth {
            client: client.into(),
            ms: "https://login.microsoftonline.com/consumers/oauth2/v2.0".into(),
            xbl: "https://user.auth.xboxlive.com/user/authenticate".into(),
            xsts: "https://xsts.auth.xboxlive.com/xsts/authorize".into(),
            mc: "https://api.minecraftservices.com".into(),
        }
    }

    /// Cererile de aici nu urmeaza redirectionari: jetoanele merg doar la adresele de mai sus.
    fn done(r: Result<ureq::http::Response<ureq::Body>, ureq::Error>) -> Res<(u16, Value)> {
        let mut r = r.map_err(|e| fail("NET", e))?;
        let s = r.status().as_u16();
        if s == 429 || s >= 500 {
            return Err(fail("BUSY", s));
        }
        let b = r.body_mut().with_config().limit(1 << 20).read_to_vec().map_err(|e| fail("NET", e))?;
        Ok((s, serde_json::from_slice(&b).unwrap_or(Value::Null)))
    }
    fn post(url: &str, v: &Value) -> Res<(u16, Value)> {
        Self::done(agent().post(url).config().max_redirects(0).max_redirects_will_error(false).build().header("Accept", "application/json").header("Content-Type", "application/json").send(v.to_string()))
    }
    fn get(url: &str, token: &str) -> Res<(u16, Value)> {
        Self::done(agent().get(url).config().max_redirects(0).max_redirects_will_error(false).build().header("Accept", "application/json").header("Authorization", format!("Bearer {token}")).call())
    }

    /// Deschide pagina Microsoft in browser si asteapta raspunsul pe un port local.
    pub fn login(&self, open: impl Fn(&str), page: impl Fn(bool) -> String, stop: &AtomicBool) -> Res<Account> {
        let (verifier, state) = (secret(), secret());
        let l = TcpListener::bind("127.0.0.1:0")?;
        l.set_nonblocking(true)?;
        let redirect = format!("http://localhost:{}", l.local_addr()?.port());
        let challenge = base64url(&Sha256::digest(&verifier));
        open(&format!("{}/authorize?{}", self.ms, form(&[("client_id", &self.client), ("response_type", "code"), ("redirect_uri", &redirect), ("scope", SCOPE), ("state", &state), ("prompt", "select_account"), ("code_challenge", &challenge), ("code_challenge_method", "S256")])));
        let start = Instant::now();
        let code = loop {
            if stop.load(Relaxed) || start.elapsed() > Duration::from_secs(600) {
                return Err(fail("CANCEL", ""));
            }
            let Ok((mut s, _)) = l.accept() else {
                std::thread::sleep(Duration::from_millis(150));
                continue;
            };
            let _ = s.set_nonblocking(false);
            let _ = s.set_read_timeout(Some(Duration::from_secs(3)));
            let mut line = String::new();
            let _ = BufReader::new((&s).take(8192)).read_line(&mut line);
            let q: Vec<(String, String)> = line.strip_prefix("GET /?").and_then(|r| r.split(' ').next()).unwrap_or("").split('&').filter_map(|p| p.split_once('=')).map(|(k, v)| (dec(k), dec(v))).collect();
            let get = |k: &str| q.iter().find(|p| p.0 == k).map(|p| p.1.clone());
            if get("state").as_deref() != Some(&state) {
                let _ = s.write_all(b"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
                continue;
            }
            let code = get("code");
            let html = page(code.is_some());
            let _ = write!(s, "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {}\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n{html}", html.len());
            break code.ok_or_else(|| {
                let e = get("error").unwrap_or_default();
                fail(if e == "access_denied" { "CANCEL" } else { "APP" }, e)
            })?;
        };
        self.token(&[("grant_type", "authorization_code"), ("code", &code), ("redirect_uri", &redirect), ("code_verifier", &verifier)], "")
    }

    fn token(&self, extra: &[(&str, &str)], old: &str) -> Res<Account> {
        let mut p = vec![("client_id", self.client.as_str()), ("scope", SCOPE)];
        p.extend_from_slice(extra);
        let (s, v) = Self::done(agent().post(format!("{}/token", self.ms)).config().max_redirects(0).max_redirects_will_error(false).build().header("Accept", "application/json").header("Content-Type", "application/x-www-form-urlencoded").send(form(&p)))?;
        match v["access_token"].as_str() {
            Some(t) if s == 200 => self.minecraft(t, v["refresh_token"].as_str().unwrap_or(old)),
            _ => Err(fail(if v["error"] == "invalid_grant" { "EXPIRED" } else { "APP" }, &v["error"])),
        }
    }

    /// Microsoft -> Xbox -> Minecraft. Intoarce contul doar daca are jocul cumparat.
    fn minecraft(&self, ms: &str, refresh: &str) -> Res<Account> {
        let (s, x) = Self::post(&self.xbl, &json!({"Properties": {"AuthMethod": "RPS", "SiteName": "user.auth.xboxlive.com", "RpsTicket": format!("d={ms}")}, "RelyingParty": "http://auth.xboxlive.com", "TokenType": "JWT"}))?;
        if s != 200 {
            return Err(fail("XBOX", s));
        }
        let (s, x) = Self::post(&self.xsts, &json!({"Properties": {"SandboxId": "RETAIL", "UserTokens": [x["Token"]]}, "RelyingParty": "rp://api.minecraftservices.com/", "TokenType": "JWT"}))?;
        if s != 200 {
            let code = match x["XErr"].as_u64() {
                Some(2148916233) => "NOXBOX",
                Some(2148916235) => "COUNTRY",
                Some(2148916236 | 2148916237) => "ADULT",
                Some(2148916238) => "CHILD",
                _ => "XBOX",
            };
            return Err(fail(code, &x["XErr"]));
        }
        let hash = x["DisplayClaims"]["xui"][0]["uhs"].as_str().unwrap_or("");
        let (s, m) = Self::post(&format!("{}/authentication/login_with_xbox", self.mc), &json!({"identityToken": format!("XBL3.0 x={hash};{}", x["Token"].as_str().unwrap_or(""))}))?;
        let Some(token) = m["access_token"].as_str().filter(|_| s == 200) else { return Err(fail(if s == 403 { "APPROVAL" } else { "APP" }, format!("login_with_xbox {s}"))) };
        let (s, p) = Self::get(&format!("{}/minecraft/profile", self.mc), token)?;
        if s == 404 {
            let (_, own) = Self::get(&format!("{}/entitlements/mcstore", self.mc), token)?;
            let has = own["items"].as_array().into_iter().flatten().any(|i| i["name"] == "product_minecraft" || i["name"] == "game_minecraft");
            return Err(fail(if has { "NONAME" } else { "NOTOWNED" }, ""));
        }
        match (p["name"].as_str(), p["id"].as_str()) {
            (Some(n), Some(id)) if s == 200 && id.len() == 32 && id.bytes().all(|b| b.is_ascii_hexdigit()) && (1..=16).contains(&n.len()) && n.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_') => {
                Ok(Account { name: n.into(), id: id.into(), token: token.into(), refresh: refresh.into(), until: now() + m["expires_in"].as_u64().unwrap_or(3600) })
            }
            _ => Err(fail("XBOX", format!("profil {s}"))),
        }
    }

    /// Fara internet, contul verificat in ultima luna poate porni jocul: merg lumile de pe calculator, nu si serverele online.
    pub fn recent(a: &Account) -> bool {
        a.until + 30 * 86400 > now()
    }
    /// Jeton bun pentru joc, innoit daca expira in mai putin de o ora.
    pub fn fresh(&self, a: &Account) -> Res<Account> {
        if a.until > now() + 3600 { Ok(a.clone()) } else { self.token(&[("grant_type", "refresh_token"), ("refresh_token", &a.refresh)], &a.refresh) }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::mpsc;

    /// Microsoft, Xbox si Minecraft de proba: raspunde la fiecare cale cu ce ii spunem.
    fn fake(own: bool, name: bool, xerr: u64) -> (Auth, mpsc::Receiver<String>) {
        let l = TcpListener::bind("127.0.0.1:0").unwrap();
        let u = format!("http://{}", l.local_addr().unwrap());
        let (tx, rx) = mpsc::channel();
        std::thread::spawn(move || {
            for s in l.incoming() {
                let mut s = s.unwrap();
                let mut r = BufReader::new(s.try_clone().unwrap());
                let (mut head, mut len, mut line) = (String::new(), 0, String::new());
                while r.read_line(&mut line).unwrap() > 2 {
                    if let Some(v) = line.to_lowercase().strip_prefix("content-length:") { len = v.trim().parse().unwrap(); }
                    head += &line;
                    line.clear();
                }
                let mut b = vec![0; len];
                r.read_exact(&mut b).unwrap();
                let path = head.split(' ').nth(1).unwrap_or("").to_string();
                let (code, v) = match path.as_str() {
                    "/ms/token" => (200, json!({"access_token": "msa", "refresh_token": "nou"})),
                    "/xbl" => (200, json!({"Token": "xbl"})),
                    "/xsts" if xerr != 0 => (401, json!({"XErr": xerr})),
                    "/xsts" => (200, json!({"Token": "xsts", "DisplayClaims": {"xui": [{"uhs": "uhs"}]}})),
                    "/mc/authentication/login_with_xbox" => (200, json!({"access_token": "mc", "expires_in": 86400})),
                    "/mc/minecraft/profile" if name => (200, json!({"id": "0123456789abcdef0123456789abcdef", "name": "Ana_1"})),
                    "/mc/entitlements/mcstore" => (200, json!({"items": if own { json!([{"name": "game_minecraft"}]) } else { json!([]) }})),
                    _ => (404, json!({})),
                };
                tx.send(format!("{path} {}", String::from_utf8(b).unwrap())).unwrap();
                let v = v.to_string();
                write!(s, "HTTP/1.1 {code} X\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{v}", v.len()).unwrap();
            }
        });
        (Auth { client: "id".into(), ms: format!("{u}/ms"), xbl: format!("{u}/xbl"), xsts: format!("{u}/xsts"), mc: format!("{u}/mc") }, rx)
    }
    /// Browserul de proba: intai un raspuns cu state gresit, apoi cel bun.
    fn browser(extra: &'static str) -> impl Fn(&str) {
        move |u: &str| {
            let q = |k: &str| dec(u.split(['?', '&']).find_map(|p| p.strip_prefix(&format!("{k}="))).unwrap());
            let (to, state) = (q("redirect_uri").replace("localhost", "127.0.0.1"), q("state"));
            assert_eq!(q("code_challenge_method"), "S256");
            std::thread::spawn(move || {
                assert_eq!(agent().get(format!("{to}?state=gresit&code=rau")).call().unwrap().status(), 404);
                assert_eq!(agent().get(format!("{to}?state={state}&{extra}")).call().unwrap().status(), 200);
            });
        }
    }
    fn login(a: &Auth, extra: &'static str) -> Res<Account> {
        a.login(browser(extra), |ok| format!("<p>{ok}</p>"), &AtomicBool::new(false))
    }

    #[test]
    fn signs_in() {
        let (a, rx) = fake(true, true, 0);
        let c = login(&a, "code=bun").unwrap();
        assert_eq!((c.name.as_str(), c.token.as_str(), c.refresh.as_str()), ("Ana_1", "mc", "nou"));
        let sent = rx.recv().unwrap();
        assert!(sent.contains("code=bun") && sent.contains("code_verifier=") && !sent.contains("client_secret"), "{sent}");
        assert_eq!(a.fresh(&c).unwrap().token, "mc");
        assert_eq!(rx.try_iter().filter(|x| x.starts_with("/ms")).count(), 0);
        a.fresh(&Account { until: 0, ..c.clone() }).unwrap();
        assert!(rx.recv().unwrap().contains("grant_type=refresh_token"));
        assert_eq!(Account::from_json(c.to_json().as_bytes()).unwrap().id, c.id);
    }

    #[test]
    fn needs_the_game() {
        assert_eq!(login(&fake(false, false, 0).0, "code=bun").err().unwrap().0, "NOTOWNED");
        assert_eq!(login(&fake(true, false, 0).0, "code=bun").err().unwrap().0, "NONAME");
        assert_eq!(login(&fake(true, true, 2148916238).0, "code=bun").err().unwrap().0, "CHILD");
        assert_eq!(login(&fake(true, true, 0).0, "error=access_denied").err().unwrap().0, "CANCEL");
        assert_eq!(login(&fake(true, true, 0).0, "error=server_error").err().unwrap().0, "APP");
    }
}
