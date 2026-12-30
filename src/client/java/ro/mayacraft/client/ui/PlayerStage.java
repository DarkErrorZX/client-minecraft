package ro.mayacraft.client.ui;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import ro.mayacraft.client.core.Cosmetic;
import ro.mayacraft.client.core.Cosmetic.Slot;
import ro.mayacraft.client.core.Gesture;
import ro.mayacraft.client.cosmetic.Cosmetics;
import ro.mayacraft.client.cosmetic.Gestures;

/** Jucatorul viu dintr-un meniu: se uita dupa mouse, se roteste cand il tragi, iar la click si din cand in cand face un gest. */
public final class PlayerStage extends AbstractWidget {
    private static final List<String> MOVES = List.of("wave", "clap", "salute", "bow", "shrug", "thinking", "dab", "boast", "yes");
    private static final float PAUSE = 11;
    private final Supplier<PlayerSkin> skin;
    private final Supplier<Map<Slot, Cosmetic>> look;
    private final String name;
    private float yaw = 22;
    private float turned;
    private float headYaw;
    private float headPitch;
    private float size;
    private float middle = 1.05f;
    private boolean back;
    private boolean moved;
    private Gesture gesture;
    private long at;
    /** Cand incepe urmatorul gest; primul este un salut. */
    private long next = System.nanoTime() + 1_200_000_000L;
    private int played;

    public PlayerStage(int x, int y, int w, int h, String name, Supplier<PlayerSkin> skin, Supplier<Map<Slot, Cosmetic>> look) {
        super(x, y, w, h, Component.literal(name.isEmpty() ? "MayaCraft" : name));
        this.name = name;
        this.skin = skin;
        this.look = look;
    }

    /** Intoarce jucatorul cu spatele, ca sa se vada pelerina. */
    public void back(boolean on) {
        back = on;
    }

    /** Un gest anume sau, cu null, unul la intamplare. */
    public void play(Gesture g) {
        if (g == null) {
            String id = played++ == 0 ? MOVES.getFirst() : MOVES.get(ThreadLocalRandom.current().nextInt(MOVES.size()));
            g = Gesture.of(id);
        }
        gesture = g;
        at = System.nanoTime();
        next = at + (long) ((g.length() + PAUSE) * 1e9f);
    }

    public Gesture playing() {
        return gesture;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        long now = System.nanoTime();
        if (now > next) play(null);
        // O singura data, chiar daca in joc gestul se repeta.
        float t = (now - at) / 1e9f;
        float w = gesture == null ? 0 : Math.clamp(Math.min(t, gesture.length() - t) / 0.2f, 0, 1);
        if (gesture != null && t > gesture.length()) gesture = null;
        Map<Slot, Cosmetic> worn = look.get();
        int label = name.isEmpty() ? 0 : 15;
        int floor = getY() + height - label - 9;
        boolean wide = worn.containsKey(Slot.AURA);
        boolean tall = worn.containsKey(Slot.BALLOON);
        float want = Math.min(width / (worn.containsKey(Slot.BACK) ? 2.45f : wide ? 2.1f : tall || worn.containsKey(Slot.PET) ? 1.95f : 1.5f), (floor - getY()) / (tall ? 3.35f : 2.3f));
        size = size == 0 ? want : size + (want - size) * 0.15f;
        turned += ((back ? 180 : 0) - turned) * 0.12f;
        int cx = getX() + width / 2;
        float eyes = floor - 1.62f * size;
        // Cand sta cu spatele nu isi rasuceste capul dupa mouse.
        double front = Math.cos(Math.toRadians(yaw + turned));
        float lookX = front < 0.2 || !Minecraft.getInstance().isWindowActive() ? 0 : (float) Math.toDegrees(Math.atan((g.mouseX() - cx) / (size * 2.2)));
        float lookY = front < 0.2 || !Minecraft.getInstance().isWindowActive() ? 0 : (float) Math.toDegrees(Math.atan((g.mouseY() - eyes) / (size * 2.6)));
        headYaw += (Math.clamp(-lookX - yaw, -60, 60) * (front < 0.2 ? 0 : 1) - headYaw) * 0.15f;
        headPitch += (Math.clamp(lookY, -35, 35) - headPitch) * 0.15f;
        shadow(g, cx, floor, Math.round(size * 0.62f));
        middle = (floor - getY()) / 2f / size;
        draw(g, skin.get(), worn, w > 0 ? new Gestures.Now(gesture, t, w, 0) : null, yaw + turned + 4 * (float) Math.sin(Ui.seconds() * 0.7), headYaw, headPitch, size,
                new Vector3f(0, middle, 0), getX(), getY(), getX() + width, floor + (int) (size * 0.12f));
        if (label > 0) {
            var font = Minecraft.getInstance().font;
            String s = Ui.fit(font, name, width - 12);
            int lw = font.width(s) + 12;
            Ui.panel(g, cx - lw / 2, getY() + height - 14, lw, 14);
            g.text(font, s, cx - font.width(s) / 2, getY() + height - 11, Ui.WHITE);
        }
    }

    /** Umbra rotunda de sub picioare, din dungi de pixeli. */
    private static void shadow(GuiGraphicsExtractor g, int cx, int y, int r) {
        int h = Math.max(3, r / 4);
        for (int ring = 0; ring < 3; ring++) {
            float k = 1 - ring * 0.28f;
            for (int i = -h; i < h; i++) {
                double v = (i + 0.5) / (h * k);
                if (Math.abs(v) >= 1) continue;
                int half = (int) Math.round(r * k * Math.sqrt(1 - v * v));
                g.fill(cx - half, y + i, cx + half, y + i + 1, 0x38000000);
            }
        }
    }

    /** Un jucator desenat fara sa existe intr-o lume, deci merge si din meniul principal. focus = punctul din mijloc, in blocuri. */
    static void draw(GuiGraphicsExtractor g, PlayerSkin skin, Map<Slot, Cosmetic> look, Gestures.Now now, float yaw, float headYaw, float headPitch, float scale, Vector3f focus, int x0, int y0, int x1, int y1) {
        AvatarRenderState s = new AvatarRenderState();
        s.entityType = EntityTypes.PLAYER;
        s.skin = skin;
        s.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        s.boundingBoxWidth = 0.6f;
        s.boundingBoxHeight = 1.8f;
        s.eyeHeight = 1.62f;
        s.scale = 1;
        s.ageScale = 1;
        s.ageInTicks = Ui.seconds() * 20;
        s.bodyRot = 180 + yaw;
        s.yRot = headYaw;
        s.xRot = headPitch;
        s.showHat = s.showJacket = s.showLeftPants = s.showRightPants = s.showLeftSleeve = s.showRightSleeve = s.showCape = true;
        s.capeLean = 14 + 4 * (float) Math.sin(Ui.seconds() * 1.4);
        s.setData(Gestures.NOW, now);
        Cosmetics.dress(s, look);
        g.entity(s, scale, focus, new Quaternionf().rotateZ((float) Math.PI).rotateX(-0.12f), null, x0, y0, x1, y1);
    }

    @Override
    public void onClick(MouseButtonEvent e, boolean twice) {
        moved = false;
    }

    @Override
    protected void onDrag(MouseButtonEvent e, double dx, double dy) {
        if (Math.abs(dx) > 0) moved = true;
        yaw -= (float) dx * 1.6f;
    }

    @Override
    public void onRelease(MouseButtonEvent e) {
        if (!moved && isMouseOver(e.x(), e.y())) play(null);
    }

    @Override
    public void playDownSound(SoundManager sounds) {}

    @Override
    public ComponentPath nextFocusPath(FocusNavigationEvent e) {
        return null;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }
}
