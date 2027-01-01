package ro.mayacraft.client.ui;

import static ro.mayacraft.client.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import java.net.URI;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.Music;
import ro.mayacraft.client.core.MayaFm;
import ro.mayacraft.client.core.MayaFm.Song;
import ro.mayacraft.client.core.MayaFm.State;

/** Maya FM din joc: piesa de acum, butoanele ei, volumul si cautarea. Sunetul vine din aplicatia de pe calculator. */
public final class MusicScreen extends MayaScreen {
    private static final int ROW = 26;
    private EditBox search;
    private MayaButton toggle;
    private Volume volume;
    private int scroll;
    private String shown = "";
    private boolean opening;
    /** Textul cautat de aici, pana il confirma aplicatia. */
    private String asked = "";
    private int side;

    public MusicScreen(Screen parent) {
        super("Maya FM", parent);
    }

    private static String mark(State s) {
        return s == null ? "" : s.ready() + "|" + s.query() + "|" + s.searching() + "|" + s.failed() + "|" + s.results().hashCode();
    }

    private int listX() {
        return px + 10 + side + 10;
    }

    private int listTop() {
        return py + 52;
    }

    private int visible() {
        return Math.max(1, (py + ph - 8 - listTop()) / ROW);
    }

    private int coverSize() {
        return Math.min(side, ph - 130);
    }

    private int barY() {
        return py + 28 + coverSize() + 28;
    }

    @Override
    protected void init() {
        layout(420, 236);
        side = Math.clamp(pw / 3, 96, 120);
        State s = Music.state();
        shown = mark(s);
        toggle = null;
        volume = null;
        if (s == null) {
            boolean here = Music.canOpen();
            MayaButton b = new MayaButton(px + pw / 2 - 80, py + ph / 2 + 24, 160, 20, here ? "Deschide Maya FM" : "Descarcă Maya FM", here ? "start" : "social_domain", MayaButton.Style.DARK, () -> {
                if (!here) ConfirmLinkScreen.confirmLinkNow(this, URI.create(Music.SITE));
                else if (Music.open()) {
                    opening = true;
                    rebuildWidgets();
                }
            });
            b.active = !opening;
            addRenderableWidget(b);
            return;
        }
        opening = false;
        int y = barY() + 18;
        int mid = px + 10 + side / 2;
        addRenderableWidget(new MayaButton(mid - 37, y, 22, 22, "Piesa dinainte", "music_prev", MayaButton.Style.ICON, () -> Music.send("prev", null)));
        addRenderableWidget(toggle = new MayaButton(mid - 11, y, 22, 22, "Pornește sau oprește", Music.playing() ? "stop" : "start", MayaButton.Style.ICON, () -> Music.send("toggle", null)));
        addRenderableWidget(new MayaButton(mid + 15, y, 22, 22, "Piesa următoare", "music_next", MayaButton.Style.ICON, () -> Music.send("next", null)));
        addRenderableWidget(volume = new Volume(px + 10, y + 26, side, s.volume()));

        String old = search == null ? s.query() : search.getValue();
        boolean focus = search != null && search.isFocused();
        int w = px + pw - 10 - listX();
        search = new EditBox(font, listX(), py + 28, w - 24, 20, Component.literal(t("Caută o piesă sau un artist")));
        search.setMaxLength(100);
        search.setHint(Component.literal(t("Caută o piesă sau un artist")));
        search.setValue(old);
        addRenderableWidget(search);
        if (focus) setFocused(search);
        addRenderableWidget(new MayaButton(listX() + w - 20, py + 28, 20, 20, "Caută", "zoom", MayaButton.Style.ICON, this::search));
        scroll = Math.clamp(scroll, 0, Math.max(0, s.results().size() - visible()));
    }

    private void search() {
        String q = search.getValue().strip();
        if (q.isEmpty()) return;
        State s = Music.state();
        // Aceeasi cautare inca o data: raspunsul arata la fel, deci nu avem ce astepta.
        asked = s != null && s.query().equals(q) ? "" : q;
        scroll = 0;
        Music.send("search", q);
    }

    @Override
    public void tick() {
        super.tick();
        State s = Music.state();
        if (!mark(s).equals(shown)) {
            if (s == null || s.query().equals(asked)) asked = "";
            rebuildWidgets();
        }
        if (toggle != null) toggle.icon(Music.playing() ? "stop" : "start");
        if (volume != null && s != null) volume.follow(s.volume());
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (search != null && search.isFocused() && e.isConfirmation()) {
            search();
            return true;
        }
        return super.keyPressed(e);
    }

    /** Randul de sub cursor, sau -1. */
    private int row(double mx, double my) {
        State s = Music.state();
        if (s == null || !asked.isEmpty() || mx < listX() || mx >= px + pw - 14 || my < listTop()) return -1;
        int i = (int) (my - listTop()) / ROW;
        return i < visible() && i + scroll < s.results().size() ? i + scroll : -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (super.mouseClicked(e, twice)) return true;
        State s = Music.state();
        if (s == null || e.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        int i = row(e.x(), e.y());
        if (i >= 0) {
            Music.send("play", i);
            MayaButton.playButtonClickSound(minecraft.getSoundManager());
            return true;
        }
        double at = (e.x() - px - 10) / side;
        if (at >= 0 && at <= 1 && Math.abs(e.y() - barY() - 2) <= 5 && s.song().seconds() > 0) {
            Music.send("seek", at * s.song().seconds());
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        State s = Music.state();
        if (s != null) scroll = Math.clamp(scroll - (int) Math.signum(sy), 0, Math.max(0, s.results().size() - visible()));
        return true;
    }

    private void lines(GuiGraphicsExtractor g, String text, int x, int w, int y) {
        for (var line : font.split(Component.literal(t(text)), w)) {
            g.centeredText(font, line, x, y, Ui.MUTED);
            y += 11;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        State s = Music.state();
        if (s == null || toggle == null) {
            lines(g, opening ? "Maya FM pornește..." : "Maya FM nu este pornit. Deschide aplicația pe calculator (versiunea 1.4.0 sau mai nouă), apoi piesele apar aici.", px + pw / 2, pw - 60, py + ph / 2 - 22);
            return;
        }
        Song now = s.song();
        int x = px + 10;
        int size = coverSize();
        Music.cover(g, now, x + (side - size) / 2, py + 28, size);
        boolean some = !now.title().isEmpty();
        g.centeredText(font, Ui.fit(font, some ? now.title() : t("Nicio piesă"), side), x + side / 2, py + 28 + size + 5, Ui.WHITE);
        g.centeredText(font, Ui.fit(font, now.artist(), side), x + side / 2, py + 28 + size + 16, Ui.MUTED);
        bar(g, x, barY(), side, 4);
        g.text(font, MayaFm.time(Music.position()), x, barY() + 7, Ui.MUTED);
        String end = MayaFm.time(now.seconds());
        g.text(font, end, x + side - font.width(end), barY() + 7, Ui.MUTED);
        results(g, s);
    }

    /** Cat a trecut din piesa; folosit si de HUD. */
    public static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        State s = Music.state();
        double all = s == null ? 0 : s.song().seconds();
        g.fill(x, y, x + w, y + h, 0xFF2A120B);
        if (all > 0) g.fill(x, y, x + (int) Math.round(w * Math.min(1, Music.position() / all)), y + h, Ui.GOLD);
    }

    private void results(GuiGraphicsExtractor g, State s) {
        int x = listX();
        int w = px + pw - 10 - x;
        List<Song> all = s.results();
        int middle = listTop() + visible() * ROW / 2 - 10;
        if (!asked.isEmpty() || s.searching()) lines(g, "Se caută...", x + w / 2, w - 10, middle);
        else if (s.failed()) lines(g, "Căutarea nu a mers. Încearcă din nou.", x + w / 2, w - 10, middle);
        else if (all.isEmpty()) lines(g, s.query().isEmpty() ? "Caută o piesă și apasă pe ea ca să o asculți." : "Nu am găsit nimic.", x + w / 2, w - 10, middle);
        if (!asked.isEmpty() || s.searching()) return;
        int over = row(g.mouseX(), g.mouseY());
        for (int i = 0; i < visible() && i + scroll < all.size(); i++) {
            Song r = all.get(i + scroll);
            int y = listTop() + i * ROW;
            boolean now = r.title().equals(s.song().title()) && r.artist().equals(s.song().artist());
            g.fill(x, y, x + w - 6, y + ROW - 2, over == i + scroll ? 0x66FFC83C : now ? 0x44FFC83C : 0x44000000);
            Music.cover(g, r, x + 2, y + 2, 20);
            String time = MayaFm.time(r.seconds());
            int room = w - 6 - 28 - font.width(time) - 8;
            g.text(font, Ui.fit(font, r.title(), room), x + 27, y + 3, now ? Ui.GOLD : Ui.WHITE);
            g.text(font, Ui.fit(font, r.artist(), room), x + 27, y + 14, Ui.MUTED);
            g.text(font, time, x + w - 10 - font.width(time), y + 8, Ui.MUTED);
        }
        if (all.size() > visible()) {
            int h = visible() * ROW - 2;
            int bar = Math.max(12, h * visible() / all.size());
            int at = listTop() + (h - bar) * scroll / (all.size() - visible());
            g.fill(x + w - 3, listTop(), x + w - 1, listTop() + h, 0xFF2A120B);
            g.fill(x + w - 3, at, x + w - 1, at + bar, Ui.GOLD);
        }
    }

    private static final class Volume extends AbstractSliderButton {
        private long touched;

        Volume(int x, int y, int w, double value) {
            super(x, y, w, 20, Component.empty(), value / MayaFm.MAX_VOLUME);
            updateMessage();
        }

        /** Urmeaza volumul schimbat in aplicatie, dar nu cat timp jucatorul trage de el aici. */
        void follow(double volume) {
            double v = volume / MayaFm.MAX_VOLUME;
            if (System.nanoTime() - touched < 2_500_000_000L || Math.abs(v - value) < 0.005) return;
            value = v;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(t("Volum: {0}%", Math.round(value * MayaFm.MAX_VOLUME * 100))));
        }

        @Override
        protected void applyValue() {
            touched = System.nanoTime();
            Music.send("volume", Math.round(value * MayaFm.MAX_VOLUME * 100) / 100.0);
        }
    }
}
