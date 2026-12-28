package ro.mayacraft.client.core;

/** Modulele clientului. Doar informatii si confort: nimic care ofera avantaj interzis pe servere. */
public enum Module {
    FPS("fps", "FPS", "Cadre pe secundă", true, true, 0f, 0f),
    CPS("cps", "CPS", "Clickuri pe secundă, stânga și dreapta", true, true, 0f, 0.07f),
    PING("ping", "Ping", "Latența până la server", true, true, 0f, 0.14f),
    COORDS("coords", "Coordonate", "Poziție, direcție și biom", true, true, 0f, 0.21f),
    KEYSTROKES("keystrokes", "Keystrokes", "Tastele WASD, space și mouse", true, true, 0f, 0.5f),
    ARMOR("armor", "Armură", "Armura și itemul din mână, cu durabilitate", true, true, 1f, 1f),
    EFFECTS("effects", "Efecte", "Poțiuni active și timpul rămas", true, true, 1f, 0.35f),
    CLOCK("clock", "Ceas", "Ora reală", true, false, 1f, 0f),
    SERVER("server", "Server", "Adresa serverului curent", true, false, 0.5f, 0f),
    SPRINT("sprint", "Sprint", "Alergi fără să ții tasta apăsată", false, false, 0f, 0f),
    ZOOM("zoom", "Zoom", "Ține apăsat C ca să apropii imaginea", false, true, 0f, 0f),
    BOOST("boost", "FPS Boost", "Setări grafice pentru FPS maxim; la oprire revin cele vechi", false, false, 0f, 0f),
    STREAMER("streamer", "Streamer", "Ascunde coordonatele și adresa serverului", false, false, 0f, 0f),
    FREECAM("freecam", "Freecam", "Tasta V; doar singleplayer, creative sau spectator", false, true, 0f, 0f);

    public final String id;
    public final String title;
    public final String description;
    public final boolean hud;
    public final boolean defaultEnabled;
    public final float defaultX;
    public final float defaultY;

    Module(String id, String title, String description, boolean hud, boolean on, float x, float y) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.hud = hud;
        this.defaultEnabled = on;
        this.defaultX = x;
        this.defaultY = y;
    }
}
