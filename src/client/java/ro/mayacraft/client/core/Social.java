package ro.mayacraft.client.core;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** O pagina a serverului. Iconita si numele se afla din adresa; ce nu recunoastem este site-ul. */
public record Social(String name, String icon, URI url) {
    private static final String[][] KNOWN = {
        {"Discord", "discord", "discord.gg", "discord.com"}, {"YouTube", "youtube", "youtube.com", "youtu.be"}, {"TikTok", "tiktok", "tiktok.com"},
        {"Instagram", "instagram", "instagram.com"}, {"Facebook", "facebook", "facebook.com", "fb.com"}, {"Twitch", "twitch", "twitch.tv"}, {"Kick", "kick", "kick.com"},
        {"X", "xtwitter", "x.com", "twitter.com"}, {"WhatsApp", "whatsapp", "whatsapp.com", "wa.me"}, {"Telegram", "telegram", "t.me", "telegram.me"},
        {"Reddit", "reddit", "reddit.com"}, {"GitHub", "github", "github.com"}};

    /** Adrese https despartite prin virgula; cele gresite se sar. */
    public static List<Social> of(String links) {
        List<Social> out = new ArrayList<>();
        for (String s : links.split(",")) {
            URI u;
            try {
                u = URI.create(s.strip());
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (!"https".equals(u.getScheme()) || u.getHost() == null || u.getUserInfo() != null) continue;
            out.add(of(u, u.getHost().toLowerCase(Locale.ROOT)));
        }
        return out;
    }

    private static Social of(URI u, String host) {
        for (String[] k : KNOWN) {
            for (int i = 2; i < k.length; i++) if (host.equals(k[i]) || host.endsWith("." + k[i])) return new Social(k[0], "social_" + k[1], u);
        }
        return new Social(host, "social_domain", u);
    }
}
