package pro.sketchware.core.resources;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import pro.sketchware.util.XmlUtil;

public class ProjectAppNameTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();

    @Test
    public void updatesOnlyTheAppNameAndPreservesItsAttributes() throws Exception {
        var strings = files.newFile("strings.xml").toPath();
        String original =
                """
                <resources>
                    <!-- App label -->
                    <string translatable="false" name="app_name">Old</string>
                    <string name="message">A &amp; B</string>
                </resources>
                """;
        Files.write(strings, original.getBytes(StandardCharsets.UTF_8));

        ProjectAppName.updateResource(strings, "O'Brien $9 & <Tools> \"Beta\" \\bin");

        var document =
                XmlUtil.newSecureDocumentBuilderFactory()
                        .newDocumentBuilder()
                        .parse(strings.toFile());
        var values = document.getElementsByTagName("string");
        var label = (org.w3c.dom.Element) values.item(0);
        assertEquals("\"O'Brien $9 & <Tools> \\\"Beta\\\" \\\\bin\"", label.getTextContent());
        assertEquals("false", label.getAttribute("formatted"));
        assertEquals("false", label.getAttribute("translatable"));
        assertEquals("A & B", values.item(1).getTextContent());
        assertTrue(
                new String(Files.readAllBytes(strings), StandardCharsets.UTF_8)
                        .contains("<!-- App label -->"));
    }

    @Test
    public void generatedAppNameIsLiteralXmlText() throws Exception {
        var strings = files.newFile("strings.xml").toPath();
        String generated = ProjectAppName.createResource("\"A & B\" $9").toCode();
        Files.write(strings, generated.getBytes(StandardCharsets.UTF_8));

        var label =
                XmlUtil.newSecureDocumentBuilderFactory()
                        .newDocumentBuilder()
                        .parse(strings.toFile())
                        .getDocumentElement();
        assertEquals("app_name", label.getAttribute("name"));
        assertEquals("false", label.getAttribute("formatted"));
        assertEquals("\"\\\"A & B\\\" $9\"", label.getTextContent());
    }

    @Test
    public void malformedResourceFileIsPreservedWhenUpdateFails() throws Exception {
        var strings = files.newFile("strings.xml").toPath();
        String malformed = "<resources><string name=\"app_name\">Old";
        Files.write(strings, malformed.getBytes(StandardCharsets.UTF_8));

        assertThrows(IOException.class, () -> ProjectAppName.updateResource(strings, "New"));
        assertEquals(malformed, new String(Files.readAllBytes(strings), StandardCharsets.UTF_8));
    }
}
