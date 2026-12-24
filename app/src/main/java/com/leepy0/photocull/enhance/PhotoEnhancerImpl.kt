package com.leepy0.photocull.enhance

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.leepy0.photocull.util.Permissions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.coroutines.CoroutineContext

/**
 * 저장은 앱 캐시에 완성본을 만든 뒤 MediaStore로 `DCIM/PhotoCull`에 옮긴다.
 * 다 쓰기 전에는 IS_PENDING이라 갤러리에 반쪽 파일이 보이지 않고, 같은 이름이 있으면 MediaStore가 번호를 붙인다.
 */
class PhotoEnhancerImpl(context: Context) : PhotoEnhancer {
    private val app = context.applicationContext
    private val resolver = app.contentResolver

    override suspend fun open(uri: Uri): EnhancePhoto = guarded(EnhanceFailure.UNREADABLE, Dispatchers.IO) { checkActive ->
        val preview = renderer(uri).decodePreview(PREVIEW_LONG_SIDE)
        checkActive()
        EnhancePhoto(
            uri = uri,
            fileName = fileName(uri),
            preview = preview,
            thumbnails = PhotoPreset.entries.associateWith { preview.withPreset(it, THUMBNAIL_LONG_SIDE, checkActive) },
        )
    }

    override suspend fun preview(photo: EnhancePhoto, preset: PhotoPreset): Bitmap =
        guarded(EnhanceFailure.UNREADABLE, Dispatchers.Default) { checkActive -> photo.preview.withPreset(preset, checkActive = checkActive) }

    override suspend fun save(photo: EnhancePhoto, preset: PhotoPreset, strength: Float): SavedPhoto =
        guarded(EnhanceFailure.NOT_SAVED, Dispatchers.IO) { checkActive ->
            val temp = File.createTempFile("enhance", ".jpg", app.cacheDir)
            try {
                renderer(photo.uri).render(preset, strength, temp, checkActive)
                publish(temp, editedName(photo.fileName))
            } finally {
                temp.delete()
            }
        }

    private fun renderer(uri: Uri) = JpegRenderer { resolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString()) }

    private fun publish(file: File, name: String): SavedPhoto {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/$SAVE_FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val item = resolver.insert(collection, values) ?: throw IOException("media insert failed")
        try {
            val out = resolver.openOutputStream(item) ?: throw IOException("media open failed")
            out.use { file.inputStream().use { input -> input.copyTo(it) } }
            resolver.update(item, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(item, null, null) }
            throw e
        }
        return SavedPhoto(displayName(item) ?: name, item)
    }

    /** 사진 선택기는 이름 대신 번호를 주므로, 권한이 있으면 갤러리에서 진짜 이름을 찾는다 */
    private fun fileName(uri: Uri): String {
        // 앱 안에서 고른 사진은 파일 경로로 온다
        if (uri.scheme == ContentResolver.SCHEME_FILE) return uri.lastPathSegment ?: DEFAULT_NAME
        val galleryName = if (PHOTO_PICKER_PROVIDER in uri.pathSegments && Permissions.hasAllFilesAccess()) {
            uri.lastPathSegment?.toLongOrNull()?.let { id ->
                displayName(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id))
            }
        } else {
            null
        }
        return galleryName ?: displayName(uri) ?: DEFAULT_NAME
    }

    private fun displayName(uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /** 예외를 [EnhanceException]으로 바꾼다. 취소는 그대로 던진다. */
    private suspend fun <T> guarded(fallback: EnhanceFailure, dispatcher: CoroutineContext, block: (checkActive: () -> Unit) -> T): T =
        withContext(dispatcher) {
            try {
                block { ensureActive() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: EnhanceException) {
                throw e
            } catch (e: OutOfMemoryError) {
                throw EnhanceException(EnhanceFailure.TOO_LARGE, e)
            } catch (e: Exception) {
                throw EnhanceException(fallback, e)
            }
        }

    companion object {
        /** DCIM 아래 보정본 폴더 */
        const val SAVE_FOLDER = "PhotoCull"
        private const val PREVIEW_LONG_SIDE = 1600
        private const val THUMBNAIL_LONG_SIDE = 320
        private const val PHOTO_PICKER_PROVIDER = "com.android.providers.media.photopicker"
        private const val DEFAULT_NAME = "photo.jpg"

        internal fun editedName(original: String): String = "${original.substringBeforeLast('.')}_edit.jpg"
    }
}
