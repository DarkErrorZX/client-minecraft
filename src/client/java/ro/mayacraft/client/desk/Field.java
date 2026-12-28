package ro.mayacraft.client.desk;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.ui.Ui;

/** Camp de text pe un rand, asezat din nou la fiecare cadru. */
final class Field {
    final EditBox box;
    final Runnable enter;

    Field(String hint, int max, Consumer<String> changed, Runnable enter) {
        box = new EditBox(Minecraft.getInstance().font, 0, 0, 50, 10, Component.literal(hint));
        box.setBordered(false);
        box.setMaxLength(max);
        box.setHint(Component.literal(hint).withColor(Paint.DIM));
        if (changed != null) box.setResponder(changed);
        this.enter = enter;
    }

    String get() {
        return box.getValue();
    }

    void draw(Paint p, Window owner, int x, int y, int w, int h) {
        p.box(x, y, w, h, Paint.FIELD, box.isFocused() ? Ui.GOLD : Paint.EDGE);
        box.setX(x + 4);
        box.setY(y + (h - 8) / 2 + h % 2);
        box.setWidth(w - 8);
        box.extractRenderState(p.g);
        p.hit(x, y, w, h, box.getMessage().getString(), (e, twice) -> {
            owner.focus(this);
            box.onClick(e, twice);
        });
    }
}
