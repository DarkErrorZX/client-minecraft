package ro.mayacraft.client;

import java.net.URI;
import net.fabricmc.loader.api.Version;
import ro.mayacraft.client.core.BillingClient;

/** Spune in meniu cand pe site este un client mai nou. Launcherul MayaCraft il pune singur, deci acolo nu se intreaba nimic. */
public final class Updates {
    /** Doar pentru teste: site fals. */
    public static volatile String test;
    private static volatile String version = "";
    private static volatile URI page;

    private Updates() {}

    public static void check() {
        String site = test != null ? test : MayaCraftClient.setting("billing");
        if (site.isEmpty() || test == null && "MayaCraft".equals(System.getProperty("minecraft.launcher.brand"))) return;
        Thread.ofVirtual().name("MayaCraft versiune").start(() -> {
            try {
                var latest = new BillingClient(site, "").latest();
                if (latest.client().isEmpty() || Version.parse(latest.client()).compareTo(Version.parse(MayaCraftClient.version())) <= 0) return;
                page = latest.page();
                version = latest.client();
            } catch (Exception e) {
                MayaCraftClient.LOG.info("Nu am putut intreba site-ul de versiuni noi: {}", e.getMessage());
            }
        });
    }

    /** Versiunea noua, sau gol. */
    public static String version() {
        return version;
    }

    public static URI page() {
        return page;
    }
}
