package ro.mayacraft.client.core;

import java.util.List;
import java.util.Locale;

/** Ghiceste, din datele panelului, daca un server este de Minecraft Java sau altceva (bot, site, baza de date). */
public enum ServerKind {
    MINECRAFT,
    OTHER,
    /** Program Java fara semne clare, sau cont fara drept sa vada comanda de pornire: hotaraste un ping. */
    UNKNOWN;

    private static final List<String> NOT_JAVA_EDITION = List.of("bedrock_server", "pocketmine", "nukkit", "geyser-standalone");
    private static final List<String> SIGNS = List.of("server.jar", "server_jarfile", "minecraft", "paper", "purpur", "folia", "spigot", "bukkit",
            "forge", "fabric", "quilt", "velocity", "bungee", "waterfall", "unix_args.txt", "terminal.jline", "nogui");

    public static ServerKind of(List<String> eggFeatures, String dockerImage, String invocation) {
        String run = invocation.toLowerCase(Locale.ROOT);
        String image = dockerImage.toLowerCase(Locale.ROOT);
        for (String s : NOT_JAVA_EDITION) if (run.contains(s)) return OTHER;
        if (eggFeatures.contains("eula")) return MINECRAFT;
        boolean java = run.matches("(?s).*\\bjava\\b.*") || image.matches(".*(java(?!script)|jdk|jre).*");
        if (java) {
            for (String s : SIGNS) if (run.contains(s)) return MINECRAFT;
            return UNKNOWN;
        }
        return run.isBlank() && image.isBlank() ? UNKNOWN : OTHER;
    }
}
