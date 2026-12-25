package pro.sketchware.core.build;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ViewBindingBuilderTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();

    @Test
    public void sourcePreviewMatchesBindingFromDisk() throws IOException {
        String xml =
                """
                <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
                    android:id="@+id/root">
                    <include android:id="@+id/details" layout="@layout/profile_details"/>
                    <FrameLayout><TextView android:id="@+id/title"/></FrameLayout>
                </LinearLayout>
                """;
        File layout = files.newFile("profile.xml");
        Files.write(layout.toPath(), xml.getBytes(UTF_8));
        var builder = new ViewBindingBuilder("example.test");
        builder.generateBindings(List.of(layout), files.getRoot());

        String preview = builder.generateBindingForLayout("profile", xml);
        var binding = files.getRoot().toPath().resolve("ProfileBinding.java");
        assertArrayEquals(Files.readAllBytes(binding), preview.getBytes(UTF_8));
        assertTrue(preview.contains("public final LinearLayout root;"));
        assertTrue(preview.contains("public final TextView title;"));
        assertTrue(preview.contains("public final ProfileDetailsBinding details;"));
    }

    @Test
    public void conflictingLayoutsFailBeforeReplacingAnExistingBinding() throws IOException {
        File drawer = files.newFile("_drawer_main.xml");
        File layout = files.newFile("drawer_main.xml");
        File binding = files.newFile("DrawerMainBinding.java");
        byte[] original = {1, 2, 3};
        Files.write(binding.toPath(), original);
        var builder = new ViewBindingBuilder("example.test");

        IOException error =
                assertThrows(
                        IOException.class,
                        () -> builder.generateBindings(List.of(drawer, layout), files.getRoot()));
        List<String> words = List.of(error.getMessage().split(" "));
        assertTrue(words.contains(drawer.getName()));
        assertTrue(words.contains(layout.getName()));
        assertArrayEquals(original, Files.readAllBytes(binding.toPath()));
    }
}
