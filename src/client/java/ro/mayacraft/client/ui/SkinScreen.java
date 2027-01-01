package ro.mayacraft.client.ui;

import static ro.mayacraft.client.core.Lang.t;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Vector3f;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.Cosmetic;
import ro.mayacraft.client.core.Cosmetic.Slot;
import ro.mayacraft.client.core.Gesture;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.SkinFile;
import ro.mayacraft.client.cosmetic.Cosmetics;
import ro.mayacraft.client.cosmetic.Skins;

/** Schimba skinul si pelerina contului: jucatorul in stanga, colectia in dreapta. Se probeaza inainte sa se trimita la Mojang. */
public final class SkinScreen extends MayaScreen {
    private static final int LEFT = 126;
    private static boolean capeTab;
    /** Ce este ales: null = ce porti acum. */
    private SkinFile file;
    private boolean slim;
    private Skins.Cape cape;
    private boolean bare;
    private List<Skins.Mine> mine = List.of();
    private PlayerStage stage;
    private boolean busy;
    private boolean asked;
    private String notice = "";
    private boolean good;
    private int row;
    private int rows;
    private int gridY;

    public SkinScreen(Screen parent) {
        super("Skin și pelerină", parent);
    }

    @Override
    protected void init() {
        layout(480, 300);
        if (stage == null) stage = new PlayerStage(0, 0, 1, 1, minecraft.getUser().getName(), this::skin, this::look);
        stage.setRectangle(LEFT - 16, ph - 44, px + 13, py + 32);
        stage.back(capeTab);
        addRenderableWidget(stage);
        int gx = px + LEFT + 8;
        int gw = pw - LEFT - 18;
        int half = (gw - 4) / 2;
        addRenderableWidget(new Tab("Skinuri", false, gx, py + 27, half));
        addRenderableWidget(new Tab("Pelerine", true, gx + half + 4, py + 27, half));
        gridY = py + 51;
        if (!capeTab) {
            try {
                mine = Skins.list();
            } catch (IOException e) {
                MayaCraftClient.LOG.error("Nu am putut citi skinurile", e);
                say("Nu am putut citi dosarul cu skinuri.", false);
            }
        } else if (Skins.capes() == null && !asked) {
            asked = true;
            Skins.loadCapes(() -> {
                notice = "";
                rebuildWidgets();
            }, this::fail);
        }
        List<Card> cards = new ArrayList<>();
        int cols = Math.max(3, (gw - 6) / 62);
        int cw = (gw - 6 - (cols - 1) * 4) / cols;
        int room = py + ph - 44 - gridY;
        int show = Math.max(1, room / 78);
        int ch = room / show - 4;
        int count = 1 + (capeTab ? Skins.capes() == null ? 0 : Skins.capes().size() : mine.size());
        rows = Math.max(0, (count + cols - 1) / cols - show);
        row = Math.clamp(row, 0, rows);
        for (int i = row * cols; i < Math.min(count, (row + show) * cols); i++) {
            int n = i - row * cols;
            int x = gx + n % cols * (cw + 4);
            int y = gridY + n / cols * (ch + 4);
            if (capeTab) {
                Skins.Cape c = i == 0 ? null : Skins.capes().get(i - 1);
                cards.add(new Card(c == null ? t("Fără pelerină") : c.name(), x, y, cw, ch, Skins.with(c), () -> c == null ? bare : cape == c, () -> c != null && c.active(), () -> {
                    cape = c;
                    bare = c == null;
                }));
            } else if (i == 0) {
                cards.add(new Card(t("Skinul de acum"), x, y, cw, ch, Skins.own(), () -> file == null, () -> false, () -> file = null));
            } else {
                Skins.Mine m = mine.get(i - 1);
                cards.add(new Card(m.name(), x, y, cw, ch, Skins.of(m.file(), m.file().slim()), () -> file != null && file.id().equals(m.file().id()), () -> false, () -> pick(m.file())));
            }
        }
        cards.forEach(this::addRenderableWidget);
        int by = py + ph - 27;
        int third = (gw - 8) / 3;
        if (capeTab) {
            addRenderableWidget(new MayaButton(gx, by, gw - third - 4, 20, "Pelerine MayaCraft", third < 80 ? null : "item/nether_star", MayaButton.Style.DARK, () -> {
                CosmeticsScreen.show(Slot.CAPE);
                minecraft.gui.setScreen(new CosmeticsScreen(this));
            }));
        } else {
            addRenderableWidget(new MayaButton(gx, by, third, 20, "Adaugă", "plus", MayaButton.Style.DARK, () -> FilePicker.png(this::add, this::openFolder)));
            MayaButton model = new MayaButton(gx + third + 4, by, third, 20, slim ? "Brațe subțiri" : "Brațe clasice", null, MayaButton.Style.DARK, () -> {
                slim = !slim;
                rebuildWidgets();
            });
            model.active = file != null && !busy;
            addRenderableWidget(model);
        }
        MayaButton use = new MayaButton(gx + gw - third, by, third, 20, "Folosește", third < 80 ? null : "on", MayaButton.Style.DARK, this::use);
        use.active = !busy && (capeTab ? cape != null || bare : file != null);
        addRenderableWidget(use);
    }

    private PlayerSkin skin() {
        if (capeTab) return cape != null || bare ? Skins.with(cape) : Skins.own();
        return file == null ? Skins.own() : Skins.of(file, slim);
    }

    /** Pe raftul cu pelerine nu se deseneaza ce le-ar ascunde. */
    private Map<Slot, Cosmetic> look() {
        if (!capeTab) return Cosmetics.progress().worn();
        Map<Slot, Cosmetic> m = new EnumMap<>(Slot.class);
        m.putAll(Cosmetics.progress().worn());
        m.remove(Slot.BACK);
        if (cape != null || bare) m.remove(Slot.CAPE);
        return m;
    }

    private void pick(SkinFile f) {
        file = f;
        slim = f.slim();
    }

    private void say(String text, boolean ok) {
        notice = text;
        good = ok;
    }

    private void fail(String why) {
        busy = false;
        say(Lang.error(why), false);
        rebuildWidgets();
    }

    private void openFolder() {
        com.mojang.blaze3d.Blaze3D.openPath(Skins.folder());
        say(t("Pune PNG-ul în dosarul deschis sau trage-l peste fereastră."), true);
    }

    private void add(Path from) {
        try {
            pick(Skins.add(from));
            capeTab = false;
            row = 0;
            notice = "";
        } catch (IOException e) {
            say(Lang.error(e instanceof ro.mayacraft.client.core.PanelClient.PanelException ? e.getMessage() : "Nu am putut citi fișierul."), false);
        }
        rebuildWidgets();
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        if (!busy) files.forEach(this::add);
    }

    private void use() {
        busy = true;
        say(t("Se trimite la Mojang..."), true);
        Runnable done = () -> {
            busy = false;
            if (capeTab) {
                Cosmetic over = Cosmetics.progress().worn().get(Slot.CAPE);
                if (over != null) {
                    Cosmetics.progress().toggle(over);
                    Cosmetics.changed();
                }
            }
            file = null;
            cape = null;
            bare = false;
            say(t("Gata! Cei cu MayaCraft o văd într-un minut, restul după ce intri din nou."), true);
            stage.play(Gesture.of("clap"));
            rebuildWidgets();
        };
        Consumer<String> failed = this::fail;
        if (capeTab) Skins.use(cape, done, failed);
        else Skins.use(file, slim, done, failed);
        rebuildWidgets();
    }

    /** Se poate reveni din dosar dupa ce s-au pus fisiere acolo. */
    private int files = -1;

    @Override
    public void tick() {
        if (capeTab || busy || minecraft.gui.screen() != this) return;
        String[] now = Skins.folder().toFile().list();
        int n = now == null ? 0 : now.length;
        if (files >= 0 && n != files) rebuildWidgets();
        files = n;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        Ui.slice(g, Cosmetics.texture("dulap"), px, py, pw, ph, Ui.WHITE);
        g.text(font, t("Skin și pelerină"), px + 10, py + 10, Ui.GOLD);
        Ui.slice(g, Cosmetics.texture("raft"), px + 8, py + 27, LEFT - 6, ph - 34, Ui.WHITE);
        g.fillGradient(px + 11, py + 30, px + LEFT - 1, py + ph - 10, Ui.alpha(0xFFCE6E, 0.03f), Ui.alpha(0xFFCE6E, 0.22f));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        int gx = px + LEFT + 8;
        int gw = pw - LEFT - 18;
        String s = !notice.isEmpty() ? notice : capeTab && Skins.capes() == null ? t("Se încarcă...") : capeTab ? "" : t("Trage un PNG peste fereastră ca să îl adaugi.");
        CosmeticsScreen.small(font, g, s.isEmpty() ? " " : s, gx, py + ph - 38, gw, notice.isEmpty() ? 0xFFCBAA8A : good ? Ui.GREEN : Ui.RED);
        if (rows > 0) {
            int sx = px + pw - 13;
            int sh = py + ph - 48 - gridY;
            int kh = Math.max(12, sh / (rows + 1));
            int ky = gridY + (sh - kh) * row / rows;
            g.fill(sx, gridY, sx + 4, gridY + sh, 0xFF36180F);
            g.fill(sx + 1, ky, sx + 3, ky + kh, Ui.GOLD);
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int to = Math.clamp(row - (int) Math.signum(sy), 0, rows);
        if (to == row) return super.mouseScrolled(mx, my, sx, sy);
        row = to;
        rebuildWidgets();
        return true;
    }

    private final class Tab extends AbstractButton {
        private final boolean capes;

        Tab(String text, boolean capes, int x, int y, int w) {
            super(x, y, w, 20, Component.literal(t(text)));
            this.capes = capes;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            if (busy) return;
            if (capeTab != capes) notice = "";
            capeTab = capes;
            row = 0;
            // Dupa o eroare, inca un click pe Pelerine incearca din nou.
            asked = false;
            rebuildWidgets();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g) {
            boolean on = capeTab == capes;
            boolean hot = isHovered() || isFocused();
            Ui.slice(g, Cosmetics.texture(on ? "raft_ales" : hot ? "raft_sub" : "raft"), getX(), getY(), getWidth(), getHeight(), Ui.WHITE);
            g.centeredText(font, getMessage(), getX() + getWidth() / 2, getY() + 6, on ? Ui.GOLD : 0xFFF3E3CF);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    private final class Card extends AbstractButton {
        private final PlayerSkin skin;
        private final java.util.function.BooleanSupplier on;
        private final java.util.function.BooleanSupplier worn;
        private final Runnable pick;
        private final Anim hover = new Anim(0, 14);

        Card(String text, int x, int y, int w, int h, PlayerSkin skin, java.util.function.BooleanSupplier on, java.util.function.BooleanSupplier worn, Runnable pick) {
            super(x, y, w, h, Component.literal(text));
            this.skin = skin;
            this.on = on;
            this.worn = worn;
            this.pick = pick;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            if (busy) return;
            pick.run();
            notice = "";
            rebuildWidgets();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g) {
            boolean hot = isHovered() || isFocused();
            hover.to(hot ? 1 : 0);
            float k = hover.get(System.nanoTime());
            int x = getX();
            int y = getY();
            int w = getWidth();
            int h = getHeight();
            boolean picked = on.getAsBoolean();
            Ui.slice(g, Cosmetics.texture(picked ? "raft_ales" : hot ? "raft_sub" : "raft"), x, y, w, h, Ui.WHITE);
            int bottom = y + h - 12;
            g.fillGradient(x + 3, y + 3, x + w - 3, bottom, Ui.alpha(0xFF9C4A, 0.04f), Ui.alpha(0xFF9C4A, 0.22f + 0.2f * k));
            float scale = Math.min((bottom - y - 3) / (capeTab ? 1.6f : 2.1f), (w - 6) / 1.1f) * (1 + 0.05f * k);
            float spin = 8 * (float) Math.sin(Ui.seconds() * 0.8 + x) + 25 * k;
            PlayerStage.draw(g, skin, Map.of(), null, (capeTab ? 200 : 22) + spin, 0, 0, scale, new Vector3f(0, capeTab ? 0.95f : 0.98f, 0), x + 3, y + 3, x + w - 3, bottom);
            if (worn.getAsBoolean()) Ui.icon(g, "on", x + w - 15, y + 4, 11);
            CosmeticsScreen.small(font, g, getMessage().getString(), x, y + h - 10, w, picked ? Ui.GOLD : 0xFFF3E3CF);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }
}
