package ro.mayacraft.client;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.server.level.ParticleStatus;

/** Pune setarile grafice pe FPS maxim si tine minte valorile vechi, ca sa le poata reface. */
public final class FpsBoost {
    private FpsBoost() {}

    private record Entry<T>(String id, OptionInstance<T> option, T fast) {
        void apply(Map<String, String> backup) {
            backup.put(id, String.valueOf(option.get()));
            option.set(fast);
        }

        @SuppressWarnings("unchecked")
        void restore(String old) {
            if (old == null) return;
            try {
                Object value = switch (fast) {
                    case Boolean b -> Boolean.valueOf(old);
                    case Integer i -> Integer.valueOf(old);
                    case Double d -> Double.valueOf(old);
                    case Enum<?> e -> Enum.valueOf(e.getDeclaringClass().asSubclass(Enum.class), old);
                    default -> throw new IllegalStateException(id);
                };
                option.set((T) value);
            } catch (IllegalArgumentException e) {
                MayaCraftClient.LOG.warn("Valoare veche nevalida pentru {}", id);
            }
        }
    }

    private static Entry<?>[] entries(Options o) {
        return new Entry<?>[] {
            new Entry<>("particles", o.particles(), ParticleStatus.MINIMAL),
            new Entry<>("clouds", o.cloudStatus(), CloudStatus.OFF),
            new Entry<>("entityShadows", o.entityShadows(), false),
            new Entry<>("vignette", o.vignette(), false),
            new Entry<>("improvedTransparency", o.improvedTransparency(), false),
            new Entry<>("cutoutLeaves", o.cutoutLeaves(), false),
            new Entry<>("biomeBlend", o.biomeBlendRadius(), 0),
            new Entry<>("weatherRadius", o.weatherRadius(), 3),
            new Entry<>("entityDistance", o.entityDistanceScaling(), 0.75),
            new Entry<>("chunkFade", o.chunkSectionFadeInTime(), 0.0),
            // Ultimul: valorile de mai sus nu mai corespund niciunui profil din joc.
            new Entry<>("preset", o.graphicsPreset(), GraphicsPreset.CUSTOM),
        };
    }

    public static void set(boolean on) {
        Minecraft mc = Minecraft.getInstance();
        Map<String, String> backup = MayaCraftClient.config().boostBackup;
        if (on == !backup.isEmpty()) return;
        Map<String, String> old = new LinkedHashMap<>(backup);
        backup.clear();
        for (Entry<?> e : entries(mc.options)) {
            if (on) e.apply(backup);
            else e.restore(old.get(e.id()));
        }
        mc.options.save();
        if (mc.level != null) mc.levelRenderer.invalidateCompiledGeometry(mc.level, mc.options, mc.gameRenderer.mainCamera(), mc.getBlockColors());
    }
}
