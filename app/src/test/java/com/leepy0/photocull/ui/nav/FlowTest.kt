package com.leepy0.photocull.ui.nav

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.leepy0.photocull.AppContainer
import com.leepy0.photocull.AppDestinations
import com.leepy0.photocull.analysis.AnalysisController
import com.leepy0.photocull.analysis.AnalysisStatus
import com.leepy0.photocull.data.db.AppDatabase
import com.leepy0.photocull.data.db.GroupKind
import com.leepy0.photocull.data.db.ImportSessionEntity
import com.leepy0.photocull.data.db.ImportStatus
import com.leepy0.photocull.data.db.MediaGroupEntity
import com.leepy0.photocull.data.db.MediaItemEntity
import com.leepy0.photocull.data.db.MediaType
import com.leepy0.photocull.data.db.ReviewState
import com.leepy0.photocull.data.db.SessionState
import com.leepy0.photocull.data.review.ReviewRepository
import com.leepy0.photocull.data.settings.BlurSensitivity
import com.leepy0.photocull.data.settings.SettingsRepository
import com.leepy0.photocull.enhance.EnhancePhoto
import com.leepy0.photocull.enhance.PhotoEnhancer
import com.leepy0.photocull.enhance.PhotoPreset
import com.leepy0.photocull.enhance.SavedPhoto
import com.leepy0.photocull.importer.CardScanSummary
import com.leepy0.photocull.importer.ImportController
import com.leepy0.photocull.importer.ImportState
import com.leepy0.photocull.storage.CardMonitor
import com.leepy0.photocull.storage.CardState
import com.leepy0.photocull.trash.TrashBatch
import com.leepy0.photocull.trash.TrashManager
import com.leepy0.photocull.trash.TrashResult
import com.leepy0.photocull.ui.LocalAppContainer
import com.leepy0.photocull.ui.ScreenshotFrame
import com.leepy0.photocull.ui.importer.GB
import com.leepy0.photocull.ui.importer.ImportFakes
import com.leepy0.photocull.ui.importer.KO_PHONE
import com.leepy0.photocull.update.DisabledUpdateController
import com.leepy0.photocull.update.FakePlayUpdateGateway
import com.leepy0.photocull.update.PlayUpdateController
import com.leepy0.photocull.update.PlayUpdateStatus
import com.leepy0.photocull.update.UpdateController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 화면을 넘나드는 사용 흐름을 실제 내비게이션·ViewModel·메모리 DB로 눌러 확인한다(카드·가져오기·휴지통 파일 작업은 가짜). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = KO_PHONE)
class FlowTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var c: FakeContainer
    private var session = 0L
    private var t = 1_791_694_992_000L

    @Before fun setUp() = runBlocking<Unit> {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        c = FakeContainer(app)
        c.settings.setBlurSensitivity(BlurSensitivity.NORMAL)
        c.settings.setMoveMode(true)
    }

    @After fun tearDown() = c.db.close()

    // ---- 데이터 ----

    private suspend fun session() {
        session = c.db.sessionDao().insert(
            ImportSessionEntity(volumeId = "v", volumeLabel = "EOS_DIGITAL", startedAt = t, finishedAt = System.currentTimeMillis(),
                moveMode = true, state = SessionState.COMPLETED, successCount = 20),
        )
    }

    private suspend fun item(name: String, sharp: Double?, groupId: Long? = null, dur: Long? = null): Long {
        t += 300
        val video = dur != null
        return c.db.mediaDao().insert(
            MediaItemEntity(
                sessionId = session, volumeId = "v", srcRelPath = "DCIM/100CANON/$name", srcLocation = "/card/$name",
                srcSize = 12L shl 20, srcLastModified = t, unitKey = "$session:${name.substringBeforeLast('.')}", isPrimary = true,
                type = if (video) MediaType.VIDEO else MediaType.PHOTO, mimeType = if (video) "video/mp4" else "image/jpeg",
                dstPath = "/storage/emulated/0/DCIM/R10/$name", fileName = name, importStatus = ImportStatus.SOURCE_DELETED,
                capturedAt = t, width = 6000, height = 4000, sharpness = sharp, durationMs = dur, groupId = groupId,
            ),
        )
    }

    private suspend fun group(id: Long, n: Int): List<Long> {
        val start = t
        val ids = (1..n).map { item("IMG_${id * 100 + it}.JPG", if (it == 2) 400.0 else 300.0 - it, groupId = id) }
        c.db.groupDao().insert(MediaGroupEntity(id = id, kind = GroupKind.BURST, bestItemId = ids[1], count = n, startAt = start, endAt = t))
        return ids
    }

    private fun state(id: Long) = runBlocking { c.db.mediaDao().get(id)!!.reviewState }

    // ---- 조작 ----

    private fun start(dest: String? = null) {
        compose.setContent {
            ScreenshotFrame {
                CompositionLocalProvider(LocalAppContainer provides c) {
                    val d = remember { mutableStateOf(dest) }
                    AppNavHost(startOnboarding = false, pendingDestination = d.value, onDestinationConsumed = { d.value = null })
                }
            }
        }
        settle()
    }

    private fun settle() {
        repeat(12) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(200)
            Thread.sleep(40)
        }
        compose.waitForIdle()
    }

    private fun tapNode(node: SemanticsNodeInteraction) {
        node.performClick()
        settle()
    }

    private fun tap(text: String, last: Boolean = false) {
        val nodes = compose.onAllNodes(hasText(text, substring = true) and hasClickAction())
        tapNode(if (last) nodes.onLast() else nodes.onFirst())
    }

    private fun tapDesc(desc: String) =
        tapNode(compose.onAllNodes(hasContentDescription(desc, substring = true) and hasClickAction()).onLast())

    private fun shown(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun home() = shown("PhotoCull")

    private fun prepareNav(finished: Boolean) {
        runBlocking { session(); item("IMG_1.JPG", 40.0); val id = item("IMG_2.JPG", 300.0); c.trash.moveToTrash(listOf(id)) }
        c.summary = ImportFakes.summary(freeBytes = 3 * GB)
        c.card.value = CardState.Ready(ImportFakes.volume)
        if (finished) c.importState.value = ImportState.Finished(ImportFakes.result(failed = 0, deleteFailed = 0))
    }

    // ---- 흐름 ----

    @Test fun homeTabWorksAfterImportThenReview() { prepareNav(true); start(); tap("결과 보기"); tap("검토 시작"); assertHomeTabWorks() }

    @Test fun homeTabWorksAfterImportThenTrash() { prepareNav(false); start(); openTrashFromImport(); assertHomeTabWorks() }

    @Test fun homeTabWorksAfterOpeningTrashTab() { prepareNav(false); start(); tap("휴지통", last = true); assertHomeTabWorks() }

    @Test fun homeTabWorksWhenReviewWasVisitedBefore() {
        prepareNav(true); start(); tap("검토", last = true); tap("홈"); tap("결과 보기"); tap("검토 시작"); assertHomeTabWorks()
    }

    @Test fun homeTabWorksAfterNotificationOpensReview() { prepareNav(true); start(AppDestinations.REVIEW); assertHomeTabWorks() }

    @Test fun importResultOpensTheTabThatHasSomething() {
        runBlocking { session(); group(1, 4); group(2, 3) }
        finishedImport()
        start(AppDestinations.IMPORT)
        tap("검토 시작")
        assertThat(shown("연사 4장")).isTrue()
    }

    @Test fun notificationOpensTheTabThatHasSomething() {
        runBlocking { session(); group(1, 4) }
        start(AppDestinations.REVIEW)
        assertThat(shown("연사 4장")).isTrue()
    }

    @Test fun reviewStartAfterImportLeavesTheOldTab() {
        runBlocking { session(); item("IMG_1.JPG", 40.0); item("MVI_3.MP4", null, dur = 2_000) }
        finishedImport()
        start()
        tap("검토", last = true)
        tap("영상 1")
        tap("홈")
        tap("결과 보기")
        tap("검토 시작")
        assertThat(shown("실수 촬영 후보")).isFalse()
        assertThat(shown("흐림 민감도") || shown("선명도")).isTrue()
    }

    @Test fun groupChoiceIsKeptByBackAndBulkDelete() {
        val ids = runBlocking { session(); group(2, 3); group(1, 5) }
        start()
        tap("검토 계속")
        tap("연사 5장")
        compose.onAllNodes(hasContentDescription("IMG_103.JPG 삭제 대상")).onFirst().performScrollTo()
        tapDesc("IMG_103.JPG 삭제 대상")
        tapDesc("뒤로")
        assertThat(shown("직접 고름 · 3장 삭제 예정")).isTrue()
        tap("연사 5장")
        assertThat(shown("3장 삭제")).isTrue()
        tapDesc("뒤로")
        tap("고른 대로 5장 삭제")
        assertThat(state(ids[2])).isEqualTo(ReviewState.KEPT)
        assertThat(state(ids[0])).isEqualTo(ReviewState.TRASHED)
    }

    @Test fun finishingAGroupOpensTheNextOneAndThenTheList() {
        runBlocking { session(); group(1, 4); group(2, 3) }
        start()
        tap("검토 계속")
        tap("연사 4장")
        tap("장 삭제")
        assertThat(shown("2장 삭제")).isTrue() // 3장짜리 그룹에서 베스트 외 2장
        tap("2장 삭제")
        assertThat(shown("정리 완료") || shown("휴지통 열기")).isTrue()
    }

    @Test fun keepOnCardChoiceSurvivesLeavingImport() {
        runBlocking { session() }
        c.card.value = CardState.Ready(ImportFakes.volume)
        start()
        chooseKeepOnCard()
        tapDesc("뒤로")
        tap("가져오기 ·")
        assertThat(shown("카드 원본은 그대로 남음")).isTrue()
        tap("가져오기 시작")
        assertThat(c.starts).containsExactly(false)
    }

    @Test fun lowSpaceTripToTrashReturnsToImportWithTheChoice() {
        prepareNav(false)
        start()
        chooseKeepOnCard()
        openTrashFromImport(alreadyInImport = true)
        assertThat(shown("가져오기로 돌아가기")).isTrue()
        tap("휴지통 비우기 ·")
        c.summary = ImportFakes.summary()
        tap("영구 삭제", last = true)
        tap("가져오기로 돌아가기")
        tap("가져오기 시작")
        assertThat(c.starts).containsExactly(false)
    }

    @Test fun returnButtonIsGoneWhenTrashIsOpenedNormally() {
        prepareNav(false)
        start()
        openTrashFromImport()
        tap("홈")
        tap("휴지통", last = true)
        assertThat(shown("가져오기로 돌아가기")).isFalse()
    }

    @Test fun sharpPhotosAreReachableAndCanBeTrashed() {
        val id = runBlocking { session(); (1..5).map { item("IMG_$it.JPG", 900.0) }.first() }
        start()
        tap("검토", last = true)
        tap("가져온 사진 보기 (5개)")
        assertThat(shown("전체 사진")).isTrue()
        tapDesc("IMG_1.JPG 삭제 대상")
        tap("1장 삭제")
        assertThat(state(id)).isEqualTo(ReviewState.TRASHED)
        tap("실행 취소")
        assertThat(state(id)).isEqualTo(ReviewState.PENDING)
        tapDesc("뒤로")
        assertHomeTabWorks()
    }

    @Test fun firstRunReviewDoesNotClaimToBeDone() {
        start()
        tap("검토", last = true)
        assertThat(shown("정리 완료")).isFalse()
        assertThat(shown("가져온 사진 없음")).isTrue()
    }

    // ---- Google Play 업데이트 안내 ----

    @Test fun playUpdatePromptsAtHomeOnce() {
        val play = usePlay(PlayUpdateStatus.Available(600))
        start()
        assertThat(play.flows).isEqualTo(1)
        tap("설정", last = true)
        tap("홈")
        assertThat(play.flows).isEqualTo(1)
        tap("업데이트") // 거절했어도 홈의 칩으로 다시 열 수 있다
        assertThat(play.flows).isEqualTo(2)
    }

    @Test fun playUpdateWaitsForImport() {
        val play = usePlay(PlayUpdateStatus.Available(600))
        c.importState.value = ImportState.Running(ImportFakes.progress())
        start()
        assertThat(play.flows).isEqualTo(0)
        play.emit(PlayUpdateStatus.Downloaded(600))
        settle()
        assertThat(shown("업데이트 준비 완료")).isFalse()
        tap("업데이트")
        assertThat(shown("가져오기 끝나면 재시작 가능")).isTrue()
        tap("재시작")
        assertThat(play.completes).isEqualTo(0)
        c.importState.value = ImportState.Idle
        settle()
        tap("재시작")
        assertThat(play.completes).isEqualTo(1)
    }

    @Test fun playRestartCanBePostponed() {
        val play = usePlay(PlayUpdateStatus.Downloaded(600))
        start()
        assertThat(shown("v0.6.0")).isTrue()
        tap("나중에")
        assertThat(shown("업데이트 준비 완료")).isFalse()
        tap("설정", last = true)
        tap("홈")
        assertThat(shown("업데이트 준비 완료")).isFalse()
        tap("업데이트")
        tap("재시작")
        assertThat(play.completes).isEqualTo(1)
    }

    private fun usePlay(status: PlayUpdateStatus) = FakePlayUpdateGateway(status).also {
        c.update = PlayUpdateController(it, c.appScope, c.settings)
    }

    private fun finishedImport() {
        c.card.value = CardState.Ready(ImportFakes.volume)
        c.importState.value = ImportState.Finished(ImportFakes.result(failed = 0, deleteFailed = 0))
    }

    private fun chooseKeepOnCard() {
        tap("가져오기 ·")
        compose.onAllNodes(hasText("카드에 남기기")).onFirst().performScrollTo()
        tap("카드에 남기기")
    }

    private fun openTrashFromImport(alreadyInImport: Boolean = false) {
        if (!alreadyInImport) tap("가져오기 ·")
        compose.onAllNodes(hasText("앱 휴지통 열기", substring = true)).onFirst().performScrollTo()
        tap("앱 휴지통 열기")
    }

    private fun assertHomeTabWorks() {
        tap("홈")
        assertThat(home()).isTrue()
        tap("설정", last = true)
        assertThat(shown("저장 폴더")).isTrue()
        tap("홈")
        assertThat(home()).isTrue()
    }
}

private class FakeContainer(context: Context) : AppContainer {
    override val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    override val db = AppDatabase.inMemory(context)
    override val settings = SettingsRepository(context)
    override val review = ReviewRepository(db, settings)
    override var update: UpdateController = DisabledUpdateController()

    val card = MutableStateFlow<CardState>(CardState.NotConnected)
    val importState = MutableStateFlow<ImportState>(ImportState.Idle)
    var summary: CardScanSummary = ImportFakes.summary()
    val starts = mutableListOf<Boolean>()

    override val cardMonitor = object : CardMonitor {
        override val state get() = card
        override fun refresh() = Unit
        override fun createAccessIntent(volumeId: String): Intent? = null
        override fun onAccessGranted(volumeId: String, treeUri: Uri) = true
    }
    override val importController = object : ImportController {
        override val state get() = importState
        override fun scan() { importState.value = ImportState.Ready(summary) }
        override fun start(moveMode: Boolean) { starts += moveMode; importState.value = ImportState.Running(ImportFakes.progress()) }
        override fun cancel() = Unit
        override fun reset() { importState.value = ImportState.Idle }
    }
    override val analysis = object : AnalysisController {
        override val status = MutableStateFlow(AnalysisStatus())
        override fun kick() = Unit
        override fun regroup() = Unit
        override suspend fun awaitIdle() = Unit
    }
    override val trash = object : TrashManager {
        override suspend fun moveToTrash(ids: Collection<Long>, keepIds: Collection<Long>): TrashResult {
            if (keepIds.isNotEmpty()) db.mediaDao().setUnitReviewState(keepIds.toList(), ReviewState.KEPT)
            db.mediaDao().setUnitReviewState(ids.toList(), ReviewState.TRASHED)
            return TrashResult(TrashBatch(ids.toList(), keepIds.toList()), ids.size, 0, 0)
        }
        override suspend fun undo(batch: TrashBatch) = db.mediaDao().setReviewState(batch.trashedIds + batch.keptIds, ReviewState.PENDING)
        override suspend fun restore(ids: Collection<Long>): Int { db.mediaDao().setReviewState(ids.toList(), ReviewState.KEPT); return ids.size }
        override suspend fun deleteForever(ids: Collection<Long>): Int { db.mediaDao().setReviewState(ids.toList(), ReviewState.DELETED); return ids.size }
        override suspend fun emptyTrash() = 0
        override suspend fun purgeExpired() = 0
    }
    override val enhancer = object : PhotoEnhancer {
        override suspend fun open(uri: Uri): EnhancePhoto = error("unused")
        override suspend fun preview(photo: EnhancePhoto, preset: PhotoPreset): Bitmap = error("unused")
        override suspend fun save(photo: EnhancePhoto, preset: PhotoPreset, strength: Float): SavedPhoto = error("unused")
    }
}
