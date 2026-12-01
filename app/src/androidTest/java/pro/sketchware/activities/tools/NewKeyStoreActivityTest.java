package pro.sketchware.activities.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.view.View;
import android.widget.Button;
import androidx.appcompat.widget.Toolbar;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.util.ArrayList;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;

@RunWith(AndroidJUnit4.class)
public class NewKeyStoreActivityTest {
    @Test
    public void navigationStaysOnTheFormWhileSaving() throws Exception {
        // Test the form state without replacing the shared keystore on the device.
        var setSaving = NewKeyStoreActivity.class.getDeclaredMethod("setSaving", boolean.class);
        setSaving.setAccessible(true);
        var intent =
                new Intent(ApplicationProvider.getApplicationContext(), NewKeyStoreActivity.class);
        try (ActivityScenario<NewKeyStoreActivity> scenario =
                ActivityScenario.launchActivityForResult(intent)) {
            scenario.onActivity(
                    activity -> {
                        Button save = activity.findViewById(R.id.btn_keystore_save);
                        Button cancel = activity.findViewById(R.id.btn_keystore_cancel);
                        Toolbar toolbar = activity.findViewById(R.id.toolbar);
                        var navigation = new ArrayList<View>();
                        toolbar.findViewsWithText(
                                navigation,
                                toolbar.getNavigationContentDescription(),
                                View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
                        assertEquals(1, navigation.size());
                        CharSequence createLabel = save.getText();
                        try {
                            setSaving.invoke(activity, true);
                            assertFalse(save.isEnabled());
                            assertFalse(cancel.isEnabled());
                            activity.onClick(cancel);
                            assertFalse(activity.isFinishing());
                            assertTrue(navigation.get(0).performClick());
                            assertFalse(activity.isFinishing());
                            activity.getOnBackPressedDispatcher().onBackPressed();
                            assertFalse(activity.isFinishing());
                            setSaving.invoke(activity, false);
                        } catch (ReflectiveOperationException e) {
                            throw new AssertionError(e);
                        }
                        assertTrue(save.isEnabled());
                        assertTrue(cancel.isEnabled());
                        assertEquals(createLabel, save.getText());
                        activity.getOnBackPressedDispatcher().onBackPressed();
                        assertTrue(activity.isFinishing());
                    });
        }
    }
}
