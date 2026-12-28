package ro.mayacraft.client.ui;

import net.minecraft.client.gui.screens.Screen;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.Lang;

/** Limba clientului. Meniurile jocului raman in limba aleasa din setarile lui. */
public final class LanguageScreen extends MayaScreen {
    public LanguageScreen(Screen parent) {
        super("Limba", parent);
    }

    @Override
    protected void init() {
        int rows = (Lang.CODES.size() + 1) / 2;
        layout(260, 38 + rows * 24);
        int bw = (pw - 26) / 2;
        for (int i = 0; i < Lang.CODES.size(); i++) {
            String code = Lang.CODES.get(i);
            addRenderableWidget(new MayaButton(px + 10 + i / rows * (bw + 6), py + 30 + i % rows * 24, bw, 20, Lang.NAMES.get(i), code.equals(Lang.code()) ? "on" : null, MayaButton.Style.DARK, () -> {
                MayaCraftClient.language(code);
                onClose();
            }));
        }
    }
}
