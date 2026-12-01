package pro.sketchware.graphics;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class SvgConversionTest {
    @Rule
    public TemporaryFolder folder =
            new TemporaryFolder(
                    InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir());

    @Test
    public void preservesPolygonFillAndPolylineStroke() throws Exception {
        Path input = folder.newFile("shape.svg").toPath();
        String svg =
                """
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">
                  <g fill="cornflowerblue" stroke="#11223380" stroke-width="2.5px">
                    <polygon points="1,2 3 4 5,6" stroke="none"/>
                    <polyline points="1,2 3,4" fill="none"/>
                  </g>
                </svg>
                """;
        Files.write(input, svg.getBytes(UTF_8));
        Path vectorOutput = input.resolveSibling("vector.xml");
        Path copy = input.resolveSibling("copy.svg");
        newConverter().convert(input, vectorOutput, copy, null);
        String vector = read(vectorOutput);
        assertTrue(vector, vector.contains("android:pathData=\"M 1,2 L 3,4 L 5,6 Z\""));
        assertTrue(vector, vector.contains("android:pathData=\"M 1,2 L 3,4\""));
        assertTrue(vector, vector.contains("android:fillColor=\"#6495ED\""));
        assertTrue(vector, vector.contains("android:fillColor=\"#00000000\""));
        assertTrue(vector, vector.contains("android:strokeColor=\"#80112233\""));
        assertTrue(vector, vector.contains("android:strokeWidth=\"2.5\""));
        assertEquals(svg, read(input));
        assertEquals(svg, read(copy));
    }

    @Test
    public void writesTintOnlyToTheRequestedCopy() throws Exception {
        Path input = folder.newFile("shape.svg").toPath();
        Path tinted = input.resolveSibling("tinted.svg");
        String svg = "<svg><circle cx=\"12\" cy=\"12\" r=\"5\" fill=\"blue\"/></svg>";
        Files.write(input, svg.getBytes(UTF_8));

        Path vectorOutput = input.resolveSibling("vector.xml");
        newConverter().convert(input, vectorOutput, tinted, "#80123456");

        assertEquals(svg, read(input));
        assertTrue(read(tinted).contains("\"#12345680\""));
        assertTrue(read(vectorOutput).contains("android:fillColor=\"#80123456\""));
    }

    private static SvgUtils newConverter() {
        return new SvgUtils(InstrumentationRegistry.getInstrumentation().getTargetContext());
    }

    private static String read(Path path) throws Exception {
        return new String(Files.readAllBytes(path), UTF_8);
    }
}
