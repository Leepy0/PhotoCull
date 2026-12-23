package com.leepy0.photocull.ui.enhance

import com.leepy0.photocull.enhance.SavedPhoto
import androidx.lifecycle.ViewModelStore
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.leepy0.photocull.enhance.EnhanceException
import com.leepy0.photocull.enhance.EnhanceFailure
import com.leepy0.photocull.enhance.EnhancePhoto
import com.leepy0.photocull.enhance.PhotoEnhancer
import com.leepy0.photocull.enhance.PhotoPreset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class EnhanceViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val uri = Uri.parse("content://photos/1")

    private class FakeEnhancer : PhotoEnhancer {
        var openFailure: EnhanceFailure? = null
        var previewFailure: EnhanceFailure? = null
        var saveFailure: EnhanceFailure? = null
        var saveGate: CompletableDeferred<Unit>? = null
        val previews = mutableListOf<PhotoPreset>()
        val saves = mutableListOf<Pair<PhotoPreset, Float>>()
        private fun bitmap() = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)

        override suspend fun open(uri: Uri): EnhancePhoto {
            openFailure?.let { throw EnhanceException(it) }
            return EnhancePhoto(uri, "IMG_0001.JPG", bitmap(), emptyMap())
        }

        override suspend fun preview(photo: EnhancePhoto, preset: PhotoPreset): Bitmap {
            previews += preset
            previewFailure?.let { throw EnhanceException(it) }
            return bitmap()
        }

        override suspend fun save(photo: EnhancePhoto, preset: PhotoPreset, strength: Float): SavedPhoto {
            saves += preset to strength
            saveGate?.await()
            saveFailure?.let { throw EnhanceException(it) }
            return saved
        }
    }

    private val enhancer = FakeEnhancer()
    private val finishedAway = mutableListOf<EnhanceMessage>()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = EnhanceViewModel(enhancer, backgroundScope) { finishedAway += it }

    @Test fun open_showsPhotoWithDefaultPreset() = runTest(dispatcher) {
        val vm = viewModel()
        assertThat(vm.state.value.canSave).isFalse()
        vm.open(uri)
        assertThat(vm.state.value.phase).isInstanceOf(EnhancePhase.Ready::class.java)
        assertThat(vm.state.value.edited).isNotNull()
        assertThat(enhancer.previews).containsExactly(PhotoPreset.AUTO)
    }

    @Test fun openFailure_isShown_andAnotherPhotoRecovers() = runTest(dispatcher) {
        val vm = viewModel()
        enhancer.openFailure = EnhanceFailure.NOT_JPEG
        vm.open(uri)
        assertThat(vm.state.value.phase).isEqualTo(EnhancePhase.Failed(EnhanceFailure.NOT_JPEG))
        enhancer.openFailure = null
        vm.open(uri)
        assertThat(vm.state.value.phase).isInstanceOf(EnhancePhase.Ready::class.java)
    }

    @Test fun previewsAreCachedPerPhoto() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(uri)
        vm.selectPreset(PhotoPreset.PRO)
        vm.selectPreset(PhotoPreset.AUTO)
        assertThat(enhancer.previews).containsExactly(PhotoPreset.AUTO, PhotoPreset.PRO).inOrder()
        vm.open(uri)
        assertThat(enhancer.previews).hasSize(3)
    }

    @Test fun save_usesPresetAndStrength_once() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(uri)
        vm.selectPreset(PhotoPreset.VINTAGE_FILM)
        vm.setStrength(60)
        enhancer.saveGate = CompletableDeferred()
        vm.save()
        assertThat(vm.state.value.saving).isTrue()
        vm.save()
        assertThat(enhancer.saves).containsExactly(PhotoPreset.VINTAGE_FILM to .6f)
        enhancer.saveGate?.complete(Unit)
        assertThat(vm.messages.first()).isEqualTo(EnhanceMessage.Saved(saved))
        assertThat(vm.state.value.saving).isFalse()
    }

    @Test fun previewFailure_isShownInPlace_andCanRetry() = runTest(dispatcher) {
        val vm = viewModel()
        enhancer.previewFailure = EnhanceFailure.TOO_LARGE
        vm.open(uri)
        assertThat(vm.state.value.previewFailed).isTrue()
        assertThat(vm.state.value.edited).isNull()
        enhancer.previewFailure = null
        vm.selectPreset(vm.state.value.preset)
        assertThat(vm.state.value.previewFailed).isFalse()
        assertThat(vm.state.value.edited).isNotNull()
    }

    @Test fun saveFinishedAfterLeaving_isReportedAway() = runTest(dispatcher) {
        val vm = viewModel()
        val store = ViewModelStore().apply { put("enhance", vm) }
        vm.open(uri)
        enhancer.saveGate = CompletableDeferred()
        vm.save()
        store.clear()
        assertThat(finishedAway).isEmpty()
        enhancer.saveGate?.complete(Unit)
        assertThat(finishedAway).containsExactly(EnhanceMessage.Saved(saved))
    }

    @Test fun zeroStrength_cannotSave() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(uri)
        vm.setStrength(0)
        vm.save()
        assertThat(enhancer.saves).isEmpty()
    }

    @Test fun saveFailure_isReported_andCanRetry() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(uri)
        enhancer.saveFailure = EnhanceFailure.NOT_SAVED
        vm.save()
        assertThat(vm.messages.first()).isEqualTo(EnhanceMessage.SaveFailed(EnhanceFailure.NOT_SAVED))
        assertThat(vm.state.value.canSave).isTrue()
    }

    @Test fun comparing_endsWhenEditing() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(uri)
        vm.setShowOriginal(true)
        assertThat(vm.state.value.showOriginal).isTrue()
        vm.setStrength(40)
        assertThat(vm.state.value.showOriginal).isFalse()
    }
}

private val saved = SavedPhoto("IMG_0001_edit.jpg", Uri.parse("content://media/external/images/media/7"))
