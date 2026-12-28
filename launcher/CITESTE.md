# MayaCraft Launcher

Program nativ de Windows (Rust, fără browser înăuntru). Descarcă Minecraft, Java, Fabric și modurile, apoi pornește jocul. În probe a ocupat 15-45 MB de RAM cât a stat deschis și se închide singur când începi să te joci.

## Pentru jucători

1. Rulează `MayaCraft-Launcher-Setup-1.0.0.exe`. Nu cere drepturi de administrator.
2. Apasă **INSTALEAZĂ**.
3. În Minecraft Launcher alege profilul **MayaCraft** și apasă **Play**.

Trebuie un cont cu Minecraft: Java Edition cumpărat. Kitul nu este semnat, așa că Windows poate arăta „Windows v-a protejat computerul”.

Jocul stă în `%APPDATA%\MayaCraft Launcher`. Dezinstalarea lasă acolo lumile și setările.

## Pornire directă, cu cont Microsoft în launcher

Fără un ID de aplicație Microsoft, launcherul pune profilul în Minecraft Launcher și îl deschide. Ca să pornească jocul singur:

1. Fă o aplicație în [Azure](https://portal.azure.com) → **App registrations**, pentru conturi personale Microsoft (*Personal Microsoft accounts only*).
2. La **Authentication** adaugă platforma **Mobile and desktop applications** cu adresa `http://localhost` și pornește **Allow public client flows**.
3. Cere acces la API-ul Minecraft prin [formularul Mojang](https://aka.ms/mce-reviewappid). Fără aprobare, conectarea se oprește cu „Microsoft nu a acceptat launcherul”.
4. Pune *Application (client) ID* în `CLIENT_ID` din `src/app.rs` și fă din nou kitul. ID-ul nu este secret; nu folosi niciun *client secret*.

Parola se scrie doar pe pagina Microsoft. Jetonul primit se ține criptat de Windows (DPAPI).

## Actualizări

Pachetul clientului este în program. La fiecare pornire, launcherul caută pe GitHub, la **Releases**, un `MayaCraft-Client-x.y.z.mrpack` mai nou și îl folosește. Dacă găsește un `MayaCraft-Launcher-Setup-x.y.z.exe` mai nou, anunță jucătorul.

## Construire

Cere Rust cu `x86_64-pc-windows-gnu`, `mingw-w64`, `nsis` și pachetul clientului în `../dist`.

```sh
cargo test
./kit.sh
```

Fontul Monocraft are licența în `assets/MONOCRAFT-LICENSE.txt`.
