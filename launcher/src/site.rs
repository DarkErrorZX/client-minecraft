//! Contul de pe site (modulul MayaClient din MayaBill): servere, facturi si magazin. Nu are nevoie de Minecraft si nu il porneste.
use crate::fail::{Fail, Res};
use crate::net::{Hash, Job, agent};
use crate::pack::Release;
use serde_json::Value;
use std::path::Path;
use std::time::Duration;

pub const SITE: &str = "https://mayacraft.biz";

pub struct Site {
    pub base: String,
}
/// Cererea de legare: secretul ramane aici, codul il confirma omul pe site.
#[derive(Clone)]
pub struct Start {
    pub device: String,
    pub code: String,
    pub page: String,
    pub seconds: u64,
    pub every: u64,
}
#[derive(Clone, Default)]
pub struct Me {
    pub name: String,
    pub credit: String,
    pub shop: bool,
}
#[derive(Clone, Default)]
pub struct Live {
    pub state: String,
    pub address: String,
    /// (jucatori, locuri), daca se stie.
    pub players: Option<(u64, u64)>,
}
#[derive(Clone)]
pub struct Server {
    pub id: u64,
    pub name: String,
    pub label: String,
    pub status: String,
    pub due: String,
    pub price: String,
    pub renew: bool,
    /// Starea se poate citi; modulul 1.0 nu stie asta.
    pub watch: bool,
    pub power: bool,
    pub page: String,
    pub live: Option<Live>,
}
#[derive(Clone)]
pub struct Invoice {
    pub id: u64,
    pub number: String,
    pub due: String,
    pub left: String,
    pub text: String,
    /// Se poate plati toata din creditul contului.
    pub credit: bool,
    pub page: String,
}
#[derive(Clone)]
pub struct Plan {
    pub name: String,
    pub lines: String,
    pub price: String,
    pub months: u64,
    pub open: bool,
    pub page: String,
}
#[derive(Default)]
pub struct All {
    pub me: Me,
    pub servers: Vec<Server>,
    pub invoices: Vec<Invoice>,
    pub plans: Vec<Plan>,
}
impl All {
    /// Pentru Microsoft Store: raman serverele si pornirea lor, fara nimic de cumparat sau de platit.
    fn without_sales(mut self) -> Self {
        self.me.credit.clear();
        self.invoices.clear();
        self.plans.clear();
        for v in &mut self.servers {
            v.price.clear();
            v.renew = false;
        }
        self
    }
}

/// Semne care nu se vad sau intorc textul, bune de pacalit omul.
pub fn hidden(c: char) -> bool {
    matches!(c, '\u{ad}' | '\u{61c}' | '\u{180e}' | '\u{200b}'..='\u{200f}' | '\u{202a}'..='\u{202e}' | '\u{2060}'..='\u{206f}' | '\u{feff}')
}
/// Text de pe site, bun de scris pe ecran.
fn label(v: &Value, max: usize) -> String {
    v.as_str().unwrap_or("").chars().filter(|c| !c.is_control() && !hidden(*c)).take(max).collect::<String>().trim().into()
}
fn date(v: &Value) -> String {
    let p: Vec<&str> = v.as_str().unwrap_or("").split('-').collect();
    if p.len() == 3 && p.iter().all(|x| x.bytes().all(|b| b.is_ascii_digit())) { format!("{}.{}.{}", p[2], p[1], p[0]) } else { String::new() }
}
fn yes(v: &Value) -> bool {
    v.as_bool() == Some(true)
}
fn odd() -> Fail {
    Fail("SITE", String::new())
}
fn id(v: &Value) -> Res<u64> {
    v["id"].as_u64().filter(|n| *n > 0).ok_or_else(odd)
}
fn list<T>(v: &Value, f: impl Fn(&Value) -> Res<T>) -> Res<Vec<T>> {
    v.as_array().ok_or_else(odd)?.iter().take(200).map(f).collect()
}

impl Site {
    /// Ultimele versiuni puse pe site: (pachetul de moduri, launcherul). None = nu le ofera site-ul.
    pub fn versions(&self, pack: &Path, kit: &Path) -> Res<(Option<Release>, Option<Release>)> {
        let v = self.call("", "versions", None)?;
        let one = |v: &Value, to: &Path| {
            let version = v["version"].as_str().filter(|s| (1..=20).contains(&s.len()) && s.bytes().all(|b| b.is_ascii_digit() || b == b'.'))?;
            let hash = v["sha256"].as_str().filter(|h| h.len() == 64 && h.bytes().all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b)))?;
            let job = Job::new(self.path(&v["file"]).ok()?, to.into(), v["size"].as_u64().filter(|n| (1..256 << 20).contains(n)), Hash::Sha256(hash.into())).checked();
            Some(Release { version: version.into(), job: Some(job) })
        };
        Ok((one(&v["client"], pack), one(&v["launcher"], kit)))
    }

    /// Serverele prietenilor care au ales sa le arate: (ID, adresa).
    pub fn mates(&self, me: &str, key: &str, of: &[&str]) -> Res<Vec<(String, String)>> {
        let v = self.call("", "matget", Some(&[("u", me), ("key", key), ("of", &of.join(","))]))?;
        Ok(v.as_object().into_iter().flatten().filter_map(|(k, a)| Some((k.clone(), crate::worlds::address(a.as_str()?)?))).collect())
    }

    fn page(&self, v: &Value) -> Res<String> {
        self.path(&v["page"])
    }
    /// Site-ul trimite doar cai; adresa ramane mereu a lui.
    fn path(&self, v: &Value) -> Res<String> {
        let p = v.as_str().unwrap_or("");
        let ok = p.len() <= 300 && p.starts_with(|c: char| c.is_ascii_alphanumeric()) && p.bytes().all(|b| b.is_ascii_alphanumeric() || b"_./?=&%-".contains(&b)) && !p.contains("..") && !p.contains("//");
        if ok { Ok(format!("{}/{p}", self.base)) } else { Err(odd()) }
    }

    fn call(&self, token: &str, action: &str, form: Option<&[(&str, &str)]>) -> Res<Value> {
        let url = format!("{}/index.php?m=mayaclient&a={action}", self.base);
        // La pornire nu asteptam mult dupa versiuni: exista si GitHub.
        let limit = Some(Duration::from_secs(if action == "versions" { 8 } else { 60 }));
        let lost = |e: ureq::Error| Fail("SITENET", e.to_string());
        // Fara redirectionari: cheia nu pleaca niciodata spre alt site.
        let mut r = match form {
            Some(f) => agent().post(&url).config().max_redirects(0).max_redirects_will_error(false).timeout_global(limit).build().header("X-Maya-Token", token).send_form(f.iter().copied()),
            None => agent().get(&url).config().max_redirects(0).max_redirects_will_error(false).timeout_global(limit).build().header("X-Maya-Token", token).call(),
        }.map_err(lost)?;
        let code = r.status().as_u16();
        let b = r.body_mut().with_config().limit(4 << 20).read_to_vec().map_err(lost)?;
        let v: Value = serde_json::from_slice(&b).map_err(|_| Fail("NOMODULE", format!("{action} {code}")))?;
        if yes(&v["ok"]) {
            return Ok(v["data"].clone());
        }
        Err(Fail(if code == 401 { "UNLINKED" } else { "SITE" }, label(&v["error"], 200)))
    }

    pub fn start(&self, name: &str) -> Res<Start> {
        let v = self.call("", "start", Some(&[("name", name)]))?;
        let s = |k: &str| v[k].as_str().filter(|s| !s.is_empty()).map(str::to_string).ok_or_else(odd);
        Ok(Start { device: s("device")?, code: label(&v["code"], 12), page: self.page(&v)?, seconds: v["expires"].as_u64().unwrap_or(600).clamp(30, 3600), every: v["interval"].as_u64().unwrap_or(4).clamp(2, 60) })
    }
    /// None = inca nu a raspuns.
    pub fn poll(&self, s: &Start) -> Res<Option<String>> {
        let v = self.call("", "poll", Some(&[("device", &s.device)]))?;
        match v["state"].as_str() {
            Some("pending") => Ok(None),
            Some("ok") => v["token"].as_str().filter(|t| t.starts_with("mck_") && t.len() < 100).map(|t| Some(t.into())).ok_or_else(odd),
            Some("denied") => Err(Fail("DENIED", String::new())),
            _ => Err(Fail("LATE", String::new())),
        }
    }
    pub fn logout(&self, token: &str) -> Res<()> {
        self.call(token, "logout", Some(&[])).map(drop)
    }

    /// Ce nu are voie sa vada un subcont ramane gol.
    pub fn all(&self, token: &str) -> Res<All> {
        let me = self.call(token, "me", None)?;
        let me = Me { name: label(&me["name"], 40), credit: label(&me["credit"], 30), shop: yes(&me["shop"]) };
        let get = |a: &str| match self.call(token, a, None) {
            Err(e) if e.0 == "SITE" => Ok(Value::Array(Vec::new())),
            r => r,
        };
        let servers = list(&get("services")?, |o| Ok(Server {
            id: id(o)?, name: label(&o["name"], 60), label: label(&o["label"], 60), status: label(&o["status"], 20), due: date(&o["due"]), price: label(&o["price"], 30),
            renew: yes(&o["renew"]), watch: yes(&o["live"]), power: yes(&o["power"]), page: self.page(o)?, live: None,
        }))?;
        let invoices = list(&get("invoices")?, |o| self.invoice(o))?;
        let plans = if me.shop { list(&get("shop")?, |o| {
            let c = &o["cycles"][0];
            let lines: Vec<String> = o["lines"].as_array().into_iter().flatten().take(4).map(|l| label(l, 60)).collect();
            Ok(Plan { name: label(&o["name"], 60), lines: lines.join(" - "), price: label(&c["price"], 30), months: c["months"].as_u64().unwrap_or(0), open: yes(&o["stock"]) && !yes(&o["limit"]), page: self.page(o)? })
        })? } else { Vec::new() };
        let all = All { me, servers, invoices, plans };
        Ok(if crate::sys::from_store() { all.without_sales() } else { all })
    }
    fn invoice(&self, o: &Value) -> Res<Invoice> {
        Ok(Invoice { id: id(o)?, number: label(&o["number"], 30), due: date(&o["due"]), left: label(&o["left"], 30), text: label(&o["text"], 90), credit: yes(&o["credit"]), page: self.page(o)? })
    }

    pub fn live(&self, token: &str, server: u64) -> Res<Live> {
        let v = self.call(token, &format!("status&id={server}"), None)?;
        Ok(Live { state: label(&v["state"], 20), address: label(&v["address"], 80), players: v["online"].as_u64().map(|n| (n, v["max"].as_u64().unwrap_or(0))) })
    }
    /// signal: start, stop sau restart. Limitele le verifica site-ul.
    pub fn power(&self, token: &str, server: u64, signal: &str) -> Res<()> {
        self.call(token, "power", Some(&[("id", &server.to_string()), ("signal", signal)])).map(drop)
    }
    /// Face factura pentru perioada urmatoare sau o da pe cea deschisa. Nu plateste nimic.
    pub fn renew(&self, token: &str, server: u64) -> Res<()> {
        self.call(token, "renew", Some(&[("id", &server.to_string())])).map(drop)
    }
    /// Toata factura, din creditul contului.
    pub fn pay(&self, token: &str, invoice: u64) -> Res<()> {
        let v = self.call(token, "pay", Some(&[("id", &invoice.to_string())]))?;
        if yes(&v["paid"]) { Ok(()) } else { Err(odd()) }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn pages_stay_on_the_site() {
        let s = Site { base: SITE.into() };
        assert_eq!(s.page(&json!({"page": "clientarea/invoices/7"})).unwrap(), "https://mayacraft.biz/clientarea/invoices/7");
        for p in ["", "/x", "//rau.ro", "a//rau.ro", "../x", "a/../b", "https://rau.ro", "a b", "a@rau.ro", "a\"b"] {
            assert!(s.page(&json!({"page": p})).is_err(), "{p}");
        }
    }
    #[test]
    fn site_texts_are_cleaned() {
        assert_eq!(label(&json!(" a\n\u{7}b "), 10), "ab");
        assert_eq!(label(&json!("a\u{202e}b\u{200b}c"), 10), "abc");
        assert_eq!(date(&json!("2027-01-09")), "09.01.2027");
        assert_eq!(date(&json!("rau")), "");
    }

    #[test]
    fn store_version_sells_nothing() {
        let server = Server { id: 1, name: "a".into(), label: String::new(), status: "Active".into(), due: "09.01.2027".into(), price: "5".into(), renew: true, watch: true, power: true, page: String::new(), live: None };
        let invoice = Invoice { id: 1, number: "1".into(), due: String::new(), left: "5".into(), text: String::new(), credit: true, page: String::new() };
        let plan = Plan { name: "p".into(), lines: String::new(), price: "5".into(), months: 1, open: true, page: String::new() };
        let a = All { me: Me { name: "Ana".into(), credit: "9".into(), shop: true }, servers: vec![server], invoices: vec![invoice], plans: vec![plan] }.without_sales();
        assert!(a.me.credit.is_empty() && a.invoices.is_empty() && a.plans.is_empty());
        assert!(a.servers[0].price.is_empty() && !a.servers[0].renew && a.servers[0].power);
    }

    /// Pe site-ul de proba: MAYA_SITE=http://127.0.0.1:8099 MAYA_KEY=mck_... cargo test -- --ignored site
    #[test]
    #[ignore]
    fn real_site() {
        let s = Site { base: std::env::var("MAYA_SITE").unwrap() };
        let k = std::env::var("MAYA_KEY").unwrap();
        let a = s.all(&k).unwrap();
        let v = a.servers.iter().find(|x| x.power).unwrap();
        for (signal, end) in [("start", "running"), ("stop", "offline")] {
            s.power(&k, v.id, signal).unwrap();
            std::thread::sleep(Duration::from_secs(6));
            assert_eq!(s.live(&k, v.id).unwrap().state, end);
        }
        assert_eq!(s.power(&k, 3, "start").err().unwrap().0, "SITE");
        assert_eq!(s.all("mck_rau").err().unwrap().0, "UNLINKED");
    }
}
