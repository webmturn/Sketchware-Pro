package pro.sketchware.core.resources;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;
import pro.sketchware.util.XmlUtil;
import pro.sketchware.util.xml.XmlBuilder;

public final class ProjectAppName {
    private ProjectAppName() {}

    public static XmlBuilder createResource(String name) {
        XmlBuilder string = new XmlBuilder("string", true);
        string.addAttribute("", "name", "app_name");
        string.addAttribute("", "translatable", "false");
        string.addAttribute("", "formatted", "false");
        string.setNodeValue(XmlUtil.escapeXml(resourceValue(name)));
        return string;
    }

    public static void updateResource(Path stringsFile, String name) throws IOException {
        if (Files.notExists(stringsFile)) return;

        try {
            var parser = XmlUtil.newSecureDocumentBuilderFactory().newDocumentBuilder();
            var document = parser.parse(stringsFile.toFile());
            for (Node child = document.getDocumentElement().getFirstChild();
                    child != null;
                    child = child.getNextSibling()) {
                if (!(child instanceof Element label)
                        || !"string".equals(label.getTagName())
                        || !"app_name".equals(label.getAttribute("name"))) {
                    continue;
                }

                label.setTextContent(resourceValue(name));
                label.setAttribute("formatted", "false");
                var transformer = TransformerFactory.newInstance().newTransformer();
                Path directory = stringsFile.toAbsolutePath().getParent();
                Path pending = Files.createTempFile(directory, ".strings-", ".xml.tmp");
                try {
                    transformer.transform(
                            new DOMSource(document), new StreamResult(pending.toFile()));
                    Files.move(
                            pending,
                            stringsFile,
                            StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(pending);
                }
                return;
            }
        } catch (ParserConfigurationException | SAXException | TransformerException e) {
            throw new IOException("Could not update app_name in " + stringsFile.getFileName(), e);
        }
    }

    private static String resourceValue(String name) {
        // Quoting the Android string keeps spaces and treats apostrophes as text.
        return "\""
                + name.replace("\\", "\\\\")
                        .replace("\"", "\\\"")
                        .replace("\n", "\\n")
                        .replace("\r", "\\u000d")
                        .replace("\t", "\\t")
                + "\"";
    }
}
