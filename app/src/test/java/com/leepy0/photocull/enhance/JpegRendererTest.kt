package com.leepy0.photocull.enhance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class JpegRendererTest {
    private val dir = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "enhance").apply { mkdirs() }

    private fun image(name: String, format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG): File {
        val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(60, 70, 80)) }
        return File(dir, name).also { f -> f.outputStream().use { bitmap.compress(format, 95, it) } }
    }

    private fun renderer(file: File) = JpegRenderer { file.inputStream() }

    @Test fun render_keepsSizeAndExif_leavesOriginalUntouched() {
        val source = image("src.jpg")
        ExifInterface(source).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:12:20 10:11:12")
            setAttribute(ExifInterface.TAG_MODEL, "Canon EOS R10")
            setAttribute(ExifInterface.TAG_F_NUMBER, "1.8")
            setAttribute(ExifInterface.TAG_EXPOSURE_TIME, "0.004")
            saveAttributes()
        }
        val before = source.readBytes()
        val target = File(dir, "out.jpg")

        renderer(source).render(PhotoPreset.CLEAR_FILM, 1f, target) {}

        assertThat(source.readBytes()).isEqualTo(before)
        val result = BitmapFactory.decodeFile(target.path)
        assertThat(result.width to result.height).isEqualTo(400 to 300)
        assertThat(Color.green(result.getPixel(200, 150))).isGreaterThan(80)
        val exif = ExifInterface(target)
        assertThat(exif.rotationDegrees).isEqualTo(90)
        assertThat(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)).isEqualTo("2026:12:20 10:11:12")
        assertThat(exif.getAttribute(ExifInterface.TAG_MODEL)).isEqualTo("Canon EOS R10")
        assertThat(exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)).isWithin(.01).of(1.8)
        assertThat(exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)).isWithin(.0001).of(.004)
    }

    @Test fun preview_isUprightAndSmall() {
        val source = image("rotated.jpg")
        ExifInterface(source).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val preview = renderer(source).decodePreview(200)
        assertThat(preview.width to preview.height).isEqualTo(150 to 200)
    }

    @Test fun rejectsOtherFormatsAndBrokenFiles() {
        val png = image("image.png", Bitmap.CompressFormat.PNG)
        val broken = File(dir, "broken.jpg").apply { writeBytes(ByteArray(2048) { (it * 31).toByte() }) }
        assertThat(assertThrows(EnhanceException::class.java) { renderer(png).decodePreview(200) }.failure)
            .isEqualTo(EnhanceFailure.NOT_JPEG)
        assertThat(assertThrows(EnhanceException::class.java) { renderer(broken).decodePreview(200) }.failure)
            .isEqualTo(EnhanceFailure.UNREADABLE)
    }

    @Test fun editedName_replacesExtension() {
        assertThat(PhotoEnhancerImpl.editedName("IMG_0001.JPG")).isEqualTo("IMG_0001_edit.jpg")
        assertThat(PhotoEnhancerImpl.editedName("photo")).isEqualTo("photo_edit.jpg")
    }
}
