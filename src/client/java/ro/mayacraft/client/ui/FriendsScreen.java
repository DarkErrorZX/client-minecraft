package ro.mayacraft.client.ui;

import static ro.mayacraft.client.core.Lang.t;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.ResolvableProfile;
import ro.mayacraft.client.Friends;
import ro.mayacraft.client.Friends.Friend;
import ro.mayacraft.client.Friends.State;
import ro.mayacraft.client.MayaCraftClient;

/** Prietenii contului: cine este in joc, cereri, adaugare dupa nume si intrarea pe serverul lor. */
public final class FriendsScreen extends MayaScreen {
    private static final int ROW = 28;

    private enum Kind { IN, FRIEND, OUT }

    private record Row(Kind kind, Friend friend) {}

    private final Map<UUID, ResolvableProfile> faces = new HashMap<>();
    private EditBox name;
    private int scroll;
    private String note = "";
    private boolean bad;
    /** Stergerea cere doua apasari. */
    private UUID sure;
    private String shown = "";
    private List<Row> rows = List.of();

    public FriendsScreen(Screen parent) {
        super("Prieteni", parent);
    }

    private int top() {
        return py + 54;
    }

    private int visible() {
        return Math.max(1, (py + ph - 32 - top()) / ROW);
    }

    private static List<Row> read() {
        List<Row> out = new ArrayList<>();
        if (Friends.source.state() != State.READY) return out;
        Friends.source.incoming().forEach(f -> out.add(new Row(Kind.IN, f)));
        Friends.sorted().forEach(f -> out.add(new Row(Kind.FRIEND, f)));
        Friends.source.outgoing().forEach(f -> out.add(new Row(Kind.OUT, f)));
        return out;
    }

    private static String mark(List<Row> rows) {
        StringBuilder b = new StringBuilder(Friends.source.state().name());
        for (Row r : rows) b.append(r).append(Friends.server(r.friend().id()));
        return b.toString();
    }

    @Override
    protected void init() {
        layout(400, 240);
        rows = read();
        shown = mark(rows);
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - visible()));
        State state = Friends.source.state();
        boolean on = MayaCraftClient.config().friendServers;
        MayaButton share = new MayaButton(px + 10, py + ph - 26, pw - 20, 20, on ? "Prietenii văd serverul meu: da" : "Prietenii văd serverul meu: nu", on ? "on" : "off", MayaButton.Style.DARK, () -> {
            Friends.share(!on);
            say(on ? "" : "Vezi și tu serverele prietenilor care au pornit asta.", false);
        });
        if (state == State.OFF) {
            addRenderableWidget(new MayaButton(px + pw / 2 - 90, py + ph / 2 + 24, 180, 20, "Pornește lista de prieteni", "players", MayaButton.Style.DARK, () -> Friends.source.enable(this)));
            return;
        }
        addRenderableWidget(share);
        String old = name == null ? "" : name.getValue();
        name = new EditBox(font, px + 10, py + 28, pw - 126, 20, Component.literal(t("Numele jucătorului")));
        name.setMaxLength(16);
        name.setHint(Component.literal(t("Numele jucătorului")));
        name.setValue(old);
        addRenderableWidget(name);
        MayaButton add = new MayaButton(px + pw - 110, py + 28, 100, 20, "Adaugă", "plus", MayaButton.Style.DARK, this::add);
        add.active = state == State.READY;
        addRenderableWidget(add);
        for (int i = 0; i < visible() && i + scroll < rows.size(); i++) buttons(rows.get(i + scroll), top() + i * ROW);
    }

    private void buttons(Row r, int y) {
        Friend f = r.friend();
        int right = px + pw - 14;
        switch (r.kind()) {
            case IN -> {
                icon(right - 20, y, "Refuză", "off", () -> Friends.source.decline(f.id()));
                icon(right - 42, y, "Acceptă", "on", () -> Friends.source.accept(f.id()));
            }
            case OUT -> icon(right - 20, y, "Anulează cererea", "off", () -> Friends.source.revoke(f.id()));
            case FRIEND -> {
                icon(right - 20, y, f.id().equals(sure) ? "Apasă din nou ca să ștergi" : "Șterge prietenul", f.id().equals(sure) ? "alert" : "trash", () -> {
                    if (f.id().equals(sure)) Friends.source.remove(f.id());
                    sure = f.id().equals(sure) ? null : f.id();
                    rebuildWidgets();
                });
                if (!Friends.server(f.id()).isEmpty()) addRenderableWidget(new MayaButton(right - 98, y + 3, 74, 20, "Intră", "play", MayaButton.Style.DARK, () -> join(f)));
            }
        }
    }

    private void icon(int x, int y, String text, String icon, Runnable action) {
        addRenderableWidget(new MayaButton(x, y + 3, 20, 20, text, icon, MayaButton.Style.ICON, action));
    }

    private void join(Friend f) {
        // Din joc, lumea de acum trebuie inchisa intai de jucator.
        if (minecraft.level != null) say("Ieși întâi de pe serverul de acum.", true);
        else Friends.join(this, f);
    }

    private void add() {
        String n = name.getValue().strip();
        if (!Friends.NAME.matcher(n).matches()) {
            say("Scrie numele contului Minecraft.", true);
        } else if (n.equalsIgnoreCase(minecraft.getUser().getName())) {
            say("Acesta ești tu.", true);
        } else {
            Friends.source.add(n);
            name.setValue("");
            say("Cererea pentru {0} a plecat.", false, n);
        }
    }

    private void say(String text, boolean error, Object... values) {
        note = text.isEmpty() ? "" : t(text, values);
        bad = error;
        rebuildWidgets();
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (name != null && name.isFocused() && e.isConfirmation()) {
            add();
            return true;
        }
        return super.keyPressed(e);
    }

    @Override
    public void tick() {
        super.tick();
        if (!mark(read()).equals(shown)) rebuildWidgets();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int now = Math.clamp(scroll - (int) Math.signum(sy), 0, Math.max(0, rows.size() - visible()));
        if (now != scroll) {
            scroll = now;
            rebuildWidgets();
        }
        return true;
    }

    private int lines(GuiGraphicsExtractor g, String text, int y) {
        for (var line : font.split(Component.literal(t(text)), pw - 60)) {
            g.centeredText(font, line, px + pw / 2, y, Ui.MUTED);
            y += 11;
        }
        return y;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        State state = Friends.source.state();
        int middle = py + ph / 2 - 24;
        switch (state) {
            case OFF -> lines(g, "Lista de prieteni a contului Minecraft este oprită. Dacă o pornești, prietenii văd când ești online.", middle);
            case LOADING -> lines(g, "Se încarcă...", middle);
            case ERROR -> lines(g, "Mojang nu răspunde sau contul nu are acces la lista de prieteni.", middle);
            case READY -> {
                if (rows.isEmpty()) lines(g, "Încă nu ai prieteni aici. Scrie numele unui jucător și apasă Adaugă.", middle);
            }
        }
        if (state == State.OFF) return;
        for (int i = 0; i < visible() && i + scroll < rows.size(); i++) row(g, rows.get(i + scroll), top() + i * ROW);
        if (rows.size() > visible()) {
            int h = visible() * ROW - 2;
            int bar = Math.max(12, h * visible() / rows.size());
            int at = top() + (h - bar) * scroll / (rows.size() - visible());
            g.fill(px + pw - 9, top(), px + pw - 7, top() + h, 0xFF2A120B);
            g.fill(px + pw - 9, at, px + pw - 7, at + bar, Ui.GOLD);
        }
        if (!note.isEmpty()) {
            int x = px + 14 + font.width(t("Prieteni"));
            g.text(font, Ui.fit(font, note, px + pw - 30 - x), x, py + 10, bad ? Ui.RED : Ui.GREEN);
        }
    }

    private void row(GuiGraphicsExtractor g, Row r, int y) {
        Friend f = r.friend();
        boolean on = r.kind() == Kind.FRIEND && Friends.online(f.id());
        g.fill(px + 10, y, px + pw - 12, y + ROW - 2, r.kind() == Kind.IN ? 0x55FFC83C : 0x44000000);
        PlayerFaceExtractor.extractRenderState(g, faces.computeIfAbsent(f.id(), ResolvableProfile::createUnresolved), px + 14, y + 4, 18);
        int x = px + 40;
        int room = px + pw - 14 - x - (r.kind() == Kind.FRIEND && !Friends.server(f.id()).isEmpty() ? 104 : r.kind() == Kind.IN ? 48 : 26);
        g.text(font, Ui.fit(font, f.name(), room), x, y + 4, on || r.kind() == Kind.IN ? Ui.WHITE : Ui.MUTED);
        String what = switch (r.kind()) {
            case IN -> t("Vrea să fie prietenul tău");
            case OUT -> t("Cerere trimisă");
            case FRIEND -> t(Friends.label(f.id()));
        };
        if (r.kind() == Kind.FRIEND) g.fill(x, y + 16, x + 5, y + 21, on ? Ui.GREEN : 0xFF6A6F7C);
        g.text(font, Ui.fit(font, what, room - 9), r.kind() == Kind.FRIEND ? x + 9 : x, y + 15, on ? Ui.GREEN : r.kind() == Kind.IN ? Ui.GOLD : Ui.MUTED);
    }
}
