package pro.sketchware.core.block;

import java.util.ArrayList;
import java.util.StringJoiner;
import java.util.function.Function;
import java.util.regex.Pattern;
import pro.sketchware.util.format.FormatUtil;

/** Interprets parameter tokens using the same escaping rules as the block preview. */
public final class BlockSpecParser {
    private static final Pattern INVALID_MENU_PARAMETER = Pattern.compile("^%m(?!\\.[\\w]+)");

    private BlockSpecParser() {}

    /** Returns the original tokens that create boolean, number, string, or menu fields. */
    public static ArrayList<String> parseParameters(String spec) {
        ArrayList<String> parameters = new ArrayList<>();
        if (spec == null || spec.isEmpty()) return parameters;
        for (String token : FormatUtil.parseBlockSpec(spec)) {
            if (isParameter(token)) parameters.add(token);
        }
        return parameters;
    }

    public static boolean isParameter(String token) {
        return token.length() >= 2
                && token.charAt(0) == '%'
                && "bdsm".indexOf(token.charAt(1)) >= 0;
    }

    // Only listStr in %m.listStr.items identifies the menu.
    public static String componentType(String typeName) {
        if (typeName == null) return null;
        int dot = typeName.indexOf('.');
        return dot > 0 ? typeName.substring(0, dot) : typeName;
    }

    /** A blank input contributes no text, while a menu shows its translated label. */
    public static String labelText(String spec, Function<String, String> menuName) {
        if (spec == null || spec.isEmpty()) return "";
        if (spec.indexOf('%') < 0 && spec.indexOf('\\') < 0) return spec.trim();
        StringJoiner text = new StringJoiner(" ");
        for (String token : FormatUtil.parseBlockSpec(spec)) {
            if (!isParameter(token)) {
                text.add(FormatUtil.unescapeString(token));
            } else if (token.startsWith("%m.") && token.length() > 3) {
                String label = menuName.apply(componentType(token.substring(3)));
                if (!label.isEmpty()) text.add(label);
            }
        }
        return text.toString();
    }

    /**
     * Returns the offset immediately after the first malformed, unescaped %m, or -1. Keeps the
     * existing menu-name rule and the preview error's position convention.
     */
    public static int findInvalidMenuParameterEnd(String spec) {
        if (spec == null || spec.isEmpty()) return -1;
        FormatUtil.StringScanner scanner = new FormatUtil.StringScanner(spec);
        while (!scanner.isAtEnd()) {
            scanner.skipSpaces();
            int start = scanner.position;
            String token = scanner.nextToken();
            if (INVALID_MENU_PARAMETER.matcher(token).find()) return start + 2;
        }
        return -1;
    }
}
