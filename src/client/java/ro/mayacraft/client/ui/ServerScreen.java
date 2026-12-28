package ro.mayacraft.client.ui;

import static ro.mayacraft.client.core.Lang.t;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.ServerStatus;

/** Alege serverul pe care intra butonul PLAY. */
public final class ServerScreen extends MayaScreen {
    private EditBox address;
    private String error = "";

    public ServerScreen(Screen parent) {
        super("Serverul pentru PLAY", parent);
    }

    @Override
    protected void init() {
        layout(280, 120);
        String old = address == null ? MayaCraftClient.config().serverAddress : address.getValue();
        address = new EditBox(font, px + 10, py + 46, pw - 20, 20, Component.literal(t("Adresa serverului")));
        address.setMaxLength(255);
        address.setHint(Component.literal("mayacraft.biz"));
        address.setValue(old);
        address.setResponder(v -> error = "");
        addRenderableWidget(address);
        setInitialFocus(address);
        int bw = (pw - 26) / 2;
        addRenderableWidget(new MayaButton(px + 10, py + ph - 28, bw, 20, "Salvează", null, MayaButton.Style.DARK, () -> {
            if (save()) onClose();
        }));
        addRenderableWidget(new MayaButton(px + 16 + bw, py + ph - 28, bw, 20, "Intră", "play", MayaButton.Style.DARK, () -> {
            var c = MayaCraftClient.config();
            if (save() && !c.serverAddress.isEmpty()) ServerStatus.connect(parent, c.serverName, c.serverAddress);
        }));
    }

    private boolean save() {
        String a = address.getValue().strip();
        if (!a.isEmpty() && (!a.matches("[\\p{L}\\p{N}._:\\[\\]-]+") || !ServerAddress.isValidAddress(a))) {
            error = "Adresa nu este validă.";
            return false;
        }
        MayaCraftClient.config().serverAddress = a;
        MayaCraftClient.saveConfig();
        ServerStatus.refresh();
        return true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        super.extractRenderState(g);
        g.text(font, t("Adresa (IP sau domeniu, cu port dacă e nevoie)"), px + 10, py + 32, Ui.MUTED);
        g.text(font, t(error), px + 10, py + 72, Ui.RED);
    }
}
