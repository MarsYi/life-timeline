package com.chenghuang.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.roundToInt

object ImageCompressor {
    private const val MAX_DIM = 2560
    private const val JPEG_QUALITY = 88
    private const val MAX_BYTES = 20L * 1024 * 1024

    private val displayName = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US)

    fun newCameraFile(context: Context): File {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        return File(dir, "IMG_${displayName.format(java.util.Date())}_${UUID.randomUUID().toString().take(6)}.jpg")
    }

    fun uriForFile(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** 逐张压缩；返回成功文件与第一条失败原因。 */
    fun compressAll(context: Context, uris: List<Uri>): Pair<List<File>, String?> {
        val files = mutableListOf<File>()
        var error: String? = null
        for (uri in uris) {
            try {
                files.add(compressToJpeg(context, uri))
            } catch (e: Exception) {
                if (error == null) error = e.message ?: "无法读取图片"
            }
        }
        return files to error
    }

    /** 将任意可解码的图片 URI 规范化为 JPEG（最长边 ≤2560px、≤20MB），返回缓存目录中的临时文件。 */
    fun compressToJpeg(context: Context, uri: Uri, outDir: File = File(context.cacheDir, "picked")): File {
        outDir.mkdirs()
        val bitmap = try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val maxDim = maxOf(w, h)
                if (maxDim > MAX_DIM) {
                    val scale = MAX_DIM.toFloat() / maxDim
                    decoder.setTargetSize(
                        (w * scale).roundToInt().coerceAtLeast(1),
                        (h * scale).roundToInt().coerceAtLeast(1),
                    )
                }
            }
        } catch (e: Exception) {
            throw IllegalArgumentException("无法读取该图片，请换一张 PNG 或 JPEG 图片")
        }

        val out = File(outDir, "img_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg")
        var quality = JPEG_QUALITY
        while (true) {
            FileOutputStream(out).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, fos)
            }
            if (out.length() <= MAX_BYTES || quality <= 40) break
            quality -= 12
        }
        bitmap.recycle()
        if (out.length() > MAX_BYTES) {
            out.delete()
            throw IllegalArgumentException("图片过大，压缩后仍超过 20MB")
        }
        return out
    }
}
