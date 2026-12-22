package com.leepy0.photocull.enhance

/** 사진 보정 프리셋. 색값은 [presetRecipe]에 있다. */
enum class PhotoPreset {
    /** 화이트밸런스·검은 점을 사진에 맞춰 잡고 어두운 부분만 살린다 */
    AUTO,

    /** 또렷한 대비 + 어두운 가장자리 */
    PRO,

    /** 푸른 기가 도는 뽀얀 필름 */
    CLEAR_FILM,

    /** 누런빛이 도는 차분한 필름 + 입자 */
    VINTAGE_FILM,
}
