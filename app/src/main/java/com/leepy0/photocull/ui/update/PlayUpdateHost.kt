package com.leepy0.photocull.ui.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leepy0.photocull.R
import com.leepy0.photocull.ui.LocalAppContainer
import com.leepy0.photocull.update.PlayFlowResult
import com.leepy0.photocull.update.PlayUpdateController
import com.leepy0.photocull.update.UpdateControllerImpl
import com.leepy0.photocull.update.UpdateState

/**
 * Google Play 인앱 업데이트 안내(play 빌드). 앱 최상위에 항상 놓인다(AppNavHost).
 * - 앱을 켜거나 돌아올 때마다 확인한다. 새 버전이 있으면 홈에서 Play 안내 창을 저절로 띄운다(같은 버전은 하루 한 번).
 * - 다 받으면 홈에서 재시작을 묻는다. [나중에]를 누르면 다음에 앱을 켤 때 다시 묻고, 그동안 홈의 업데이트 칩으로 할 수 있다.
 * - 사진을 가져오는 중에는 저절로 묻지 않고 재시작도 막는다(재시작하면 가져오기가 끊긴다).
 *
 * [requested] = 홈의 업데이트 칩을 눌렀다. 처리하면 [onRequestHandled].
 */
@Composable
fun PlayUpdateHost(
    controller: PlayUpdateController,
    atHome: Boolean,
    requested: Boolean,
    onRequestHandled: () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val state by controller.state.collectAsStateWithLifecycle()
    val importController = LocalAppContainer.current.importController
    val importState by importController.state.collectAsStateWithLifecycle()
    val importing = remember(importState, importController) { UpdateControllerImpl.isImportBusy(importController) }

    LifecycleResumeEffect(controller) {
        controller.refresh()
        onPauseOrDispose {}
    }

    fun start(versionCode: Int, byUser: Boolean) {
        val host = activity ?: return
        controller.start(host, versionCode) { result ->
            when (result) {
                PlayFlowResult.ACCEPTED -> toast(context, R.string.play_update_downloading)
                PlayFlowResult.DECLINED -> Unit
                // 안내 창을 못 띄웠다: 직접 눌렀으면 Play 스토어의 앱 페이지를 대신 연다
                PlayFlowResult.FAILED -> if (byUser) openPlayStore(context)
            }
        }
    }

    LaunchedEffect(state, atHome, importing) {
        val available = (state as? UpdateState.Available)?.info ?: return@LaunchedEffect
        if (atHome && !importing && controller.shouldPrompt(available.versionCode)) start(available.versionCode, byUser = false)
    }

    var postponed by remember { mutableStateOf(false) }
    var showing by remember { mutableStateOf(false) }
    LaunchedEffect(requested) {
        if (!requested) return@LaunchedEffect
        when (val s = state) {
            is UpdateState.Available -> start(s.info.versionCode, byUser = true)
            is UpdateState.ReadyToInstall -> {
                postponed = false
                showing = true
            }
            else -> Unit
        }
        onRequestHandled()
    }

    // 가져오는 중에 칩을 눌러 열었거나 연 뒤에 가져오기가 시작되면 창은 두고 [재시작]만 끈다
    val ready = state as? UpdateState.ReadyToInstall
    LaunchedEffect(ready, atHome, importing, postponed) {
        showing = ready != null && atHome && !postponed && (showing || !importing)
    }
    if (ready != null && showing) {
        PlayRestartDialog(
            versionName = ready.info.versionName,
            importRunning = importing,
            onRestart = {
                // 누르는 사이 가져오기가 시작됐을 수 있어 한 번 더 본다
                if (!UpdateControllerImpl.isImportBusy(importController)) {
                    postponed = true
                    controller.restart(onFailure = { toast(context, R.string.update_err_install_generic) })
                }
            },
            onLater = { postponed = true },
        )
    }
}

/** 다 받은 업데이트를 지금 적용할지 묻는다 */
@Composable
internal fun PlayRestartDialog(versionName: String, importRunning: Boolean, onRestart: () -> Unit, onLater: () -> Unit) {
    AlertDialog(
        onDismissRequest = onLater,
        icon = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null) },
        title = { Text(stringResource(R.string.play_update_ready_title)) },
        text = {
            Text(stringResource(if (importRunning) R.string.play_update_ready_wait_import else R.string.play_update_ready_body, versionName))
        },
        confirmButton = {
            TextButton(onClick = onRestart, enabled = !importRunning) { Text(stringResource(R.string.play_update_restart)) }
        },
        dismissButton = { TextButton(onClick = onLater) { Text(stringResource(R.string.play_update_later)) } },
    )
}

private fun toast(context: Context, textRes: Int) {
    Toast.makeText(context.applicationContext, textRes, Toast.LENGTH_LONG).show()
}

private fun openPlayStore(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
