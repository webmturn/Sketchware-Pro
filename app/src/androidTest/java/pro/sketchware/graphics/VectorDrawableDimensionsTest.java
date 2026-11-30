package pro.sketchware.graphics;

import static org.junit.Assert.assertEquals;

import androidx.test.platform.app.InstrumentationRegistry;
import com.bobur.androidsvg.SVG;
import org.junit.Test;

public class VectorDrawableDimensionsTest {
    @Test
    public void fractionalDpIsScaledUsingDisplayDensity() throws Exception {
        var svg = vector("24.0dp", "1.5dip");
        assertEquals(24 * density(), svg.getDocumentWidth(), 0.001f);
        assertEquals(1.5f * density(), svg.getDocumentHeight(), 0.001f);
    }

    @Test
    public void positiveSubpixelDimensionsStillRender() throws Exception {
        var svg = vector("0.01dp", "0.5px");
        assertEquals(0.01f * density(), svg.getDocumentWidth(), 0.001f);
        assertEquals(0.5f, svg.getDocumentHeight(), 0.001f);
        var picture = svg.renderToPicture();
        assertEquals(1, picture.getWidth());
        assertEquals(1, picture.getHeight());
    }

    @Test
    public void explicitPixelsAreIndependentOfDisplayDensity() throws Exception {
        var svg = vector("14px", "21px");
        assertEquals(14, svg.getDocumentWidth(), 0.001f);
        assertEquals(21, svg.getDocumentHeight(), 0.001f);
    }

    private static float density() {
        return InstrumentationRegistry.getInstrumentation()
                .getTargetContext()
                .getResources()
                .getDisplayMetrics()
                .density;
    }

    private static SVG vector(String width, String height) throws Exception {
        String xml =
                String.format(
                        """
                <vector xmlns:android="http://schemas.android.com/apk/res/android"
                    android:width="%s" android:height="%s"
                    android:viewportWidth="24" android:viewportHeight="24">
                    <path android:fillColor="#FF0000" android:pathData="M0,0 L24,0 L24,24 L0,24 Z"/>
                </vector>
                """,
                        width, height);
        return SVG.getFromString(new VectorDrawableParser(xml).toSvg());
    }
}
