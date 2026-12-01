package pro.sketchware.activities.editor.view.palette;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class WidgetPositionsTest {
    @Test
    public void removesDuplicatePositionsAfterDeletingAndAppending() {
        var first = widget("First", 0);
        var deleted = widget("Deleted", 1);
        var last = widget("Last", 2);
        var added = widget("Added", 2);
        var widgets = new ArrayList<>(List.of(first, deleted, last));
        widgets.remove(1);
        widgets.add(added);

        WidgetsCreatorManager.reindexWidgets(widgets);

        assertEquals(List.of(first, last, added), widgets);
        assertEquals(0, first.get("position"));
        assertEquals(1, last.get("position"));
        assertEquals(2, added.get("position"));
    }

    private static HashMap<String, Object> widget(String name, int position) {
        return new HashMap<>(Map.of("name", name, "position", position));
    }
}
