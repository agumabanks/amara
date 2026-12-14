package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import org.junit.Assert.assertEquals
import java.io.File

/** Optional VPS review artifact: production native scene frames at the encoder's 24 fps.
 * Android MediaCodec acceptance remains a separate physical-device check. */
internal object NativeArtworkReviewVideo {
    fun write(ad: AmaraAdSpec, encoded: List<ByteArray>, file: File) {
        val photos = if(co.sanaa.agent.modules.ProductAdTemplate.fullGallery(ad)) StudioGallery.decode(encoded) else encoded.map { requireNotNull(BitmapFactory.decodeByteArray(it, 0, it.size)) }
        val scene = AmaraMotionScene(ad, photos)
        val bitmap = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pixels = IntArray(720 * 1280); val rgb = ByteArray(pixels.size * 3)
        val style = co.sanaa.agent.modules.ProductAdTemplate.current(ad)
        val audio = style?.let {
            File.createTempFile("cues-", ".pcm",file.parentFile).apply { writeBytes(ProductSound.samples(it,AmaraMotionScene.durationSeconds(ad),scene.gallerySize)) }
        }
        val args = mutableListOf("ffmpeg", "-v", "error", "-nostdin", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", "720x1280",
            "-r", "24", "-i", "-")
        if (audio==null) args.add("-an") else args.addAll(listOf("-f","s16le","-ar",ProductSound.RATE.toString(),
            "-ac","1","-i",audio.absolutePath,"-c:a","aac","-b:a","96k"))
        args.addAll(listOf("-c:v", "libx264", "-preset", "veryfast", "-threads", "2", "-crf", "18", "-pix_fmt", "yuv420p",
            "-movflags", "+faststart", file.absolutePath))
        val process = ProcessBuilder(args).redirectError(File(file.parentFile, "review-encode.log")).start()
        try {
            process.outputStream.use { stream ->
                repeat(AmaraMotionScene.durationSeconds(ad) * 24) { frame ->
                    scene.draw(canvas, frame / 24f); bitmap.getPixels(pixels, 0, 720, 0, 0, 720, 1280)
                    pixels.forEachIndexed { i, value ->
                        rgb[i * 3] = (value shr 16).toByte(); rgb[i * 3 + 1] = (value shr 8).toByte(); rgb[i * 3 + 2] = value.toByte()
                    }
                    stream.write(rgb)
                }
            }
            assertEquals(0, process.waitFor())
        } finally { process.destroy(); audio?.delete(); bitmap.recycle(); photos.forEach(Bitmap::recycle) }
    }
}
