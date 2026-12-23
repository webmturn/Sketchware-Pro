package pro.sketchware.core.build;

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
    public void conflictingLayoutsFailBeforeReplacingAnExistingBinding() throws IOException {
        File drawer = files.newFile("_drawer_main.xml");
        File layout = files.newFile("drawer_main.xml");
        File binding = files.newFile("DrawerMainBinding.java");
        byte[] original = {1, 2, 3};
        Files.write(binding.toPath(), original);
        ViewBindingBuilder builder =
                new ViewBindingBuilder(List.of(drawer, layout), files.getRoot(), "example.test");

        IOException error = assertThrows(IOException.class, builder::generateBindings);
        List<String> words = List.of(error.getMessage().split(" "));
        assertTrue(words.contains(drawer.getName()));
        assertTrue(words.contains(layout.getName()));
        assertArrayEquals(original, Files.readAllBytes(binding.toPath()));
    }
}
