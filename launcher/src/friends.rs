//! Lista oficiala de prieteni Minecraft, aceeasi ca in joc. Adresele le spune serviciul Mojang, ca si jocului.
use crate::fail::{Fail, Res, net};
use crate::net::agent;
use serde_json::{Value, json};
use std::collections::HashMap;
use std::sync::Mutex;
use std::time::Duration;

const DISCOVERY: &str = "https://discovery.minecraftservices.com/minecraft/client";

#[derive(Clone, Debug, PartialEq)]
pub struct Friend {
    pub id: String,
    pub name: String,
    /// ONLINE, PLAYING_SERVER...; gol = nu se stie.
    pub status: String,
    /// Serverul pe care joaca, daca prietenul a ales sa il arate.
    pub server: String,
}
impl Friend {
    pub fn online(&self) -> bool {
        !matches!(self.status.as_str(), "" | "OFFLINE")
    }
}
#[derive(Clone, Default)]
pub struct List {
    pub friends: Vec<Friend>,
    pub incoming: Vec<Friend>,
    pub outgoing: Vec<Friend>,
}
impl List {
    /// Cei conectati sus, apoi dupa nume.
    pub fn sort(&mut self) {
        self.friends.sort_by_key(|f| (f.server.is_empty(), !f.online(), f.name.to_lowercase()));
    }
}
/// Ce se cere pentru un jucator.
#[derive(Clone, Copy, PartialEq, Debug)]
pub enum Change {
    /// Trimite o cerere sau o accepta pe cea primita.
    Add,
    /// Sterge prietenul, refuza sau retrage cererea.
    Remove,
}

pub struct Mojang {
    discovery: String,
    urls: Mutex<HashMap<String, String>>,
}

pub fn name_ok(n: &str) -> bool {
    (3..=16).contains(&n.len()) && n.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_')
}
fn id(v: &Value) -> Option<String> {
    let s = v.as_str()?.replace('-', "").to_ascii_lowercase();
    (s.len() == 32 && s.bytes().all(|b| b.is_ascii_hexdigit())).then_some(s)
}
/// Jetonul contului pleaca doar la Mojang.
fn trusted(url: &str) -> bool {
    let host = url.strip_prefix("https://").and_then(|u| u.split(['/', '?', '#']).next()).unwrap_or("");
    host.ends_with(".minecraftservices.com") && host.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'.') || (cfg!(any(test, feature = "proba")) && url.starts_with("http://127.0.0.1:"))
}
fn people(v: &Value) -> Vec<Friend> {
    v.as_array().into_iter().flatten().take(1000).filter_map(|p| {
        let name = p["name"].as_str().filter(|n| (1..=16).contains(&n.len()) && n.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_'))?;
        Some(Friend { id: id(&p["profileId"])?, name: name.into(), status: String::new(), server: String::new() })
    }).collect()
}

impl Mojang {
    pub fn new() -> Mojang {
        #[cfg(feature = "proba")]
        if let Ok(u) = std::env::var("MAYA_FRIENDS") {
            return Mojang::at(u);
        }
        Mojang::at(DISCOVERY.into())
    }
    pub fn at(discovery: String) -> Mojang {
        Mojang { discovery, urls: Mutex::new(HashMap::new()) }
    }

    fn call(&self, method: &str, url: &str, token: &str, game: &str, body: Option<Value>) -> Res<Value> {
        if !trusted(url) {
            return Err(Fail("FRIENDS", format!("Adresa nepermisa: {url}")));
        }
        let mut r = ureq::http::Request::builder().method(method).uri(url).header("Accept", "application/json").header("X-Client-Version", game);
        if !token.is_empty() {
            r = r.header("Authorization", format!("Bearer {token}"));
        }
        let text = body.map(|b| b.to_string());
        if text.is_some() {
            r = r.header("Content-Type", "application/json; charset=utf-8");
        }
        let r = r.body(text.unwrap_or_default()).map_err(net)?;
        let r = agent().configure_request(r).allow_non_standard_methods(true).max_redirects(0).max_redirects_will_error(false).timeout_global(Some(Duration::from_secs(15))).build();
        let mut r = agent().run(r).map_err(net)?;
        let code = r.status().as_u16();
        let b = r.body_mut().with_config().limit(2 << 20).read_to_vec().map_err(net)?;
        let v: Value = serde_json::from_slice(&b).unwrap_or(Value::Null);
        match code {
            200..=299 => Ok(v),
            400 | 404 if method == "PUT" => Err(Fail("NOPLAYER", b.iter().take(200).map(|c| *c as char).collect())),
            403 => Err(Fail("NOFRIENDS", format!("{method} {url}"))),
            429 | 500..=599 => Err(Fail("BUSY", format!("{code} {url}"))),
            _ => Err(Fail("FRIENDS", format!("{code} {url}"))),
        }
    }
    fn url(&self, key: &str, game: &str) -> Res<String> {
        let mut urls = self.urls.lock().unwrap_or_else(|e| e.into_inner());
        if urls.is_empty() {
            let v = self.call("GET", &self.discovery, "", game, None)?;
            let p = &v["discovery"]["player"];
            let all = if p["endpoints"].is_object() { &p["endpoints"] } else { p };
            *urls = all.as_object().into_iter().flatten().filter_map(|(k, e)| Some((k.clone(), e["uri"].as_str().or(e.as_str())?.to_string()))).collect();
        }
        urls.get(key).cloned().ok_or_else(|| Fail("FRIENDS", format!("Lipseste {key}")))
    }

    /// `ask` = afla si cine este conectat. Pentru asta serviciul cere si starea noastra; launcherul spune mereu "deconectat".
    pub fn list(&self, token: &str, game: &str, ask: bool) -> Res<List> {
        let v = self.call("GET", &self.url("getFriends", game)?, token, game, None)?;
        let mut l = List { friends: people(&v["friends"]), incoming: people(&v["incomingRequests"]), outgoing: people(&v["outgoingRequests"]) };
        if ask && !l.friends.is_empty()
            && let Ok(v) = self.url("updatePresence", game).and_then(|u| self.call("POST", &u, token, game, Some(json!({"status": "OFFLINE"}))))
        {
            for p in v["presence"].as_array().into_iter().flatten() {
                if let (Some(i), Some(s)) = (id(&p["profileId"]), p["status"].as_str())
                    && let Some(f) = l.friends.iter_mut().find(|f| f.id == i)
                {
                    f.status = s.chars().take(30).collect();
                }
            }
        }
        l.sort();
        Ok(l)
    }
    /// who = numele sau ID-ul jucatorului.
    pub fn change(&self, token: &str, game: &str, who: &str, what: Change) -> Res<()> {
        let key = if who.len() == 32 { "profileId" } else { "name" };
        let what = if what == Change::Add { "ADD" } else { "REMOVE" };
        self.call("PUT", &self.url("updateFriends", game)?, token, game, Some(json!({key: who, "updateType": what}))).map(drop)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::{BufRead, BufReader, Read, Write};
    use std::net::TcpListener;
    use std::sync::Arc;

    const A: &str = "11111111111141118111111111111111";
    const B: &str = "22222222222242228222222222222222";

    /// Un serviciu Mojang de proba.
    fn mock() -> (String, Arc<Mutex<Vec<String>>>) {
        let l = TcpListener::bind("127.0.0.1:0").unwrap();
        let base = format!("http://{}", l.local_addr().unwrap());
        let (log, seen, at) = (Arc::new(Mutex::new(Vec::new())), base.clone(), base.clone());
        let out = log.clone();
        std::thread::spawn(move || {
            for s in l.incoming() {
                let mut s = s.unwrap();
                let (mut r, mut head, mut len, mut token) = (BufReader::new(s.try_clone().unwrap()), String::new(), 0, String::new());
                r.read_line(&mut head).unwrap();
                loop {
                    let mut h = String::new();
                    r.read_line(&mut h).unwrap();
                    let h = h.trim().to_lowercase();
                    if h.is_empty() {
                        break;
                    }
                    if let Some(n) = h.strip_prefix("content-length: ") {
                        len = n.parse().unwrap();
                    }
                    if let Some(n) = h.strip_prefix("authorization: ") {
                        token = n.into();
                    }
                }
                let mut b = vec![0; len];
                r.read_exact(&mut b).unwrap();
                let body = String::from_utf8(b).unwrap();
                let line = head.split(' ').take(2).collect::<Vec<_>>().join(" ");
                log.lock().unwrap().push(format!("{line} {body} {token}"));
                let e = |p: &str| json!({"uri": format!("{seen}/{p}")});
                let (code, v) = match line.as_str() {
                    "GET /start" => (200, json!({"environment": "PROD", "discovery": {"player": {"endpoints": {"getFriends": e("f"), "updateFriends": e("f"), "updatePresence": e("p"), "bad": {"uri": "https://rau.ro/x"}}}}})),
                    "GET /f" => (200, json!({"friends": [{"profileId": A, "name": "Zed"}, {"profileId": B, "name": "Ana"}, {"profileId": "x", "name": "rau"}], "incomingRequests": [{"profileId": "33333333-3333-4333-8333-333333333333", "name": "Nou"}], "outgoingRequests": []})),
                    "POST /p" => (200, json!({"presence": [{"profileId": A, "status": "PLAYING_SERVER"}, {"profileId": B, "status": "OFFLINE"}]})),
                    _ if body.contains("Nimeni") => (400, json!({"details": {"status": "UNKNOWN_PROFILE"}})),
                    _ => (200, json!({})),
                };
                let t = v.to_string();
                write!(s, "HTTP/1.1 {code} X\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{t}", t.len()).unwrap();
            }
        });
        (at, out)
    }

    #[test]
    fn friends_are_read_and_changed() {
        let (base, log) = mock();
        let m = Mojang::at(format!("{base}/start"));
        let l = m.list("jeton", "26.4.1", true).unwrap();
        assert_eq!(l.friends.iter().map(|f| (f.name.as_str(), f.online())).collect::<Vec<_>>(), [("Zed", true), ("Ana", false)]);
        assert_eq!((l.incoming.len(), l.incoming[0].id.len()), (1, 32));
        m.change("jeton", "26.4.1", "Steve", Change::Add).unwrap();
        m.change("jeton", "26.4.1", A, Change::Remove).unwrap();
        assert_eq!(m.change("jeton", "26.4.1", "Nimeni", Change::Add).unwrap_err().0, "NOPLAYER");
        let log = log.lock().unwrap();
        // Prima cerere pleaca fara jeton, iar starea trimisa este mereu "deconectat".
        assert_eq!(log[0], "GET /start  ");
        assert_eq!(log[2], "POST /p {\"status\":\"OFFLINE\"} bearer jeton");
        assert_eq!(log[3], "PUT /f {\"name\":\"Steve\",\"updateType\":\"ADD\"} bearer jeton");
        assert_eq!(log[4], format!("PUT /f {{\"profileId\":\"{A}\",\"updateType\":\"REMOVE\"}} bearer jeton"));
    }
    #[test]
    fn the_token_goes_only_to_mojang() {
        assert!(trusted("https://api.minecraftservices.com/friends") && trusted(DISCOVERY));
        for bad in ["http://api.minecraftservices.com/x", "https://minecraftservices.com.rau.ro/", "https://rau.ro/.minecraftservices.com", "https://rau.ro?.minecraftservices.com", "https://a@rau.ro#.minecraftservices.com", "https://rauminecraftservices.com/", "https://rau.ro\\.minecraftservices.com/"] {
            assert!(!trusted(bad), "{bad}");
        }
        assert!(name_ok("Ana_1") && !name_ok("ab") && !name_ok("a b c") && !name_ok("abcdefghijklmnopq"));
    }
}
