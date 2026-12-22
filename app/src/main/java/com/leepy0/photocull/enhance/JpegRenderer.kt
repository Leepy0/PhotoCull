package com.leepy0.photocull.enhance

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.roundToInt

/** JPG 읽기·보정·쓰기. 원본은 [open]으로 읽기만 한다. */
internal class JpegRenderer(private val open: () -> InputStream) {

    /** 긴 변이 [longSide] 이하인 표시 방향 축소본 */
    fun decodePreview(longSide: Int): Bitmap {
        val bounds = readBounds()
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= longSide) sample *= 2
        val decoded = decode(sample)
        val matrix = Matrix()
        val shrink = longSide.toFloat() / maxOf(decoded.width, decoded.height)
        if (shrink < 1f) matrix.postScale(shrink, shrink)
        val exif = open().use(::ExifInterface)
        if (exif.isFlipped) matrix.postScale(-1f, 1f)
        matrix.postRotate(exif.rotationDegrees.toFloat())
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }

    /** 원본 크기로 보정해 [target]에 쓴다. 픽셀 방향은 그대로 두고 EXIF(촬영 정보·회전)를 옮긴다. */
    fun render(preset: PhotoPreset, strength: Float, target: File, checkActive: () -> Unit) {
        readBounds()
        val bitmap = decode(sample = 1)
        try {
            PresetEngine.apply(BitmapRows(bitmap), preset, strength, checkActive)
            checkActive()
            FileOutputStream(target).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) throw IOException("jpeg encode failed")
            }
        } finally {
            bitmap.recycle()
        }
        copyExif(target)
    }

    private fun readBounds(): BitmapFactory.Options {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, options) }
        if (options.outWidth <= 0 || options.outHeight <= 0) throw EnhanceException(EnhanceFailure.UNREADABLE)
        if (options.outMimeType != "image/jpeg") throw EnhanceException(EnhanceFailure.NOT_JPEG)
        return options
    }

    private fun decode(sample: Int): Bitmap {
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
            // Adobe RGB로 찍은 사진도 sRGB로 바꿔 처리·저장한다
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }
        return open().use { BitmapFactory.decodeStream(it, null, options) } ?: throw EnhanceException(EnhanceFailure.UNREADABLE)
    }

    /** 원본의 내장 썸네일은 보정 전 모습이라 옮기지 않는다 */
    private fun copyExif(target: File) {
        val from = open().use(::ExifInterface)
        val to = ExifInterface(target)
        for (tag in COPIED_TAGS) from.getAttribute(tag)?.let { to.setAttribute(tag, it) }
        to.setAttribute(ExifInterface.TAG_COLOR_SPACE, ExifInterface.COLOR_SPACE_S_RGB.toString())
        to.saveAttributes()
    }

    private companion object {
        const val JPEG_QUALITY = 95

        val COPIED_TAGS = listOf(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_SUBSEC_TIME,
            ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
            ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME,
            ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_LENS_MAKE,
            ExifInterface.TAG_LENS_MODEL,
            ExifInterface.TAG_LENS_SPECIFICATION,
            ExifInterface.TAG_ARTIST,
            ExifInterface.TAG_COPYRIGHT,
            ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_SENSITIVITY_TYPE,
            ExifInterface.TAG_RECOMMENDED_EXPOSURE_INDEX,
            ExifInterface.TAG_SHUTTER_SPEED_VALUE,
            ExifInterface.TAG_APERTURE_VALUE,
            ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
            ExifInterface.TAG_EXPOSURE_PROGRAM,
            ExifInterface.TAG_EXPOSURE_MODE,
            ExifInterface.TAG_METERING_MODE,
            ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_FLASH,
            ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
            ExifInterface.TAG_SCENE_CAPTURE_TYPE,
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP,
            ExifInterface.TAG_GPS_DATESTAMP,
        )
    }
}

/** 고칠 수 있는 비트맵을 [PresetEngine]에 넘기기 위한 것 */
internal class BitmapRows(private val bitmap: Bitmap) : PixelRows {
    override val width: Int = bitmap.width
    override val height: Int = bitmap.height

    override fun read(y: Int, rows: Int, out: IntArray, offset: Int) =
        bitmap.getPixels(out, offset, width, 0, y, width, rows)

    override fun write(y: Int, rows: Int, pixels: IntArray, offset: Int) =
        bitmap.setPixels(pixels, offset, width, 0, y, width, rows)
}

/** [preset]을 입힌 새 비트맵. 긴 변이 [longSide]보다 크면 줄인다. */
internal fun Bitmap.withPreset(preset: PhotoPreset, longSide: Int = maxOf(width, height), checkActive: () -> Unit = {}): Bitmap {
    val scale = minOf(1f, longSide.toFloat() / maxOf(width, height))
    val sized = if (scale < 1f) {
        Bitmap.createScaledBitmap(this, (width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1), true)
    } else {
        this
    }
    val result = sized.copy(Bitmap.Config.ARGB_8888, true)
    PresetEngine.apply(BitmapRows(result), preset, checkActive = checkActive)
    return result
}
