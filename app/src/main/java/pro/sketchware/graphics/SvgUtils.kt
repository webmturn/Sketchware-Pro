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
import pro.sketchware.core.project.SketchwarePaths
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt

class SvgUtils(private val context: Context) {
    private lateinit var imageLoader: ImageLoader

    companion object {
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
}
