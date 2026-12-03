package pro.sketchware.widgets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.util.DefinitionFiles;

@RunWith(AndroidJUnit4.class)
public class ColorFavoritesStoreTest {
    private static final String PREFS = "color-favorites-test";
    private Context context;
    private File directory;
    private File file;
    private SharedPreferences legacy;
    private ColorFavoritesStore store;

    @Before
    public void setUp() throws IOException {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        directory =
                Files.createTempDirectory(context.getCacheDir().toPath(), "color-favorites-")
                        .toFile();
        file = new File(directory, "custom_colors.json");
        legacy = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        store = new ColorFavoritesStore(file, legacy);
    }

    @After
    public void tearDown() throws IOException {
        context.deleteSharedPreferences(PREFS);
        for (File entry : directory.listFiles()) Files.delete(entry.toPath());
        Files.delete(directory.toPath());
    }

    @Test
    public void migratesBothListsIntoAnExistingFileWithoutDuplicates() throws IOException {
        DefinitionFiles.writeText(
                file,
                """
                {"colors":["#FF112233"],"attrs":["colorOutline"]}
                """);
        legacy.edit()
                .putString("P24I1", "#FF112233,#FF445566,")
                .putString("P24I2", ",colorOutline,colorOutlineVariant")
                .putString("unrelated", "keep")
                .commit();

        var saved = store.read();

        assertEquals(List.of("#FF112233", "#FF445566"), saved.colors());
        assertEquals(List.of("colorOutline", "colorOutlineVariant"), saved.attributes());
        assertEquals(saved, new ColorFavoritesStore(file, legacy).read());
        assertFalse(legacy.contains("P24I1"));
        assertFalse(legacy.contains("P24I2"));
        assertEquals("keep", legacy.getString("unrelated", ""));
    }

    @Test
    public void clearedColorsStayClearedIfLegacyKeysSurviveARestart() throws IOException {
        legacy.edit().putString("P24I1", "#FF112233,").putString("P24I2", ",colorOutline").commit();
        var saved = store.read();
        saved.colors().clear();
        store.write(saved);
        legacy.edit().putString("P24I1", "#FF112233,").commit();

        var reopened = new ColorFavoritesStore(file, legacy).read();

        assertEquals(List.of(), reopened.colors());
        assertEquals(List.of("colorOutline"), reopened.attributes());
        assertFalse(legacy.contains("P24I1"));
    }

    @Test
    public void failedMigrationKeepsBothLegacyListsForARetry() throws IOException {
        legacy.edit().putString("P24I1", "#FF112233,").putString("P24I2", ",colorOutline").commit();
        File pending = new File(file.getPath() + ".new");
        Files.createDirectory(pending.toPath());

        assertThrows(IOException.class, store::read);
        assertEquals("#FF112233,", legacy.getString("P24I1", ""));
        assertEquals(",colorOutline", legacy.getString("P24I2", ""));

        Files.delete(pending.toPath());
        var saved = store.read();
        assertEquals(List.of("#FF112233"), saved.colors());
        assertEquals(List.of("colorOutline"), saved.attributes());
    }
}
