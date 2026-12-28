package ro.mayacraft.client.core;

import java.util.List;

/** Programul care ruleaza serverul: hotaraste ce fel de continut merge pe el si unde se pune. */
public enum Software {
    PAPER("Paper", "plugins", true, "paper", "spigot", "bukkit"),
    PURPUR("Purpur", "plugins", true, "purpur", "paper", "spigot", "bukkit"),
    FABRIC("Fabric", "mods", true, "fabric"),
    VANILLA("Vanilla", "", true),
    FORGE("Forge", "mods", false, "forge"),
    NEOFORGE("NeoForge", "mods", false, "neoforge"),
    VELOCITY("Velocity", "plugins", false, "velocity");

    public final String title;
    /** Folderul din server; gol cand nu primeste nici pluginuri, nici moduri. */
    public final String folder;
    /** Se poate pune din client, ca un singur fisier .jar. */
    public final boolean installable;
    public final List<String> loaders;

    Software(String title, String folder, boolean installable, String... loaders) {
        this.title = title;
        this.folder = folder;
        this.installable = installable;
        this.loaders = List.of(loaders);
    }

    public boolean mods() {
        return folder.equals("mods");
    }
}
