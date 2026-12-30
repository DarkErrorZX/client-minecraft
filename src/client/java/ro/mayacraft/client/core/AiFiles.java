package ro.mayacraft.client.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Limbajul prin care AI-ul cere fisiere si propune schimbari, plus ascunderea parolelor. Nu atinge nimic pe server. */
public final class AiFiles {
    /** Cat dintr-un fisier vede AI-ul. */
    public static final int MAX_SHOWN = 60_000;
    private static final Pattern TAG = Pattern.compile("<(list|read)\\s+path=\"([^\"\\n]{1,300})\"\\s*/?>(?:\\s*</\\1>)?|<(write|edit)\\s+path=\"([^\"\\n]{1,300})\"\\s*>(.*?)</\\3>", Pattern.DOTALL);
    private static final Pattern PAIR = Pattern.compile("<old>(.*?)</old>\\s*<new>(.*?)</new>", Pattern.DOTALL);
    private static final Pattern OPEN = Pattern.compile("<(write|edit)\\s+path=\"[^\"\\n]*\"\\s*>");
    private static final Pattern SECRET_LINE = Pattern.compile(
            "(?im)^([ \\t]*(?:-[ \\t]+)?[\"']?[\\w.\\- ]{0,80}(?:password|passwd|passphrase|pass|token|secret|api[-_]?key|private[-_]?key|access[-_]?key|license[-_]?key|webhook(?:[-_]?url)?)[\\w.\\-]{0,80}[\"']?[ \\t]*[:=][ \\t]*)(\\S[^\\r\\n]*)$");
    private static final Pattern SECRET_URL = Pattern.compile("(?<=://)[^\\s/:@\"']+:[^\\s/@\"']+(?=@)|https://(?:\\w+\\.)?discord(?:app)?\\.com/api/webhooks/[^\\s\"']+");
    private static final Pattern PLAIN = Pattern.compile("(?i)[\"']{0,2}(?:true|false|null|none|~|\\d{1,6}|[|>][+-]?)[\"']{0,2},?|[\\[{].*|[\"']{2},?|#.*");
    private static final Pattern HIDDEN = Pattern.compile("\\*\\*\\*HIDDEN-(\\d+)\\*\\*\\*");
    private static final Pattern TEXT = Pattern.compile(".*(?:\\.(?:ya?ml|json5?|properties|txt|conf|cfg|ini|toml|sk|sh|bat|js|ts|py|lua|php|css|html|xml|lang|mcmeta|mcfunction|md|csv|env)|/[^./]+)");

    private AiFiles() {}

    /** whole = tot fisierul, sau null cand sunt inlocuiri [vechi, nou]. */
    public record Change(String path, String whole, List<String[]> edits) {}

    /** cut: ultima schimbare nu s-a terminat, deci nu este in lista. */
    public record Reply(String say, List<String> lists, List<String> reads, List<Change> changes, boolean cut) {
        public boolean asks() {
            return !lists.isEmpty() || !reads.isEmpty();
        }
    }

    /** Fisierul cum il vede AI-ul: hidden tine valorile ascunse, in ordinea numerelor. */
    public record Masked(String text, List<String> hidden) {}

    public static final class Refused extends Exception {
        Refused(String why) {
            super(why, null, false, false);
        }
    }

    public static Reply parse(String s) {
        List<String> lists = new ArrayList<>();
        List<String> reads = new ArrayList<>();
        List<Change> changes = new ArrayList<>();
        StringBuilder say = new StringBuilder();
        Matcher m = TAG.matcher(s);
        int at = 0;
        while (m.find()) {
            say.append(s, at, m.start());
            at = m.end();
            if ("list".equals(m.group(1))) lists.add(m.group(2));
            else if (m.group(1) != null) reads.add(m.group(2));
            else if (m.group(3).equals("write")) changes.add(new Change(m.group(4), trimOne(fence(m.group(5))), List.of()));
            else {
                List<String[]> edits = new ArrayList<>();
                Matcher p = PAIR.matcher(m.group(5));
                while (p.find()) edits.add(new String[] {p.group(1), p.group(2)});
                changes.add(new Change(m.group(4), null, edits));
            }
        }
        say.append(s, at, s.length());
        Matcher open = OPEN.matcher(say);
        boolean cut = open.find();
        if (cut) say.setLength(open.start());
        String text = say.toString().replaceAll("(?m)^\\s*```\\w*\\s*$", "").replaceAll("\\n\\s*\\n(\\s*\\n)+", "\n\n").strip();
        return new Reply(text, lists, reads, changes, cut);
    }

    private static String trimOne(String s) {
        return s.startsWith("\r\n") ? s.substring(2) : s.startsWith("\n") ? s.substring(1) : s;
    }

    /** Unele modele pun continutul intre ``` si in fisier. */
    private static String fence(String s) {
        Matcher m = Pattern.compile("\\s*```\\w*\\n(.*?\\n)```\\s*", Pattern.DOTALL).matcher(s);
        return m.matches() ? m.group(1) : s;
    }

    /** Calea curata, mereu in folderul serverului, sau null. */
    public static String path(String s) {
        String p = s.strip();
        if (!p.startsWith("/")) p = "/" + p;
        while (p.length() > 1 && p.endsWith("/")) p = p.substring(0, p.length() - 1);
        if (p.length() > 300 || p.contains("//") || p.contains("\\") || p.chars().anyMatch(c -> c < 32 || c == 127 || Character.getType(c) == Character.FORMAT)) return null;
        for (String part : p.substring(1).split("/")) if (part.equals("..") || part.equals(".")) return null;
        return p;
    }

    /** Se poate scrie doar in fisiere text cunoscute. */
    public static boolean writable(String path) {
        return TEXT.matcher(path.toLowerCase(Locale.ROOT)).matches();
    }

    public static Masked mask(String s) {
        List<String> hidden = new ArrayList<>();
        // Un fisier care contine deja semnul nostru l-ar putea confunda la intoarcere.
        s = HIDDEN.matcher(s).replaceAll(r -> hide(hidden, r.group()));
        s = SECRET_URL.matcher(s).replaceAll(r -> hide(hidden, r.group()));
        s = SECRET_LINE.matcher(s).replaceAll(r -> {
            String v = r.group(2);
            if (PLAIN.matcher(v.strip()).matches() || HIDDEN.matcher(v).find()) return Matcher.quoteReplacement(r.group());
            int end = v.length();
            while (end > 0 && " \t,".indexOf(v.charAt(end - 1)) >= 0) end--;
            char q = v.charAt(0);
            boolean quoted = end > 2 && (q == '"' || q == '\'') && v.charAt(end - 1) == q;
            String in = quoted ? v.substring(1, end - 1) : v.substring(0, end);
            return Matcher.quoteReplacement(r.group(1) + (quoted ? q : "")) + hide(hidden, in) + Matcher.quoteReplacement((quoted ? q : "") + v.substring(end));
        });
        return new Masked(s, hidden);
    }

    private static String hide(List<String> hidden, String v) {
        hidden.add(v);
        return Matcher.quoteReplacement("***HIDDEN-" + hidden.size() + "***");
    }

    /** Pune la loc valorile ascunse ale aceluiasi fisier. */
    public static String restore(String s, Masked from) throws Refused {
        Matcher m = HIDDEN.matcher(s);
        StringBuilder b = new StringBuilder();
        while (m.find()) {
            int n = m.group(1).length() > 6 ? 0 : Integer.parseInt(m.group(1));
            if (n < 1 || n > from.hidden().size()) throw new Refused("it uses a hidden value that is not from this file");
            m.appendReplacement(b, Matcher.quoteReplacement(from.hidden().get(n - 1)));
        }
        return m.appendTail(b).toString();
    }

    /** Textul nou, tot cu valorile ascunse. now = null cand fisierul nu exista. */
    public static String apply(String now, Change c) throws Refused {
        if (c.whole() != null) return now != null && crlf(now) ? unix(c.whole()).replace("\n", "\r\n") : c.whole();
        if (now == null) throw new Refused("the file does not exist; use <write>");
        if (c.edits().isEmpty()) throw new Refused("the edit has no <old> and <new> pair");
        String s = unix(now);
        for (String[] e : c.edits()) {
            String old = unix(e[0]);
            String fresh = unix(e[1]);
            if (count(s, old) != 1 && old.startsWith("\n") && fresh.startsWith("\n")) {
                old = old.substring(1);
                fresh = fresh.substring(1);
            }
            if (count(s, old) != 1 && old.endsWith("\n") && fresh.endsWith("\n")) {
                old = old.substring(0, old.length() - 1);
                fresh = fresh.substring(0, fresh.length() - 1);
            }
            int n = count(s, old);
            if (n != 1) throw new Refused(n == 0 ? "the <old> text was not found in the file" : "the <old> text appears more than once; include more lines");
            int at = s.indexOf(old);
            s = s.substring(0, at) + fresh + s.substring(at + old.length());
        }
        return crlf(now) ? s.replace("\n", "\r\n") : s;
    }

    private static boolean crlf(String s) {
        return s.contains("\r\n");
    }

    private static String unix(String s) {
        return s.replace("\r\n", "\n");
    }

    /** 0, 1 sau 2 (= mai multe). */
    private static int count(String s, String what) {
        int at = what.isEmpty() ? -1 : s.indexOf(what);
        return at < 0 ? 0 : s.indexOf(what, at + 1) < 0 ? 1 : 2;
    }

    /** Randurile schimbate, cu cate doua in jur: '+' nou, '-' vechi, ' ' neschimbat, '~' loc sarit. */
    public static List<String> diff(String was, String now) {
        String[] a = was == null || was.isEmpty() ? new String[0] : unix(was).split("\n", -1);
        String[] b = now.isEmpty() ? new String[0] : unix(now).split("\n", -1);
        int head = 0;
        while (head < a.length && head < b.length && a[head].equals(b[head])) head++;
        int tail = 0;
        while (tail < a.length - head && tail < b.length - head && a[a.length - 1 - tail].equals(b[b.length - 1 - tail])) tail++;
        int n = a.length - head - tail;
        int m = b.length - head - tail;
        List<String> all = new ArrayList<>();
        for (int i = 0; i < head; i++) all.add(" " + a[i]);
        if ((long) n * m > 4_000_000) {
            for (int i = 0; i < n; i++) all.add("-" + a[head + i]);
            for (int i = 0; i < m; i++) all.add("+" + b[head + i]);
        } else {
            int[][] same = new int[n + 1][m + 1];
            for (int i = n - 1; i >= 0; i--) for (int j = m - 1; j >= 0; j--) same[i][j] = a[head + i].equals(b[head + j]) ? same[i + 1][j + 1] + 1 : Math.max(same[i + 1][j], same[i][j + 1]);
            int i = 0;
            int j = 0;
            while (i < n || j < m) {
                if (i < n && j < m && a[head + i].equals(b[head + j])) {
                    all.add(" " + a[head + i++]);
                    j++;
                } else if (i < n && (j == m || same[i + 1][j] >= same[i][j + 1])) all.add("-" + a[head + i++]);
                else all.add("+" + b[head + j++]);
            }
        }
        for (int i = a.length - tail; i < a.length; i++) all.add(" " + a[i]);
        List<String> out = new ArrayList<>();
        int skipped = 0;
        for (int i = 0; i < all.size(); i++) {
            boolean near = false;
            for (int k = Math.max(0, i - 2); k <= Math.min(all.size() - 1, i + 2) && !near; k++) near = all.get(k).charAt(0) != ' ';
            if (near) {
                if (skipped > 0 && !out.isEmpty()) out.add("~");
                skipped = 0;
                out.add(all.get(i));
            } else skipped++;
        }
        return out;
    }
}
