package com.leepy0.photocull.enhance

import android.graphics.Bitmap
import android.net.Uri

/** 보정할 사진. 비트맵은 화면 표시 방향의 축소본이다(원본 크기 처리는 저장할 때만). */
class EnhancePhoto(
    val uri: Uri,
    val fileName: String,
    val preview: Bitmap,
    val thumbnails: Map<PhotoPreset, Bitmap>,
)

enum class EnhanceFailure {
    /** 파일이 없거나 손상됨 */
    UNREADABLE,

    /** JPG가 아님 */
    NOT_JPEG,

    /** 메모리에 올리기에 너무 큼 */
    TOO_LARGE,

    /** 저장하지 못함(공간 부족 등) */
    NOT_SAVED,
}

class EnhanceException(val failure: EnhanceFailure, cause: Throwable? = null) : Exception(failure.name, cause)

/** 저장한 보정본. [uri]로 갤러리에서 연다 */
data class SavedPhoto(val fileName: String, val uri: Uri)

/** 사진 보정(DESIGN.md §4.6). 실패는 [EnhanceException]으로 알린다. 원본 파일은 읽기만 한다. */
interface PhotoEnhancer {
    suspend fun open(uri: Uri): EnhancePhoto

    /** 프리셋을 100%로 입힌 미리보기. 강도는 화면에서 원본과 겹쳐 보여준다. */
    suspend fun preview(photo: EnhancePhoto, preset: PhotoPreset): Bitmap

    /** 원본 크기로 보정해 새 JPG로 저장한다 */
    suspend fun save(photo: EnhancePhoto, preset: PhotoPreset, strength: Float): SavedPhoto
}
