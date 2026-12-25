package pro.sketchware.activities.resourceseditor.components.fragments;

import static org.junit.Assert.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class ResourceEditorFragmentTest {
    @Test
    public void equalRowsKeepTheirOwnCommentsWhenReordered() {
        var original = Map.of("key", "title");
        var imported = new HashMap<>(original);

        var notes =
                ResourceEditorFragment.rebuildNotesMap(
                        List.of(original),
                        Map.of(0, "original"),
                        List.of(imported),
                        Map.of(0, "imported", 1, "tail"),
                        List.of(imported, original));

        assertEquals(Map.of(0, "imported", 1, "original"), notes);
    }

    @Test
    public void importedCommentOverridesAnExistingCommentOnlyWhenPresent() {
        var rows = List.of("title", "summary");
        var notes =
                ResourceEditorFragment.rebuildNotesMap(
                        rows, Map.of(0, "old", 1, "keep"), rows, Map.of(0, "new"), rows);

        assertEquals(Map.of(0, "new", 1, "keep"), notes);
    }
}
