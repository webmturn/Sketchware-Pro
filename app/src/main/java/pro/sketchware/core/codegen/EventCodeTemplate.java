package pro.sketchware.core.codegen;

import java.util.regex.Pattern;

final class EventCodeTemplate {
    private static final Pattern TOKEN = Pattern.compile("###|%%|%1\\$s|%<s|%[sn]");

    private EventCodeTemplate() {}

    static String expand(String template, String target, String body) {
        var result = new StringBuilder(template.length());
        var tokens = TOKEN.matcher(template);
        int end = 0;
        while (tokens.find()) {
            String token = tokens.group();
            // Keep Java expressions such as value%size intact.
            if ((token.equals("%s") || token.equals("%n"))
                    && touchesIdentifier(template, tokens.start(), tokens.end(), end)) {
                continue;
            }
            result.append(template, end, tokens.start());
            switch (token) {
                case "###" -> result.append(target);
                case "%%" -> result.append('%');
                case "%n" -> result.append(System.lineSeparator());
                default -> result.append(body);
            }
            end = tokens.end();
        }
        return result.append(template, end, template.length()).toString();
    }

    private static boolean touchesIdentifier(
            String template, int start, int end, int previousTokenEnd) {
        return (start > previousTokenEnd
                        && Character.isJavaIdentifierPart(template.codePointBefore(start)))
                || (end < template.length()
                        && Character.isJavaIdentifierPart(template.codePointAt(end)));
    }
}
