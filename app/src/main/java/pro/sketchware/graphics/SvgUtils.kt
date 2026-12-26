package pro.sketchware.graphics

import android.content.Context
import android.graphics.Bitmap
import android.widget.ImageView
import androidx.core.graphics.drawable.toBitmap
import coil.ImageLoader
import coil.decode.SvgDecoder
import coil.dispose
import coil.load
import coil.map.Mapper
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import org.xmlpull.v1.XmlSerializer
import pro.sketchware.core.project.SketchwarePaths
import java.io.File
import java.io.StringReader
import java.io.StringWriter
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.roundToInt


const val SIZE_MULTIPLIER = 2

class SvgUtils(private val context: Context) {
    private lateinit var imageLoader: ImageLoader

    companion object {
        private val SVG_NAMED_COLORS = mapOf(
            "aliceblue" to "#F0F8FF", "antiquewhite" to "#FAEBD7", "aqua" to "#00FFFF",
            "aquamarine" to "#7FFFD4", "azure" to "#F0FFFF", "beige" to "#F5F5DC",
            "bisque" to "#FFE4C4", "black" to "#000000", "blanchedalmond" to "#FFEBCD",
            "blue" to "#0000FF", "blueviolet" to "#8A2BE2", "brown" to "#A52A2A",
            "burlywood" to "#DEB887", "cadetblue" to "#5F9EA0", "chartreuse" to "#7FFF00",
            "chocolate" to "#D2691E", "coral" to "#FF7F50", "cornflowerblue" to "#6495ED",
            "cornsilk" to "#FFF8DC", "crimson" to "#DC143C", "cyan" to "#00FFFF",
            "darkblue" to "#00008B", "darkcyan" to "#008B8B", "darkgoldenrod" to "#B8860B",
            "darkgray" to "#A9A9A9", "darkgreen" to "#006400", "darkgrey" to "#A9A9A9",
            "darkkhaki" to "#BDB76B", "darkmagenta" to "#8B008B", "darkolivegreen" to "#556B2F",
            "darkorange" to "#FF8C00", "darkorchid" to "#9932CC", "darkred" to "#8B0000",
            "darksalmon" to "#E9967A", "darkseagreen" to "#8FBC8F", "darkslateblue" to "#483D8B",
            "darkslategray" to "#2F4F4F", "darkslategrey" to "#2F4F4F", "darkturquoise" to "#00CED1",
            "darkviolet" to "#9400D3", "deeppink" to "#FF1493", "deepskyblue" to "#00BFFF",
            "dimgray" to "#696969", "dimgrey" to "#696969", "dodgerblue" to "#1E90FF",
            "firebrick" to "#B22222", "floralwhite" to "#FFFAF0", "forestgreen" to "#228B22",
            "fuchsia" to "#FF00FF", "gainsboro" to "#DCDCDC", "ghostwhite" to "#F8F8FF",
            "gold" to "#FFD700", "goldenrod" to "#DAA520", "gray" to "#808080",
            "green" to "#008000", "greenyellow" to "#ADFF2F", "grey" to "#808080",
            "honeydew" to "#F0FFF0", "hotpink" to "#FF69B4", "indianred" to "#CD5C5C",
            "indigo" to "#4B0082", "ivory" to "#FFFFF0", "khaki" to "#F0E68C",
            "lavender" to "#E6E6FA", "lavenderblush" to "#FFF0F5", "lawngreen" to "#7CFC00",
            "lemonchiffon" to "#FFFACD", "lightblue" to "#ADD8E6", "lightcoral" to "#F08080",
            "lightcyan" to "#E0FFFF", "lightgoldenrodyellow" to "#FAFAD2", "lightgray" to "#D3D3D3",
            "lightgreen" to "#90EE90", "lightgrey" to "#D3D3D3", "lightpink" to "#FFB6C1",
            "lightsalmon" to "#FFA07A", "lightseagreen" to "#20B2AA", "lightskyblue" to "#87CEFA",
            "lightslategray" to "#778899", "lightslategrey" to "#778899", "lightsteelblue" to "#B0C4DE",
            "lightyellow" to "#FFFFE0", "lime" to "#00FF00", "limegreen" to "#32CD32",
            "linen" to "#FAF0E6", "magenta" to "#FF00FF", "maroon" to "#800000",
            "mediumaquamarine" to "#66CDAA", "mediumblue" to "#0000CD", "mediumorchid" to "#BA55D3",
            "mediumpurple" to "#9370DB", "mediumseagreen" to "#3CB371", "mediumslateblue" to "#7B68EE",
            "mediumspringgreen" to "#00FA9A", "mediumturquoise" to "#48D1CC", "mediumvioletred" to "#C71585",
            "midnightblue" to "#191970", "mintcream" to "#F5FFFA", "mistyrose" to "#FFE4E1",
            "moccasin" to "#FFE4B5", "navajowhite" to "#FFDEAD", "navy" to "#000080",
            "oldlace" to "#FDF5E6", "olive" to "#808000", "olivedrab" to "#6B8E23",
            "orange" to "#FFA500", "orangered" to "#FF4500", "orchid" to "#DA70D6",
            "palegoldenrod" to "#EEE8AA", "palegreen" to "#98FB98", "paleturquoise" to "#AFEEEE",
            "palevioletred" to "#DB7093", "papayawhip" to "#FFEFD5", "peachpuff" to "#FFDAB9",
            "peru" to "#CD853F", "pink" to "#FFC0CB", "plum" to "#DDA0DD",
            "powderblue" to "#B0E0E6", "purple" to "#800080", "rebeccapurple" to "#663399",
            "red" to "#FF0000", "rosybrown" to "#BC8F8F", "royalblue" to "#4169E1",
            "saddlebrown" to "#8B4513", "salmon" to "#FA8072", "sandybrown" to "#F4A460",
            "seagreen" to "#2E8B57", "seashell" to "#FFF5EE", "sienna" to "#A0522D",
            "silver" to "#C0C0C0", "skyblue" to "#87CEEB", "slateblue" to "#6A5ACD",
            "slategray" to "#708090", "slategrey" to "#708090", "snow" to "#FFFAFA",
            "springgreen" to "#00FF7F", "steelblue" to "#4682B4", "tan" to "#D2B48C",
            "teal" to "#008080", "thistle" to "#D8BFD8", "tomato" to "#FF6347",
            "transparent" to "@android:color/transparent",
            "turquoise" to "#40E0D0", "violet" to "#EE82EE", "wheat" to "#F5DEB3",
            "white" to "#FFFFFF", "whitesmoke" to "#F5F5F5", "yellow" to "#FFFF00",
            "yellowgreen" to "#9ACD32"
        )
        private val POINT = Regex("[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?")
        private val HEX = Regex("#[0-9a-fA-F]+")
        private val RGB = Regex("rgba?\\((.*)\\)", RegexOption.IGNORE_CASE)

        @JvmStatic
        fun cancelLoad(imageView: ImageView) {
            imageView.dispose()
        }
    }

    init {
        initImageLoader()
    }

    fun initImageLoader() {
        imageLoader = ImageLoader.Builder(context)
            .interceptorDispatcher(Dispatchers.IO)
            .components {
                add(Mapper<File, ByteBuffer> { file, _ -> vectorPreview(file) })
                add(SvgDecoder.Factory())
            }
            .build()
    }

    // Collections carry the drawable XML, but may have no original SVG.
    private fun vectorPreview(file: File): ByteBuffer? {
        if (file.extension == "xml") {
            return ByteBuffer.wrap(VectorDrawableParser(file.readText()).toSvg().toByteArray())
        }
        if (file.extension != "svg" || file.exists()) return null
        val project = file.parentFile?.parentFile?.name ?: return null
        val name = file.nameWithoutExtension
        if (file.path != SketchwarePaths.getProjectConvertedVectorFilePath(project, name)) return null
        val xml = File(File(SketchwarePaths.getImagesPath(), project), "$name.xml")
        if (!xml.isFile) return null
        return ByteBuffer.wrap(VectorDrawableParser(xml.readText(), project).toSvg().toByteArray())
    }

    fun loadImage(imageView: ImageView, filePath: String) {
        imageView.load(File(filePath), imageLoader)
    }

    fun loadImage(imageView: ImageView, svg: ByteArray, cacheKey: String) {
        imageLoader.enqueue(ImageRequest.Builder(context)
            .data(ByteBuffer.wrap(svg))
            .memoryCacheKey(cacheKey)
            .target(imageView)
            .build())
    }

    fun loadImage(imageView: ImageView, filePath: String, width: Int, height: Int) {
        val file = File(filePath)
        if (file.exists()) {
            val request: ImageRequest = ImageRequest.Builder(context)
                .allowConversionToBitmap(true)
                .data(file)
                .target(imageView)
                .build()

            imageLoader.enqueue(request)
        }
    }

    fun loadScaledSvgIntoImageView(
        imageView: ImageView,
        svgPath: String,
        scaleFactor: Float = 0.5f // Default scaling factor if none is provided
    ) {
        // Load the SVG image and apply scaling
        val request = ImageRequest.Builder(context)
            .data(File(svgPath))
            .target { drawable ->
                drawable.let {
                    // Get density scaling
                    val densityScale =
                        (context.resources.displayMetrics.density * scaleFactor).roundToInt()
                    val bitmap = drawable.toBitmap()
                    // Apply scaling to width and height
                    val scaledBitmap = Bitmap.createScaledBitmap(
                        bitmap,
                        48 * densityScale,
                        48 * densityScale,
                        true
                    )
                    // Set the scaled image on the ImageView
                    imageView.setImageBitmap(scaledBitmap)
                }
            }
            .build()

        imageLoader.enqueue(request)
    }

    fun loadPreview(imageView: ImageView, filePath: String, fallback: Int) {
        imageView.load(File(filePath), imageLoader) {
            placeholder(fallback)
            error(fallback)
        }
    }

    fun convert(source: Path, vectorOutput: Path, svgCopy: Path, fillColor: String?) {
        val inputBytes = Files.readAllBytes(source)
        val inputData = String(inputBytes, Charsets.UTF_8)
        val tintedSvg = fillColor?.let {
            // The color picker supplies Android ARGB, while SVG uses RGBA.
            val svgFill = if (fillColor.length == 9 && HEX.matches(fillColor)) {
                "#" + fillColor.substring(3) + fillColor.substring(1, 3)
            } else fillColor
            createModifiedSvg(inputData, svgFill)
        }
        convertToVector(vectorOutput, tintedSvg ?: inputData)
        Files.write(svgCopy, tintedSvg?.toByteArray(Charsets.UTF_8) ?: inputBytes)
    }

    private fun createModifiedSvg(
        inputData: String,
        fillColor: String
    ): String {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = true

        val inputParser = factory.newPullParser()
        inputParser.setInput(StringReader(inputData))

        val writer = StringWriter()
        val serializer = factory.newSerializer()
        serializer.setOutput(writer)

        // Start document
        serializer.startDocument("UTF-8", true)

        val fills = mutableListOf<String>()
        while (inputParser.eventType != XmlPullParser.END_DOCUMENT) {
            when (inputParser.eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = inputParser.name
                    serializer.startTag(inputParser.namespace, tag)
                    val ownFill = inputParser.getAttributeValue(null, "fill")
                    val fill = ownFill ?: fills.lastOrNull() ?: "#000000"
                    fills.add(fill)
                    val tintFill = shouldApplyFillColor(tag) && !fill.trim().equals("none", true)

                    for (i in 0 until inputParser.attributeCount) {
                        val attrName = inputParser.getAttributeName(i)
                        val attrValue = inputParser.getAttributeValue(i)
                        serializer.attribute(
                            inputParser.getAttributeNamespace(i), attrName,
                            if (attrName == "fill" && tintFill) fillColor else attrValue
                        )
                    }

                    if (tintFill && ownFill == null) {
                        serializer.attribute(null, "fill", fillColor)
                    }
                }

                XmlPullParser.END_TAG -> {
                    serializer.endTag(inputParser.namespace, inputParser.name)
                    fills.removeAt(fills.lastIndex)
                }

                XmlPullParser.TEXT -> {
                    serializer.text(inputParser.text)
                }
            }
            inputParser.next()
        }

        serializer.endDocument()

        return writer.toString()
    }

    fun convertToVector(source: Path, output: Path) {
        convertToVector(output, String(Files.readAllBytes(source), Charsets.UTF_8), requirePath = true)
    }

    private fun convertToVector(output: Path, data: String, requirePath: Boolean = false) {
        // Create XML parser factory
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = true

        // Parse the input SVG
        val inputParser = factory.newPullParser()
        inputParser.setInput(StringReader(data))

        // Extract SVG attributes
        val svgAttributes = extractSvgAttributes(inputParser)

        // Create output XML
        val writer = StringWriter()
        val serializer = factory.newSerializer()
        serializer.setOutput(writer)

        val hasPath = writeVectorDrawable(serializer, svgAttributes, inputParser)
        require(!requirePath || hasPath) { "SVG has no supported paths" }

        Files.write(output, writer.toString().toByteArray(Charsets.UTF_8))
    }

    private fun shouldApplyFillColor(tag: String): Boolean {
        return tag in setOf("path", "circle", "rect", "ellipse", "polygon", "polyline")
    }

    private data class SvgPaint(
        val fill: String = "#000000",
        val stroke: String = "none",
        val strokeWidth: String = "1",
        val fillOpacity: String = "1",
        val strokeOpacity: String = "1",
        val color: String = "#000000"
    ) {
        fun withAttributes(parser: XmlPullParser) = SvgPaint(
            fill = parser.getAttributeValue(null, "fill") ?: fill,
            stroke = parser.getAttributeValue(null, "stroke") ?: stroke,
            strokeWidth = parser.getAttributeValue(null, "stroke-width") ?: strokeWidth,
            fillOpacity = parser.getAttributeValue(null, "fill-opacity") ?: fillOpacity,
            strokeOpacity = parser.getAttributeValue(null, "stroke-opacity") ?: strokeOpacity,
            color = parser.getAttributeValue(null, "color") ?: color
        )
    }
    data class SvgAttributes(
        val width: Int = 24,
        val height: Int = 24,
        val viewportWidth: Float = 24f,
        val viewportHeight: Float = 24f
    )

    private fun extractSvgAttributes(parser: XmlPullParser): SvgAttributes {
        while (parser.eventType != XmlPullParser.START_TAG && parser.eventType != XmlPullParser.END_DOCUMENT) {
            parser.next()
        }
        require(parser.name == "svg") { "Expected an SVG document" }

        // Get viewBox attributes
        val viewBox = parser.getAttributeValue(null, "viewBox")?.split(" ")
        val viewportWidth = viewBox?.getOrNull(2)?.toFloatOrNull() ?: 24f
        val viewportHeight = viewBox?.getOrNull(3)?.toFloatOrNull() ?: 24f

        // Get width and height
        val width = parser.getAttributeValue(null, "width")?.removeSuffix("px")?.toIntOrNull() ?: 24
        val height =
            parser.getAttributeValue(null, "height")?.removeSuffix("px")?.toIntOrNull() ?: 24

        return SvgAttributes(width, height, viewportWidth, viewportHeight)
    }

    private fun writeVectorDrawable(
        serializer: XmlSerializer,
        attributes: SvgAttributes,
        parser: XmlPullParser
    ): Boolean {
        var hasPath = false
        serializer.startDocument("UTF-8", true)

        // Write vector tag
        serializer.startTag(null, "vector")
        serializer.attribute(null, "xmlns:android", "http://schemas.android.com/apk/res/android")
        serializer.attribute(null, "android:width", "${attributes.width * SIZE_MULTIPLIER}dp")
        serializer.attribute(null, "android:height", "${attributes.height * SIZE_MULTIPLIER}dp")
        serializer.attribute(null, "android:viewportWidth", attributes.viewportWidth.toString())
        serializer.attribute(null, "android:viewportHeight", attributes.viewportHeight.toString())

        // Process all SVG elements
        val paints = mutableListOf(SvgPaint())

        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "svg", "g" -> {
                            paints.add(paints.last().withAttributes(parser))
                        }

                        "path", "circle", "rect", "ellipse", "polygon", "polyline" -> {
                            val data = if (parser.name == "path") {
                                parser.getAttributeValue(null, "d")
                            } else {
                                convertShapeToPath(parser)
                            }
                            if (!data.isNullOrBlank()) {
                                writePath(serializer, parser, data, paints.last())
                                hasPath = true
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    if (parser.name == "g" || parser.name == "svg") {
                        paints.removeAt(paints.lastIndex)
                    }
                }
            }
            parser.next()
        }

        serializer.endTag(null, "vector")
        serializer.endDocument()
        return hasPath
    }

    private fun writePath(
        serializer: XmlSerializer,
        parser: XmlPullParser,
        pathData: String,
        inheritedPaint: SvgPaint
    ) {
        val paint = inheritedPaint.withAttributes(parser)
        val opacity = parser.getAttributeValue(null, "opacity")?.toFloatOrNull() ?: 1f
        serializer.startTag(null, "path")
        serializer.attribute(null, "android:pathData", pathData)
        serializer.attribute(null, "android:fillColor", resolveSvgColor(paint.fill, paint.color))
        writeAlpha(serializer, "fillAlpha", opacity, paint.fillOpacity)
        if (!paint.stroke.trim().equals("none", true)) {
            serializer.attribute(null, "android:strokeColor", resolveSvgColor(paint.stroke, paint.color))
            val size = paint.strokeWidth.trim().removeSuffix("px").toFloatOrNull()
                ?.takeIf { it.isFinite() && it >= 0f } ?: 1f
            serializer.attribute(null, "android:strokeWidth", size.toString())
            writeAlpha(serializer, "strokeAlpha", opacity, paint.strokeOpacity)
        }
        serializer.endTag(null, "path")
    }

    private fun writeAlpha(serializer: XmlSerializer, attribute: String, opacity: Float, channel: String) {
        val alpha = opacity * (channel.toFloatOrNull() ?: 1f)
        if (alpha.isFinite() && alpha < 1f) {
            serializer.attribute(null, "android:$attribute", alpha.coerceAtLeast(0f).toString())
        }
    }

    private fun resolveSvgColor(value: String, currentColor: String): String {
        val color = if (value.trim().equals("currentColor", true)) currentColor.trim() else value.trim()
        if (color.equals("none", true)) return "#00000000"
        if (HEX.matches(color)) {
            val hex = color.substring(1)
            return when (hex.length) {
                3 -> "#" + hex.map { "$it$it" }.joinToString("")
                4 -> "#" + (hex.last() + hex.substring(0, 3)).map { "$it$it" }.joinToString("")
                8 -> "#" + hex.substring(6) + hex.substring(0, 6)
                else -> color
            }
        }
        val components = RGB.matchEntire(color)?.groupValues?.get(1)?.split(',')?.map { it.trim() }
        if (components != null && components.size in 3..4) {
            val rgb = components.take(3).map { component ->
                if (component.endsWith('%')) {
                    component.dropLast(1).toFloatOrNull()?.takeIf { it.isFinite() }
                        ?.let { (it.coerceIn(0f, 100f) * 255f / 100f).roundToInt() }
                } else {
                    component.toIntOrNull()?.coerceIn(0, 255)
                }
            }
            val alpha = if (components.size == 4) components[3].toFloatOrNull() else 1f
            if (rgb.none { it == null } && alpha != null && alpha.isFinite()) {
                return String.format(Locale.ROOT, "#%02X%02X%02X%02X",
                    (alpha.coerceIn(0f, 1f) * 255f).roundToInt(), rgb[0], rgb[1], rgb[2])
            }
        }
        return SVG_NAMED_COLORS[color.lowercase(Locale.ROOT)] ?: "#000000"
    }

    private fun convertShapeToPath(parser: XmlPullParser): String {
        return when (parser.name) {
            "circle" -> {
                val cx = parser.getAttributeValue(null, "cx")?.toFloatOrNull() ?: 0f
                val cy = parser.getAttributeValue(null, "cy")?.toFloatOrNull() ?: 0f
                val r = parser.getAttributeValue(null, "r")?.toFloatOrNull() ?: 0f
                createCirclePath(cx, cy, r)
            }

            "rect" -> {
                val x = parser.getAttributeValue(null, "x")?.toFloatOrNull() ?: 0f
                val y = parser.getAttributeValue(null, "y")?.toFloatOrNull() ?: 0f
                val width = parser.getAttributeValue(null, "width")?.toFloatOrNull() ?: 0f
                val height = parser.getAttributeValue(null, "height")?.toFloatOrNull() ?: 0f
                val rx = parser.getAttributeValue(null, "rx")?.toFloatOrNull() ?: 0f
                val ry = parser.getAttributeValue(null, "ry")?.toFloatOrNull() ?: 0f
                createRectPath(x, y, width, height, rx, ry)
            }

            "ellipse" -> {
                val cx = parser.getAttributeValue(null, "cx")?.toFloatOrNull() ?: 0f
                val cy = parser.getAttributeValue(null, "cy")?.toFloatOrNull() ?: 0f
                val rx = parser.getAttributeValue(null, "rx")?.toFloatOrNull() ?: 0f
                val ry = parser.getAttributeValue(null, "ry")?.toFloatOrNull() ?: 0f
                createEllipsePath(cx, cy, rx, ry)
            }

            "polygon", "polyline" -> {
                val closed = parser.name == "polygon"
                val points = parser.getAttributeValue(null, "points").orEmpty()
                val coordinates = POINT.findAll(points).map { it.value }.toList()
                if (coordinates.size % 2 != 0 || coordinates.size < (if (closed) 6 else 4)) return ""
                val pairs = coordinates.chunked(2)
                "M " + pairs.joinToString(" L ") { it.joinToString(",") } + if (closed) " Z" else ""
            }

            else -> ""
        }
    }

    private fun createCirclePath(cx: Float, cy: Float, r: Float): String {
        return "M ${cx - r},$cy " +
                "A $r,$r 0 0 1 ${cx + r},$cy " +
                "A $r,$r 0 0 1 ${cx - r},$cy Z"
    }

    private fun createRectPath(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        rx: Float,
        ry: Float
    ): String {
        return if (rx <= 0f && ry <= 0f) {
            "M $x,$y h $width v $height h ${-width} Z"
        } else {
            val effectiveRx = rx.coerceAtMost(width / 2)
            val effectiveRy = ry.coerceAtMost(height / 2)
            "M ${x + effectiveRx},$y " +
                    "h ${width - 2 * effectiveRx} " +
                    "a $effectiveRx,$effectiveRy 0 0 1 $effectiveRx,$effectiveRy " +
                    "v ${height - 2 * effectiveRy} " +
                    "a $effectiveRx,$effectiveRy 0 0 1 ${-effectiveRx},$effectiveRy " +
                    "h ${-(width - 2 * effectiveRx)} " +
                    "a $effectiveRx,$effectiveRy 0 0 1 ${-effectiveRx},${-effectiveRy} " +
                    "v ${-(height - 2 * effectiveRy)} " +
                    "a $effectiveRx,$effectiveRy 0 0 1 $effectiveRx,${-effectiveRy} Z"
        }
    }

    private fun createEllipsePath(cx: Float, cy: Float, rx: Float, ry: Float): String {
        return "M ${cx - rx},$cy " +
                "A $rx,$ry 0 0 1 ${cx + rx},$cy " +
                "A $rx,$ry 0 0 1 ${cx - rx},$cy Z"
    }

}
