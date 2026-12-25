package com.leepy0.photocull.update

import android.app.Activity
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.leepy0.photocull.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class PlayUpdateControllerTest {
    private val settings = SettingsRepository(ApplicationProvider.getApplicationContext<Context>())
    private val gateway = FakePlayUpdateGateway()
    private var time = 1_791_000_000_000L

    private fun controller() = PlayUpdateController(gateway, CoroutineScope(Dispatchers.Default), settings) { time }

    @Test fun statusBecomesUpdateState() {
        val c = controller()
        assertThat(c.state.value).isEqualTo(UpdateState.Idle)
        gateway.status = PlayUpdateStatus.Available(10203)
        c.refresh()
        assertThat((c.state.value as UpdateState.Available).info.versionName).isEqualTo("1.2.3")
        gateway.emit(PlayUpdateStatus.Downloading(10203))
        assertThat(c.state.value).isInstanceOf(UpdateState.Downloading::class.java)
        gateway.emit(PlayUpdateStatus.Downloaded(10203))
        assertThat(c.state.value).isInstanceOf(UpdateState.ReadyToInstall::class.java)
        gateway.emit(PlayUpdateStatus.None)
        assertThat(c.state.value).isEqualTo(UpdateState.Idle)
    }

    @Test fun sameVersionIsPromptedOncePerDay() = runBlocking<Unit> {
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        val c = controller()
        assertThat(c.shouldPrompt(600)).isTrue()
        c.start(activity, 600) {}
        assertThat(c.shouldPrompt(600)).isFalse()
        settings.settings.first { it.playPromptVersionCode == 600 && it.playPromptAt == time }

        // 앱을 다시 켜도 하루 안에는 묻지 않고, 새 버전은 바로 묻는다
        val restarted = controller()
        assertThat(restarted.shouldPrompt(600)).isFalse()
        assertThat(restarted.shouldPrompt(700)).isTrue()
        time += PlayUpdateController.PROMPT_INTERVAL_MS
        assertThat(restarted.shouldPrompt(600)).isTrue()
    }

    @Test fun failedRestartIsReportedAndStateIsReadAgain() {
        gateway.status = PlayUpdateStatus.Downloaded(600)
        gateway.completeFails = true
        val c = controller()
        c.refresh()
        gateway.status = PlayUpdateStatus.Available(600)
        var failed = false
        c.restart { failed = true }
        assertThat(failed).isTrue()
        assertThat(c.state.value).isInstanceOf(UpdateState.Available::class.java)
    }
}
