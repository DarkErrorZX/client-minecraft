# MayaCraft Client

Client pentru Minecraft Java 26.4.1 (Fabric). **Nu este un produs oficial Minecraft. Nu este aprobat de sau asociat cu Mojang ori Microsoft.**

## Instalare

Cel mai simplu pe Windows: [MayaCraft Launcher](launcher/CITESTE.md). Sau, cu alt launcher:

1. Instalează [Modrinth App](https://modrinth.com/app) sau [Prism Launcher](https://prismlauncher.org) și intră cu contul tău Microsoft.
2. Importă `MayaCraft-Client-2.12.1.mrpack` (în Modrinth App: **+ → Upload a modpack**; în Prism: **Add Instance → Import**).
3. Pornește instanța. Launcherul descarcă singur Fabric și modurile de optimizare.

Minecraft 26.4.1 cere Java 25; launcherul o descarcă de obicei singur. Varianta pentru Minecraft 1.21.11 a rămas în [commitul 1.2.0](https://github.com/DarkErrorZX/client-minecraft/tree/d6bac7e).

## Taste

| Tastă | Ce face |
|---|---|
| Right Shift | Module și editorul HUD |
| B | Biroul: servere, consolă, fișiere, jucători |
| C (ținută apăsată) | Zoom |
| V | Freecam: doar singleplayer, creative sau spectator |
| H | Gesturi |
| N | Muzica din Maya FM |

Toate se schimbă din Setări → Controls → MayaCraft.

## Leagă serverul și hostul

- **PLAY**: intră direct pe `mayacraft.biz`. Adresa implicită e la `server_address=` în `gradle.properties` (schimb-o și construiește iar). Din joc o schimbi apăsând pe statusul serverului, în dreapta sus.
- **Host**: scrie adresa panelului Pterodactyl (cu `https`) și o cheie din **Account → API Credentials** (butonul **Fă o cheie** deschide pagina). Adresa vine gata scrisă dacă o pui la `panel_address=` în `gradle.properties`.
- **Multiplayer**: după legare, serverele Minecraft din cont apar singure în listă, primele. Boții, site-urile și restul nu apar. Clientul se uită la tipul serverului din panel; un program Java neclar apare doar dacă răspunde la ping ca un server Minecraft. Dacă greșește, deschide consola serverului și apasă bifa din dreapta sus.
- Serverele adăugate de tine rămân neatinse. Dacă ștergi din listă unul din host, nu mai este pus la loc. **Deconectează** le scoate pe cele din host.
- **Server oprit**: când intri pe el, clientul îl pornește și intră singur când e gata.
- Cheia stă doar pe calculatorul tău, în `config/mayacraft-panel-SECRET.json`. Pe Windows este criptată cu contul tău Windows; pe Linux și macOS fișierul poate fi citit doar de utilizatorul tău. Nu trimite nimănui fișierul. **Deconectează** îl șterge.

## Biroul

Apasă **B** în joc sau iconița **Birou** din meniul principal. Un click pe un server arată acțiunile, dublu click deschide consola.

- **Ferestre**: le tragi, le redimensionezi din colțul din dreapta jos și le lipești de margini. Pătratul albastru ține fereastra pe ecran cât timp joci. **−** și **+** schimbă mărimea.
- **Consola**: jurnal live, căutare, istoric cu săgețile, completare cu **Tab** (comenzi și jucători), grafice CPU și RAM. Click dreapta copiază un rând.
- **Magazinul**: iconița cu săculeț, din Birou, din Consolă sau din Host.
  - **Pluginuri / Moduri**: cauți pe Modrinth și instalezi; vin și cele de care au nevoie. Iconița cu ceas arată toate versiunile.
  - **Instalate**: schimbi versiunea, cauți actualizări, oprești, pornești sau ștergi.
  - **Modpackuri**: doar pentru Fabric. Modurile vechi rămân în `mods-vechi-<data>`.
  - **Versiune**: Paper, Purpur, Fabric sau Vanilla. Fișierul vechi rămâne ca `server.jar.vechi`. Se alege și versiunea de Java, dacă panelul o oferă. Serverele Forge și NeoForge primesc moduri, dar versiunea lor se schimbă din panel.
  - Fă o copie a lumii înainte să schimbi versiunea. Clientul nu face copia în locul tău.
  - Fișierele se descarcă întâi pe calculatorul tău, li se verifică semnătura (Fabric nu publică una pentru server) și abia apoi se urcă. Cheia API nu pleacă spre site-urile astea.
- **Fișiere**: intri din Birou sau din Host, cu iconița de folder. Deschizi fișierul cu dublu click sau cu iconița **Editează**; poți și să creezi, să redenumești și să ștergi. Ștergerea este definitivă.
- **Editorul**: culori, numere de rând, undo (**Ctrl+Z**), căutare (**Ctrl+F**), salvare (butonul **Salvează** sau **Ctrl+S**). Doar fișiere text de cel mult 512 KB. Dacă fișierul s-a schimbat pe server între timp, întreabă înainte să îl înlocuiască. Ce nu ai salvat se pierde dacă închizi jocul.
- **Jucători**: cine e online, plus OP, gamemode, vindecare, kick și ban. **Citește date** arată viața, poziția și inventarul; cere un server 1.13 sau mai nou, iar operatorii online pot vedea răspunsurile în chat. Nu trebuie niciun plugin, dar serverul trebuie să scrie mesajele în engleză.

Cheia API poate face tot ce poate contul tău din panel, inclusiv să șteargă fișiere.

## Cosmetice

Butonul **Cosmetice** din meniul principal sau din Module. 580 de cosmetice pe 7 rafturi, dintre care 312 sunt modelele 3D Origin Realms: pelerine, pălării, spate, mână, baloane, aure și animăluțe. Treci cu mouse-ul peste unul ca să îl probezi, chiar dacă e blocat.

- **Se deblochează jucând**: ore, nivel, realizări, zile diferite sau o realizare anume. Timpul stat pe loc mai mult de 3 minute nu se pune. O zi se pune după 10 minute de joc. Nivelul și realizările nu se numără în creative.
- Progresul stă în `config/mayacraft-cosmetice.json` și se numără pe calculatorul jucătorului, deci cineva priceput îl poate păcăli. Nu lega premii de el.
- **Se văd: da**: și ceilalți jucători cu MayaCraft le văd. Cere modulul **MayaClient 1.2.1** sau mai nou pe site și un cont Minecraft cumpărat; jocul îi dovedește lui Mojang cine ești, ca nimeni să nu schimbe cosmeticele altuia.
- **Cine le vede**: toți cei cu MayaCraft, fără cont de host legat, pe orice server, chiar și cu `online-mode=false`. Schimbările ajung la ceilalți în cel mult un minut.
- Dacă site-ul blochează VPN-urile, cine joacă prin VPN nu primește cosmeticele celorlalți.
- Lista este în `src/main/resources/assets/mayacraft/cosmetice/catalog.txt`. Modelele 3D și desenele de 16x16 sunt din Origin Realms, folosite cu acordul lor; pelerinele și câteva piese animate sunt făcute pentru MayaCraft, cu `tools/make_cosmetics.py`.
- Modelele OR se aleg în `tools/or_cosmetice.txt` (loc, raritate, model, culoare, nume în 8 limbi) și se pun în client cu `python3 tools/make_or.py <pachetul OR dezarhivat>`. Pachetul lor nu se pune în repo.

## Skin și pelerină

În dreapta meniului principal și în meniul de pauză stă personajul tău 3D, cu skinul contului și cu tot ce porți. Se uită după mouse, îl rotești trăgând de el, iar la click face un gest. Pe margine sunt cele 7 locuri de cosmetice; click pe unul deschide raftul lui.

- **Skinul vine singur** din contul cu care ai pornit jocul. Dacă sesiunea nu are skin, se caută la Mojang după numele jucătorului.
- **Skinurile celorlalți**: pe un server fără verificare Mojang, clientul caută la Mojang skinul fiecărui jucător după nume, tot fără plugin. Skinul dat de server (de exemplu de SkinsRestorer) are întâietate. Cine nu are MayaCraft vede skinurile pe un asemenea server doar dacă serverul are SkinsRestorer.
- **Schimbă skinul**: adaugi un PNG de 64x64 (sau 64x32, formatul vechi) din butonul **Adaugă** sau tras peste fereastră, îl probezi, alegi brațe clasice sau subțiri și apeși **Folosește**. Colecția stă în `config/mayacraft-skinuri`.
- **Pelerine**: cele oficiale ale contului. Cele MayaCraft sunt în Cosmetice.
- Skinul și pelerina oficială se schimbă la Mojang, deci cer un cont Minecraft cumpărat. Tu vezi schimbarea imediat, și pe mână; cei cu MayaCraft într-un minut, restul după ce intri din nou pe server.
- Sesiunea jocului se trimite doar la `api.minecraftservices.com`.

## Gesturi

Tasta **H** în joc (se schimbă din Controale) sau butonul **Gesturi** din Cosmetice: 40 de gesturi animate și 24 de emoji-uri deasupra capului. Alegi cu click sau cu tastele 1-8, rotița schimbă pagina. Un gest pornește doar când stai în picioare și se oprește când te miști, lovești sau ești lovit.

- **Le văd toți cei cu MayaCraft, pe orice server**, fără plugin și fără site: gestul trece prin setarea Minecraft a straturilor de skin. Cine nu are clientul poate vedea o clipire de o jumătate de secundă a straturilor.
- Cu **Se văd: nu** nu le trimiți și nu le vezi pe ale altora.
- Lista este în `cosmetice/gesturi.txt`. Cadrele se fac cu `tools/make_gesturi.py`.

## Prieteni

Butonul **Prieteni** din meniul principal și din meniul de pauză. Folosește lista de prieteni a contului Minecraft, aceeași pe care o arată și Minecraft 26.2 sau mai nou și MayaCraft Launcher: adaugi după nume, accepți, refuzi, ștergi și vezi cine e în joc.

- Lista este ținută de Mojang și cere un cont Minecraft cumpărat. Dacă era oprită, butonul **Pornește lista de prieteni** o deschide.
- **Prietenii văd serverul meu**: pornit de tine, oprit la început. Doar prietenii acceptați care l-au pornit și ei văd adresa și pot apăsa **Intră**. Cere modulul **MayaClient 1.8**; site-ul uită adresa la 5 minute după ce ieși.

## Maya FM

Tasta **N** sau butonul **Muzică** din meniu: vezi piesa din aplicația Maya FM de pe calculator, cauți alta, schimbi volumul, sari sau pui pauză. Modulul **Muzică** arată piesa pe ecran cât joci. În Controale poți pune taste și pentru pauză și piesa următoare.

- Cere aplicația Maya FM pentru calculator, versiunea 1.4.0 sau mai nouă, deschisă. Sunetul vine din ea, nu din joc; muzica Minecraft tace cât cântă.
- Jocul vorbește cu aplicația doar pe calculatorul tău (`127.0.0.1`), cu o cheie nouă la fiecare pornire, scrisă în `%APPDATA%\Maya FM\minecraft.json`.
- Coperțile se descarcă de la YouTube și SoundCloud.

## Actualizări

- Prin **MayaCraft Launcher** clientul se actualizează singur la pornire.
- În alte launchere apare în meniul principal butonul **Versiune nouă**, care deschide pagina de descărcare. Versiunile vin de la modulul **MayaClient 1.8** de pe site.

## MayaBill

Butonul **MayaBill** din meniul principal sau smaraldul din bara Biroului. Cere modulul **MayaClient** instalat pe site (se livrează separat).

- **Conectează**: jocul arată un cod, tu îl confirmi pe site. Parola nu se scrie în joc. Cheia primită stă doar pe calculatorul tău, în `config/mayacraft-mayabill-SECRET.json`, la fel ca cea a panelului.
- **Folosește cheia**: fără browser. Pe site, la **Client Minecraft → Cheie API**, faci o cheie (doar citire sau acces complet) și o lipești în joc. Cere modulul 1.3.
- După legare, serverele de Minecraft din cont apar singure în Multiplayer, și fără cheia panelului, și se pornesc sau opresc din listă.
- **Serverele mele**: scadența, prețul, reînnoirea și adresa. **Facturi**: plătești din creditul contului; cu cardul plătești numai pe site.
- **Magazin**: planurile și prețurile. Comanda se deschide pe site.
- **Adresa**: alt IP:port liber sau alt nume. Clientul întreabă înainte și propune repornirea serverului.
- Adresa site-ului vine de la `billing_address`, din `gradle.properties`, și se poate scrie și în joc.

## Orice versiune de server

Pachetul include **ViaFabricPlus**: clientul află singur versiunea serverului. Probat pe servere originale 1.8.8, 1.12.2, 1.16.5, 1.20.4, 26.2 și 26.4.1.

- Când apare un Minecraft mai nou decât 26.4.1, serverele de acea versiune merg abia după ce actualizezi clientul sau pui ViaVersion și ViaBackwards pe server.
- Versiunea se poate fixa pentru un singur server, din **Edit** la Multiplayer.
- Unele servere cu anticheat nu acceptă clienți de altă versiune; regula este a lor.
- Merge doar cu `.mrpack`. Dacă instalezi numai jarul, pune și ViaFabricPlus în `mods`.

## Securitate

- Cheia API se trimite numai panelului tău, numai prin `https`, și nu urmează redirecționări.
- Un server de pe internet nu poate trimite jocul să descarce de pe calculatorul sau din rețeaua ta locală prin pachetul de resurse.
- Modurile din pachet au amprentă SHA-512, verificată de launcher. În joc, **Securitate** semnalează orice mod nou sau schimbat.
- Niciun client nu te apără de un mod rău instalat de tine: modurile au aceleași drepturi ca jocul.

## Asistentul AI

Steaua din bara serverului, din **Fișiere** sau din editor deschide **Asistent AI**: scrii ce vrei („pune 50 de locuri”, „de ce nu pornește serverul?”), iar AI-ul citește fișierele și propune schimbări.

- Cere modulul **MayaClient 1.4**, contul de pe site legat, un server activ și un AI pornit de proprietarul site-ului: orice serviciu compatibil OpenAI sau Claude. Cheia lui stă doar pe site.
- Nimic nu se scrie singur. **Vezi** arată rândurile schimbate, **Aplică** le scrie, **Refuză** le aruncă, iar ceasul din colț pune la loc ultima schimbare.
- Fișierele citite pleacă la serviciul AI ales de site, scris sus în fereastră. Parolele, cheile și webhookurile recunoscute se ascund înainte; una scrisă într-un fel neobișnuit poate scăpa.
- AI-ul vede doar serverul deschis, nu poate șterge fișiere, nu dă comenzi și nu scrie decât fișiere text.

## Discord

Profilul arată că joci MayaCraft, unde (meniu, singur, pe mayacraft.biz, pe serverul propriu, în multiplayer) și ce: modul de joc, lumea (normală, Nether, End), jucătorii online pe mayacraft.biz sau că îți administrezi serverele. Are și două butoane: **Intră pe server** și **Cumpără host**. Se pornește o singură dată, de proprietarul site-ului:

1. Fă o aplicație pe [Discord Developer Portal](https://discord.com/developers/applications), cu numele care să apară la „Playing”.
2. Copiază **Application ID** (nu este secret) în Admin → Addon-uri → **MayaClient** (1.3). Clientul îl ia de pe site, deci nu trebuie construit iar. Tot acolo se pot schimba linkurile butoanelor.

Fără modul, același ID se poate pune la `discord_app_id=` în `gradle.properties`, înainte de construire; dacă este pus, are prioritate.

Discord acceptă pe butoane doar linkuri web, nu adrese de Minecraft. Butoanele le văd ceilalți, nu tu pe propriul profil. Adresa altor servere și numele lumilor făcute de ele nu se trimit, iar în modul Streamer nu se spune nici că ești pe serverul tău. Fiecare jucător poate opri funcția din modulul **Discord**.

## Interfața

Butoanele, inventarul, cufărul, craftingul, cuptorul și hotbarul vin din pachetul inclus **MayaCraft UI**. Îl oprești din Setări → Resource Packs.

## Construire

Ai nevoie de JDK 25.

```bash
./gradlew build
```

Jarul apare în `build/libs`. Pachetul `.mrpack` se face apoi cu:

```bash
mkdir -p dist && python3 tools/pack.py tools/moduri.json build/libs/mayacraft-client-2.12.1.jar dist/MayaCraft-Client-2.12.1.mrpack
```
Testul care pornește jocul și încearcă toate ecranele:

```bash
./gradlew runClientGameTest
```

## Texturi

- **Iconițele Biroului** (foldere, fișiere, jucători și celelalte) sunt desenate pentru acest proiect, din `tools/desk_icons.py`.
- **Origin Realms**: iconițele din `assets/mayacraft/textures/gui/icons` și cosmeticele din `assets/mayacraft/cosmetice` și `textures/cosmetice`. Păstrează acordul lor scris și asigură-te că acoperă și clientul distribuit, nu doar site-ul.
- **Gesturile**: 31 de animații din [Emotes Pack](https://voxel.shop/product/3520) de **Cryxow**, modificate pentru acest client; restul de 9 sunt făcute pentru MayaCraft. Emoji-urile sunt din Origin Realms.
- **Iconițele rețelelor** (`social_*.png` și `discord.png`): făcute de **Boxpix Studios**, din pachetul gratuit „Social Icons Pack”. Nu le revinde și nu le prezenta ca fiind ale tale. Linkurile din meniu se pun la `social_links`, în `gradle.properties`.
- **Limbile clientului**: `assets/mayacraft/limbi/texte.txt`, un rând de text pe linie și o coloană pentru fiecare limbă. Limba se alege din bara de sus a meniului sau din bara de jos a Biroului.
- **Fundalul animat**: `assets/mayacraft/clip/meniu.mjpg`. Îl schimbi cu `sh tools/make_clip.sh clip.mp4` (cere ffmpeg).
- **Imaginile de rezervă și cardurile**: capturile din `art/`; imaginile apar în locul filmului doar dacă acesta nu poate fi redat. Ca să le schimbi, înlocuiește `art/fundal_1..4.webp` și rulează `python3 tools/make_backgrounds.py`.
- **Logoul**: animațiile MayaCraft. Se schimbă singur după anotimp (iarnă, primăvară, vară, toamnă), la fel și particulele din fundal.
- Inventarul, cufărul, craftingul, cuptorul și hotbarul sunt desenate pentru acest proiect.
