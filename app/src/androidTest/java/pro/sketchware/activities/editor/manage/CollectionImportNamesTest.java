package pro.sketchware.activities.editor.manage;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.ContextThemeWrapper;
import android.widget.CheckBox;
import android.widget.EditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.FutureTask;
import org.junit.Test;
import pro.sketchware.R;
import pro.sketchware.beans.ProjectResourceBean;

public class CollectionImportNamesTest {
    @Test
    public void numberedNamesAreCheckedEvenForOneItem() throws Exception {
        onMain(
                () -> {
                    var imported = file("badge_1");
                    var names =
                            new CollectionImportNames(
                                    input,
                                    numbered,
                                    List.of(file("badge_1")),
                                    new ArrayList<>(List.of(imported)));
                    assertFalse(names.rename());
                    numbered.setChecked(true);
                    text.setText("badge");
                    assertFalse(names.rename());
                    assertTrue(imported.isDuplicateCollection);
                    text.setText("  icon  ");
                    assertTrue(names.rename());
                    assertEquals("icon_1", imported.resName);
                    assertFalse(imported.isDuplicateCollection);
                });
    }

    @Test
    public void conflictMovesToFrontAndSingleRenameChecksOtherSelectedItems() throws Exception {
        onMain(
                () -> {
                    var items = new ArrayList<>(List.of(file("unique"), file("taken")));
                    var names =
                            new CollectionImportNames(
                                    input, numbered, List.of(file("taken")), items);
                    assertEquals("taken", text.getText().toString());
                    text.setText("unique");
                    assertFalse(names.rename());
                    numbered.setChecked(true);
                    text.setText("logo");
                    assertTrue(names.rename());
                    numbered.setChecked(false);
                    text.setText("logo_2");
                    assertFalse(names.rename());
                    assertEquals("logo_1", items.get(0).resName);
                    assertEquals("logo_2", items.get(1).resName);
                });
    }

    @Test
    public void oldCollectionNamesAreCheckedBeforeAnyRename() throws Exception {
        onMain(
                () -> {
                    var spaced = file(" tone ");
                    var other = file("tone");
                    var taken = file(" taken ");
                    var invalid = file("bad name");
                    var items = new ArrayList<>(List.of(spaced, other, taken, invalid));
                    var names =
                            new CollectionImportNames(
                                    input, numbered, List.of(file("taken")), items);

                    assertEquals("tone", spaced.resName);
                    assertEquals(" tone .png", spaced.resFullName);
                    assertTrue(taken.isDuplicateCollection);
                    assertTrue(invalid.isDuplicateCollection);
                    assertTrue(other.isDuplicateCollection);
                    assertTrue(spaced.isDuplicateCollection);

                    numbered.setChecked(true);
                    text.setText("quiet");
                    assertTrue(names.rename());
                    assertFalse(names.hasConflicts());
                });
    }

    private TextInputLayout input;
    private EditText text;
    private CheckBox numbered;

    private void onMain(Runnable test) throws Exception {
        var action =
                new FutureTask<Void>(
                        () -> {
                            var context =
                                    new ContextThemeWrapper(
                                            getInstrumentation().getTargetContext(),
                                            R.style.Theme_SketchwarePro);
                            input = new TextInputLayout(context);
                            text = new EditText(context);
                            input.addView(text);
                            numbered = new CheckBox(context);
                            test.run();
                        },
                        null);
        getInstrumentation().runOnMainSync(action);
        action.get();
    }

    private static ProjectResourceBean file(String name) {
        return new ProjectResourceBean(
                ProjectResourceBean.PROJECT_RES_TYPE_FILE, name, name + ".png");
    }
}
