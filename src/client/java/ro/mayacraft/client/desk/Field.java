package ro.mayacraft.client.desk;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.ui.Ui;

/** Camp de text pe un rand, asezat din nou la fiecare cadru. */
final class Field {
    final EditBox box;
    private final String hint;
    final Runnable enter;

    Field(String hint, int max, Consumer<String> changed, Runnable enter) {
        box = new EditBox(Minecraft.getInstance().font, 0, 0, 50, 10, Component.literal(hint));
        this.hint = hint;
        box.setBordered(false);
        box.setMaxLength(max);
        if (changed != null) box.setResponder(changed);
        this.enter = enter;
    }

    String get() {
        return box.getValue();
    }

    void draw(Paint p, Window owner, int x, int y, int w, int h) {
        box.setHint(Component.literal(Lang.t(hint)).withColor(Paint.DIM));
        p.box(x, y, w, h, 0xFF000000, box.isFocused() ? Ui.WHITE : 0xFFA0A0A0);
        box.setX(x + 4);
        box.setY(y + (h - 8) / 2 + h % 2);
        if (box.getWidth() != w - 8) {
            box.setWidth(w - 8);
            // Textul pus cat campul era mai ingust ramane derulat: il asezam din nou.
            int at = box.getCursorPosition();
            box.moveCursorToStart(false);
            box.moveCursorTo(at, false);
        }
        box.extractRenderState(p.g);
        p.hit(x, y, w, h, box.getMessage().getString(), (e, twice) -> {
            owner.focus(this);
            box.onClick(e, twice);
        });
    }
}
