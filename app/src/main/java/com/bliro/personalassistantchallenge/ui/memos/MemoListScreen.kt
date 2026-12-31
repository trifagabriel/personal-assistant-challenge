package com.bliro.personalassistantchallenge.ui.memos

import android.Manifest
import android.content.pm.PackageManager
import android.text.format.DateUtils
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bliro.personalassistantchallenge.R
import com.bliro.personalassistantchallenge.domain.Memo
import com.bliro.personalassistantchallenge.domain.MemoState
import com.bliro.personalassistantchallenge.domain.SyncError
import com.bliro.personalassistantchallenge.ui.theme.PersonalAssistantChallengeTheme

/** Connects the ViewModel, the permission request and the lifecycle to the plain screen below. */
@Composable
fun MemoListRoute(viewModel: MemoListViewModel = viewModel(factory = MemoListViewModel.Factory)) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current
    val permissionLauncher = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) viewModel.startRecording() else viewModel.onPermissionDenied()
    }

    LifecycleStartEffect(viewModel) {
        onStopOrDispose {
            // Rotating the screen also stops the activity, but the user has not left.
            if (activity?.isChangingConfigurations != true) viewModel.stopRecording()
        }
    }

    KeepScreenOn(enabled = uiState.isRecording)

    MemoListScreen(
        uiState = uiState,
        onStart = {
            val permission = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            if (permission == PackageManager.PERMISSION_GRANTED) {
                viewModel.startRecording()
            } else {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        onStop = viewModel::stopRecording,
        onRetry = viewModel::retry,
    )
}

/** If the screen timed out while recording, the activity would stop and end the recording early. */
@Composable
private fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
fun MemoListScreen(
    uiState: MemoListUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRetry: (String) -> Unit,
) {
    Scaffold(
        topBar = { if (uiState.isOffline) OfflineBanner() },
        bottomBar = { RecordBar(uiState, onStart, onStop) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.memos_title),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (uiState.memos.isEmpty()) {
                item { Text(stringResource(R.string.memos_empty)) }
            }
            items(uiState.memos, key = Memo::id) { memo ->
                MemoRow(memo, uiState.isOffline, onRetry = { onRetry(memo.id) })
            }
        }
    }
}

@Composable
private fun OfflineBanner() {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            text = stringResource(R.string.offline),
            style = MaterialTheme.typography.bodyMedium,
            // Screen readers announce the banner when it appears.
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun MemoRow(memo: Memo, isOffline: Boolean, onRetry: () -> Unit) {
    val state = memo.state
    val isUnfinished = state !is MemoState.Transcribed && state !is MemoState.Failed
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(memo.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text(DateUtils.formatElapsedTime(memo.durationMillis / 1_000))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Nothing moves while offline, so the row must not look busy.
                if (isUnfinished && !isOffline) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                }
                Text(
                    text = if (isUnfinished && isOffline) {
                        stringResource(R.string.state_waiting_for_internet)
                    } else {
                        state.label()
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state is MemoState.Failed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            if (state is MemoState.Transcribed) Text(state.transcript)
            if (state is MemoState.Failed && state.canRetry) {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
        }
    }
}

@Composable
private fun RecordBar(uiState: MemoListUiState, onStart: () -> Unit, onStop: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        uiState.notice?.let { Text(it.text(), color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = if (uiState.isRecording) onStop else onStart,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
        ) {
            Text(stringResource(if (uiState.isRecording) R.string.record_stop else R.string.record_start))
        }
    }
}

@Composable
private fun MemoState.label(): String = when (this) {
    is MemoState.Recorded -> stringResource(R.string.state_recorded)
    is MemoState.Queued ->
        if (failedAttempts == 0) {
            stringResource(R.string.state_queued)
        } else {
            stringResource(R.string.state_retrying, failedAttempts)
        }
    is MemoState.Uploading -> stringResource(R.string.state_uploading)
    is MemoState.Processing -> stringResource(R.string.state_processing)
    is MemoState.Transcribed -> stringResource(R.string.state_transcribed)
    is MemoState.Failed -> stringResource(R.string.state_failed, error.text())
}

@Composable
private fun SyncError.text(): String = when (this) {
    SyncError.Network -> stringResource(R.string.error_network)
    is SyncError.Http -> stringResource(R.string.error_http, code)
    SyncError.ProcessingFailed -> stringResource(R.string.error_processing)
    SyncError.PollingExhausted -> stringResource(R.string.error_polling)
    SyncError.AudioFileMissing -> stringResource(R.string.error_file_missing)
}

@Composable
private fun Notice.text(): String = stringResource(
    when (this) {
        Notice.PERMISSION_DENIED -> R.string.notice_permission
        Notice.COULD_NOT_START -> R.string.notice_could_not_start
        Notice.NOTHING_RECORDED -> R.string.notice_nothing_recorded
        Notice.COULD_NOT_SAVE -> R.string.notice_could_not_save
    },
)

@Preview(showBackground = true)
@Composable
private fun MemoListPreview() {
    val memo = Memo("1", "Memo 2026-12-31 16:00", "", 0, 65_000)
    PersonalAssistantChallengeTheme {
        MemoListScreen(
            uiState = MemoListUiState(
                memos = listOf(
                    memo.copy(state = MemoState.Processing("r1", 0)),
                    memo.copy(id = "2", state = MemoState.Failed(SyncError.Http(503), 5)),
                    memo.copy(id = "3", state = MemoState.Transcribed("r3", "Hello and welcome.")),
                ),
            ),
            onStart = {},
            onStop = {},
            onRetry = {},
        )
    }
}
