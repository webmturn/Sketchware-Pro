package pro.sketchware.core.resources;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.XmlUtil;

/** Keeps style overlays in one Gradle resource source set. */
public final class GradleResourceStyles {
    private GradleResourceStyles() {}

    public static void copyResources(File importedResources, File exportResources)
            throws IOException {
        Set<ValuesFile> changed = new LinkedHashSet<>();
        try {
            var factory = XmlUtil.newSecureDocumentBuilderFactory();
            factory.setNamespaceAware(true);
            DocumentBuilder parser = factory.newDocumentBuilder();
            try (var folders = Files.list(importedResources.toPath())) {
                for (Path folder : (Iterable<Path>) folders.filter(Files::isDirectory)::iterator) {
                    String qualifier = folder.getFileName().toString();
                    if (qualifier.equals("values") || qualifier.startsWith("values-")) {
                        mergeQualifier(
                                folder,
                                exportResources.toPath().resolve(qualifier),
                                parser,
                                changed);
                    }
                }
            }
            FileUtil.copyDirectory(importedResources, exportResources);
            if (!changed.isEmpty()) {
                var writer = TransformerFactory.newInstance().newTransformer();
                for (ValuesFile file : changed) {
                    writer.transform(
                            new DOMSource(file.document()),
                            new StreamResult(file.output().toFile()));
                }
            }
        } catch (ParserConfigurationException | TransformerException e) {
            throw new IOException("Could not merge styles for Gradle export", e);
        }
    }

    private static void mergeQualifier(
            Path imported, Path output, DocumentBuilder parser, Set<ValuesFile> changed)
            throws IOException {
        Map<Path, ValuesFile> importedFiles = readValues(imported, output, parser);
        if (importedFiles.isEmpty()) return;
        Map<String, StyleDeclaration> styles = new HashMap<>();
        for (ValuesFile imports : importedFiles.values()) {
            collectStyles(imports, null, styles, changed);
        }
        for (ValuesFile generated : readValues(output, output, parser).values()) {
            collectStyles(generated, importedFiles.get(generated.output()), styles, changed);
        }
    }

    private static void collectStyles(
            ValuesFile source,
            ValuesFile overwrittenBy,
            Map<String, StyleDeclaration> styles,
            Set<ValuesFile> changed) {
        Element root = source.document().getDocumentElement();
        for (Node node = root.getFirstChild(); node != null; ) {
            Node next = node.getNextSibling();
            if (node instanceof Element element && isStyleResource(element)) {
                String name = element.getAttribute("name");
                StyleDeclaration retained = styles.get(name);
                if (retained != null) {
                    // A style alias replaces the whole declaration and cannot take items.
                    if (retained.element().getTagName().equals("style")
                            && element.getTagName().equals("style")) {
                        mergeMissingItems(retained.element(), element);
                        changed.add(retained.file());
                    }
                    if (overwrittenBy == null) {
                        root.removeChild(element);
                        changed.add(source);
                    }
                } else if (overwrittenBy == null) {
                    styles.put(name, new StyleDeclaration(source, element));
                } else {
                    Document document = overwrittenBy.document();
                    Element copy = (Element) document.importNode(element, true);
                    document.getDocumentElement().appendChild(copy);
                    styles.put(name, new StyleDeclaration(overwrittenBy, copy));
                    changed.add(overwrittenBy);
                }
            }
            node = next;
        }
    }

    private static boolean isStyleResource(Element element) {
        return element.hasAttribute("name")
                && ("style".equals(element.getTagName())
                        || ("item".equals(element.getTagName())
                                && "style".equals(element.getAttribute("type"))));
    }

    private static Map<Path, ValuesFile> readValues(
            Path directory, Path output, DocumentBuilder parser) throws IOException {
        Map<Path, ValuesFile> documents = new LinkedHashMap<>();
        if (!Files.isDirectory(directory)) return documents;
        try (var files = Files.list(directory)) {
            var xml =
                    files.filter(Files::isRegularFile)
                            .filter(path -> path.getFileName().toString().endsWith(".xml"))
                            .sorted()
                            .iterator();
            while (xml.hasNext()) {
                Path source = xml.next();
                Document document;
                try {
                    document = parser.parse(source.toFile());
                } catch (SAXException e) {
                    throw new IOException("Could not read values XML: " + source, e);
                }
                Path target = output.resolve(source.getFileName());
                documents.put(target, new ValuesFile(target, document));
            }
        }
        return documents;
    }

    private static void mergeMissingItems(Element retained, Element lowerPriority) {
        if (!retained.hasAttribute("parent") && lowerPriority.hasAttribute("parent")) {
            retained.setAttribute("parent", lowerPriority.getAttribute("parent"));
        }
        Set<String> names = new HashSet<>();
        for (Node node = retained.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element item && item.getTagName().equals("item")) {
                names.add(item.getAttribute("name"));
            }
        }
        Document document = retained.getOwnerDocument();
        for (Node node = lowerPriority.getFirstChild();
                node != null;
                node = node.getNextSibling()) {
            if (node instanceof Element item
                    && item.getTagName().equals("item")
                    && names.add(item.getAttribute("name"))) {
                retained.appendChild(document.importNode(item, true));
            }
        }
    }

    private record ValuesFile(Path output, Document document) {}

    private record StyleDeclaration(ValuesFile file, Element element) {}
}
