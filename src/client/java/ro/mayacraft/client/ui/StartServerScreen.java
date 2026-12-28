package ro.mayacraft.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.ServerStatus;
import ro.mayacraft.client.core.McPing;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.PanelClient;

/** Porneste un server oprit si intra pe el cand raspunde. */
public final class StartServerScreen extends MayaScreen {
    private static final int GIVE_UP_TICKS = 20 * 300;
    private final PanelClient.Server server;
    private String message;
    private boolean failed;
    private boolean waiting;
    private boolean asking;
    private int ticks;

    public StartServerScreen(Screen parent, PanelClient.Server server) {
        super(server.name(), parent);
        this.server = server;
        PanelClient.Stats st = Host.stats(server.id());
        waiting = st != null && st.state().equals("starting");
        message = waiting ? "Serverul pornește. Intri imediat ce e gata." : "Serverul este oprit.";
    }

    @Override
    protected void init() {
        layout(300, 110);
        if (!waiting) {
            addRenderableWidget(new MayaButton(px + pw / 2 - 80, py + ph - 30, 160, 20, "Pornește și intră", "play", MayaButton.Style.DARK, this::start));
        }
    }

    private void start() {
        PanelClient c = Host.client();
        if (c == null || waiting) return;
        waiting = true;
        ticks = 0;
        say("Pornește. Intri imediat ce e gata.", false);
        rebuildWidgets();
        Host.async(() -> {
            c.power(server.id(), PanelClient.Power.START);
            return true;
        }, ok -> Host.refreshStats(true), why -> {
            waiting = false;
            say(why, true);
            if (minecraft.gui.screen() == this) rebuildWidgets();
        });
    }

    private void say(String text, boolean error) {
        message = text;
        failed = error;
    }

    @Override
    public void tick() {
        if (!waiting) return;
        if (++ticks > GIVE_UP_TICKS) {
            waiting = false;
            say("Nu a pornit în 5 minute. Uită-te în consolă.", true);
            rebuildWidgets();
            return;
        }
        if (ticks % 60 != 0 || asking) return;
        asking = true;
        Host.async(() -> McPing.isMinecraft(server.address(), 2500), up -> {
            asking = false;
            // Ecranul inchis intre timp inseamna ca jucatorul s-a razgandit.
            if (up && waiting && minecraft.gui.screen() == this) ServerStatus.connect(parent, server.name(), server.address());
        }, why -> asking = false);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        super.extractRenderState(g);
        int y = py + 34;
        for (var line : font.split(Component.literal(Lang.error(message)), pw - 20)) {
            g.text(font, line, px + 10, y, failed ? Ui.RED : Ui.WHITE);
            y += 11;
        }
        if (!waiting) return;
        int w = pw - 20;
        int bar = w / 4;
        int x = Math.round((w - bar) * (0.5f - 0.5f * (float) Math.cos(Ui.seconds() * 2.2)));
        g.fill(px + 10, py + ph - 24, px + 10 + w, py + ph - 18, 0xFF0A0E16);
        g.fill(px + 10 + x, py + ph - 24, px + 10 + x + bar, py + ph - 18, Ui.GOLD);
    }
}
