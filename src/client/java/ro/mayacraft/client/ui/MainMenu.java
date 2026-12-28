package ro.mayacraft.client.ui;

import java.time.LocalDate;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.ServerStatus;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.Season;
import ro.mayacraft.client.desk.Desk;

/** Continutul meniului principal; TitleScreenMixin il pune peste ecranul de titlu original. */
public final class MainMenu {
    private static final Season SEASON = Season.of(LocalDate.now());
    private static final int X = 14;
    private static final int COL = 150;
    private static final int PLAY_H = 26;
    private static final int GAP = 23;
    private static final int FOOTER = 16;
    private final Screen screen;
    private final long opened = System.nanoTime();

    public MainMenu(Screen screen) {
        this.screen = screen;
    }

    /** Logo-ul ia inaltimea ramasa deasupra butoanelor. */
    private int logoHeight() {
        return Math.clamp(screen.height - FOOTER - 12 - buttonsHeight(), 40, 150);
    }

    private static int buttonsHeight() {
        return PLAY_H + 5 + 2 * GAP + 20;
    }

    private int buttonsTop() {
        return Math.max(2, (screen.height - FOOTER - logoHeight() - 4 - buttonsHeight()) / 2) + logoHeight() + 4;
    }

    public void init(Consumer<MayaButton> add) {
        Minecraft mc = Minecraft.getInstance();
        boolean online = mc.allowsMultiplayer();
        int y = buttonsTop();
        MayaButton play = new MayaButton(X, y, COL, PLAY_H, "PLAY", null, MayaButton.Style.PLAY, this::play);
        play.active = online;
        add.accept(play);
        y += PLAY_H + 5;
        add.accept(new MayaButton(X, y, COL, 20, "Singleplayer", "singleplayer", MayaButton.Style.WOOD, () -> mc.gui.setScreen(new SelectWorldScreen(screen))));
        MayaButton multi = new MayaButton(X, y + GAP, COL, 20, "Multiplayer", "multiplayer", MayaButton.Style.WOOD, () -> mc.gui.setScreen(
                mc.options.skipMultiplayerWarning ? new JoinMultiplayerScreen(screen) : new SafetyScreen(screen)));
        multi.active = online;
        add.accept(multi);
        int half = (COL - 4) / 2;
        add.accept(new MayaButton(X, y + 2 * GAP, half, 20, "Setări", "options", MayaButton.Style.WOOD, () -> mc.gui.setScreen(new OptionsScreen(screen, mc.options))));
        add.accept(new MayaButton(X + half + 4, y + 2 * GAP, half, 20, "Ieșire", "quit", MayaButton.Style.WOOD, mc::stop));

        int x = screen.width - 8;
        x = tool(add, x, "Securitate", MayaCraftClient.modWarnings() > 0 ? "alert" : "security", () -> mc.gui.setScreen(new SecurityScreen(screen)));
        x = tool(add, x, "Noutăți", "edit", () -> mc.gui.setScreen(new NewsScreen(screen)));
        x = tool(add, x, "Host", "host", () -> mc.gui.setScreen(new HostScreen(screen)));
        x = tool(add, x, "Birou", "desk", () -> Desk.open(screen, null));
        tool(add, x, "Module", "mods", () -> mc.gui.setScreen(new ModulesScreen(screen)));
        ServerStatus.refresh();
    }

    private int tool(Consumer<MayaButton> add, int right, String text, String icon, Runnable action) {
        add.accept(new MayaButton(right - 24, 8, 24, 24, text, icon, MayaButton.Style.ICON, action));
        return right - 28;
    }

    private void play() {
        var c = MayaCraftClient.config();
        if (c.serverAddress.isBlank()) Minecraft.getInstance().gui.setScreen(new ServerScreen(screen));
        else ServerStatus.connect(screen, c.serverName, c.serverAddress);
    }

    private int cardWidth() {
        return Math.min(104, (screen.width - X - COL - 40) / 2);
    }

    private int cardX(int i) {
        return screen.width - 8 - (NewsScreen.ENTRIES.size() - i) * (cardWidth() + 8) + 4;
    }

    private int cardY() {
        return screen.height - FOOTER - 20 - cardWidth() * 9 / 16;
    }

    public void renderBackground(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        ServerStatus.refresh();
        int w = screen.width;
        int h = screen.height;
        Font font = Minecraft.getInstance().font;
        float k = Anim.easeOutCubic((System.nanoTime() - opened) / 7e8f);
        Ui.background(g, w, h, mouseX, mouseY);
        Ui.shadeLeft(g, w, h);
        g.fillGradient(0, h - 60, w, h, 0x00080A12, 0xC0080A12);

        int lh = logoHeight();
        int lw = lh * 380 / 260;
        float bob = (float) Math.sin(Ui.seconds() * 1.4) * 1.5f;
        int frame = (int) (Ui.seconds() * 11.1f) % 36;
        g.pose().pushMatrix();
        g.pose().translate(X + (COL - lw) / 2f - (1 - k) * 60, buttonsTop() - 4 - lh + bob);
        g.blit(GuiPipeline.TEXTURED, Ui.gui(SEASON.logo()), 0, 0, frame % 6 * 380, frame / 6 * 260, lw, lh, 380, 260, 2280, 1560,
                Ui.alpha(0xFFFFFF, k));
        g.pose().popMatrix();

        int cw = cardWidth();
        int ch = cw * 9 / 16;
        int cy = cardY() + Math.round((1 - k) * 40);
        for (int i = 0; i < NewsScreen.ENTRIES.size(); i++) {
            NewsScreen.Entry e = NewsScreen.ENTRIES.get(i);
            boolean hot = cardAt(mouseX, mouseY) == i;
            int cx = cardX(i);
            int up = hot ? 2 : 0;
            Ui.panel(g, cx - 3, cy - 3 - up, cw + 6, ch + 18);
            if (hot) g.fill(cx - 1, cy - 1 - up, cx + cw + 1, cy + ch + 1 - up, Ui.GOLD);
            Ui.image(g, Ui.gui(e.image()), cx, cy - up, cw, ch, 384, 216);
            g.centeredText(font, Ui.fit(font, e.title(), cw), cx + cw / 2, cy + ch + 3 - up, hot ? Ui.GOLD : Ui.WHITE);
        }

        int dot = switch (ServerStatus.state()) {
            case ONLINE -> Ui.GREEN;
            case OFFLINE -> Ui.RED;
            default -> Ui.GOLD;
        };
        String status = statusText();
        int sw = font.width(status) + 20;
        boolean overStatus = statusAt(mouseX, mouseY);
        if (overStatus) g.setTooltipForNextFrame(font, Component.literal("Schimbă serverul"), mouseX, mouseY);
        Ui.panel(g, w - 8 - sw, 37, sw, 16);
        g.fill(w - 8 - sw + 6, 43, w - 8 - sw + 11, 48, dot);
        g.text(font, status, w - 8 - sw + 15, 41, overStatus ? Ui.GOLD : Ui.WHITE);

        g.text(font, Ui.fit(font, "MayaCraft " + MayaCraftClient.version() + "  Client neoficial", w - 130), X, h - 13, Ui.MUTED);
        String name = Ui.fit(font, Minecraft.getInstance().getUser().getName(), 110);
        g.text(font, name, w - 8 - font.width(name), h - 13, Ui.WHITE);
    }

    private static String statusText() {
        return Ui.fit(Minecraft.getInstance().font, ServerStatus.label(), 120);
    }

    private boolean statusAt(double mx, double my) {
        int right = screen.width - 8;
        return my >= 37 && my < 53 && mx < right && mx >= right - Minecraft.getInstance().font.width(statusText()) - 20;
    }

    private int cardAt(double mx, double my) {
        int cw = cardWidth();
        if (my < cardY() - 3 || my >= cardY() + cw * 9 / 16 + 15) return -1;
        for (int i = 0; i < NewsScreen.ENTRIES.size(); i++) {
            if (mx >= cardX(i) && mx < cardX(i) + cw) return i;
        }
        return -1;
    }

    public boolean click(double mx, double my) {
        if (statusAt(mx, my)) {
            Minecraft.getInstance().gui.setScreen(new ServerScreen(screen));
            return true;
        }
        if (cardAt(mx, my) < 0) return false;
        Minecraft.getInstance().gui.setScreen(new NewsScreen(screen));
        return true;
    }
}
