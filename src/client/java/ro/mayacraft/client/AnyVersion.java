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
            Class<?> translator = Class.forName("com.viaversion.viafabricplus.protocoltranslator.ProtocolTranslator");
            Class<?> version = Class.forName("com.viaversion.viaversion.api.protocol.version.ProtocolVersion");
            translator.getMethod("setTargetVersion", version).invoke(null, translator.getField("AUTO_DETECT_PROTOCOL").get(null));
        } catch (ReflectiveOperationException | LinkageError e) {
            MayaCraftClient.LOG.warn("Nu am putut porni detectarea versiunii: {}", e.toString());
        }
    }
}
