package com.leepy0.photocull.ui.library

import com.google.common.truth.Truth.assertThat
import com.leepy0.photocull.ui.review.CountUnit
import com.leepy0.photocull.ui.review.FakeReviewDataSource
import com.leepy0.photocull.ui.review.ReviewMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun deletesSelectionAndCanUndo() = runTest(dispatcher) {
        val source = FakeReviewDataSource(workScope = CoroutineScope(SupervisorJob() + dispatcher))
        val messages = mutableListOf<ReviewMessage>()
        val vm = LibraryViewModel(source) { messages += it }
        backgroundScope.launch { vm.state.collect {} }
        val total = vm.state.value.items.size
        vm.toggle(1)
        vm.toggle(51)
        assertThat(vm.state.value.selectedUnit).isEqualTo(CountUnit.PHOTO)

        vm.deleteSelected()
        advanceUntilIdle()
        assertThat(source.trashCalls.single().first).containsExactly(1L, 51L)
        assertThat(vm.state.value.items).hasSize(total - 2)
        assertThat(vm.state.value.selection).isEmpty()

        vm.undo(messages.single())
        advanceUntilIdle()
        assertThat(vm.state.value.items).hasSize(total)
    }

    @Test fun failureKeepsSelection() = runTest(dispatcher) {
        val source = FakeReviewDataSource(workScope = CoroutineScope(SupervisorJob() + dispatcher)).apply { failTrash = true }
        val messages = mutableListOf<ReviewMessage>()
        val vm = LibraryViewModel(source) { messages += it }
        backgroundScope.launch { vm.state.collect {} }
        vm.toggle(51)
        assertThat(vm.state.value.selectedUnit).isEqualTo(CountUnit.VIDEO)
        vm.deleteSelected()
        advanceUntilIdle()
        assertThat(messages).containsExactly(ReviewMessage.ActionFailed)
        assertThat(vm.state.value.selection).containsExactly(51L)
        assertThat(vm.state.value.busy).isFalse()
    }
}
