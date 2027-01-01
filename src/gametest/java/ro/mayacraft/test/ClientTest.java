package ro.mayacraft.test;

import ro.mayacraft.mock.MockStore;
import ro.mayacraft.client.core.Store;
import java.util.Map;
import java.io.IOException;
import ro.mayacraft.client.ui.MayaButton;
import ro.mayacraft.client.core.Lang;
import net.minecraft.client.gui.screens.Screen;
import java.util.function.Supplier;
import java.util.List;
import java.util.ArrayList;
import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Files;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.network.chat.Component;
import org.lwjgl.sdl.SDLKeyboard;
import ro.mayacraft.client.Freecam;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.Module;
import ro.mayacraft.client.desk.DeskScreen;
import ro.mayacraft.client.hud.Hud;
import ro.mayacraft.client.ui.Clip;
import ro.mayacraft.client.ui.HostScreen;
import ro.mayacraft.client.ui.HudEditorScreen;
import ro.mayacraft.client.ui.CosmeticsScreen;
import ro.mayacraft.client.ui.GesturesScreen;
import ro.mayacraft.client.ui.ModulesScreen;
import ro.mayacraft.client.ui.PlayerStage;
import ro.mayacraft.client.ui.SkinScreen;
import ro.mayacraft.client.cosmetic.Skins;
import ro.mayacraft.mock.MockMojang;
import net.minecraft.client.gui.screens.PauseScreen;
import java.nio.file.Path;
import ro.mayacraft.client.core.Cosmetic;
import ro.mayacraft.client.core.Gesture;
import ro.mayacraft.client.core.SkinFile;
import ro.mayacraft.client.cosmetic.AvatarLayers;
import ro.mayacraft.client.cosmetic.Cosmetics;
import ro.mayacraft.client.cosmetic.Gestures;
import net.minecraft.client.CameraType;
import java.time.LocalDate;
import ro.mayacraft.client.ui.NewsScreen;
import ro.mayacraft.client.ui.SecurityScreen;
import ro.mayacraft.client.ui.ServerScreen;
import ro.mayacraft.client.ui.StartServerScreen;
import ro.mayacraft.mock.MockBilling;
import ro.mayacraft.mock.MockPanel;

/** Porneste jocul real si foloseste clientul ca un jucator. */
public final class ClientTest implements FabricClientGameTest {
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void cursor(ClientGameTestContext c, double x, double y) {
        double s = c.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
        c.getInput().setCursorPos(x * s, y * s);
        c.waitTick();
    }

    private static double[] find(ClientGameTestContext c, String text) {
        return c.computeOnClient(mc -> {
            for (var e : mc.gui.screen().children()) {
                if (e instanceof AbstractWidget w && w.getMessage().getString().equals(text)) {
                    return new double[] {w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0};
                }
            }
            throw new AssertionError("Lipseste butonul: " + text);
        });
    }

    private static void click(ClientGameTestContext c, String text) {
        double[] p = find(c, text);
        cursor(c, p[0], p[1]);
        c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTicks(2);
    }

    private static String serverNames(Minecraft mc) {
        ServerList list = ((JoinMultiplayerScreen) mc.gui.screen()).getServers();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < list.size(); i++) b.append(list.get(i).name).append(',');
        return b.toString();
    }

    private static void shot(ClientGameTestContext c, String name) {
        c.waitTicks(16);
        c.takeScreenshot(name);
    }

    private static void press(ClientGameTestContext c, String label, int times) {
        double[] p = c.computeOnClient(mc -> ((DeskScreen) mc.gui.screen()).find(label));
        cursor(c, p[0], p[1]);
        for (int i = 0; i < times; i++) c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTicks(4);
    }

    private static boolean present(ClientGameTestContext c, String label) {
        return c.computeOnClient(mc -> {
            try {
                return ((DeskScreen) mc.gui.screen()).find(label) != null;
            } catch (AssertionError e) {
                return false;
            }
        });
    }

    private static void control(ClientGameTestContext c, int key) {
        // Unealta de test trimite tastele fara modificatori, asa ca facem evenimentul cum il face jocul.
        c.runOnClient(mc -> mc.gui.screen().keyPressed(new KeyEvent(key, SDLKeyboard.SDL_GetKeyFromScancode(key, (short) 0, false), InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER, false)));
        c.waitTicks(4);
    }

    /** Magazinul: plugin cu tot ce ii trebuie, alta versiune, versiunea serverului si un modpack. */
    private static void shop(ClientGameTestContext c, MockPanel panel) {
        Map<String, String> before = Map.copyOf(panel.files);
        try (MockStore web = new MockStore()) {
            Store.mirror = web.url();
            c.waitTicks(20);
            press(c, "Pluginuri", 1);
            c.waitTicks(15);
            shot(c, "06a-magazin");
            press(c, "Instalează Permisiuni", 1);
            c.waitTicks(40);
            check(panel.files.containsKey("/plugins/Permisiuni-2.0.jar") && panel.files.containsKey("/plugins/Librarie-3.1.jar"), "pluginul nu s-a instalat: " + panel.files.keySet());
            press(c, "Instalate", 1);
            c.waitTicks(15);
            shot(c, "06b-instalate");
            press(c, "Schimbă versiunea: Permisiuni", 1);
            c.waitTicks(15);
            shot(c, "06c-versiuni");
            press(c, "Înapoi", 1);
            press(c, "Dezactivează Permisiuni", 1);
            c.waitTicks(20);
            check(panel.files.containsKey("/plugins/Permisiuni-2.0.jar.disabled"), "pluginul nu s-a dezactivat");
            press(c, "Versiune", 1);
            c.waitTicks(15);
            press(c, "26.3", 1);
            c.waitTicks(15);
            shot(c, "06d-versiune-server");
            check(!panel.files.containsKey("/server.jar.vechi"), "a schimbat versiunea fara sa intrebe");
            press(c, "Schimbă", 1);
            c.waitTicks(100);
            check(panel.files.get("/server.jar").equals("PK paper 26.4.1") && panel.files.containsKey("/server.jar.vechi"), "versiunea nu s-a schimbat");
            press(c, "Modpackuri", 1);
            c.waitTicks(15);
            press(c, "Instalează Survival Optimizat", 1);
            c.waitTicks(15);
            shot(c, "06e-modpack");
            press(c, "Instalează", 1);
            c.waitTicks(100);
            check(panel.files.containsKey("/mods/lithium-fabric-0.27.jar") && panel.files.get("/server.jar").equals("PK fabric"), "modpackul nu s-a instalat: " + panel.files.keySet());
            c.waitTicks(10);
            shot(c, "06f-gata");
            press(c, "Închide fereastra", 1);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            Store.mirror = null;
            panel.files.clear();
            panel.files.putAll(before);
            panel.states.put("srv0", "running");
        }
    }

    /** Pagina de pe site se deschide doar dupa intrebarea jocului; aici raspundem nu. */
    private static void refuseLink(ClientGameTestContext c) {
        c.waitForScreen(ConfirmLinkScreen.class);
        c.getInput().pressKey(InputConstants.KEY_ESCAPE);
        c.waitForScreen(DeskScreen.class);
        c.waitTicks(4);
    }

    /** AI-ul citeste fara parole, propune, iar fisierul se scrie doar dupa Aplica si se poate pune la loc. */
    private static void assistant(ClientGameTestContext c, MockPanel panel, MockBilling site) {
        String was = panel.files.get("/server.properties");
        String secret = was + "rcon.password=parolamea\r\n";
        panel.files.put("/server.properties", secret);
        press(c, "Fereastra MayaBill: MayaCraft", 1);
        press(c, "Fereastra Consolă: MayaCraft Survival", 1);
        press(c, "Server MayaCraft Survival", 1);
        shot(c, "08a-bara");
        press(c, "Asistent AI", 1);
        c.waitTicks(15);
        shot(c, "08b-ai");
        site.ai.add("Mă uit în setări.\n<read path=\"/server.properties\"/>\n<list path=\"/plugins\"/>");
        site.ai.add("Pun 50 de locuri și un mesaj de salut. După ce aplici, repornește serverul.\n<edit path=\"/server.properties\"><old>max-players=20</old><new>max-players=50</new></edit>\n"
                + "<write path=\"/plugins/Salut/config.yml\">\n# Mesaj de intrare\nmesaj: 'Bun venit, {name}!'\nsunet: true\n</write>\n<write path=\"/plugins/rau.jar\">x</write>");
        site.ai.add("Fișierele .jar nu le pot scrie, dar restul este gata de aplicat.");
        press(c, "Scrie ce vrei să schimbe", 1);
        c.getInput().typeChars("pune 50 de locuri si un mesaj de salut");
        c.waitTicks(4);
        press(c, "Trimite", 1);
        c.waitTicks(40);
        shot(c, "08c-propuneri");
        List<String> sent = site.requests.stream().filter(r -> r.startsWith("POST ai")).toList();
        check(sent.size() == 3 && sent.get(1).contains("HIDDEN-1") && sent.stream().noneMatch(r -> r.contains("parolamea")), "parola a plecat la AI sau pasii nu sunt trei: " + sent);
        check(sent.get(2).contains("not+proposed"), "AI-ul nu a aflat ca .jar nu merge");
        check(panel.files.get("/server.properties").equals(secret) && !panel.files.containsKey("/plugins/Salut/config.yml"), "a scris fara voie");
        press(c, "Vezi /server.properties", 1);
        shot(c, "08d-diferente");
        press(c, "Aplică /server.properties", 1);
        c.waitTicks(20);
        check(panel.files.get("/server.properties").equals(secret.replace("max-players=20", "max-players=50")), "scris gresit: " + panel.files.get("/server.properties"));
        press(c, "Refuză /plugins/Salut/config.yml", 1);
        press(c, "Pune la loc ultima schimbare", 1);
        press(c, "Pune la loc", 1);
        c.waitTicks(20);
        check(panel.files.get("/server.properties").equals(secret), "nu s-a pus la loc");
        check(!panel.files.containsKey("/plugins/Salut/config.yml"), "a scris ce s-a refuzat");
        shot(c, "08e-la-loc");
        press(c, "Închide fereastra", 1);
        panel.files.put("/server.properties", was);
        press(c, "Fereastra Consolă: MayaCraft Survival", 1);
        press(c, "Fereastra MayaBill: MayaCraft", 1);
    }

    /** Fara cheia panelului, serverul din contul de pe site apare in Multiplayer si pleaca odata cu contul. */
    private static void siteServers(ClientGameTestContext c) {
        try (MockBilling site = new MockBilling()) {
            var account = new ro.mayacraft.client.core.BillingClient(site.url(), MockBilling.TOKEN);
            c.runOnClient(mc -> Host.site(account));
            c.waitTicks(30);
            String names = c.computeOnClient(ClientTest::serverNames);
            check(names.equals("Survival,Prieteni,"), "serverul de pe site nu apare: " + names);
            shot(c, "07m-de-pe-site");
            c.runOnClient(mc -> Host.site(null));
            c.waitTicks(5);
            names = c.computeOnClient(ClientTest::serverNames);
            check(names.equals("Prieteni,"), "serverul de pe site a ramas: " + names);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Contul MayaBill: legare cu cod, reinnoire din credit, magazin, adresa noua si deconectare de pe site. */
    private static void billing(ClientGameTestContext c, MockPanel panel) {
        try (MockBilling site = new MockBilling()) {
            press(c, "MayaBill", 1);
            press(c, "Adresa site-ului", 1);
            control(c, InputConstants.KEY_A);
            c.getInput().typeChars(site.url());
            c.waitTicks(4);
            shot(c, "07a-mayabill");
            press(c, "Conectează", 1);
            refuseLink(c);
            shot(c, "07b-cod");
            check(present(c, "Deschide pagina"), "codul nu mai este pe ecran");
            site.state = "ok";
            c.waitTicks(45);
            check(Files.exists(MayaCraftClient.configDir().resolve("mayacraft-mayabill-SECRET.json")), "contul nu s-a salvat");
            shot(c, "07c-servere");
            press(c, "Pornește Iron 4 GB (Survival)", 1);
            c.waitTicks(100);
            check(site.requests.contains("POST power id=1&signal=start"), "pornirea nu a ajuns: " + site.requests);
            shot(c, "07c2-pornit");
            press(c, "Oprește Iron 4 GB (Survival)", 1);
            check(site.requests.stream().noneMatch(r -> r.contains("signal=stop")), "a oprit fara sa intrebe");
            press(c, "Renunță", 1);
            press(c, "Reînnoiește Iron 4 GB (Survival)", 1);
            c.waitTicks(15);
            check(site.requests.stream().noneMatch(r -> r.startsWith("POST pay")), "a platit fara sa intrebe");
            shot(c, "07d-plata");
            press(c, "Plătește", 1);
            c.waitTicks(15);
            check(site.requests.contains("POST pay id=7"), "plata nu a ajuns: " + site.requests);
            press(c, "Magazin", 1);
            c.waitTicks(15);
            press(c, "1 an", 1);
            shot(c, "07e-magazin");
            press(c, "Cumpără Diamond 8 GB", 1);
            press(c, "Deschide", 1);
            refuseLink(c);
            press(c, "Serverele mele", 1);
            c.waitTicks(15);
            press(c, "Adresa Iron 4 GB (Survival)", 1);
            c.waitTicks(15);
            shot(c, "07f-adresa");
            press(c, "91.99.10.5:25565", 1);
            shot(c, "07g-muta");
            check(site.requests.stream().noneMatch(r -> r.startsWith("POST setip")), "a schimbat IP-ul fara sa intrebe");
            press(c, "Schimbă", 1);
            c.waitTicks(20);
            check(site.requests.contains("POST setip id=1&to=60"), "IP-ul nu s-a schimbat: " + site.requests);
            shot(c, "07h-reporneste");
            press(c, "Repornește", 1);
            c.waitTicks(10);
            check(panel.requests.contains("POST /api/client/servers/srv0/power {\"signal\":\"restart\"}"), "repornirea nu a ajuns");
            panel.states.put("srv0", "running");
            press(c, "Alt domeniu", 1);
            press(c, "numele serverului", 1);
            control(c, InputConstants.KEY_A);
            c.getInput().typeChars("noul-meu");
            c.waitTicks(3);
            press(c, "Salvează", 1);
            press(c, "Schimbă", 1);
            c.waitTicks(20);
            check(site.requests.contains("POST setname id=1&name=noul-meu&domain=2"), "numele nu s-a schimbat: " + site.requests);
            shot(c, "07i-nume");
            site.linked = false;
            press(c, "Citește din nou", 1);
            c.waitTicks(15);
            shot(c, "07j-deconectat");
            check(!Files.exists(MayaCraftClient.configDir().resolve("mayacraft-mayabill-SECRET.json")), "cheia site-ului nu a fost stearsa");
            site.linked = true;
            press(c, "Lipește cheia API", 1);
            c.getInput().typeChars("mck_gresit");
            press(c, "Folosește cheia", 1);
            shot(c, "07k-cheie-gresita");
            press(c, "Lipește cheia API", 1);
            control(c, InputConstants.KEY_A);
            c.getInput().typeChars(MockBilling.TOKEN);
            press(c, "Folosește cheia", 1);
            c.waitTicks(20);
            check(Files.exists(MayaCraftClient.configDir().resolve("mayacraft-mayabill-SECRET.json")), "cheia API nu a legat contul");
            shot(c, "07l-cheie-buna");
            assistant(c, panel, site);
            site.linked = false;
            press(c, "Citește din nou", 1);
            c.waitTicks(15);
            press(c, "Închide fereastra", 1);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** In fiecare limba, textele trebuie sa incapa pe butoane si in panouri. */
    private static void press(ClientGameTestContext c, Cosmetic x) {
        click(c, Lang.t(x.title()));
        c.waitTicks(2);
    }

    /** Dulapul din meniul principal: fiecare raft, probat, imbracat si salvat. */
    private static void cosmetics(ClientGameTestContext c) {
        click(c, "Cosmetice");
        c.waitForScreen(CosmeticsScreen.class);
        shot(c, "15-cosmetice");
        var p = Cosmetics.progress();
        check(!p.unlocked(Cosmetic.of("coroana")), "coroana nu trebuie sa fie gratuita");
        press(c, Cosmetic.of("joben"));
        check(p.worn().get(Cosmetic.Slot.HAT) == Cosmetic.of("joben"), "jobenul nu s-a pus");
        press(c, Cosmetic.of("joben"));
        check(p.worn().isEmpty(), "jobenul nu s-a scos");
        for (int i = 0; i < 1000 * 3600 / 100; i++) for (int j = 0; j < 100; j++) p.second(LocalDate.of(2026, 1, 1).plusDays(i / 300));
        p.level(200);
        List<String> adv = new ArrayList<>();
        for (int i = 0; i < 200; i++) adv.add("test/" + i);
        for (Cosmetic x : Cosmetic.all()) if (!x.rule().advancement().isEmpty()) adv.add(x.rule().advancement());
        p.advancements(adv);
        p.fresh();
        check(p.unlockedCount() == Cosmetic.all().size(), "nu se pot debloca toate: " + p.unlockedCount());
        for (Cosmetic.Slot slot : Cosmetic.Slot.values()) {
            click(c, slot.title);
            for (int page = 0; page < 30; page++) {
                shot(c, "15-" + slot.id() + "-" + page);
                String was = c.computeOnClient(mc -> mc.gui.screen().children().stream().map(e -> e instanceof AbstractWidget w ? w.getMessage().getString() : "").toList().toString());
                double[] at = find(c, slot.title);
                cursor(c, at[0], at[1] + 60);
                c.getInput().scroll(-1);
                c.getInput().scroll(-1);
                c.waitTicks(2);
                String now = c.computeOnClient(mc -> mc.gui.screen().children().stream().map(e -> e instanceof AbstractWidget w ? w.getMessage().getString() : "").toList().toString());
                if (was.equals(now)) break;
            }
        }
        wear("coroana", "aripi_dragon", "pelerina_galaxie", "aerostat_rosu", "hand_mistral_staff", "aura_nestemate", "vulpe");
        click(c, "Pelerine");
        shot(c, "15-imbracat");
        check(Files.exists(MayaCraftClient.configDir().resolve("mayacraft-cosmetice.json")), "cosmeticele nu s-au salvat");
        c.setScreen(TitleScreen::new);
        c.waitForScreen(TitleScreen.class);
    }

    /** O lista falsa in locul celei de la Mojang. */
    private static final class Pals implements ro.mayacraft.client.Friends.Source {
        final List<String> calls = new java.util.concurrent.CopyOnWriteArrayList<>();
        volatile ro.mayacraft.client.Friends.State state = ro.mayacraft.client.Friends.State.OFF;
        final List<ro.mayacraft.client.Friends.Friend> friends = new java.util.concurrent.CopyOnWriteArrayList<>();
        final List<ro.mayacraft.client.Friends.Friend> in = new java.util.concurrent.CopyOnWriteArrayList<>();
        final List<ro.mayacraft.client.Friends.Friend> out = new java.util.concurrent.CopyOnWriteArrayList<>();

        static ro.mayacraft.client.Friends.Friend of(int i, String name) {
            return new ro.mayacraft.client.Friends.Friend(new java.util.UUID(0x4000L + i, 0x8000000000000000L + i), name);
        }

        @Override public ro.mayacraft.client.Friends.State state() { return state; }
        @Override public List<ro.mayacraft.client.Friends.Friend> friends() { return friends; }
        @Override public List<ro.mayacraft.client.Friends.Friend> incoming() { return in; }
        @Override public List<ro.mayacraft.client.Friends.Friend> outgoing() { return out; }
        @Override public com.mojang.authlib.services.response.PresenceStatus status(java.util.UUID id) {
            var all = com.mojang.authlib.services.response.PresenceStatus.values();
            return all[(int) (id.getMostSignificantBits() & 7) % all.length];
        }
        @Override public void add(String name) { calls.add("add " + name); out.add(of(90, name)); }
        @Override public void accept(java.util.UUID id) { calls.add("accept"); friends.addAll(in); in.clear(); }
        @Override public void decline(java.util.UUID id) { calls.add("decline"); in.clear(); }
        @Override public void revoke(java.util.UUID id) { calls.add("revoke"); out.clear(); }
        @Override public void remove(java.util.UUID id) { calls.add("remove"); friends.removeIf(f -> f.id().equals(id)); }
        @Override public void enable(Screen parent) { state = ro.mayacraft.client.Friends.State.READY; Minecraft.getInstance().gui.setScreen(parent); }
    }

    private static void friends(ClientGameTestContext c) throws Exception {
        var real = ro.mayacraft.client.Friends.source;
        Pals p = new Pals();
        try (MockBilling site = new MockBilling()) {
            ro.mayacraft.client.Friends.test = site.url();
            ro.mayacraft.client.Friends.source = p;
            ro.mayacraft.client.Updates.test = site.url();
            ro.mayacraft.client.Updates.check();
            c.waitFor(mc -> ro.mayacraft.client.Updates.version().equals("99.0.0"), 200);
            check(ro.mayacraft.client.Updates.page().toString().equals(site.url() + "/client"), "pagina de descarcare: " + ro.mayacraft.client.Updates.page());
            click(c, "Prieteni");
            c.waitForScreen(ro.mayacraft.client.ui.FriendsScreen.class);
            shot(c, "18a-prieteni-oprit");
            click(c, "Pornește lista de prieteni");
            c.waitTicks(4);
            shot(c, "18b-prieteni-gol");
            String[] names = {"AnaMC", "Bogdan_07", "Vlad", "Steve", "Notch", "jeb_", "Dinnerbone", "Alex"};
            for (int i = 0; i < names.length; i++) p.friends.add(Pals.of(i, names[i]));
            p.in.add(Pals.of(50, "UnNumeFoarteLung"));
            c.waitTicks(4);
            shot(c, "18c-prieteni");
            c.getInput().pressKey(InputConstants.KEY_ESCAPE);
            c.waitForScreen(TitleScreen.class);
            shot(c, "18d-meniu-cerere");
            click(c, "Prieteni");
            click(c, "Acceptă");
            click(c, "Adaugă");
            check(p.calls.equals(List.of("accept")), "nume gol: " + p.calls);
            c.runOnClient(mc -> mc.gui.screen().children().forEach(e -> { if (e instanceof EditBox b) b.setValue("nume rau!"); }));
            click(c, "Adaugă");
            c.runOnClient(mc -> mc.gui.screen().children().forEach(e -> { if (e instanceof EditBox b) b.setValue("Herobrine"); }));
            click(c, "Adaugă");
            check(p.calls.equals(List.of("accept", "add Herobrine")), "adaugarea: " + p.calls);
            check(site.requests.stream().noneMatch(r -> r.contains(" mat")), "a intrebat site-ul fara acord: " + site.requests);
            // Fara sesiune adevarata, cheia se pune direct.
            c.runOnClient(mc -> {
                try {
                    ro.mayacraft.client.PanelStore.save("mayacraft-cosmetice-SECRET.json", new ro.mayacraft.client.PanelStore.Login(site.url() + "#" + mc.getUser().getProfileId() + "#" + mc.getUser().getName(), "ab".repeat(32)));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
            click(c, "Prietenii văd serverul meu: nu");
            c.waitFor(mc -> !ro.mayacraft.client.Friends.server(Pals.of(0, "").id()).isEmpty(), 200);
            c.waitTicks(4);
            shot(c, "18e-prieteni-servere");
            check(c.computeOnClient(mc -> ro.mayacraft.client.Friends.server(Pals.of(1, "").id()).isEmpty()), "adresa rea a fost primita");
            find(c, "Intră");
            check(site.requests.stream().noneMatch(r -> r.contains("matset")), "a trimis un server desi e in meniu");
            click(c, "Șterge prietenul");
            check(!p.calls.contains("remove"), "a sters din prima");
            click(c, "Apasă din nou ca să ștergi");
            check(p.calls.contains("remove"), "nu a sters");
            c.runOnClient(mc -> {
                ro.mayacraft.client.Friends.share(false);
                try {
                    ro.mayacraft.client.PanelStore.clear("mayacraft-cosmetice-SECRET.json");
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        } finally {
            ro.mayacraft.client.Friends.source = real;
            ro.mayacraft.client.Friends.test = null;
        }
        c.setScreen(TitleScreen::new);
        c.waitForScreen(TitleScreen.class);
    }

    private static void music(ClientGameTestContext c) throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("mayafm");
        ro.mayacraft.client.Music.test(dir.resolve("minecraft.json"), null);
        click(c, "Muzică");
        c.waitForScreen(ro.mayacraft.client.ui.MusicScreen.class);
        shot(c, "19a-muzica-inchisa");
        click(c, "Descarcă Maya FM");
        c.waitFor(mc -> !(mc.gui.screen() instanceof ro.mayacraft.client.ui.MusicScreen));
        c.getInput().pressKey(InputConstants.KEY_ESCAPE);
        c.waitForScreen(ro.mayacraft.client.ui.MusicScreen.class);
        try (ro.mayacraft.mock.MockMayaFm fm = new ro.mayacraft.mock.MockMayaFm(dir)) {
            ro.mayacraft.client.Music.test(fm.file, fm.covers());
            c.waitFor(mc -> ro.mayacraft.client.Music.state() != null, 200);
            c.waitTicks(10);
            shot(c, "19b-muzica");
            click(c, "Pornește sau oprește");
            c.waitFor(mc -> !ro.mayacraft.client.Music.playing(), 100);
            click(c, "Piesa următoare");
            c.waitFor(mc -> ro.mayacraft.client.Music.state().song().artist().startsWith("Forma"), 100);
            c.runOnClient(mc -> mc.gui.screen().children().forEach(e -> { if (e instanceof EditBox b) b.setValue("minecraft"); }));
            click(c, "Caută");
            c.waitFor(mc -> ro.mayacraft.client.Music.state().results().size() == 9, 100);
            c.waitTicks(20);
            shot(c, "19c-muzica-cautare");
            double[] p = find(c, "Caută o piesă sau un artist");
            cursor(c, p[0], p[1] + 14 + 26 * 2 + 13);
            c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            c.waitFor(mc -> ro.mayacraft.client.Music.state().song().artist().equals("Кино"), 100);
            double[] v = find(c, "Volum: 80%");
            cursor(c, v[0], v[1]);
            c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            c.waitFor(mc -> Math.abs(ro.mayacraft.client.Music.state().volume() - 1) < 0.05, 100);
            shot(c, "19d-muzica-pusa");
            check(fm.commands.stream().anyMatch(x -> x.contains("\"play\",\"value\":2")), "nu a cerut piesa: " + fm.commands);
            check(fm.refused == 0, "cheia nu a mers");
        }
        // Aplicatia s-a inchis: ecranul revine singur la butonul de pornire.
        c.waitFor(mc -> ro.mayacraft.client.Music.state() == null, 200);
        c.waitTicks(4);
        find(c, "Descarcă Maya FM");
        c.setScreen(TitleScreen::new);
        c.waitForScreen(TitleScreen.class);
    }

    /** Jucatorul 3D din meniu si ecranul de skin, cu un Mojang fals. */
    private static void skins(ClientGameTestContext c) throws Exception {
        c.runOnClient(mc -> wear("coroana", "aripi_dragon", "aerostat_rosu", "hand_mistral_staff", "vulpe"));
        c.waitTicks(40);
        shot(c, "17-meniu-imbracat");
        PlayerStage stage = c.computeOnClient(mc -> (PlayerStage) mc.gui.screen().children().stream().filter(e -> e instanceof PlayerStage).findFirst().orElseThrow());
        double sx = stage.getX() + stage.getWidth() / 2.0;
        double sy = stage.getY() + stage.getHeight() / 2.0;
        c.waitFor(mc -> stage.playing() == null, 400);
        cursor(c, sx - 60, sy - 30);
        shot(c, "17b-priveste-stanga-sus");
        cursor(c, sx + 100, sy + 40);
        shot(c, "17b-priveste-dreapta-jos");
        cursor(c, sx, sy);
        c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTicks(3);
        check(c.computeOnClient(mc -> stage.playing()) != null, "click pe jucator nu face un gest");
        c.waitFor(mc -> stage.playing() == null, 400);
        c.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTick();
        cursor(c, sx + 70, sy);
        c.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTicks(2);
        check(c.computeOnClient(mc -> stage.playing()) == null, "rotirea face si un gest");
        shot(c, "17c-rotit");
        click(c, "Mână");
        c.waitForScreen(CosmeticsScreen.class);
        c.setScreen(TitleScreen::new);
        try (MockMojang m = new MockMojang()) {
            // Contul de test nu este cumparat: se spune de ce, fara nicio cerere.
            click(c, "Schimbă skinul");
            c.waitForScreen(SkinScreen.class);
            click(c, "Pelerine");
            c.waitTicks(10);
            shot(c, "18-skin-fara-cont");
            Skins.testToken = MockMojang.TOKEN;
            Skins.test = m.url();
            click(c, "Skinuri");
            Path dir = Files.createTempDirectory("skinuri");
            for (int i = 0; i < 6; i++) Files.write(dir.resolve("Skin " + "abcdef".charAt(i) + ".png"), MockMojang.skin(i / 6f, i % 2 == 1, i == 4 ? 32 : 64));
            Files.writeString(dir.resolve("rau.png"), "nu este imagine");
            c.runOnClient(mc -> mc.gui.screen().onFilesDrop(List.of(dir.resolve("rau.png"))));
            shot(c, "18b-skin-rau");
            c.runOnClient(mc -> {
                try (var l = Files.list(dir)) {
                    mc.gui.screen().onFilesDrop(l.filter(f -> f.getFileName().toString().startsWith("Skin")).sorted().toList());
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
            check(c.computeOnClient(mc -> {
                try {
                    return Skins.list().size();
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }) == 6, "skinurile nu s-au adaugat");
            click(c, "Skin d");
            shot(c, "18c-skin-probat");
            check(m.requests.isEmpty(), "proba trimite ceva la Mojang: " + m.requests);
            click(c, "Folosește");
            c.waitTicks(20);
            check(m.requests.getLast().contains("POST /minecraft/profile/skins") && m.requests.getLast().contains("\r\n\r\nslim\r\n"), "skinul nu s-a trimis");
            shot(c, "18d-skin-schimbat");
            check(c.computeOnClient(mc -> Skins.own().body().id().getPath().startsWith("skin/")), "skinul nou nu se vede in client");
            click(c, "Pelerine");
            c.waitTicks(20);
            click(c, "Migrator");
            shot(c, "18e-pelerina");
            click(c, "Folosește");
            c.waitTicks(20);
            check(m.active.equals("cape-1"), "pelerina nu s-a schimbat");
            check(c.computeOnClient(mc -> Skins.own().cape() != null), "pelerina noua nu se vede");
            click(c, "Fără pelerină");
            click(c, "Folosește");
            c.waitTicks(20);
            check(m.active.isEmpty() && c.computeOnClient(mc -> Skins.own().cape() == null), "pelerina nu s-a scos");
            m.status = 401;
            click(c, "Migrator");
            click(c, "Folosește");
            c.waitTicks(20);
            shot(c, "18f-sesiune-expirata");
            m.status = 0;
            click(c, "Folosește");
            c.waitTicks(20);
            check(m.active.equals("cape-1"), "dupa o eroare nu se mai poate incerca");
        }
        c.setScreen(TitleScreen::new);
        c.waitForScreen(TitleScreen.class);
        shot(c, "17d-meniu-skin-nou");
        c.runOnClient(mc -> wear());
    }

    /** Skinul ales se vede si in lume, iar jucatorul 3D si in meniul de pauza. */
    private static void skinWorld(ClientGameTestContext c) {
        c.runOnClient(mc -> {
            wear("coroana", "vulpe");
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        });
        shot(c, "19-skin-lume");
        check(c.computeOnClient(mc -> mc.player.getSkin() == Skins.own()), "in lume se vede alt skin");
        c.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        shot(c, "19b-mana");
        c.getInput().pressKey(InputConstants.KEY_ESCAPE);
        c.waitForScreen(PauseScreen.class);
        c.waitTicks(30);
        shot(c, "19c-pauza");
        click(c, "Skinuri");
        c.waitForScreen(SkinScreen.class);
        shot(c, "19d-skin-in-joc");
        c.runOnClient(mc -> {
            wear();
            mc.gui.setScreen(null);
        });
    }

    private static void wear(String... ids) {
        Cosmetics.progress().takeOff();
        for (String id : ids) check(Cosmetics.progress().toggle(Cosmetic.of(id)), id);
        Cosmetics.changed();
    }

    private static void cosmeticsWorld(ClientGameTestContext c, TestSingleplayerContext world) {
        world.getServer().runCommand("clear @a");
        world.getServer().runCommand("time set day");
        String[][] looks = {{"boneta", "aripi_inger", "saxofon", "balon_catel", "pisica"}, {"acvariu", "racheta", "or_neptunes_trident", "balon_dragon", "or_bloomling"},
                {"or_leprechaun_hat", "or_glacial_wings", "or_guitar_acoustic", "balon_phoenix", "aura_inimi"}, {"or_royal_crown", "pelerina_lava", "or_lotus_lantern", "or_sleigh_balloon", "fluture"},
                {"casca_miner", "or_panda_pack", "or_cotton_candy", "balon_simplu", "aura_rune"}, {"coroana", "aripi_inger", "trompeta", "aerostat_curcubeu", "aura_foc"}, {"elice", "rucsac", "or_foam_finger", "aerostat_verde", "aura_toxica"}};
        for (int i = 0; i < looks.length; i++) {
            String[] l = looks[i];
            c.runOnClient(mc -> {
                wear(l);
                Cosmetics.announce(mc, Cosmetic.of(l[0]));
            });
            if (i == looks.length - 1) {
                world.getServer().runCommand("item replace entity @a armor.head with diamond_helmet");
                world.getServer().runCommand("item replace entity @a armor.chest with diamond_chestplate");
            }
            for (CameraType type : new CameraType[] {CameraType.THIRD_PERSON_BACK, CameraType.THIRD_PERSON_FRONT}) {
                c.runOnClient(mc -> mc.options.setCameraType(type));
                c.waitTicks(12);
                c.takeScreenshot("16-lume-" + i + "-" + type.ordinal());
            }
        }
        world.getServer().runCommand("clear @a");
        c.runOnClient(mc -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            wear();
        });
    }

    /** Cosmeticele altui jucator vin de pe site fara cont legat, si pe serverele fara verificare Mojang; ale tale la fel. */
    private static void cosmeticsOfOthers(ClientGameTestContext c) {
        try (MockBilling site = new MockBilling()) {
            java.util.UUID other = java.util.UUID.nameUUIDFromBytes("OfflinePlayer:Alt".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Cosmetics.test = site.url();
            c.runOnClient(mc -> {
                var p = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(other, "Alt"));
                p.setId(1_000_001);
                p.setPos(mc.player.getX() + 1.5, mc.player.getY(), mc.player.getZ());
                mc.level.addEntity(p);
                wear("boneta");
            });
            c.waitFor(mc -> !Cosmetics.look(other).isEmpty(), 400);
            check(c.computeOnClient(mc -> Cosmetics.look(other).get(Cosmetic.Slot.HAT)) == Cosmetic.of("coroana"), "coroana celuilalt lipseste");
            check(c.computeOnClient(mc -> Cosmetics.look(mc.player.getUUID()).get(Cosmetic.Slot.HAT)) == Cosmetic.of("boneta"), "boneta proprie lipseste");
            c.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
            c.waitTicks(10);
            c.takeScreenshot("17-celalalt");
            c.runOnClient(mc -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                wear();
            });
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        } finally {
            Cosmetics.test = null;
        }
    }

    /** Fiecare pagina de gesturi, in mai multe momente. */
    private static void gestures(ClientGameTestContext c) {
        for (int i = 0; i < Gesture.pages(); i++) {
            int page = i;
            GesturesScreen.show(page);
            c.runOnClient(mc -> mc.gui.setScreen(new GesturesScreen(null)));
            for (int k = 0; k < 3; k++) {
                c.waitTicks(9);
                c.takeScreenshot("18-gesturi-" + page + "-" + k);
            }
        }
        GesturesScreen.show(0);
        c.runOnClient(mc -> mc.gui.setScreen(null));
    }

    private static java.util.UUID offline(String name) {
        return java.util.UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** Opt jucatori in rand fac cate o pagina de gesturi; din poze se vede care nu misca. */
    private static void gestureSheets(ClientGameTestContext c, TestSingleplayerContext world) {
        world.getServer().runCommand("time set noon");
        world.getServer().runCommand("gamemode creative @a");
        world.getServer().runCommand("execute as @p at @s run fill ~-9 ~-1 ~-3 ~9 ~-1 ~12 smooth_stone");
        world.getServer().runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 5");
        c.runOnClient(mc -> { mc.options.fov().set(60); });
        c.getInput().resizeWindow(1600, 420);
        for (int i = 0; i < Gesture.pages(); i++) {
            int page = i;
            c.runOnClient(mc -> {
                for (int k = 0; k < 8; k++) {
                    var p = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(offline("G" + page + k), "G" + page + k));
                    p.setId(1_000_100 + k);
                    p.setPos(mc.player.getX() + 7.7 - k * 2.2, mc.player.getY(), mc.player.getZ() + 7);
                    p.setYRot(150);
                    p.yBodyRot = p.yHeadRot = 150;
                    p.yBodyRotO = p.yHeadRotO = 150;
                    p.setOldPosAndRot();
                    mc.level.addEntity(p);
                }
            });
            c.waitTicks(5);
            c.runOnClient(mc -> {
                for (int k = 0; k < 8; k++) ((AvatarLayers) mc.level.getEntity(1_000_100 + k)).mayacraft$layers((byte) (Gestures.FLAG | Gesture.page(page).get(k).code()));
            });
            for (int f = 0; f < 10; f++) {
                c.waitTicks(4);
                c.takeScreenshot("g" + page + "-" + f);
            }
            c.runOnClient(mc -> { for (int k = 0; k < 8; k++) mc.level.removeEntity(1_000_100 + k, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED); });
            c.waitTicks(3);
        }
    }

    private static void dancer(ClientGameTestContext c, java.util.UUID other) {
        c.runOnClient(mc -> {
            var p = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(other, "Dansator"));
            p.setId(1_000_002);
            p.setPos(mc.player.getX() + 2, mc.player.getY(), mc.player.getZ());
            p.setOldPosAndRot();
            mc.level.addEntity(p);
        });
    }

    /** Un gest trece prin server ca straturi de skin si se vede la fel pe alt jucator; straturile adevarate revin. */
    private static void gesturesWorld(ClientGameTestContext c) {
        java.util.UUID other = java.util.UUID.nameUUIDFromBytes("OfflinePlayer:Dansator".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        dancer(c, other);
        // Skinul ales in meniu se anunta jucatorului abia aparut; anuntul trece singur.
        c.waitTicks(3);
        c.waitFor(mc -> ((AvatarLayers) mc.player).mayacraft$layers() >= 0, 40);
        byte mine = c.computeOnClient(mc -> ((AvatarLayers) mc.player).mayacraft$layers());
        check(mine >= 0, "bitul de gest este pus degeaba");
        for (String id : new String[] {"griddy", "backflip", "sit", "pushups", "cartwheel", "kiss", "heart"}) {
            Gesture g = Gesture.of(id);
            c.runOnClient(mc -> Gestures.play(mc, g));
            c.waitFor(mc -> ((AvatarLayers) mc.player).mayacraft$layers() == (byte) (Gestures.FLAG | g.code()), 40);
            // Celalalt jucator primeste exact octetul dat de server.
            c.runOnClient(mc -> ((AvatarLayers) mc.level.getPlayerByUUID(other)).mayacraft$layers(((AvatarLayers) mc.player).mayacraft$layers()));
            c.waitTicks(3);
            check(c.computeOnClient(mc -> Gestures.playing(other)) == g, id + " nu a ajuns la celalalt");
            check(c.computeOnClient(mc -> mc.options.getCameraType()) == CameraType.THIRD_PERSON_BACK, "camera nu s-a mutat");
            c.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
            c.waitTicks(8);
            c.takeScreenshot("19-gest-" + id);
            c.waitFor(mc -> ((AvatarLayers) mc.player).mayacraft$layers() == mine, 40);
            c.runOnClient(mc -> {
                ((AvatarLayers) mc.level.getPlayerByUUID(other)).mayacraft$layers(mine);
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            });
            c.getInput().holdKeyFor(o -> o.keyUp, 8);
            c.waitFor(mc -> Gestures.playing(mc.player.getUUID()) == null, 60);
            c.waitFor(mc -> mc.options.getCameraType() == CameraType.FIRST_PERSON, 20);
            c.runOnClient(mc -> {
                var p = mc.level.getPlayerByUUID(other);
                p.setPos(mc.player.getX() + 2, mc.player.getY(), mc.player.getZ());
            });
            c.waitTicks(20);
            c.waitFor(mc -> Gestures.playing(other) == null, 200);
        }
    }

    /** Toate gesturile, pe acelasi drum: tasta, server, celalalt jucator. */
    private static void gesturesAll(ClientGameTestContext c) {
        java.util.UUID other = offline("Dansator");
        byte mine = c.computeOnClient(mc -> ((AvatarLayers) mc.player).mayacraft$layers());
        for (Gesture g : Gesture.all()) {
            // Al doilea cerut imediat dupa primul nu se pierde.
            c.runOnClient(mc -> Gestures.play(mc, g));
            c.waitFor(mc -> ((AvatarLayers) mc.player).mayacraft$layers() == (byte) (Gestures.FLAG | g.code()), 60);
            c.runOnClient(mc -> ((AvatarLayers) mc.level.getPlayerByUUID(other)).mayacraft$layers(((AvatarLayers) mc.player).mayacraft$layers()));
            c.waitTicks(2);
            check(c.computeOnClient(mc -> Gestures.playing(other) == g && Gestures.playing(mc.player.getUUID()) == g), g.id() + " nu a pornit");
        }
        c.waitFor(mc -> ((AvatarLayers) mc.player).mayacraft$layers() == mine, 40);
        c.runOnClient(mc -> mc.options.keyShift.setDown(true));
        c.waitTicks(25);
        Gesture first = Gesture.all().getFirst();
        c.runOnClient(mc -> Gestures.play(mc, first));
        check(c.computeOnClient(mc -> Gestures.playing(mc.player.getUUID())) != first, "gest in timp ce esti aplecat");
        c.waitTicks(2);
        c.takeScreenshot("19-gest-aplecat");
        c.runOnClient(mc -> mc.options.keyShift.setDown(false));
        c.waitTicks(15);
    }

    /** Pe un server care nu stie skinurile, celalalt il vede pe cel de la Mojang; la schimbare il cauta din nou. */
    private static void skinOfOthers(ClientGameTestContext c) {
        java.util.UUID other = offline("Dansator");
        var before = Skins.source;
        var shown = new java.util.concurrent.atomic.AtomicReference<net.minecraft.world.entity.player.PlayerSkin>();
        var asked = new java.util.concurrent.CopyOnWriteArrayList<String>();
        try {
            SkinFile[] files = {SkinFile.read(MockMojang.skin(0.1f, false, 64)), SkinFile.read(MockMojang.skin(0.6f, true, 64))};
            var skins = c.computeOnClient(mc -> List.of(Skins.of(files[0], false), Skins.of(files[1], true)));
            shown.set(skins.get(0));
            Skins.source = who -> {
                if (who.id().equals(other)) asked.add(who.name());
                return java.util.concurrent.CompletableFuture.completedFuture(java.util.Optional.of(shown.get()));
            };
            c.runOnClient(mc -> {
                mc.level.getPlayerByUUID(other).discard();
                Skins.forget();
            });
            c.waitTicks(3);
            dancer(c, other);
            c.waitFor(mc -> ((net.minecraft.client.player.AbstractClientPlayer) mc.level.getPlayerByUUID(other)).getSkin() == skins.get(0), 100);
            check(asked.equals(List.of("Dansator")), "cereri la Mojang: " + asked);
            c.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
            c.waitTicks(5);
            c.takeScreenshot("19-skin-celalalt");
            shown.set(skins.get(1));
            // Anuntul meu pleaca prin server; celalalt client primeste acelasi octet.
            c.runOnClient(mc -> Gestures.skinChanged());
            c.waitFor(mc -> ((AvatarLayers) mc.player).mayacraft$layers() == (byte) (Gestures.FLAG | Gesture.SKIN_CODE), 60);
            c.runOnClient(mc -> ((AvatarLayers) mc.level.getPlayerByUUID(other)).mayacraft$layers(((AvatarLayers) mc.player).mayacraft$layers()));
            c.waitFor(mc -> ((net.minecraft.client.player.AbstractClientPlayer) mc.level.getPlayerByUUID(other)).getSkin() == skins.get(1), 200);
            check(asked.size() == 2, "cereri la Mojang: " + asked);
            check(c.computeOnClient(mc -> Gestures.playing(other)) == null, "anuntul de skin face un gest");
            c.takeScreenshot("19-skin-celalalt-nou");
            c.waitFor(mc -> ((AvatarLayers) mc.player).mayacraft$layers() >= 0, 40);
            c.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        } finally {
            Skins.source = before;
        }
    }

    private static void languages(ClientGameTestContext c) {
        click(c, "RO");
        shot(c, "13-limba");
        click(c, "Deutsch");
        c.waitForScreen(TitleScreen.class);
        check(MayaCraftClient.config().language.equals("de"), "limba nu s-a salvat");
        find(c, "Einzelspieler");
        List<String> cut = new ArrayList<>();
        for (String code : Lang.CODES) {
            c.runOnClient(mc -> MayaCraftClient.language(code));
            List<Supplier<Screen>> screens = List.of(TitleScreen::new, () -> new ModulesScreen(null), () -> new HostScreen(null), () -> new SecurityScreen(null), () -> new ServerScreen(null), () -> new NewsScreen(null), () -> new HudEditorScreen(null), () -> new CosmeticsScreen(null), () -> new SkinScreen(null), () -> new ro.mayacraft.client.ui.FriendsScreen(null), () -> new ro.mayacraft.client.ui.MusicScreen(null));
            for (int i = 0; i < screens.size(); i++) {
                var make = screens.get(i);
                c.setScreen(make::get);
                c.waitTicks(3);
                c.runOnClient(mc -> mc.gui.screen().children().forEach(e -> {
                    if (e instanceof MayaButton b && b.cut()) cut.add(code + ": " + b.getMessage().getString());
                }));
                if (code.equals("de") || code.equals("ru")) c.takeScreenshot("14-" + code + "-" + i);
            }
            c.runOnClient(mc -> {
                for (Module m : Module.values()) {
                    if (mc.font.width(Lang.t(m.title)) > 64) cut.add(code + ": " + Lang.t(m.title));
                    if (mc.font.width(Lang.t(m.description)) > 380) cut.add(code + ": " + Lang.t(m.description));
                }
                for (String s : new String[] {"Adresa panelului Pterodactyl", "Cheia API a contului (Account > API Credentials)", "Moduri noi sau schimbate: {0}. Tu le-ai pus?", "Gata! Serverele Minecraft sunt acum și la Multiplayer.", "Nu am găsit servere Minecraft în cont."})
                    if (mc.font.width(Lang.t(s)) > 380) cut.add(code + ": " + Lang.t(s));
                for (Cosmetic x : Cosmetic.all()) if (mc.font.width(Lang.t(x.title())) > 116) cut.add(code + ": " + Lang.t(x.title()) + " " + mc.font.width(Lang.t(x.title())));
                for (Cosmetic.Slot x : Cosmetic.Slot.values()) if (mc.font.width(Lang.t(x.title)) > 90) cut.add(code + ": " + Lang.t(x.title));
                // Butoane care apar doar cu contul legat sau dupa o deconectare.
                if (mc.font.width(Lang.t("Deconectează")) > 83 || mc.font.width(Lang.t("Arată toate ({0})", 99)) > 122 || mc.font.width(Lang.t("Pornește și intră")) > 131 || mc.font.width(Lang.t("Reconectează ({0})", 10)) > 171) cut.add(code + ": butoane host");
                if (mc.font.width(Lang.t("Adresa (IP sau domeniu, cu port dacă e nevoie)")) > 260) cut.add(code + ": Adresa (IP");
            });
        }
        c.runOnClient(mc -> MayaCraftClient.language("ro"));
        c.setScreen(TitleScreen::new);
        check(cut.isEmpty(), "texte care nu incap: " + cut);
    }

    /** Biroul: consola, fisiere, editor, jucatori si ferestre. */
    private static void desk(ClientGameTestContext c, MockPanel panel) {
        c.waitTicks(20);
        c.getInput().typeChars("say salut");
        c.getInput().pressKey(InputConstants.KEY_RETURN);
        c.waitTicks(10);
        check(panel.socketMessages.stream().anyMatch(m -> m.contains("\"send command\",\"args\":[\"say salut\"]")), "comanda nu a ajuns: " + panel.socketMessages);
        c.getInput().typeChars("gam");
        shot(c, "05b-consola");
        c.getInput().pressKey(InputConstants.KEY_TAB);
        c.getInput().pressKey(InputConstants.KEY_TAB);
        c.getInput().pressKey(InputConstants.KEY_RETURN);
        c.waitTicks(5);
        check(panel.socketMessages.stream().anyMatch(m -> m.contains("[\"gamerule\"]")), "Tab nu completeaza: " + panel.socketMessages);

        press(c, "Fișiere", 1);
        c.waitTicks(10);
        press(c, "server.properties", 1);
        shot(c, "05e-fisiere");
        press(c, "Editează server.properties", 1);
        c.waitTicks(10);
        check(present(c, "Text"), "editorul nu s-a deschis");
        c.getInput().pressKey(InputConstants.KEY_DOWN);
        c.getInput().pressKey(InputConstants.KEY_END);
        for (int i = 0; i < 4; i++) c.getInput().pressKey(InputConstants.KEY_BACKSPACE);
        // typeChars ocoleste sistemul de operare: verificam si ca fereastra chiar primeste litere.
        check(c.computeOnClient(mc -> org.lwjgl.sdl.SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle())), "editorul nu cere litere de la tastatura");
        c.getInput().typeChars("hard");
        shot(c, "05f-editor");
        // Serverul schimba fisierul intre timp: trebuie sa intrebe inainte.
        String old = panel.files.get("/server.properties");
        panel.files.put("/server.properties", old + "nou=1\r\n");
        control(c, InputConstants.KEY_S);
        c.waitTicks(10);
        check(!panel.files.get("/server.properties").contains("hard"), "a inlocuit fisierul fara sa intrebe");
        shot(c, "05g-conflict");
        press(c, "Înlocuiește", 1);
        c.waitTicks(10);
        check(panel.files.get("/server.properties").equals(old.replace("easy", "hard")), "salvarea a stricat fisierul: " + panel.files.get("/server.properties"));
        c.getInput().typeChars("x");
        c.waitTicks(2);
        press(c, "Salvează", 1);
        c.waitTicks(10);
        check(panel.files.get("/server.properties").equals(old.replace("easy", "hardx")), "butonul Salveaza nu salveaza");
        c.getInput().typeChars("x");
        press(c, "Închide fereastra", 1);
        check(present(c, "Închide"), "editorul nesalvat s-a inchis fara intrebare");
        press(c, "Închide", 1);
        check(!present(c, "Text"), "editorul nu s-a inchis");

        press(c, "Fișier nou", 1);
        c.getInput().typeChars("nota.txt");
        c.getInput().pressKey(InputConstants.KEY_RETURN);
        c.waitTicks(15);
        check(panel.files.containsKey("/nota.txt"), "fisierul nu s-a creat");
        press(c, "nota.txt", 1);
        press(c, "Șterge nota.txt", 1);
        check(panel.files.containsKey("/nota.txt"), "a sters fara sa intrebe");
        press(c, "Șterge", 1);
        c.waitTicks(15);
        check(!panel.files.containsKey("/nota.txt"), "fisierul nu s-a sters");
        press(c, "plugins", 2);
        c.waitTicks(10);
        shot(c, "05h-fisiere");
        press(c, "Închide fereastra", 1);

        press(c, "Jucători", 1);
        c.waitTicks(15);
        press(c, "Jucător Notch", 1);
        press(c, "Citește date", 1);
        c.waitTicks(15);
        shot(c, "05i-jucatori");
        for (String item : new String[] {"Diamond Sword", "Stone x64", "Golden Apple x12", "Ender Pearl x3"}) check(present(c, item), "lipseste din inventar: " + item);
        press(c, "Kick", 1);
        c.getInput().typeChars("test");
        c.getInput().pressKey(InputConstants.KEY_RETURN);
        c.waitTicks(5);
        check(panel.socketMessages.stream().anyMatch(m -> m.contains("[\"kick Notch test\"]")), "kick nu a ajuns: " + panel.socketMessages);

        // Lipirea de marginea stanga si iconitele de dedesubt.
        double[] title = c.computeOnClient(mc -> ((DeskScreen) mc.gui.screen()).find("Ascunde"));
        cursor(c, title[0] - 60, title[1]);
        c.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTick();
        cursor(c, 100, 60);
        cursor(c, 0, 60);
        c.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTicks(3);
        shot(c, "05j-lipit");
        press(c, "Închide fereastra", 1);
        press(c, "Ascunde", 1);
        press(c, "Server MayaCraft Lobby", 1);
        shot(c, "05k-birou");
        press(c, "RO", 1);
        shot(c, "05n-limbi");
        press(c, "Русский", 1);
        press(c, "Fereastra Консоль: MayaCraft Survival", 1);
        shot(c, "05o-rusa");
        press(c, "RU", 1);
        press(c, "English", 1);
        check(MayaCraftClient.config().language.equals("en"), "limba nu s-a salvat");
        press(c, "Players", 1);
        shot(c, "05p-engleza");
        press(c, "Close window", 1);
        press(c, "EN", 1);
        press(c, "Română", 1);
        press(c, "Ascunde", 1);
        press(c, "Fereastra Consolă: MayaCraft Survival", 1);
        press(c, "Ține pe ecran când joci", 1);
    }

    @Override
    public void runTest(ClientGameTestContext c) {
        try {
            run(c);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void run(ClientGameTestContext c) throws Exception {
        // MAYA_PROBA=gesturi: doar plansele cu toate gesturile, in cateva minute.
        if ("gesturi".equals(System.getenv("MAYA_PROBA"))) {
            c.waitForScreen(TitleScreen.class);
            c.getInput().resizeWindow(320, 240);
            try (TestSingleplayerContext world = c.worldBuilder().create()) {
                world.getConnection().waitForChunksRender();
                gestureSheets(c, world);
                gesturesWorld(c);
                gesturesAll(c);
                skinOfOthers(c);
            }
            return;
        }
        // Datele pentru Discord vin de pe site; pe calculatorul de test un Discord fals le poate citi.
        MockBilling discord = new MockBilling();
        ro.mayacraft.client.Discord.test = discord.url();
        c.waitForScreen(TitleScreen.class);
        c.getInput().resizeWindow(1280, 720);
        c.runOnClient(mc -> {
            mc.options.guiScale().set(3);
            mc.options.renderDistance().set(3);
            mc.options.simulationDistance().set(5);
            mc.resizeGui();
        });
        cursor(c, 200, 120);
        c.waitTicks(15);
        shot(c, "01-meniu");
        check(c.computeOnClient(mc -> mc.getResourcePackRepository().getSelectedIds().stream().anyMatch(id -> id.contains("mayacraft_ui"))), "pachetul de texturi nu e pornit");
        find(c, "mayacraft.biz");
        find(c, "Discord");
        find(c, "YouTube");
        find(c, "TikTok");
        int before0 = Clip.uploads();
        c.waitTicks(60);
        check(Clip.uploads() > before0 + 5, "fundalul nu se misca: " + (Clip.uploads() - before0));
        c.takeScreenshot("01b-meniu-miscat");
        c.runOnClient(mc -> MayaCraftClient.config().get(Module.BOOST).enabled = true);
        int stopped = c.computeOnClient(mc -> Clip.uploads());
        shot(c, "01c-meniu-boost");
        c.waitTicks(60);
        check(Clip.uploads() > stopped + 5, "filmul se opreste cu FPS Boost");
        c.runOnClient(mc -> MayaCraftClient.config().get(Module.BOOST).enabled = false);

        cosmetics(c);
        skins(c);
        friends(c);
        music(c);
        click(c, "Noutăți");
        c.waitForScreen(NewsScreen.class);
        shot(c, "02-noutati");
        click(c, "Înapoi");
        click(c, "Securitate");
        c.waitForScreen(SecurityScreen.class);
        shot(c, "02b-securitate");
        click(c, "Înapoi");
        click(c, "Setări");
        c.waitForScreen(OptionsScreen.class);
        shot(c, "02c-setari");
        c.getInput().pressKey(InputConstants.KEY_ESCAPE);
        c.waitForScreen(TitleScreen.class);

        check(MayaCraftClient.config().serverAddress.equals("mayacraft.biz"), "adresa implicita lipseste");
        click(c, "Schimbă serverul");
        c.waitForScreen(ServerScreen.class);
        c.runOnClient(mc -> mc.gui.screen().children().forEach(e -> { if (e instanceof EditBox b) b.setValue(""); }));
        c.getInput().typeChars("nu e adresa!!");
        click(c, "Salvează");
        check(c.computeOnClient(mc -> mc.gui.screen() instanceof ServerScreen), "adresa gresita a fost acceptata");
        c.runOnClient(mc -> mc.gui.screen().children().forEach(e -> { if (e instanceof EditBox b) b.setValue("127.0.0.1:1"); }));
        shot(c, "03-server");
        click(c, "Salvează");
        c.waitForScreen(TitleScreen.class);
        check(MayaCraftClient.config().serverAddress.equals("127.0.0.1:1"), "adresa nu s-a salvat");

        c.runOnClient(mc -> {
            mc.options.skipMultiplayerWarning = true;
            ServerList own = new ServerList(mc);
            own.load();
            while (own.size() > 0) own.remove(own.get(0));
            own.add(new ServerData("Prieteni", "127.0.0.1:9", ServerData.Type.OTHER), false);
            own.save();
        });
        MockPanel panel = new MockPanel();
        click(c, "Multiplayer");
        c.waitForScreen(JoinMultiplayerScreen.class);
        click(c, "Hostul meu");
        c.waitForScreen(HostScreen.class);
        c.runOnClient(mc -> {
            var boxes = mc.gui.screen().children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList();
            boxes.get(0).setValue(panel.url());
            boxes.get(1).setValue("ptlc_test");
        });
        shot(c, "04-host-login");
        click(c, "Conectează");
        c.waitFor(mc -> Host.client() != null && Host.stats("srv2") != null);
        shot(c, "05-host-servere");
        click(c, "Arată toate (5)");
        shot(c, "05a-host-toate");
        click(c, "Doar Minecraft");

        click(c, "Fișiere: MayaCraft Survival");
        c.waitForScreen(DeskScreen.class);
        c.waitTicks(5);
        press(c, "ops.json", 1);
        press(c, "Închide fereastra", 1);
        c.getInput().pressKey(InputConstants.KEY_ESCAPE);
        c.waitForScreen(HostScreen.class);
        click(c, "Magazin: MayaCraft Survival");
        c.waitForScreen(DeskScreen.class);
        shop(c, panel);
        c.getInput().pressKey(InputConstants.KEY_ESCAPE);
        c.waitForScreen(HostScreen.class);
        click(c, "Consola MayaCraft Survival");
        c.waitForScreen(DeskScreen.class);
        desk(c, panel);
        billing(c, panel);
        c.getInput().pressKey(InputConstants.KEY_ESCAPE);
        c.waitForScreen(HostScreen.class);
        click(c, "Înapoi");
        c.waitForScreen(JoinMultiplayerScreen.class);
        c.waitTicks(5);
        String names = c.computeOnClient(ClientTest::serverNames);
        check(names.equals("MayaCraft Survival,MayaCraft Lobby,Test,Prieteni,"), "lista Multiplayer: " + names);
        c.waitTicks(20);
        shot(c, "05c-multiplayer");

        c.runOnClient(mc -> ((JoinMultiplayerScreen) mc.gui.screen()).join(((JoinMultiplayerScreen) mc.gui.screen()).getServers().get(2)));
        c.waitForScreen(StartServerScreen.class);
        shot(c, "05d-oprit");
        click(c, "Pornește și intră");
        c.waitTicks(20);
        check(panel.requests.stream().anyMatch(r -> r.equals("POST /api/client/servers/srv2/power {\"signal\":\"start\"}")), "comanda start nu a ajuns: " + panel.requests);
        shot(c, "05e-porneste");
        click(c, "Înapoi");
        c.setScreen(TitleScreen::new);
        c.waitForScreen(TitleScreen.class);
        // In joc: tasta B deschide biroul, iar consola fixata ramane pe ecran.
        c.getInput().resizeWindow(320, 240);
        try (TestSingleplayerContext world = c.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            c.getInput().resizeWindow(1280, 720);
            c.runOnClient(mc -> mc.resizeGui());
            shot(c, "05l-fixat");
            c.getInput().pressKey(InputConstants.KEY_B);
            c.waitForScreen(DeskScreen.class);
            press(c, "Server MayaCraft Lobby", 1);
            press(c, "Jucători", 1);
            c.waitTicks(15);
            press(c, "Jucător Notch", 1);
            press(c, "Citește date", 1);
            c.waitTicks(15);
            check(present(c, "Stone x64"), "inventarul nu se citeste in joc");
            shot(c, "05m-birou-joc");
            press(c, "Închide fereastra", 1);
            c.getInput().pressKey(InputConstants.KEY_ESCAPE);
            c.waitTicks(2);
            check(c.computeOnClient(mc -> mc.gui.screen() == null), "biroul nu se inchide in joc");
        }
        c.waitForScreen(TitleScreen.class);
        click(c, "Multiplayer");
        c.waitForScreen(JoinMultiplayerScreen.class);
        click(c, "Hostul meu");
        click(c, "Deconectează");
        check(!Files.exists(MayaCraftClient.configDir().resolve("mayacraft-panel-SECRET.json")), "cheia nu a fost stearsa");
        click(c, "Înapoi");
        siteServers(c);
        c.waitTicks(5);
        names = c.computeOnClient(ClientTest::serverNames);
        check(names.equals("Prieteni,"), "dupa deconectare: " + names);
        panel.close();

        c.setScreen(() -> new DisconnectedScreen(new TitleScreen(), Component.literal("Conexiune pierdută"), Component.literal("Test")));
        check(c.computeOnClient(mc -> mc.gui.screen().children().stream().noneMatch(e -> e instanceof AbstractWidget w && w.getMessage().getString().startsWith("Reconectează"))),
                "Reconectează apare fara un server anterior");
        c.setScreen(TitleScreen::new);
        c.waitForScreen(TitleScreen.class);

        // Fara placa video, o fereastra mare ia procesorul de la generarea lumii.
        c.getInput().resizeWindow(320, 240);
        try (TestSingleplayerContext world = c.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            c.getInput().resizeWindow(1280, 720);
            c.runOnClient(mc -> mc.resizeGui());
            world.getServer().runCommand("item replace entity @a armor.head with diamond_helmet[damage=300]");
            world.getServer().runCommand("item replace entity @a armor.chest with iron_chestplate");
            world.getServer().runCommand("item replace entity @a weapon.mainhand with diamond_sword[damage=700]");
            world.getServer().runCommand("effect give @a speed 95 1");
            world.getServer().runCommand("effect give @a night_vision infinite");
            c.waitTicks(20);
            c.getInput().holdKey(o -> o.keyUp);
            for (int i = 0; i < 4; i++) c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            check(MayaCraftClient.LEFT.count(System.currentTimeMillis()) >= 1, "CPS nu numara");
            c.waitTicks(5);
            c.takeScreenshot("06-hud");
            c.getInput().releaseKey(o -> o.keyUp);

            c.getInput().holdKey(InputConstants.KEY_C);
            c.waitTicks(25);
            check(MayaCraftClient.zoomFactor() < 0.3f, "zoom nu merge");
            check(c.computeOnClient(mc -> mc.gameRenderer.mainCamera().getFov()) < 30, "zoomul nu mareste imaginea");
            c.takeScreenshot("07-zoom");
            c.getInput().releaseKey(InputConstants.KEY_C);
            c.waitTicks(25);
            check(MayaCraftClient.zoomFactor() > 0.95f, "zoom nu revine");
            check(!c.computeOnClient(mc -> mc.options.smoothCamera), "camera a ramas lenta");

            var body = c.computeOnClient(mc -> mc.player.position());
            c.getInput().pressKey(InputConstants.KEY_V);
            c.waitTick();
            check(Freecam.active(), "freecam nu porneste");
            c.getInput().holdKey(o -> o.keyDown);
            c.getInput().holdKey(o -> o.keyJump);
            c.waitTicks(12);
            c.getInput().releaseKey(o -> o.keyDown);
            c.getInput().releaseKey(o -> o.keyJump);
            c.getInput().moveCursor(0, 150);
            c.waitTicks(3);
            c.takeScreenshot("07b-freecam");
            check(c.computeOnClient(mc -> mc.player.position().distanceTo(body)) < 0.01, "jucatorul s-a miscat in freecam");
            check(Freecam.position().distanceTo(body) > 3, "camera nu s-a miscat");
            check(c.computeOnClient(mc -> mc.gameRenderer.mainCamera().position().distanceTo(Freecam.position())) < 0.01, "imaginea nu urmeaza freecam");
            float pitch = Freecam.pitch();
            c.runOnClient(mc -> mc.player.turn(0, 100));
            check(Freecam.pitch() > pitch + 10, "freecam nu se roteste");
            c.getInput().pressKey(InputConstants.KEY_V);
            c.waitTick();
            check(!Freecam.active(), "freecam nu se opreste");
            world.getServer().runCommand("gamemode survival @a");
            c.getInput().pressKey(o -> o.keyInventory);
            shot(c, "07c-inventar");
            c.getInput().pressKey(InputConstants.KEY_ESCAPE);
            c.runOnClient(mc -> mc.pauseGame(false));
            shot(c, "07d-pauza");
            c.getInput().pressKey(InputConstants.KEY_ESCAPE);
            for (String block : new String[] {"chest", "crafting_table", "furnace"}) {
                world.getServer().runCommand("execute at @p run setblock ~ ~ ~2 " + block);
                world.getServer().runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 30");
                c.waitTicks(10);
                c.getInput().pressKey(o -> o.keyUse);
                c.waitFor(mc -> mc.gui.screen() != null);
                shot(c, "07e-" + block);
                c.getInput().pressKey(InputConstants.KEY_ESCAPE);
                c.waitTicks(2);
            }
            world.getServer().runCommand("execute at @p run setblock ~ ~ ~2 air");
            world.getServer().runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 0");
            c.waitTicks(5);
            c.runOnClient(mc -> { for (Module m : new Module[] {Module.MEMORY, Module.SPEED, Module.DAY}) MayaCraftClient.config().get(m).enabled = true; });
            c.waitTicks(3);
            c.takeScreenshot("07f-hud-nou");
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("mayafm");
            try (ro.mayacraft.mock.MockMayaFm fm = new ro.mayacraft.mock.MockMayaFm(dir)) {
                ro.mayacraft.client.Music.test(fm.file, fm.covers());
                fm.now = 1;
                c.waitFor(mc -> ro.mayacraft.client.Music.playing(), 200);
                c.waitTicks(20);
                c.takeScreenshot("07g-hud-muzica");
                c.getInput().pressKey(InputConstants.KEY_N);
                c.waitForScreen(ro.mayacraft.client.ui.MusicScreen.class);
                shot(c, "07g-muzica-in-joc");
                c.getInput().pressKey(InputConstants.KEY_ESCAPE);
                c.waitTicks(3);
                check(c.computeOnClient(mc -> mc.gui.screen() == null), "ecranul de muzica nu se inchide");
            }
            c.waitFor(mc -> ro.mayacraft.client.Music.state() == null, 200);
            c.getInput().pressKey(InputConstants.KEY_RSHIFT);
            c.waitForScreen(ModulesScreen.class);
            click(c, "Sprint");
            check(MayaCraftClient.config().on(Module.SPRINT), "comutatorul nu merge");
            shot(c, "08-module");
            String before = c.computeOnClient(mc -> mc.options.particles().get() + " " + mc.options.cloudStatus().get() + " " + mc.options.biomeBlendRadius().get());
            click(c, "FPS Boost");
            check(c.computeOnClient(mc -> mc.options.biomeBlendRadius().get()) == 0, "boost nu se aplica");
            click(c, "FPS Boost");
            String after = c.computeOnClient(mc -> mc.options.particles().get() + " " + mc.options.cloudStatus().get() + " " + mc.options.biomeBlendRadius().get());
            check(before.equals(after), "boost nu reface setarile: " + before + " / " + after);
            click(c, "Editează HUD");
            c.waitForScreen(HudEditorScreen.class);
            Hud.Box b = c.computeOnClient(mc -> Hud.box(Module.KEYSTROKES, mc.gui.screen().width, mc.gui.screen().height, true));
            cursor(c, b.x() + 10, b.y() + 5);
            c.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
            c.waitTick();
            cursor(c, b.x() + 130, b.y() - 20);
            c.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
            c.waitTick();
            Hud.Box moved = c.computeOnClient(mc -> Hud.box(Module.KEYSTROKES, mc.gui.screen().width, mc.gui.screen().height, true));
            check(Math.abs(moved.x() - b.x() - 120) <= 6, "tragerea nu merge: " + b + " -> " + moved);
            c.getInput().scroll(1);
            shot(c, "09-editor");
            click(c, "Gata");
            c.getInput().pressKey(InputConstants.KEY_ESCAPE);
            c.waitTicks(5);
            c.getInput().holdKeyFor(o -> o.keyUp, 15);
            c.getInput().holdKey(o -> o.keyUp);
            c.waitTicks(5);
            check(c.computeOnClient(mc -> mc.player.isSprinting()), "toggle sprint nu alearga");
            c.getInput().releaseKey(o -> o.keyUp);
            cosmeticsWorld(c, world);
            skinWorld(c);
            cosmeticsOfOthers(c);
            gestures(c);
            gesturesWorld(c);
            gesturesAll(c);
            skinOfOthers(c);
        }
        c.waitForScreen(TitleScreen.class);
        languages(c);
        c.waitForScreen(TitleScreen.class);
        // Ferestre mici si mari: totul trebuie sa incapa.
        c.getInput().resizeWindow(854, 480);
        c.runOnClient(mc -> { mc.options.guiScale().set(2); mc.resizeGui(); });
        shot(c, "10-meniu-mic");
        c.getInput().resizeWindow(640, 480);
        c.runOnClient(mc -> mc.resizeGui());
        shot(c, "11-meniu-minim");
        c.setScreen(() -> new ModulesScreen(null));
        shot(c, "12-module-minim");
        c.setScreen(() -> new SkinScreen(null));
        shot(c, "12b-skin-minim");
        c.setScreen(TitleScreen::new);
        c.waitForScreen(TitleScreen.class);
    }
}
