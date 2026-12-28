package ro.mayacraft.test;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import org.lwjgl.glfw.GLFW;
import ro.mayacraft.client.Freecam;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.Module;
import ro.mayacraft.client.hud.Hud;
import ro.mayacraft.client.ui.HostScreen;
import ro.mayacraft.client.ui.HudEditorScreen;
import ro.mayacraft.client.ui.ModulesScreen;
import ro.mayacraft.client.ui.NewsScreen;
import ro.mayacraft.client.ui.SecurityScreen;
import ro.mayacraft.client.ui.ServerScreen;

/** Porneste jocul real si foloseste clientul ca un jucator. */
public final class ClientTest implements FabricClientGameTest {
    private final List<String> requests = new CopyOnWriteArrayList<>();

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
            for (var e : mc.screen.children()) {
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
        c.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        c.waitTicks(2);
    }

    private static void shot(ClientGameTestContext c, String name) {
        c.waitTicks(16);
        c.takeScreenshot(name);
    }

    private HttpServer panel() throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", x -> {
            String path = x.getRequestURI().toString();
            requests.add(x.getRequestMethod() + " " + path + " " + new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String out = "";
            if (path.startsWith("/api/client?")) {
                StringBuilder b = new StringBuilder("{\"data\":[");
                String[] names = {"MayaCraft Survival", "MayaCraft Lobby", "Test"};
                for (int i = 0; i < names.length; i++) {
                    b.append(i > 0 ? "," : "").append("{\"attributes\":{\"identifier\":\"srv").append(i).append("\",\"name\":\"").append(names[i])
                            .append("\",\"relationships\":{\"allocations\":{\"data\":[{\"attributes\":{\"ip\":\"127.0.0.1\",\"port\":2556").append(i).append(",\"is_default\":true}}]}}}}");
                }
                out = b + "],\"meta\":{\"pagination\":{\"total_pages\":1}}}";
            } else if (path.endsWith("/resources")) {
                String st = path.contains("srv0") ? "running" : path.contains("srv1") ? "starting" : "offline";
                out = "{\"attributes\":{\"current_state\":\"" + st + "\",\"resources\":{\"cpu_absolute\":37.4,\"memory_bytes\":3435973836,\"uptime\":1}}}";
            }
            byte[] b = out.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(b.length == 0 ? 204 : 200, b.length == 0 ? -1 : b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        s.start();
        return s;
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
        c.waitForScreen(TitleScreen.class);
        c.getInput().resizeWindow(1280, 720);
        c.runOnClient(mc -> {
            mc.options.guiScale().set(3);
            mc.options.renderDistance().set(3);
            mc.options.simulationDistance().set(5);
            mc.resizeDisplay();
        });
        cursor(c, 200, 120);
        c.waitTicks(15);
        shot(c, "01-meniu");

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
        c.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
        c.waitForScreen(TitleScreen.class);

        check(MayaCraftClient.config().serverAddress.equals("mayacraft.biz"), "adresa implicita lipseste");
        cursor(c, c.computeOnClient(mc -> mc.screen.width) - 14, 45);
        c.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        c.waitForScreen(ServerScreen.class);
        c.runOnClient(mc -> mc.screen.children().forEach(e -> { if (e instanceof EditBox b) b.setValue(""); }));
        c.getInput().typeChars("nu e adresa!!");
        click(c, "Salvează");
        check(c.computeOnClient(mc -> mc.screen instanceof ServerScreen), "adresa gresita a fost acceptata");
        c.runOnClient(mc -> mc.screen.children().forEach(e -> { if (e instanceof EditBox b) b.setValue("127.0.0.1:1"); }));
        shot(c, "03-server");
        click(c, "Salvează");
        c.waitForScreen(TitleScreen.class);
        check(MayaCraftClient.config().serverAddress.equals("127.0.0.1:1"), "adresa nu s-a salvat");

        HttpServer panel = panel();
        click(c, "Host");
        c.waitForScreen(HostScreen.class);
        c.runOnClient(mc -> {
            var boxes = mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList();
            boxes.get(0).setValue("http://127.0.0.1:" + panel.getAddress().getPort());
            boxes.get(1).setValue("ptlc_test");
        });
        shot(c, "04-host-login");
        click(c, "Conectează");
        c.waitFor(mc -> mc.screen.children().size() > 6);
        c.waitTicks(20);
        shot(c, "05-host-servere");
        click(c, "Pornește Test");
        c.waitTicks(20);
        check(requests.stream().anyMatch(r -> r.equals("POST /api/client/servers/srv2/power {\"signal\":\"start\"}")), "comanda start nu a ajuns: " + requests);
        click(c, "Deconectează");
        check(!Files.exists(MayaCraftClient.configDir().resolve("mayacraft-panel-SECRET.json")), "cheia nu a fost stearsa");
        click(c, "Înapoi");
        panel.stop(0);

        // Fara placa video, o fereastra mare ia procesorul de la generarea lumii.
        c.getInput().resizeWindow(320, 240);
        try (TestSingleplayerContext world = c.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender();
            c.getInput().resizeWindow(1280, 720);
            c.runOnClient(mc -> mc.resizeDisplay());
            world.getServer().runCommand("item replace entity @a armor.head with diamond_helmet[damage=300]");
            world.getServer().runCommand("item replace entity @a armor.chest with iron_chestplate");
            world.getServer().runCommand("item replace entity @a weapon.mainhand with diamond_sword[damage=700]");
            world.getServer().runCommand("effect give @a speed 95 1");
            world.getServer().runCommand("effect give @a night_vision infinite");
            c.waitTicks(20);
            c.getInput().holdKey(o -> o.keyUp);
            for (int i = 0; i < 4; i++) c.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(MayaCraftClient.LEFT.count(System.currentTimeMillis()) >= 1, "CPS nu numara");
            c.waitTicks(5);
            c.takeScreenshot("06-hud");
            c.getInput().releaseKey(o -> o.keyUp);

            c.getInput().holdKey(GLFW.GLFW_KEY_C);
            c.waitTicks(25);
            check(MayaCraftClient.zoomFactor() < 0.3f, "zoom nu merge");
            c.takeScreenshot("07-zoom");
            c.getInput().releaseKey(GLFW.GLFW_KEY_C);
            c.waitTicks(25);
            check(MayaCraftClient.zoomFactor() > 0.95f, "zoom nu revine");
            check(!c.computeOnClient(mc -> mc.options.smoothCamera), "camera a ramas lenta");

            var body = c.computeOnClient(mc -> mc.player.position());
            c.getInput().pressKey(GLFW.GLFW_KEY_V);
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
            c.getInput().pressKey(GLFW.GLFW_KEY_V);
            c.waitTick();
            check(!Freecam.active(), "freecam nu se opreste");
            world.getServer().runCommand("gamemode survival @a");
            c.getInput().pressKey(o -> o.keyInventory);
            shot(c, "07c-inventar");
            c.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            c.runOnClient(mc -> mc.pauseGame(false));
            shot(c, "07d-pauza");
            c.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            for (String block : new String[] {"chest", "crafting_table", "furnace"}) {
                world.getServer().runCommand("execute at @p run setblock ~ ~ ~2 " + block);
                world.getServer().runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 30");
                c.waitTicks(10);
                c.getInput().pressKey(o -> o.keyUse);
                c.waitFor(mc -> mc.screen != null);
                shot(c, "07e-" + block);
                c.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
                c.waitTicks(2);
            }
            world.getServer().runCommand("execute at @p run setblock ~ ~ ~2 air");
            world.getServer().runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 0");
            c.waitTicks(5);
            c.getInput().pressKey(GLFW.GLFW_KEY_RIGHT_SHIFT);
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
            Hud.Box b = c.computeOnClient(mc -> Hud.box(Module.KEYSTROKES, mc.screen.width, mc.screen.height, true));
            cursor(c, b.x() + 10, b.y() + 5);
            c.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
            c.waitTick();
            cursor(c, b.x() + 130, b.y() - 20);
            c.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
            c.waitTick();
            Hud.Box moved = c.computeOnClient(mc -> Hud.box(Module.KEYSTROKES, mc.screen.width, mc.screen.height, true));
            check(Math.abs(moved.x() - b.x() - 120) <= 6, "tragerea nu merge: " + b + " -> " + moved);
            c.getInput().scroll(1);
            shot(c, "09-editor");
            click(c, "Gata");
            c.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            c.waitTicks(5);
            c.getInput().holdKeyFor(o -> o.keyUp, 15);
            c.getInput().holdKey(o -> o.keyUp);
            c.waitTicks(5);
            check(c.computeOnClient(mc -> mc.player.isSprinting()), "toggle sprint nu alearga");
            c.getInput().releaseKey(o -> o.keyUp);
        }
        c.waitForScreen(TitleScreen.class);
        // Ferestre mici si mari: totul trebuie sa incapa.
        c.getInput().resizeWindow(854, 480);
        c.runOnClient(mc -> { mc.options.guiScale().set(2); mc.resizeDisplay(); });
        shot(c, "10-meniu-mic");
        c.getInput().resizeWindow(640, 480);
        c.runOnClient(mc -> mc.resizeDisplay());
        shot(c, "11-meniu-minim");
        c.setScreen(() -> new ModulesScreen(null));
        shot(c, "12-module-minim");
        c.setScreen(TitleScreen::new);
        c.waitForScreen(TitleScreen.class);
    }
}
