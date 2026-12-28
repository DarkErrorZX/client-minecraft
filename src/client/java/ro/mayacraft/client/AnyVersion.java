package ro.mayacraft.client;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Cu ViaFabricPlus instalat, jocul afla singur versiunea fiecarui server. Prin reflexie, ca modul sa ramana optional.
 * Se face la fiecare pornire: daca jocul se inchide cat esti pe un server, ViaFabricPlus salveaza versiunea acelui
 * server si urmatorul nu ar mai merge. Versiunile fixate pentru un server anume raman neatinse.
 */
public final class AnyVersion {
    private AnyVersion() {}

    public static boolean installed() {
        return FabricLoader.getInstance().isModLoaded("viafabricplus");
    }

    public static void useAutoDetect() {
        if (!installed()) return;
        try {
            Object api = Class.forName("com.viaversion.viafabricplus.ViaFabricPlus").getMethod("api").invoke(null);
            Class<?> type = Class.forName("com.viaversion.viafabricplus.api.protocoltranslator.ProtocolTranslation");
            Class<?> version = Class.forName("com.viaversion.viaversion.api.protocol.version.ProtocolVersion");
            Class.forName("com.viaversion.viafabricplus.api.ViaFabricPlusAPI").getMethod("setTargetVersion", version)
                    .invoke(api, type.getField("AUTO_DETECT_VERSION").get(null));
        } catch (ReflectiveOperationException | LinkageError e) {
            MayaCraftClient.LOG.warn("Nu am putut porni detectarea versiunii: {}", e.toString());
        }
    }
}
