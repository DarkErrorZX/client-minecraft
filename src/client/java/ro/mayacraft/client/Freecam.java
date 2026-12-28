package ro.mayacraft.client;

import static ro.mayacraft.client.core.Lang.t;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import ro.mayacraft.client.core.Module;

/**
 * Camera libera. Merge doar in singleplayer sau in creative/spectator: in survival pe servere ar fi
 * un avantaj interzis de aproape orice regulament.
 */
public final class Freecam {
    private static boolean active;
    private static Vec3 pos = Vec3.ZERO;
    private static float yaw;
    private static float pitch;
    private static long last;
    private static Object world;

    private Freecam() {}

    public static boolean active() {
        return active;
    }

    public static Vec3 position() {
        return pos;
    }

    public static float yaw() {
        return yaw;
    }

    public static float pitch() {
        return pitch;
    }

    private static boolean allowed(Minecraft mc, LocalPlayer p) {
        return mc.isLocalServer() || p.isCreative() || p.isSpectator();
    }

    public static void toggle(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (active || p == null || !MayaCraftClient.config().on(Module.FREECAM)) {
            active = false;
            return;
        }
        if (!allowed(mc, p)) {
            p.sendOverlayMessage(Component.literal(t("Freecam merge doar în singleplayer, creative sau spectator.")));
            return;
        }
        Camera camera = mc.gameRenderer.mainCamera();
        pos = camera.position();
        yaw = camera.yRot();
        pitch = camera.xRot();
        last = System.nanoTime();
        world = mc.level;
        active = true;
        p.sendOverlayMessage(Component.literal(t("Freecam pornit. Apasă din nou tasta ca să ieși.")));
    }

    public static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        // Iesim singuri cand jucatorul e lovit, moare, schimba lumea sau pierde dreptul.
        if (active && (p == null || mc.level != world || p.hurtTime > 0 || !p.isAlive() || !allowed(mc, p)
                || !MayaCraftClient.config().on(Module.FREECAM))) {
            active = false;
        }
    }

    public static void turn(double dx, double dy) {
        yaw += (float) dx * 0.15f;
        pitch = Math.clamp(pitch + (float) dy * 0.15f, -90f, 90f);
    }

    /** Apelat o data pe cadru, ca miscarea sa fie lina la orice FPS. */
    public static void move(Minecraft mc) {
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - last) / 1e9);
        last = now;
        if (mc.gui.screen() != null) return;
        var o = mc.options;
        double f = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0);
        double s = (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0);
        double u = (o.keyJump.isDown() ? 1 : 0) - (o.keyShift.isDown() ? 1 : 0);
        Vec3 step = Vec3.directionFromRotation(0, yaw).scale(f).add(Vec3.directionFromRotation(0, yaw - 90).scale(s)).add(0, u, 0);
        if (step.lengthSqr() > 0) pos = pos.add(step.normalize().scale(dt * (o.keySprint.isDown() ? 30 : 11)));
    }
}
