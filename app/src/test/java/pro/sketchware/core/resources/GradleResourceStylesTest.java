package pro.sketchware.core.resources;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class GradleResourceStylesTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void importedItemsOverrideGeneratedOnesWithinTheSameQualifier() throws Exception {
        Path export = folder.newFolder("export").toPath();
        Path imported = folder.newFolder("imported").toPath();
        write(
                export,
                "values/styles.xml",
                """
                <style name="AppTheme" parent="@android:style/Theme.Material">
                    <item name="android:windowBackground">#111111</item>
                    <item name="android:windowNoTitle">true</item>
                </style>
                <string name="preserved">text</string>
                """);
        String overlay =
                write(
                        imported,
                        "values/overlay.xml",
                        """
                <style name="AppTheme"><item name="android:windowBackground">#ffffff</item></style>
                """);
        String night =
                write(
                        export,
                        "values-night/styles.xml",
                        """
                <style name="AppTheme"><item name="android:windowBackground">#000000</item></style>
                """);

        GradleResourceStyles.copyResources(imported.toFile(), export.toFile());

        String merged = read(export.resolve("values/overlay.xml"));
        assertTrue(merged.contains("parent=\"@android:style/Theme.Material\""));
        assertTrue(merged.contains("name=\"android:windowBackground\">#ffffff"));
        assertFalse(merged.contains("#111111"));
        assertTrue(merged.contains("name=\"android:windowNoTitle\">true"));
        String generated = read(export.resolve("values/styles.xml"));
        assertFalse(generated.contains("AppTheme"));
        assertTrue(generated.contains("name=\"preserved\""));
        assertEquals(night, read(export.resolve("values-night/styles.xml")));
        assertEquals(overlay, read(imported.resolve("values/overlay.xml")));
    }

    @Test
    public void replacingTheGeneratedStylesFileKeepsItsOtherStyles() throws Exception {
        Path export = folder.newFolder("export").toPath();
        Path imported = folder.newFolder("imported").toPath();
        write(
                export,
                "values/styles.xml",
                """
                <style name="AppTheme"><item name="android:windowNoTitle">true</item></style>
                <style name="AppTheme.FullScreen" parent="AppTheme"/>
                """);
        write(
                imported,
                "values/styles.xml",
                """
                <style name="AppTheme" parent="">
                    <item name="android:windowBackground">#ffffff</item>
                </style>
                """);

        GradleResourceStyles.copyResources(imported.toFile(), export.toFile());

        String merged = read(export.resolve("values/styles.xml"));
        assertTrue(merged.contains("name=\"AppTheme\" parent=\"\""));
        assertTrue(merged.contains("name=\"android:windowNoTitle\">true"));
        assertTrue(merged.contains("name=\"AppTheme.FullScreen\""));
    }

    @Test
    public void importedStyleAliasesReplaceWholeDeclarations() throws Exception {
        Path export = folder.newFolder("export").toPath();
        Path imported = folder.newFolder("imported").toPath();
        write(
                export,
                "values/styles.xml",
                """
                <style name="AppTheme"><item name="android:windowNoTitle">true</item></style>
                <item type="style" name="SecondTheme">@style/AppTheme</item>
                <string name="preserved">text</string>
                """);
        String overlay =
                write(
                        imported,
                        "values/aliases.xml",
                        """
                        <item type="style" name="AppTheme">@style/LocalTheme</item>
                        <style name="LocalTheme" parent="@android:style/Theme.Material"/>
                        <style name="SecondTheme" parent="LocalTheme"/>
                        """);

        GradleResourceStyles.copyResources(imported.toFile(), export.toFile());

        assertEquals(overlay, read(export.resolve("values/aliases.xml")));
        String generated = read(export.resolve("values/styles.xml"));
        assertFalse(generated.contains("AppTheme"));
        assertFalse(generated.contains("SecondTheme"));
        assertTrue(generated.contains("name=\"preserved\""));
    }

    private static String read(Path path) throws Exception {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static String write(Path root, String relativePath, String declarations)
            throws Exception {
        Path output = root.resolve(relativePath);
        Files.createDirectories(output.getParent());
        String xml = "<resources>" + declarations + "</resources>";
        Files.write(output, xml.getBytes(StandardCharsets.UTF_8));
        return xml;
    }
}
