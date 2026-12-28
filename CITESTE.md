# MayaCraft Client

Client pentru Minecraft Java 1.21.11 (Fabric). **Nu este un produs oficial Minecraft. Nu este aprobat de sau asociat cu Mojang ori Microsoft.**

## Instalare

1. Instalează [Modrinth App](https://modrinth.com/app) sau [Prism Launcher](https://prismlauncher.org) și intră cu contul tău Microsoft.
2. Importă `MayaCraft-Client-1.0.0.mrpack` (în Modrinth App: **+ → From file**; în Prism: **Add Instance → Import**).
3. Pornește instanța. Launcherul descarcă singur Fabric și modurile de optimizare.

## Taste

| Tastă | Ce face |
|---|---|
| Right Shift | Module și editorul HUD |
| C (ținută apăsată) | Zoom |
| V | Freecam: doar singleplayer, creative sau spectator |

Toate se schimbă din Setări → Controls → MayaCraft.

## Leagă serverul și hostul

- **PLAY**: intră direct pe `mayacraft.biz`. Adresa implicită e la `server_address=` în `gradle.properties` (schimb-o și construiește iar). Din joc o schimbi apăsând pe statusul serverului, în dreapta sus.
- **Host**: scrie adresa panelului Pterodactyl (cu `https`) și o cheie din **Account → API Credentials**. Vezi serverele, le pornești, repornești, oprești sau intri pe ele.
- Cheia se păstrează necriptată, doar pe calculatorul tău, în `config/mayacraft-panel-SECRET.json`. Nu trimite nimănui fișierul. Butonul **Deconectează** îl șterge.

## Interfața

Butoanele, inventarul, cufărul, craftingul, cuptorul și hotbarul vin din pachetul inclus **MayaCraft UI**. Îl oprești din Setări → Resource Packs.

## Construire

Ai nevoie de JDK 25.

```bash
./gradlew build
```

Jarul apare în `build/libs`. Pachetul `.mrpack` se face apoi cu:

```bash
mkdir -p dist && python3 tools/pack.py tools/moduri.json build/libs/mayacraft-client-1.0.0.jar dist/MayaCraft-Client-1.0.0.mrpack
```
Testul care pornește jocul și încearcă toate ecranele:

```bash
./gradlew runClientGameTest
```

## Texturi

- **Origin Realms**: iconițele din `assets/mayacraft/textures/gui/icons` și cadrul butoanelor (`art/or_buton.png`, recolorat). Păstrează acordul lor scris și asigură-te că acoperă și clientul distribuit, nu doar site-ul.
- **Fundalurile și cardurile**: capturile din `art/`. Ca să le schimbi, înlocuiește `art/fundal_1..4.webp` și rulează `python3 tools/make_backgrounds.py`.
- **Logoul**: animațiile MayaCraft. Se schimbă singur după anotimp (iarnă, primăvară, vară, toamnă), la fel și particulele din fundal.
- Inventarul, cufărul, craftingul, cuptorul și hotbarul sunt desenate pentru acest proiect.
