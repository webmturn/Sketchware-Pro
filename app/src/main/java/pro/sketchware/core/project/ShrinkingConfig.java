package pro.sketchware.core.project;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;

public record ShrinkingConfig(boolean enabled, boolean r8, boolean debug) {
    private static final Gson GSON = new Gson();
    private static final Type CONFIG_TYPE = new TypeToken<HashMap<String, String>>() {}.getType();

    public static boolean isEnabled(File config) {
        return read(config).enabled();
    }

    static ShrinkingConfig read(File config) {
        // A missing file historically enabled R8 and debug, unlike an existing file with missing
        // keys.
        if (!config.exists()) return new ShrinkingConfig(false, true, true);
        var values = readValues(config);
        if (values == null) return new ShrinkingConfig(false, false, false);
        String debug = values.getOrDefault("debug", "false");
        return new ShrinkingConfig(
                "true".equals(values.get("enabled")),
                "true".equals(values.get("r8")),
                debug == null || "true".equals(debug));
    }

    // A blank file can be initialized. A failed read must not authorize overwriting the file.
    static HashMap<String, String> readValues(File config) {
        if (!config.exists()) return new HashMap<>();
        try (Reader reader = Files.newBufferedReader(config.toPath(), StandardCharsets.UTF_8)) {
            HashMap<String, String> values = GSON.fromJson(reader, CONFIG_TYPE);
            return values == null ? new HashMap<>() : values;
        } catch (IOException | JsonParseException e) {
            return null;
        }
    }
}
