package pro.sketchware.core.layout;

import static pro.sketchware.core.layout.relativelayout.RelativeLayoutAttributes.RELATIVE_ID_ATTRIBUTES;

import android.util.Pair;
import java.io.IOException;
import java.io.StringReader;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlPullParserFactory;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.util.LogUtil;

public class InjectAttributeHandler {

    private final ViewBean viewBean;

    public InjectAttributeHandler(ViewBean viewBean) {
        this.viewBean = viewBean;
    }

    public ViewBean getBean() {
        return viewBean;
    }

    public String getAttributeValueOf(String name) {
        return getAttributeByName(name).orElse("");
    }

    public boolean contains(String name) {
        return getAttributeByName(name).isPresent();
    }

    private Optional<String> getAttributeByName(String name) {
        for (Pair<String, String> pair : getAttributes()) {
            if (pair.first.equals(name)) {
                return Optional.of(pair.second);
            }
        }
        return Optional.empty();
    }

    public Set<Pair<String, String>> getAttributes() {
        Set<Pair<String, String>> attributePairs = new HashSet<>();
        getNamespacedAttributes()
                .forEach((name, value) -> attributePairs.add(new Pair<>(localName(name), value)));
        return attributePairs;
    }

    static Set<String> attributesToReplace(Map<String, String> injected) {
        String replace = injected.get("tools:replace");
        return replace == null
                ? Set.of()
                : new HashSet<>(Arrays.asList(replace.split("\\s*,\\s*")));
    }

    public Map<String, String> generatedParentAttributes(Map<String, String> injected) {
        Set<String> replaced = attributesToReplace(injected);
        Map<String, String> generated = new LinkedHashMap<>();
        viewBean.parentAttributes.forEach(
                (key, value) -> {
                    if (injected.containsKey(key) || replaced.contains(key)) return;
                    generated.put(
                            key, RELATIVE_ID_ATTRIBUTES.contains(key) ? "@id/" + value : value);
                });
        return generated;
    }

    static void removeOverriddenAttributes(
            Map<String, String> generated, Map<String, String> injected) {
        Set<String> replaced = attributesToReplace(injected);
        Set<String> injectedNames = new HashSet<>();
        for (String name : injected.keySet()) {
            injectedNames.add(localName(name));
        }
        generated
                .keySet()
                .removeIf(
                        name -> replaced.contains(name) || injectedNames.contains(localName(name)));
    }

    static String localName(String name) {
        return name.substring(name.indexOf(':') + 1);
    }

    /** Uses canonical prefixes so Android and tools attributes retain their namespace. */
    public Map<String, String> getNamespacedAttributes() {
        return parseNamespacedAttributes(viewBean.inject);
    }

    public static Map<String, String> parseNamespacedAttributes(String xml) {
        Map<String, String> attributes = new LinkedHashMap<>();
        if (xml == null || xml.isEmpty()) return attributes;

        try {
            XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
            factory.setNamespaceAware(true);
            XmlPullParser parser = factory.newPullParser();
            parser.setInput(
                    new StringReader(
                            "<tag xmlns:android=\"http://schemas.android.com/apk/res/android\" "
                                    + "xmlns:app=\"http://schemas.android.com/apk/res-auto\" "
                                    + "xmlns:tools=\"http://schemas.android.com/tools\""
                                    + " "
                                    + xml
                                    + "></tag>"));

            int eventType = parser.getEventType();
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    for (int i = 0; i < parser.getAttributeCount(); i++) {
                        String name = parser.getAttributeName(i);
                        String value = parser.getAttributeValue(i);
                        String prefix =
                                switch (parser.getAttributeNamespace(i)) {
                                    case "http://schemas.android.com/apk/res/android" -> "android";
                                    case "http://schemas.android.com/apk/res-auto" -> "app";
                                    case "http://schemas.android.com/tools" -> "tools";
                                    default -> parser.getAttributePrefix(i);
                                };
                        attributes.put(
                                prefix == null || prefix.isEmpty() ? name : prefix + ":" + name,
                                value);
                    }
                }

                eventType = parser.next();
            }
        } catch (XmlPullParserException | IOException | RuntimeException e) {
            LogUtil.e("InjectAttributeHandler", "Failed to parse injected attributes", e);
        }

        return attributes;
    }
}
