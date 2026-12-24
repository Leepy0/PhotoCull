package com.leepy0.photocull.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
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
import com.leepy0.photocull.ui.importer.GB
import com.leepy0.photocull.ui.importer.ImportFakes
import com.leepy0.photocull.ui.importer.KO_PHONE
import com.leepy0.photocull.ui.nav.AppNavHost
import com.leepy0.photocull.update.DisabledUpdateController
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

/** 점검용(임시): 실제 내비게이션·ViewModel·DB로 사용 흐름을 끝까지 눌러 본다. main에 넣지 않는다. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = KO_PHONE)
class FlowProbeTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var c: FakeContainer
    private val destination = MutableStateFlow<String?>(null)
    private var session = 0L
    private var t = 1_791_694_992_000L
    private var flow = ""
    private var step = 0
    private var taps = 0
    private lateinit var activity: androidx.activity.ComponentActivity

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
                moveMode = true, state = SessionState.entries.first { it.name !in setOf("RUNNING", "CANCELLED", "INTERRUPTED", "FAILED") }, successCount = 20),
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

    private fun start(name: String, dest: String? = null) {
        flow = name
        destination.value = dest
        compose.setContent {
            ScreenshotFrame {
                activity = androidx.activity.compose.LocalActivity.current as androidx.activity.ComponentActivity
                CompositionLocalProvider(LocalAppContainer provides c) {
                    val d = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(dest) }
                    AppNavHost(startOnboarding = false, pendingDestination = d.value, onDestinationConsumed = { d.value = null })
                }
            }
        }
        settle()
        snap("start")
    }

    private fun settle() {
        repeat(12) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(200)
            Thread.sleep(40)
        }
        compose.waitForIdle()
    }

    private fun texts(): List<String> = compose.onAllNodes(isRoot()).fetchSemanticsNodes().flatMap { root ->
        val out = mutableListOf<String>()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.children.forEach(::walk)
        }
        walk(root)
        out
    }

    private fun snap(label: String) {
        step++
        val name = "flow_${flow}_${step.toString().padStart(2, '0')}"
        println("@@FLOW $name | taps=$taps | $label | ${texts().joinToString(" / ").replace("\n", " ")}")
        runCatching { compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/$name.png") }
            .onFailure { println("@@SHOTFAIL $name $it") }
    }

    private fun tapNode(node: SemanticsNodeInteraction, label: String) {
        taps++
        node.performClick()
        settle()
        snap("눌림: $label")
    }

    private fun tap(text: String, last: Boolean = false) {
        val nodes = compose.onAllNodes(hasText(text, substring = true) and hasClickAction())
        tapNode(if (last) nodes.onLast() else nodes.onFirst(), text)
    }

    private fun tapDesc(desc: String) =
        tapNode(compose.onAllNodes(hasContentDescription(desc, substring = true) and hasClickAction()).onLast(), "[$desc]")

    private fun shown(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun fact(text: String) = println("@@FACT $flow | $text")

    private fun home() = shown("PhotoCull")

    private fun back() {
        compose.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        snap("시스템 뒤로")
    }

    private fun homeCheck(label: String) {
        tap("홈")
        fact("$label: 홈 탭 1번=${home()}")
        if (!home()) { tap("홈"); fact("$label: 홈 탭 2번=${home()}") }
        if (!home()) { back(); fact("$label: 뒤로=${home()}") }
        tap("설정", last = true); fact("$label: 설정 탭=${shown("저장 폴더")}")
        tap("홈"); fact("$label: 설정에서 홈 탭=${home()}")
    }

    private fun prepareNav(finished: Boolean) {
        runBlocking { session(); item("IMG_1.JPG", 40.0); val id = item("IMG_2.JPG", 300.0); c.trash.moveToTrash(listOf(id)) }
        c.summary = ImportFakes.summary(freeBytes = 3 * GB)
        c.card.value = CardState.Ready(ImportFakes.volume)
        if (finished) c.importState.value = ImportState.Finished(ImportFakes.result(failed = 0, deleteFailed = 0))
    }

    // ---- 흐름 ----

    @Test fun f11_importResultReviewThenHome() { prepareNav(true); start("f11"); tap("결과 보기"); tap("검토 시작"); homeCheck("결과→검토") }

    @Test fun f12_importTrashThenHome() {
        prepareNav(false); start("f12"); tap("가져오기 ·")
        compose.onAllNodes(hasText("앱 휴지통 열기", substring = true)).onFirst().performScrollTo()
        tap("앱 휴지통 열기"); homeCheck("가져오기→휴지통")
    }

    @Test fun f13_tabTrashThenHome() { prepareNav(false); start("f13"); tap("휴지통", last = true); homeCheck("탭으로 휴지통") }

    @Test fun f14_visitedBeforeThenImportReview() {
        prepareNav(true); start("f14"); tap("검토", last = true); tap("홈"); tap("결과 보기"); tap("검토 시작"); homeCheck("검토 방문 뒤 결과→검토")
    }

    @Test fun f15_notificationReviewThenHome() { prepareNav(true); start("f15", AppDestinations.REVIEW); homeCheck("완료 알림→검토") }

    /** 1. 가져오기 결과 → 검토. 흐린 사진 없이 연사만 있을 때 어느 탭이 열리나 */
    @org.junit.Ignore @Test fun f01_importThenReviewOnlyBursts() {
        runBlocking { session(); group(1, 4); group(2, 3) }
        c.card.value = CardState.Ready(ImportFakes.volume)
        c.importState.value = ImportState.Finished(ImportFakes.result(failed = 0, deleteFailed = 0))
        start("f01", AppDestinations.IMPORT)
        tap("검토 시작")
        fact("빈 흐림 탭=${shown("흐린 사진 없음")}, 연사 목록=${shown("연사·비슷한 사진 2그룹")}")
    }

    /** 1-b. 같은 상황에서 홈의 [검토 시작] */
    @org.junit.Ignore @Test fun f02_homeThenReviewOnlyBursts() {
        runBlocking { session(); group(1, 4); group(2, 3) }
        c.card.value = CardState.Ready(ImportFakes.volume)
        c.importState.value = ImportState.Finished(ImportFakes.result(failed = 0, deleteFailed = 0))
        start("f02")
        tap("검토 시작")
        fact("빈 흐림 탭=${shown("흐린 사진 없음")}, 연사 목록=${shown("연사·비슷한 사진 2그룹")}")
    }

    /** 2. 지난번에 영상 탭을 보고 나왔고, 새로 가져온 뒤 [검토 시작 · 흐림 2] */
    @org.junit.Ignore @Test fun f03_reviewKeepsOldTab() {
        runBlocking { session(); item("IMG_1.JPG", 40.0); item("IMG_2.JPG", 60.0); item("MVI_3.MP4", null, dur = 2_000) }
        c.card.value = CardState.Ready(ImportFakes.volume)
        c.importState.value = ImportState.Finished(ImportFakes.result(failed = 0, deleteFailed = 0))
        start("f03")
        tap("검토", last = true)
        tap("영상 1")
        tap("홈")
        tap("결과 보기")
        tap("검토 시작")
        fact("영상 탭이 그대로 열림=${shown("실수 촬영 후보")}")
    }

    /** 3. 그룹에서 남길 사진을 골라 두고 뒤로 → 일괄 삭제 */
    @Test fun f04_groupChoiceLostOnBack() {
        val ids = runBlocking { session(); group(2, 3); group(1, 5) }
        start("f04")
        tap("검토 계속")
        tap("연사 5장")
        compose.onAllNodes(hasContentDescription("IMG_103.JPG 삭제 대상")).onFirst().performScrollTo()
        tapDesc("IMG_103.JPG 삭제 대상")
        fact("체크 해제 뒤 버튼: ${texts().filter { "장 삭제" in it }}")
        tapDesc("뒤로")
        fact("목록 버튼: ${texts().filter { "장 삭제" in it }}")
        tap("연사 5장")
        fact("다시 들어간 뒤 버튼: ${texts().filter { "장 삭제" in it }}")
        tapDesc("뒤로")
        tap("베스트만 남기고")
        fact("남기려던 IMG_103 상태=${state(ids[2])}")
    }

    /** 4. '카드에 남기기'를 고르고 공간이 모자라 휴지통에 다녀온 뒤 시작 */
    @Test fun f05_copyModeLostAfterTrash() {
        runBlocking { session(); val id = item("IMG_1.JPG", 300.0); c.trash.moveToTrash(listOf(id)) }
        c.summary = ImportFakes.summary(freeBytes = 3 * GB)
        c.card.value = CardState.Ready(ImportFakes.volume)
        start("f05")
        tap("가져오기 ·")
        compose.onAllNodes(hasText("카드에 남기기")).onFirst().performScrollTo()
        tap("카드에 남기기")
        compose.onAllNodes(hasText("앱 휴지통 열기", substring = true)).onFirst().performScrollTo()
        tap("앱 휴지통 열기")
        fact("휴지통 화면에 보이는 '비우기' 버튼=${shown("비우기")}")
        tapDesc("더보기")
        tap("휴지통 비우기")
        c.summary = ImportFakes.summary()
        tap("영구 삭제", last = true)
        fact("비운 뒤 가져오기로 돌아가는 버튼=${shown("가져오기")}")
        tap("홈")
        fact("홈 탭을 누른 뒤 홈이 보임=${home()}")
        if (!home()) { tap("홈"); fact("홈 탭을 한 번 더 누른 뒤=${home()}") }
        if (!home()) { back(); fact("뒤로 가기 뒤=${home()}") }
        if (shown("부족")) c.importState.value = ImportState.Ready(c.summary)
        settle()
        tap("가져오기 ·")
        tap("가져오기 시작")
        fact("시작한 방식 moveMode=${c.starts}")
    }

    /** 4-b. '카드에 남기기'를 고르고 뒤로 나갔다 다시 들어와 시작 */
    @org.junit.Ignore @Test fun f06_copyModeLostAfterBack() {
        runBlocking { session() }
        c.card.value = CardState.Ready(ImportFakes.volume)
        start("f06")
        tap("가져오기 ·")
        compose.onAllNodes(hasText("카드에 남기기")).onFirst().performScrollTo()
        tap("카드에 남기기")
        tapDesc("뒤로")
        tap("가져오기 ·")
        tap("가져오기 시작")
        fact("시작한 방식 moveMode=${c.starts}")
    }

    /** 5. 흐림 → 연사(하나씩) → 영상 → 휴지통 비우기까지 전체 정리 */
    @org.junit.Ignore @Test fun f07_fullCleanup() {
        runBlocking {
            session()
            repeat(4) { item("IMG_${it + 1}.JPG", 30.0 + it * 20) }
            group(1, 4); group(2, 3); group(3, 5)
            item("MVI_9.MP4", null, dur = 2_000); item("MVI_8.MP4", null, dur = 60_000)
            repeat(10) { item("IMG_90${it}.JPG", 500.0) }
        }
        start("f07")
        tap("검토 계속")
        tapDesc("IMG_1.JPG 삭제 대상")
        tapDesc("IMG_2.JPG 삭제 대상")
        tap("2장 삭제")
        fact("흐림에서 삭제 뒤 남은 탭 이름=${texts().filter { it.startsWith("흐림 ") }}")
        tap("남은 2장 모두 유지")
        tap("연사 보기")
        val before = taps
        tap("연사 4장"); tap("장 삭제")
        fact("그룹 1개 끝낸 뒤 화면이 목록=${shown("그룹 · 사진")}")
        tap("연사 3장"); tap("장 삭제")
        tap("연사 5장"); tap("장 삭제")
        fact("그룹 3개 정리에 누른 횟수=${taps - before}")
        tap("영상 보기")
        tapDesc("MVI_9.MP4 삭제 대상")
        tap("1개 삭제")
        tap("남은 1개 모두 유지")
        tap("휴지통 열기")
        tapDesc("더보기")
        tap("휴지통 비우기")
        tap("영구 삭제", last = true)
        fact("비운 뒤 화면=${texts()}")
        tap("검토로 이동")
        tap("홈")
        fact("전체 누른 횟수=$taps")
    }

    /** 6. 선명한 한 장짜리만 있을 때: 앱 어디에서 볼 수 있나 */
    @org.junit.Ignore @Test fun f08_sharpPhotosNowhere() {
        runBlocking { session(); repeat(20) { item("IMG_${it + 1}.JPG", 500.0) } }
        start("f08")
        fact("홈=${texts()}")
        tap("검토", last = true)
        fact("검토=${texts()}")
        tap("설정", last = true)
        fact("유지한 사진 다시 검토=${texts().filter { "유지로 정리" in it }}")
    }

    /** 7. 처음 쓰는 사람: 카드 없음, 기록 없음 */
    @org.junit.Ignore @Test fun f09_firstRunNoCard() {
        start("f09")
        tap("검토", last = true)
        tap("휴지통", last = true)
        tap("설정", last = true)
        tap("홈", last = true)
        tap("사진 보정")
    }

    /** 8. 흐림 탭 뷰어로 한 장씩 판단 */
    @org.junit.Ignore @Test fun f10_blurViewer() {
        runBlocking { session(); repeat(3) { item("IMG_${it + 1}.JPG", 30.0 + it * 20) } }
        start("f10")
        tap("검토 계속")
        tapDesc("IMG_1.JPG 크게 보기")
        tap("삭제 대상으로 표시")
        tap("삭제 대상으로 표시")
        tap("삭제 대상으로 표시")
        fact("마지막 장까지 표시한 뒤 뷰어=${texts()}")
    }
}

private class FakeContainer(context: Context) : AppContainer {
    override val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    override val db = AppDatabase.inMemory(context)
    override val settings = SettingsRepository(context)
    override val review = ReviewRepository(db, settings)
    override val update = DisabledUpdateController()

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
