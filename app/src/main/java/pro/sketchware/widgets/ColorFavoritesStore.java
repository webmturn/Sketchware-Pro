package pro.sketchware.widgets;

import android.content.Context;
import android.content.SharedPreferences;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.util.DefinitionFiles;
import pro.sketchware.util.GsonUtils;

final class ColorFavoritesStore {
    private static final String LEGACY_COLORS = "P24I1";
    private static final String LEGACY_ATTRIBUTES = "P24I2";

    private final File file;
    private final SharedPreferences legacy;

    ColorFavoritesStore(Context context) {
        this(
                new File(
                        SketchwarePaths.getAbsolutePathOf(SketchwarePaths.EXTRA_SYSTEM_DATA),
                        "custom_colors.json"),
                context.getSharedPreferences("P24", Context.MODE_PRIVATE));
    }

    ColorFavoritesStore(File file, SharedPreferences legacy) {
        this.file = file;
        this.legacy = legacy;
    }

    Entries read() throws IOException {
        Entries entries = readFile();
        if (!legacy.contains(LEGACY_COLORS) && !legacy.contains(LEGACY_ATTRIBUTES)) {
            return entries;
        }

        if (!entries.legacyImported()) {
            entries =
                    new Entries(
                            merge(entries.colors(), legacy.getString(LEGACY_COLORS, "")),
                            merge(entries.attributes(), legacy.getString(LEGACY_ATTRIBUTES, "")),
                            true);
            write(entries);
        }
        // A restart before apply() reaches disk must not bring deleted favorites back.
        legacy.edit().remove(LEGACY_COLORS).remove(LEGACY_ATTRIBUTES).apply();
        return entries;
    }

    void write(Entries entries) throws IOException {
        String json = GsonUtils.getGson().toJson(entries);
        DefinitionFiles.writeText(file, json);
        // AtomicFile logs a failed rename without throwing. Check before dropping the old values.
        if (!json.equals(DefinitionFiles.read(file))) {
            throw new IOException("Could not replace " + file.getName());
        }
    }

    private Entries readFile() throws IOException {
        String json = DefinitionFiles.read(file);
        if (json == null) return new Entries();
        try {
            Entries entries = GsonUtils.getGson().fromJson(json, Entries.class);
            if (entries == null
                    || entries.colors() == null
                    || entries.attributes() == null
                    || entries.colors().contains(null)
                    || entries.attributes().contains(null)) {
                throw new JsonParseException("Expected colors and attrs lists");
            }
            return entries;
        } catch (JsonParseException e) {
            throw new IOException("Could not read " + file.getName(), e);
        }
    }

    private static ArrayList<String> merge(List<String> existing, String previous) {
        var values = new LinkedHashSet<>(existing);
        for (String value : previous.split(",")) {
            if (!value.isEmpty()) values.add(value);
        }
        return new ArrayList<>(values);
    }

    record Entries(
            @SerializedName("colors") ArrayList<String> colors,
            @SerializedName("attrs") ArrayList<String> attributes,
            @SerializedName("legacyImported") boolean legacyImported) {
        Entries() {
            this(new ArrayList<>(), new ArrayList<>(), false);
        }
    }
}
