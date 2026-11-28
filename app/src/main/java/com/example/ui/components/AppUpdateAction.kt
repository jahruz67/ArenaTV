package com.example.ui.components

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.ui.theme.TvBackground
import com.example.ui.theme.TvFocusRing
import com.example.ui.theme.TvPrimary
import com.example.ui.theme.TvSurface
import com.example.ui.theme.TvTextPrimary
import com.example.updates.AppUpdateViewModel
import com.example.updates.UpdatePhase
import com.example.updates.UpdateUiState

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppUpdateAction(state: UpdateUiState, onClick: () -> Unit) {
    if (!state.visible) return
    val label = when (state.phase) {
        UpdatePhase.AVAILABLE -> "Update"
        UpdatePhase.DOWNLOADING -> state.progress?.let { "Downloading $it%" } ?: "Downloading..."
        UpdatePhase.VERIFYING -> "Checking update..."
        UpdatePhase.READY -> "Install update"
    }
    Surface(
        onClick = onClick,
        enabled = !state.busy,
        modifier = Modifier.testTag("app_update_button"),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(24.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = TvPrimary,
            contentColor = TvTextPrimary,
            focusedContainerColor = TvFocusRing,
            focusedContentColor = TvBackground,
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, TvFocusRing))),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.SystemUpdateAlt, contentDescription = "App update", modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppUpdateInstaller(state: UpdateUiState, viewModel: AppUpdateViewModel) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumed = true
                viewModel.onForeground()
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                resumed = false
            }
        }
        lifecycle.addObserver(observer)
        if (resumed) viewModel.onForeground()
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.promptInstall, state.phase, resumed) {
        if (state.phase != UpdatePhase.READY || !state.promptInstall || !resumed) return@LaunchedEffect
        // Consume before leaving the app so cancelling an OS screen cannot cause a prompt loop.
        viewModel.consumePrompt()
        try {
            if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                viewModel.awaitingPermission()
                try {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                }
            } else {
                context.startActivity(viewModel.installIntent())
            }
        } catch (_: Exception) {
            viewModel.installFailed()
        }
    }

    state.message?.let { message ->
        val focus = remember { FocusRequester() }
        AlertDialog(
            onDismissRequest = viewModel::dismissMessage,
            title = { Text("App update") },
            text = { Text(message) },
            containerColor = TvSurface,
            confirmButton = {
                Button(onClick = { viewModel.dismissMessage(); viewModel.update() }, modifier = Modifier.focusRequester(focus)) {
                    Text(if (state.phase == UpdatePhase.READY) "Install update" else "Retry")
                }
                LaunchedEffect(Unit) { focus.requestFocus() }
            },
            dismissButton = { Button(onClick = viewModel::dismissMessage) { Text("Close") } },
        )
    }
}
