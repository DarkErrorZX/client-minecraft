package ro.mayacraft.client.ui;

import java.time.LocalDate;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import ro.mayacraft.client.Friends;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.ServerStatus;
import ro.mayacraft.client.Updates;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.Cosmetic.Slot;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.Season;
import ro.mayacraft.client.core.Social;
import ro.mayacraft.client.cosmetic.Cosmetics;
import ro.mayacraft.client.cosmetic.Skins;
import ro.mayacraft.client.desk.Desk;

/** Continutul meniului principal; TitleScreenMixin il pune peste ecranul de titlu original. */
public final class MainMenu {
    private static final Season SEASON = Season.of(LocalDate.now());
    private static final int X = 14;
    private static final int COL = 160;
    private static final int PLAY_H = 32;
    private static final int GAP = 23;
    private static final int FOOTER = 16;
    private final Screen screen;
    private int barWidth;
    private int friendsRight;
    private MayaButton update;
    private final long opened = System.nanoTime();

    private record Tool(String text, String icon, Runnable action) {}

    public MainMenu(Screen screen) {
        this.screen = screen;
    }

    /** Logo-ul ia inaltimea ramasa deasupra butoanelor, dar nu iese din ecran in stanga. */
    private int logoHeight() {
        return Math.clamp(screen.height - FOOTER - 12 - buttonsHeight(), 40, 116);
    }

    private static int buttonsHeight() {
        return PLAY_H + 5 + 2 * GAP + 20;
    }

    private int buttonsTop() {
        return Math.max(2, (screen.height - FOOTER - logoHeight() - 4 - buttonsHeight()) / 2) + logoHeight() + 4;
    }

    public void init(Consumer<AbstractWidget> add) {
        Minecraft mc = Minecraft.getInstance();
        boolean online = mc.allowsMultiplayer();
        int y = buttonsTop();
        MayaButton play = new MayaButton(X, y, COL - PLAY_H - 3, PLAY_H, "PLAY", null, MayaButton.Style.PLAY, this::play).note(ServerStatus::label);
        play.active = online;
        add.accept(play);
        add.accept(new MayaButton(X + COL - PLAY_H, y, PLAY_H, PLAY_H, "Schimbă serverul", "server", MayaButton.Style.ICON, () -> mc.gui.setScreen(new ServerScreen(screen))));
        y += PLAY_H + 5;
        add.accept(new MayaButton(X, y, COL, 20, "Singleplayer", "singleplayer", MayaButton.Style.ROW, () -> mc.gui.setScreen(new SelectWorldScreen(screen))));
        MayaButton multi = new MayaButton(X, y + GAP, COL, 20, "Multiplayer", "multiplayer", MayaButton.Style.ROW, () -> mc.gui.setScreen(
                mc.options.skipMultiplayerWarning ? new JoinMultiplayerScreen(screen) : new SafetyScreen(screen)));
        multi.active = online;
        add.accept(multi);
        int half = (COL - 4) / 2;
        add.accept(new MayaButton(X, y + 2 * GAP, half, 20, "Setări", "options", MayaButton.Style.ROW, () -> mc.gui.setScreen(new OptionsScreen(screen, mc.options))));
        add.accept(new MayaButton(X + half + 4, y + 2 * GAP, half, 20, "Ieșire", "quit", MayaButton.Style.ROW, mc::stop));

        List<Tool> tools = List.of(
                new Tool("Module", "mods", () -> mc.gui.setScreen(new ModulesScreen(screen))),
                new Tool("Cosmetice", "item/nether_star", () -> mc.gui.setScreen(new CosmeticsScreen(screen))),
                new Tool("Prieteni", "players", () -> mc.gui.setScreen(new FriendsScreen(screen))),
                new Tool("Muzică", "music", () -> mc.gui.setScreen(new MusicScreen(screen))),
                new Tool("Birou", "desk", () -> Desk.open(screen, null)),
                new Tool("Host", "host", () -> mc.gui.setScreen(new HostScreen(screen))),
                new Tool("MayaBill", "item/emerald", () -> Desk.openBilling(screen)),
                new Tool("Noutăți", "edit", () -> mc.gui.setScreen(new NewsScreen(screen))),
                new Tool(Lang.code().toUpperCase(java.util.Locale.ROOT), "item/globe_banner_pattern", () -> mc.gui.setScreen(new LanguageScreen(screen))),
                new Tool("Securitate", MayaCraftClient.modWarnings() > 0 ? "alert" : "security", () -> mc.gui.setScreen(new SecurityScreen(screen))));
        int full = tools.stream().mapToInt(t -> mc.font.width(Lang.t(t.text())) + 29).sum();
        boolean words = full + X + COL + 20 < screen.width;
        barWidth = (words ? full : tools.size() * 22) + 6;
        int x = screen.width - 8 - barWidth + 3;
        for (Tool t : tools) {
            int tw = words ? mc.font.width(Lang.t(t.text())) + 29 : 22;
            add.accept(new MayaButton(x, 11, tw, words ? 20 : 22, t.text(), t.icon(), MayaButton.Style.LINK, t.action()));
            x += tw;
            if (t.text().equals("Prieteni")) friendsRight = x;
        }
        List<Social> social = Social.of(MayaCraftClient.setting("social"));
        int n = Math.min(6, social.size());
        for (int i = 0; i < n; i++) {
            Social s = social.get(i);
            add.accept(new MayaButton(screen.width - 6 - (n - i) * 22, screen.height - 40, 22, 22, s.name(), s.icon(), MayaButton.Style.LINK, () -> ConfirmLinkScreen.confirmLinkNow(screen, s.url())));
        }
        stage(add, mc, n);
        update = new MayaButton(screen.width - 36 - 176, 40, 176, 20, Lang.t("Versiune nouă: {0}", Updates.version()), "start", MayaButton.Style.DARK, () -> ConfirmLinkScreen.confirmLinkNow(screen, Updates.page()));
        update.setVisible(!Updates.version().isEmpty());
        add.accept(update);
        ServerStatus.refresh();
    }

    /** Jucatorul in dreapta, cu ce poarta pe margine; butonul lui sta langa iconitele sociale sau, daca nu incape, deasupra lor. */
    private void stage(Consumer<AbstractWidget> add, Minecraft mc, int social) {
        int left = X + COL + 10;
        int tiles = screen.width - 30;
        int free = screen.width - 6 - social * 22 - 6 - left;
        boolean beside = free >= 100;
        int right = beside && free < tiles - 6 - left ? left + free : tiles - 6;
        int bottom = screen.height - (beside ? 18 : 42);
        int bw = Math.min(130, right - left);
        int cx = (left + right) / 2;
        add.accept(new PlayerStage(left, 40, right - left, bottom - 26 - 40, mc.getUser().getName(), Skins::own, () -> Cosmetics.progress().worn()));
        add.accept(new MayaButton(cx - bw / 2, bottom - 22, bw, 20, "Schimbă skinul", "singleplayer", MayaButton.Style.DARK, () -> mc.gui.setScreen(new SkinScreen(screen))));
        Slot[] slots = Slot.values();
        int step = Math.clamp((screen.height - 44 - 40) / slots.length, 16, 26);
        for (int i = 0; i < slots.length; i++) add.accept(new SlotTile(slots[i], tiles, 40 + i * step, 22, step - 2, screen));
    }

    private void play() {
        var c = MayaCraftClient.config();
        if (c.serverAddress.isBlank()) Minecraft.getInstance().gui.setScreen(new ServerScreen(screen));
        else ServerStatus.connect(screen, c.serverName, c.serverAddress);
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

        Ui.panel(g, w - 8 - barWidth, 8, barWidth, 28);
        int asks = Friends.requests();
        if (asks > 0) {
            String n = asks > 9 ? "9+" : "" + asks;
            int bw = font.width(n) + 5;
            g.fill(friendsRight - bw, 4, friendsRight, 15, Ui.RED);
            g.text(font, n, friendsRight - bw + 3, 6, Ui.WHITE);
        }
        if (update != null && !update.isVisible() && !Updates.version().isEmpty()) {
            update.setMessage(net.minecraft.network.chat.Component.literal(Lang.t("Versiune nouă: {0}", Updates.version())));
            update.setVisible(true);
        }

        g.text(font, Ui.fit(font, "MayaCraft " + MayaCraftClient.version() + "  " + Lang.t("Client neoficial"), COL + 40), X, h - 13, Ui.MUTED);
    }
}
