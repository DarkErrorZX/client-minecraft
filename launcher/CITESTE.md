# MayaCraft Launcher

Program nativ de Windows (Rust, fără browser înăuntru). Descarcă Minecraft, Java, Fabric și modurile, apoi pornește jocul. În probe a ocupat 15-50 MB de RAM cât a stat deschis și se închide singur când începi să te joci.

## Pentru jucători

1. Rulează `MayaCraft-Launcher-Setup-1.3.1.exe`. Nu cere drepturi de administrator.
2. Apasă **CONECTEAZĂ-TE** și intră cu contul Microsoft în browser.
3. Apasă **INSTALEAZĂ**. Jocul se descarcă și pornește singur; nu trebuie alt launcher.

Trebuie un cont cu Minecraft: Java Edition cumpărat. Kitul nu este semnat, așa că Windows poate arăta „Windows v-a protejat computerul”.

În prima filă stă personajul tău 3D, cu skinul, pelerina și cosmeticele purtate în joc. Se uită după mouse, se rotește când îl tragi, face un gest la click și fuge cât pornește jocul. Se văd toate cosmeticele, inclusiv aurele și cele făcute din cod. Desenul este în `src/skin.rs`, fără placa video; se oprește când fereastra nu este în față.

Jocul stă în `%APPDATA%\MayaCraft Launcher`. Dezinstalarea lasă acolo lumile și setările.

Dacă nu ai internet, jocul pornește cu ultimul cont verificat în ultimele 30 de zile.

## Lumi și Prieteni

- **Lumi**: lumile și serverele salvate, cu numele lor. Un click pornește jocul direct acolo. Tot aici sunt capturile de ecran și butoanele către foldere.
- **Prieteni**: lista de prieteni a contului Minecraft, aceeași ca în joc, fără să pornești Minecraft. Adaugi după nume, accepți, refuzi și ștergi; vezi cine e în joc și, dacă prietenul și-a arătat serverul, intri pe el.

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

Pachetul clientului este în program. La fiecare pornire, launcherul întreabă site-ul (modulul MayaClient 1.8) ce versiuni sunt. Dacă site-ul nu răspunde, se uită pe GitHub, la **Releases**.

- **Clientul** nou se descarcă și se folosește singur, la următorul **JOACĂ**.
- **Launcherul** nou se descarcă, i se verifică amprenta SHA-256, se instalează fără ferestre și se deschide la loc. Dacă o instalare nu reușește, nu mai încearcă singur aceeași versiune: apare butonul **Actualizează**.

Versiune nouă pentru toți: urci fișierele noi în `modules/addons/mayaclient/files/` pe site. Launcherele 1.2.7 și mai vechi nu știu asta și trebuie înlocuite o dată de mână.

## Construire

Cere Rust cu `x86_64-pc-windows-gnu`, `mingw-w64`, `nsis` și pachetul clientului în `../dist`.

```sh
cargo test
./kit.sh
```

## Microsoft Store

`./magazin.sh` face pachetul `.msix` din programul construit de `kit.sh`. Cere datele din Partner Center, la **Product identity**; explicațiile sunt în script. Pachetul se încarcă nesemnat, iar Microsoft îl semnează după verificare. Textele pentru pagina din Store sunt în `magazin/TEXTE.md`.

Varianta din Store ține jocul în `%USERPROFILE%\MayaCraft Launcher` și nu se actualizează singură: actualizările vin prin Store. În fila Servere nu arată prețuri, planuri, facturi, credit sau reînnoire, ca să respecte regulile Microsoft despre plăți.

Fontul Monocraft are licența în `assets/MONOCRAFT-LICENSE.txt`.
