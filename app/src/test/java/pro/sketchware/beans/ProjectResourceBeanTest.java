package pro.sketchware.beans;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import org.junit.Test;

public class ProjectResourceBeanTest {
    @Test
    public void projectImagesResolveRelativeNamesButImportsKeepTheirSource() {
        var project =
                new ProjectResourceBean(
                        ProjectResourceBean.PROJECT_RES_TYPE_FILE, "logo", "logo.png");
        project.savedPos = 0;
        assertEquals(new File("images", "logo.png").getPath(), project.imageSourcePath("images"));

        String source = new File("picked", "logo.png").getAbsolutePath();
        var picked = ProjectResourceBean.fromStorage("logo", source);
        assertTrue(picked.isNew);
        assertEquals(1, picked.savedPos);
        assertEquals(source, picked.imageSourcePath("images"));
        assertEquals(source, picked.clone().imageSourcePath("images"));
    }

    @Test
    public void renamedResourcesKeepTheirExtensionWithoutTheStorageKey() {
        var font = ProjectResourceBean.fromStorage("title", "fonts/old_2.otf");
        assertEquals("title.otf", font.displayFileName());
        var image = ProjectResourceBean.fromStorage("border", "old.9.png");
        assertEquals("border.9.png", image.displayFileName());
        var sound = ProjectResourceBean.fromStorage("intro", "folder.v1/clip");
        assertEquals("intro", sound.displayFileName());
    }

    @Test
    public void anEditedImageCanUseAnExternalSourceWithoutBeingNew() {
        var replacement =
                new ProjectResourceBean(
                        ProjectResourceBean.PROJECT_RES_TYPE_FILE, "logo", "replacement.svg");
        replacement.savedPos = 2;
        replacement.isEdited = true;
        assertFalse(replacement.isNew);
        assertEquals("replacement.svg", replacement.imageSourcePath("images"));
    }
}
