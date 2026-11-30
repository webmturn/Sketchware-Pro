package pro.sketchware.graphics;

import android.util.TypedValue;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import pro.sketchware.SketchApplication;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.core.resources.ColorResourceResolver;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.XmlUtil;

public class VectorDrawableParser {

    public static class Group {
        private String name = "";
        private String rotation = "";
        private String pivotX = "";
        private String pivotY = "";
        private String scaleX = "";
        private String scaleY = "";
        private String translateX = "";
        private String translateY = "";

        public String getName() {
            return name;
        }

        public void setName(String value) {
            name = value == null ? "" : value;
        }

        public String getRotation() {
            return rotation;
        }

        public void setRotation(String value) {
            rotation = value == null ? "" : value;
        }

        public String getPivotX() {
            return pivotX;
        }

        public void setPivotX(String value) {
            pivotX = value == null ? "" : value;
        }

        public String getPivotY() {
            return pivotY;
        }

        public void setPivotY(String value) {
            pivotY = value == null ? "" : value;
        }

        public String getScaleX() {
            return scaleX;
        }

        public void setScaleX(String value) {
            scaleX = value == null ? "" : value;
        }

        public String getScaleY() {
            return scaleY;
        }

        public void setScaleY(String value) {
            scaleY = value == null ? "" : value;
        }

        public String getTranslateX() {
            return translateX;
        }

        public void setTranslateX(String value) {
            translateX = value == null ? "" : value;
        }

        public String getTranslateY() {
            return translateY;
        }

        public void setTranslateY(String value) {
            translateY = value == null ? "" : value;
        }
    }

    public static class ClipPath {
        private String name = "";
        private String pathData = "";
        private String fillType = "";

        public String getName() {
            return name;
        }

        public void setName(String value) {
            name = value == null ? "" : value;
        }

        public String getPathData() {
            return pathData;
        }

        public void setPathData(String value) {
            pathData = value == null ? "" : value;
        }

        public String getFillType() {
            return fillType;
        }

        public void setFillType(String value) {
            fillType = value == null ? "" : value;
        }
    }

    public static class Path {
        private String name = "";
        private String pathData = "";
        private String fillColor = "";
        private String resolvedFillColor = "";
        private String fillAlpha = "";
        private String strokeColor = "";
        private String resolvedStrokeColor = "";
        private String strokeAlpha = "";
        private String strokeWidth = "";
        private String strokeLineCap = "";
        private String strokeLineJoin = "";
        private String strokeMiterLimit = "";
        private String fillType = "";
        private String trimPathStart = "";
        private String trimPathEnd = "";
        private String trimPathOffset = "";

        public String getName() {
            return name;
        }

        public void setName(String value) {
            name = value == null ? "" : value;
        }

        public String getPathData() {
            return pathData;
        }

        public void setPathData(String value) {
            pathData = value == null ? "" : value;
        }

        public String getFillColor() {
            return fillColor;
        }

        public void setFillColor(String value) {
            fillColor = value == null ? "" : value;
        }

        public String getResolvedFillColor() {
            return resolvedFillColor;
        }

        public void setResolvedFillColor(String value) {
            resolvedFillColor = value == null ? "" : value;
        }

        public String getFillAlpha() {
            return fillAlpha;
        }

        public void setFillAlpha(String value) {
            fillAlpha = value == null ? "" : value;
        }

        public String getStrokeColor() {
            return strokeColor;
        }

        public void setStrokeColor(String value) {
            strokeColor = value == null ? "" : value;
        }

        public String getResolvedStrokeColor() {
            return resolvedStrokeColor;
        }

        public void setResolvedStrokeColor(String value) {
            resolvedStrokeColor = value == null ? "" : value;
        }

        public String getStrokeAlpha() {
            return strokeAlpha;
        }

        public void setStrokeAlpha(String value) {
            strokeAlpha = value == null ? "" : value;
        }

        public String getStrokeWidth() {
            return strokeWidth;
        }

        public void setStrokeWidth(String value) {
            strokeWidth = value == null ? "" : value;
        }

        public String getStrokeLineCap() {
            return strokeLineCap;
        }

        public void setStrokeLineCap(String value) {
            strokeLineCap = value == null ? "" : value;
        }

        public String getStrokeLineJoin() {
            return strokeLineJoin;
        }

        public void setStrokeLineJoin(String value) {
            strokeLineJoin = value == null ? "" : value;
        }

        public String getStrokeMiterLimit() {
            return strokeMiterLimit;
        }

        public void setStrokeMiterLimit(String value) {
            strokeMiterLimit = value == null ? "" : value;
        }

        public String getFillType() {
            return fillType;
        }

        public void setFillType(String value) {
            fillType = value == null ? "" : value;
        }

        public String getTrimPathStart() {
            return trimPathStart;
        }

        public void setTrimPathStart(String value) {
            trimPathStart = value == null ? "" : value;
        }

        public String getTrimPathEnd() {
            return trimPathEnd;
        }

        public void setTrimPathEnd(String value) {
            trimPathEnd = value == null ? "" : value;
        }

        public String getTrimPathOffset() {
            return trimPathOffset;
        }

        public void setTrimPathOffset(String value) {
            trimPathOffset = value == null ? "" : value;
        }

        public boolean hasFill() {
            String f = getResolvedFillColor();
            return !isEmptyValue(f) && !"none".equalsIgnoreCase(f);
        }

        public boolean hasStroke() {
            String s = getResolvedStrokeColor();
            return !isEmptyValue(s) && !"none".equalsIgnoreCase(s);
        }

        private static boolean isEmptyValue(String s) {
            return s == null || s.isEmpty();
        }
    }

    private String width = "";
    private String height = "";
    private String viewportWidth = "";
    private String viewportHeight = "";
    private String tint = "";
    private String tintMode = "";
    private String alpha = "";
    private String autoMirrored = "";

    private final ArrayList<Group> groups = new ArrayList<>();
    private final ArrayList<Path> paths = new ArrayList<>();
    private final ArrayList<ClipPath> clipPaths = new ArrayList<>();

    private final String projectId;
    private ColorResourceResolver colors;
    private String colorsXmlPath = "";
    private String loadedColorsXmlPath = "";

    public VectorDrawableParser(String vectorDrawableAsString) {
        this(vectorDrawableAsString, null);
    }

    public VectorDrawableParser(String vectorDrawableAsString, String projectId) {
        this(vectorDrawableAsString, projectId, null);
    }

    public VectorDrawableParser(
            String vectorDrawableAsString, String projectId, String colorsXmlPath) {
        this.projectId = projectId;
        this.colorsXmlPath = colorsXmlPath == null ? "" : colorsXmlPath;
        if (!isValidVector(vectorDrawableAsString)) {
            throw new IllegalArgumentException("Not a valid VectorDrawable XML.");
        }
        parse(vectorDrawableAsString);
    }

    public void parse(String xml) {
        width = "";
        height = "";
        viewportWidth = "";
        viewportHeight = "";
        tint = "";
        tintMode = "";
        alpha = "";
        autoMirrored = "";
        groups.clear();
        paths.clear();
        clipPaths.clear();

        try {
            DocumentBuilderFactory factory = XmlUtil.newSecureDocumentBuilderFactory();
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc =
                    builder.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            Element root = doc.getDocumentElement();
            if (root == null) return;
            if (!"vector".equals(root.getTagName())) return;

            width = root.getAttribute("android:width");
            height = root.getAttribute("android:height");
            viewportWidth = root.getAttribute("android:viewportWidth");
            viewportHeight = root.getAttribute("android:viewportHeight");
            tint = root.getAttribute("android:tint");
            tintMode = root.getAttribute("android:tintMode");
            alpha = root.getAttribute("android:alpha");
            autoMirrored = root.getAttribute("android:autoMirrored");

            walk(root);

        } catch (Exception e) {
            throw new IllegalArgumentException("VectorDrawable: " + e.getMessage(), e);
        }
    }

    private void walk(Element el) {
        String tag = el.getTagName();

        if ("group".equals(tag)) {
            Group g = new Group();
            g.setName(el.getAttribute("android:name"));
            g.setRotation(el.getAttribute("android:rotation"));
            g.setPivotX(el.getAttribute("android:pivotX"));
            g.setPivotY(el.getAttribute("android:pivotY"));
            g.setScaleX(el.getAttribute("android:scaleX"));
            g.setScaleY(el.getAttribute("android:scaleY"));
            g.setTranslateX(el.getAttribute("android:translateX"));
            g.setTranslateY(el.getAttribute("android:translateY"));
            groups.add(g);
        } else if ("path".equals(tag)) {
            Path p = new Path();
            p.setName(el.getAttribute("android:name"));
            p.setPathData(el.getAttribute("android:pathData"));
            p.setFillColor(el.getAttribute("android:fillColor"));
            p.setResolvedFillColor(resolveColorForSvg(p.getFillColor()));
            p.setFillAlpha(el.getAttribute("android:fillAlpha"));
            p.setStrokeColor(el.getAttribute("android:strokeColor"));
            p.setResolvedStrokeColor(resolveColorForSvg(p.getStrokeColor()));
            p.setStrokeAlpha(el.getAttribute("android:strokeAlpha"));
            p.setStrokeWidth(el.getAttribute("android:strokeWidth"));
            p.setStrokeLineCap(el.getAttribute("android:strokeLineCap"));
            p.setStrokeLineJoin(el.getAttribute("android:strokeLineJoin"));
            p.setStrokeMiterLimit(el.getAttribute("android:strokeMiterLimit"));
            p.setFillType(el.getAttribute("android:fillType"));
            p.setTrimPathStart(el.getAttribute("android:trimPathStart"));
            p.setTrimPathEnd(el.getAttribute("android:trimPathEnd"));
            p.setTrimPathOffset(el.getAttribute("android:trimPathOffset"));
            paths.add(p);
        } else if ("clip-path".equals(tag) || "clipPath".equals(tag)) {
            ClipPath cp = new ClipPath();
            cp.setName(el.getAttribute("android:name"));
            cp.setPathData(el.getAttribute("android:pathData"));
            cp.setFillType(el.getAttribute("android:fillType"));
            clipPaths.add(cp);
        }

        NodeList children = el.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node n = children.item(i);
            if (n != null && n.getNodeType() == Node.ELEMENT_NODE) {
                walk((Element) n);
            }
        }
    }

    private ColorResourceResolver colors() {
        if (colors == null) colors = new ColorResourceResolver(projectId);
        ensureColorsXmlPath();
        if (!isEmpty(colorsXmlPath) && !colorsXmlPath.equals(loadedColorsXmlPath)) {
            colors.loadColorsFromPath(colorsXmlPath, false);
            loadedColorsXmlPath = colorsXmlPath;
        }
        return colors;
    }

    private void ensureColorsXmlPath() {
        if (!isEmpty(colorsXmlPath) || isEmpty(projectId)) return;

        String p1 = SketchwarePaths.getProjectResourceValuesFilePath(projectId, "colors.xml");
        if (FileUtil.isExistFile(p1)) {
            colorsXmlPath = p1;
            return;
        }
        String p2 =
                SketchwarePaths.getCompiledProjectResourceValuesFilePath(projectId, "colors.xml");
        if (FileUtil.isExistFile(p2)) {
            colorsXmlPath = p2;
        }
    }

    private String resolveColorForSvg(String value) {
        if (isEmpty(value)) return "";
        String resolved = colors().getColorValue(SketchApplication.getContext(), value, 4);
        if (resolved == null) resolved = "";
        return normalizeColorForSvg(resolved);
    }

    private String normalizeColorForSvg(String c) {
        if (isEmpty(c)) return "";
        if (c.matches("^#([A-Fa-f0-9]{8})$")) {
            String a = c.substring(1, 3);
            String rgb = c.substring(3);
            if ("00".equalsIgnoreCase(a)) return "none";
            return "#" + rgb;
        }
        if ("#00000000".equalsIgnoreCase(c)) return "none";
        return c;
    }

    private boolean isEmpty(String s) {
        return s == null || s.isEmpty();
    }

    public String getResolvedTint() {
        if (isEmpty(tint)) return "";
        return resolveColorForSvg(tint);
    }

    private static String dimensionToPixels(String dimension) {
        String value = dimension.trim();
        int unitStart = value.length();
        while (unitStart > 0 && Character.isLetter(value.charAt(unitStart - 1))) {
            unitStart--;
        }
        int unit =
                switch (value.substring(unitStart)) {
                    case "", "dp", "dip" -> TypedValue.COMPLEX_UNIT_DIP;
                    case "px" -> TypedValue.COMPLEX_UNIT_PX;
                    case "sp" -> TypedValue.COMPLEX_UNIT_SP;
                    case "pt" -> TypedValue.COMPLEX_UNIT_PT;
                    case "in" -> TypedValue.COMPLEX_UNIT_IN;
                    case "mm" -> TypedValue.COMPLEX_UNIT_MM;
                    default ->
                            throw new IllegalArgumentException(
                                    "Unsupported vector dimension: " + dimension);
                };
        float amount = Float.parseFloat(value.substring(0, unitStart));
        float pixels =
                TypedValue.applyDimension(
                        unit,
                        amount,
                        SketchApplication.getContext().getResources().getDisplayMetrics());
        if (!Float.isFinite(pixels) || pixels <= 0) {
            throw new IllegalArgumentException("Invalid vector dimension: " + dimension);
        }
        return Float.toString(pixels);
    }

    public String toSvg() {
        StringBuilder svg = new StringBuilder();

        String w = width.isEmpty() ? "150" : dimensionToPixels(width);
        String h = height.isEmpty() ? "150" : dimensionToPixels(height);
        String vw = viewportWidth.isEmpty() ? "100" : viewportWidth;
        String vh = viewportHeight.isEmpty() ? "100" : viewportHeight;

        svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" ")
                .append("width=\"")
                .append(w)
                .append("px\" ")
                .append("height=\"")
                .append(h)
                .append("px\" ")
                .append("viewBox=\"0 0 ")
                .append(vw)
                .append(" ")
                .append(vh)
                .append("\">\n");

        for (Path p : paths) {
            svg.append("<path d=\"").append(p.getPathData()).append("\" ");

            String tint = getResolvedTint();

            String fill;
            String stroke;

            if (!isEmpty(tint)) {
                fill = p.hasFill() ? tint : "none";
                stroke = p.hasStroke() ? tint : "";
            } else {
                fill = p.getResolvedFillColor();
                stroke = p.getResolvedStrokeColor();
            }

            if (!isEmpty(fill) && !"none".equals(fill)) {
                svg.append("fill=\"").append(fill).append("\" ");
                if (!p.getFillAlpha().isEmpty()) {
                    svg.append("fill-opacity=\"").append(p.getFillAlpha()).append("\" ");
                }
            } else {
                svg.append("fill=\"none\" ");
            }

            if (!isEmpty(stroke)) {
                svg.append("stroke=\"").append(stroke).append("\" ");
                if (!p.getStrokeWidth().isEmpty()) {
                    svg.append("stroke-width=\"")
                            .append(p.getStrokeWidth().replaceAll("[^0-9.]", ""))
                            .append("\" ");
                }
                if (!p.getStrokeAlpha().isEmpty()) {
                    svg.append("stroke-opacity=\"").append(p.getStrokeAlpha()).append("\" ");
                }
                if (!p.getStrokeLineCap().isEmpty()) {
                    svg.append("stroke-linecap=\"")
                            .append(p.getStrokeLineCap().toLowerCase())
                            .append("\" ");
                }
                if (!p.getStrokeLineJoin().isEmpty()) {
                    svg.append("stroke-linejoin=\"")
                            .append(p.getStrokeLineJoin().toLowerCase())
                            .append("\" ");
                }
                if (!p.getStrokeMiterLimit().isEmpty()) {
                    svg.append("stroke-miterlimit=\"")
                            .append(p.getStrokeMiterLimit())
                            .append("\" ");
                }
            }

            svg.append("/>\n");
        }

        svg.append("</svg>");
        return svg.toString();
    }

    public boolean isValidVector(String xml) {
        try {
            DocumentBuilderFactory factory = XmlUtil.newSecureDocumentBuilderFactory();
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc =
                    builder.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            Element root = doc.getDocumentElement();
            return root != null && "vector".equals(root.getTagName());
        } catch (Exception e) {
            return false;
        }
    }
}
