# MayaCraft Launcher

Program nativ de Windows (Rust, fără browser înăuntru). Descarcă Minecraft, Java, Fabric și modurile, apoi pornește jocul. În probe a ocupat 15-50 MB de RAM cât a stat deschis și se închide singur când începi să te joci.

## Pentru jucători

1. Rulează `MayaCraft-Launcher-Setup-1.2.7.exe`. Nu cere drepturi de administrator.
2. Apasă **CONECTEAZĂ-TE** și intră cu contul Microsoft în browser.
3. Apasă **INSTALEAZĂ**. Jocul se descarcă și pornește singur; nu trebuie alt launcher.

Trebuie un cont cu Minecraft: Java Edition cumpărat. Kitul nu este semnat, așa că Windows poate arăta „Windows v-a protejat computerul”.

În prima filă stă personajul tău 3D, cu skinul, pelerina și cosmeticele purtate în joc. Se uită după mouse, se rotește când îl tragi, face un gest la click și fuge cât pornește jocul. Cele zece cosmetice făcute din cod în client (aerostatele colorate, aripile neon, căștile RGB și altele) se văd doar în joc. Desenul este în `src/skin.rs`, fără placa video; se oprește când fereastra nu este în față.

Jocul stă în `%APPDATA%\MayaCraft Launcher`. Dezinstalarea lasă acolo lumile și setările.

## Fila Servere, fără Minecraft

Cine nu are jocul poate folosi launcherul pentru serverele lui MayaCraft: stare, pornire, oprire, repornire, reînnoire, facturi și planuri. Se leagă cu un cod confirmat pe site. Fila nu pornește jocul.

Are nevoie de modulul MayaClient 1.1 sau mai nou pe site; cu 1.0 lipsesc starea și butoanele de pornire. Adresa site-ului este `SITE` din `src/site.rs`.

## Aplicația Microsoft

Conectarea folosește ID-ul din `CLIENT_ID` (`src/app.rs`). ID-ul nu este secret; nu folosi niciun *client secret*. În [Azure](https://portal.azure.com), aplicația are nevoie de:

- **Personal Microsoft accounts only**;
- platforma **Mobile and desktop applications** cu adresa `http://localhost`;
- **Allow public client flows** pornit;
- acces la API-ul Minecraft, cerut prin [formularul Mojang](https://aka.ms/mce-reviewappid). Până la aprobare, conectarea se oprește cu „Mojang nu a aprobat încă MayaCraft Launcher”.

Parola se scrie doar pe pagina Microsoft. Jetonul primit se ține criptat de Windows (DPAPI).

## Actualizări

Pachetul clientului este în program. La fiecare pornire, launcherul caută pe GitHub, la **Releases**, un `MayaCraft-Client-x.y.z.mrpack` mai nou și îl folosește. Dacă găsește un `MayaCraft-Launcher-Setup-x.y.z.exe` mai nou, anunță jucătorul.

## Construire

Cere Rust cu `x86_64-pc-windows-gnu`, `mingw-w64`, `nsis` și pachetul clientului în `../dist`.

```sh
cargo test
./kit.sh
```

## Microsoft Store

`./magazin.sh` face pachetul `.msix` din programul construit de `kit.sh`. Cere datele din Partner Center, la **Product identity**; explicațiile sunt în script. Pachetul se încarcă nesemnat, iar Microsoft îl semnează după verificare. Textele pentru pagina din Store sunt în `magazin/TEXTE.md`.

Varianta din Store ține jocul în `%USERPROFILE%\MayaCraft Launcher` și nu anunță launchere noi de pe GitHub: actualizările vin prin Store. În fila Servere nu arată prețuri, planuri, facturi, credit sau reînnoire, ca să respecte regulile Microsoft despre plăți.

Fontul Monocraft are licența în `assets/MONOCRAFT-LICENSE.txt`.
