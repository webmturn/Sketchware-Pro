package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.WindowManager;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import android.widget.LinearLayout;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import com.google.android.material.slider.Slider;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.editor.property.PropertyInputItem;
import pro.sketchware.activities.editor.property.ViewPropertyItems;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.util.UIHelper;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 29)
public class PropertySliderValueTest {
    @Test(timeout = 30000)
    public void onlyTheVisiblePropertyLayoutHandlesClicks() throws Exception {
        withEditor(
                scenario ->
                        scenario.onActivity(
                                activity -> {
                                    for (int orientation :
                                            new int[] {
                                                LinearLayout.HORIZONTAL, LinearLayout.VERTICAL
                                            }) {
                                        ViewPropertyItems items = new ViewPropertyItems(activity);
                                        items.setOrientation(orientation);
                                        items.addTextProperties(
                                                new ViewBean(
                                                        "label",
                                                        ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW));
                                        for (String key :
                                                new String[] {
                                                    "property_text",
                                                    "property_text_color",
                                                    "property_text_style"
                                                }) {
                                            View item = items.findViewWithTag(key);
                                            View row = item.findViewById(R.id.property_item);
                                            View menu = item.findViewById(R.id.property_menu_item);
                                            boolean horizontal =
                                                    orientation == LinearLayout.HORIZONTAL;
                                            assertEquals(
                                                    horizontal ? View.GONE : View.VISIBLE,
                                                    row.getVisibility());
                                            assertEquals(
                                                    horizontal ? View.VISIBLE : View.GONE,
                                                    menu.getVisibility());
                                            assertEquals(!horizontal, row.hasOnClickListeners());
                                            assertEquals(horizontal, menu.hasOnClickListeners());
                                        }
                                    }
                                }));
    }

    @Test(timeout = 30000)
    public void customAlphaKeepsItsPrecisionWhileThumbUsesATick() throws Exception {
        withEditor(
                scenario -> {
                    var item = new AtomicReference<PropertyInputItem>();
                    scenario.onActivity(
                            activity ->
                                    item.set(openProperty(activity, "property_alpha", "1", null)));
                    scenario.onActivity(
                            activity -> {
                                View dialog = dialogRoot();
                                assertTrue(
                                        dialog.findViewById(android.R.id.button3).performClick());
                                assertEquals(
                                        View.GONE,
                                        dialog.findViewById(R.id.slider_section).getVisibility());
                                EditText input = dialog.findViewById(R.id.ed_input);
                                input.setText("0.25");
                                assertEquals("0.25", input.getText().toString());
                                Slider slider = dialog.findViewById(R.id.slider);
                                assertEquals(0.3f, slider.getValue(), 0.001f);
                                assertTrue(
                                        dialog.findViewById(android.R.id.button1).performClick());
                            });
                    scenario.onActivity(activity -> assertEquals("0.25", item.get().getValue()));
                });
    }

    @Test(timeout = 30000)
    public void dynamicScaleRangeEndsOnATick() throws Exception {
        withEditor(
                scenario ->
                        scenario.onActivity(
                                activity -> {
                                    openProperty(activity, "property_scale_x", "9.3", null);
                                    Slider slider = dialogRoot().findViewById(R.id.slider);
                                    assertEquals(0.1f, slider.getValueFrom(), 0.001f);
                                    assertEquals(11.2f, slider.getValueTo(), 0.001f);
                                    assertEquals(0.1f, slider.getStepSize(), 0.001f);
                                }));
    }

    @Test(timeout = 30000)
    public void zeroMaximumProgressHasADisabledSlider() throws Exception {
        withEditor(
                scenario ->
                        scenario.onActivity(
                                activity -> {
                                    ViewBean progress =
                                            new ViewBean(
                                                    "progress",
                                                    ViewBean.VIEW_TYPE_WIDGET_PROGRESSBAR);
                                    progress.max = 0;
                                    openProperty(activity, "property_progress", "0", progress);
                                    Slider slider = dialogRoot().findViewById(R.id.slider);
                                    assertFalse(slider.isEnabled());
                                    assertEquals(0f, slider.getValue(), 0f);
                                }));
    }

    private static PropertyInputItem openProperty(
            DesignActivity activity, String key, String value, ViewBean bean) {
        PropertyInputItem item = new PropertyInputItem(activity, false);
        item.setKey(key);
        item.setValue(value);
        item.setBean(bean);
        UIHelper.lastClickTime = 0;
        item.onClick(item);
        return item;
    }

    private static View dialogRoot() {
        for (View window : WindowInspector.getGlobalWindowViews()) {
            if (window.findViewById(R.id.slider_section) != null) return window;
        }
        throw new AssertionError("Property slider dialog is missing");
    }

    private static void withEditor(Consumer<ActivityScenario<DesignActivity>> test)
            throws Exception {
        try (var fixture = new ProjectEditorPersistenceTest.Fixture()) {
            fixture.seed(false, false);
            try (var scenario = fixture.launch()) {
                scenario.onActivity(
                        activity ->
                                activity.getWindow()
                                        .addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
                ProjectEditorPersistenceTest.waitForEditor(scenario);
                test.accept(scenario);
            }
        }
    }
}
