package pro.sketchware.activities.editor.manage.image

import android.content.Context
import android.graphics.Bitmap
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import pro.sketchware.R
import pro.sketchware.beans.ProjectResourceBean
import pro.sketchware.core.project.ResourceManager
import pro.sketchware.graphics.BitmapUtil
import pro.sketchware.graphics.SvgUtils
import java.security.MessageDigest

internal class ImageThumbnails(context: Context) {
    private val vectors by lazy { SvgUtils(context) }

    @JvmOverloads
    fun load(view: ImageView, path: String, edits: ProjectResourceBean? = null) {
        val glide = Glide.with(view)
        if (ProjectResourceBean.isVectorImage(path)) {
            glide.clear(view)
            vectors.loadPreview(view, path, R.drawable.ic_remove_grey600_24dp)
            return
        }

        SvgUtils.cancelLoad(view)
        val request = glide.asBitmap().load(path)
            .signature(ResourceManager.getCacheSignature())
            .error(R.drawable.ic_remove_grey600_24dp)
        if (edits == null || (edits.rotate == 0 && edits.flipHorizontal == 1 && edits.flipVertical == 1)) {
            request.centerCrop()
        } else {
            // A separate centerCrop() call would replace the orientation transform.
            request.transform(Orientation(edits.rotate, edits.flipHorizontal, edits.flipVertical), CenterCrop())
        }
        request.into(view)
    }

    private data class Orientation(val rotation: Int, val x: Int, val y: Int) : BitmapTransformation() {
        override fun transform(pool: BitmapPool, input: Bitmap, width: Int, height: Int): Bitmap =
            BitmapUtil.scaleAndRotateBitmap(input, rotation, x, y)

        override fun updateDiskCacheKey(digest: MessageDigest) {
            digest.update("ImageOrientation:$rotation:$x:$y".toByteArray())
        }
    }
}
