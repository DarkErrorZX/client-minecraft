package ro.mayacraft.client.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Culorile din editor pentru fisierele de setari si pentru cod. Lucreaza pe cate un rand. */
public final class Syntax {
    private static final int KEY = 0xFFCE6E;
    private static final int STRING = 0x9BE2A8;
    private static final int NUMBER = 0x7FE3F0;
    private static final int WORD = 0xD59BFF;
    private static final int COMMENT = 0x7C8798;
    private static final Pattern TOKEN = Pattern.compile(
            "(?<string>\"(?:[^\"\\\\]|\\\\.)*+\"|'[^']*+')|(?<comment>(?:^|(?<=\\s))(?:#|//).*)|(?<word>\\b(?:true|false|null|yes|no|on|off)\\b)|(?<number>(?<![\\w.-])-?\\d++(?:\\.\\d++)?(?![\\w.-]))");
    private static final Pattern YAML_KEY = Pattern.compile("^\\s*(?:- )?[^\\s#:\"'\\[{][^:#]*(?=:(?:\\s|$))");
    private static final Pattern PROPERTY = Pattern.compile("^[^#!=:\\s][^=]*(?==)");
    private static final Pattern JSON_KEY = Pattern.compile("\\G\"(?:[^\"\\\\]|\\\\.)*+\"(?=\\s*:)");

    private static final String C_WORDS = "abstract|assert|async|await|boolean|break|byte|case|catch|char|class|const|continue|default|delete|do|double|else|enum|export|extends|final|finally|float|for|from|fun|function|if|implements|import|in|instanceof|int|interface|let|long|new|null|undefined|package|permits|private|protected|public|record|return|sealed|short|static|super|switch|synchronized|this|throw|throws|true|false|try|typeof|val|var|void|volatile|when|while|yield";
    private static final Pattern C_LIKE = code("//.*|/\\*.*?(?:\\*/|$)|^\\s*\\*(?:\\s.*|/|$)", C_WORDS);
    private static final Pattern PYTHON = code("#.*", "and|as|assert|async|await|break|class|continue|def|del|elif|else|except|False|finally|for|from|global|if|import|in|is|lambda|None|nonlocal|not|or|pass|raise|return|self|True|try|while|with|yield");
    private static final Pattern LUA = code("--.*", "and|break|do|else|elseif|end|false|for|function|goto|if|in|local|nil|not|or|repeat|return|then|true|until|while");
    private static final Pattern SHELL = code("(?:^|(?<=\\s))#.*|(?i:^\\s*(?:rem\\s|::).*)", "case|do|done|echo|elif|else|esac|exit|export|fi|for|function|goto|if|in|java|local|pause|read|return|set|sleep|then|until|while");
    private static final Pattern SKRIPT = code("(?<!#)#(?!#).*", "add|at|broadcast|cancel|chance|command|else|event|every|execute|give|if|is|kick|loop|of|on|options|or|and|not|permission|player|remove|return|send|set|stop|teleport|to|trigger|true|false|wait|while|with|function|variables|aliases");
    private static final Pattern SQL = code("--.*|/\\*.*?(?:\\*/|$)", "(?i:add|alter|and|as|asc|begin|by|commit|create|default|delete|desc|distinct|drop|exists|from|group|having|in|index|inner|insert|into|is|join|key|left|like|limit|not|null|on|or|order|primary|references|select|set|table|unique|update|values|where)");
    private static final Pattern MCFUNCTION = code("^\\s*#.*", "advancement|align|anchored|as|at|attribute|clear|damage|data|effect|execute|facing|fill|function|gamemode|give|if|in|kill|on|particle|playsound|positioned|return|rotated|run|say|schedule|scoreboard|setblock|store|summon|tag|team|tellraw|title|tp|unless");
    private static final Pattern MARKUP = Pattern.compile("(?<comment><!--.*?(?:-->|$))|(?<string>\"[^\"]*+\"|'[^']*+')|(?<word></?[\\w:-]++|/?>)|(?<number>&\\w++;)");
    private static final Pattern SECTION = Pattern.compile("^\\s*\\[[^\\]\"']*\\]+(?=\\s*(?:#.*)?$)");

    private Syntax() {}

    private static Pattern code(String comment, String words) {
        return Pattern.compile("(?<comment>" + comment + ")|(?<string>\"(?:[^\"\\\\]|\\\\.)*+\"|'(?:[^'\\\\]|\\\\.)*+'|`[^`]*+`)|(?<word>(?<![\\w$])(?:" + words
                + ")(?![\\w$]))|(?<number>(?<![\\w.])(?:0x[0-9a-fA-F]++|\\d++(?:\\.\\d++)?)[fFdDL]?(?!\\w))");
    }

    private static Pattern language(String type) {
        return switch (type) {
            case "java", "kt", "kts", "js", "mjs", "cjs", "ts", "gradle", "groovy", "css", "php" -> C_LIKE;
            case "py" -> PYTHON;
            case "lua" -> LUA;
            case "sh", "bash", "bat", "cmd" -> SHELL;
            case "sk" -> SKRIPT;
            case "sql" -> SQL;
            case "mcfunction" -> MCFUNCTION;
            case "xml", "html", "htm", "svg" -> MARKUP;
            default -> null;
        };
    }

    public static List<Ansi.Run> color(String file, String line) {
        String type = file.substring(file.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
        List<Ansi.Run> out = new ArrayList<>();
        int from = 0;
        boolean json = type.startsWith("json") || type.equals("mcmeta");
        Pattern code = language(type);
        if (code == null && (type.equals("toml") || type.equals("ini") || type.equals("cfg") || type.equals("conf"))) {
            Matcher k = SECTION.matcher(line);
            if (k.find()) {
                add(out, k.group(), WORD);
                add(out, line.substring(k.end()), COMMENT);
                return out;
            }
        }
        if (!json && code == null) {
            Matcher k = (type.equals("yml") || type.equals("yaml") ? YAML_KEY : PROPERTY).matcher(line);
            if (k.find()) {
                add(out, k.group(), KEY);
                from = k.end();
            }
        }
        Matcher m = (code == null ? TOKEN : code).matcher(line);
        int at = from;
        while (m.find(at)) {
            add(out, line.substring(from, m.start()), Ansi.PLAIN);
            int color = m.group("string") != null ? json && JSON_KEY.matcher(line).region(m.start(), line.length()).find() ? KEY : STRING
                    : m.group("comment") != null ? COMMENT : m.group("word") != null ? WORD : NUMBER;
            add(out, m.group(), color);
            from = at = m.end();
        }
        add(out, line.substring(from), Ansi.PLAIN);
        return out;
    }

    private static void add(List<Ansi.Run> out, String s, int color) {
        if (!s.isEmpty()) out.add(new Ansi.Run(s, color));
    }
}
