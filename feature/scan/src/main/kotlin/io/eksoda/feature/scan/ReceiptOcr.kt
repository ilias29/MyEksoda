package io.eksoda.feature.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/** Runs synchronously on the caller's background dispatcher. Never sends receipt images anywhere. */
internal object ReceiptOcr {
    fun read(context: Context, uri: Uri): String? {
        val root = File(context.filesDir, "receipt_ocr_4_1")
        val dir = File(root, "tessdata")
        check(dir.isDirectory || dir.mkdirs())
        listOf("ell", "eng").forEach { language -> copyLanguageData(context, dir, language) }
        val bitmap = load(context, uri) ?: return null
        return recognize(root, upright(context, uri, bitmap))
    }

    private fun copyLanguageData(context: Context, dir: File, language: String) {
        val name = "$language.traineddata"
        val target = File(dir, name)
        if (target.isFile && target.length() > 0L) return
        val temp = File.createTempFile(language, ".part", dir)
        try {
            context.assets.open("tessdata/$name").use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }
            check(temp.length() > 0)
            check(temp.renameTo(target))
        } finally {
            temp.delete()
        }
    }

    private fun recognize(root: File, bitmap: Bitmap): String? = try {
        TessBaseAPI().let { tess ->
            try {
                check(tess.init(root.absolutePath, "ell+eng"))
                tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
                tess.setImage(bitmap)
                tess.getUTF8Text()?.trim()?.takeIf { it.isNotBlank() }
            } finally {
                tess.recycle()
            }
        }
    } finally {
        bitmap.recycle()
    }

    private fun upright(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        }.getOrNull()
        val angle = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> QUARTER_TURN
            ExifInterface.ORIENTATION_ROTATE_180 -> HALF_TURN
            ExifInterface.ORIENTATION_ROTATE_270 -> -QUARTER_TURN
            else -> return bitmap
        }
        val matrix = Matrix().apply { setRotate(angle) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun load(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_IMAGE_EDGE) sample *= 2
        return resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(
                it,
                null,
                BitmapFactory.Options().apply {
                    inSampleSize =
                        sample
                },
            )
        }
    }

    private const val QUARTER_TURN = 90f
    private const val HALF_TURN = 180f
    private const val MAX_IMAGE_EDGE = 4096
}
