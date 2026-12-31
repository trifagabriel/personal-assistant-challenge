package com.bliro.personalassistantchallenge.ui.memos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bliro.personalassistantchallenge.MemoApp
import com.bliro.personalassistantchallenge.domain.Memo
import com.bliro.personalassistantchallenge.domain.MemoEvent
import com.bliro.personalassistantchallenge.domain.MemoRecorder
import com.bliro.personalassistantchallenge.domain.MemoRepository
import com.bliro.personalassistantchallenge.domain.SyncScheduler
import com.bliro.personalassistantchallenge.domain.TransitionResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MemoListUiState(
    val memos: List<Memo> = emptyList(),
    val isRecording: Boolean = false,
    val notice: Notice? = null,
)

/** Shown until the next recording starts. Part of the state, so it cannot get lost like an event. */
enum class Notice { PERMISSION_DENIED, COULD_NOT_START, NOTHING_RECORDED }

class MemoListViewModel(
    private val repository: MemoRepository,
    private val memoRecorder: MemoRecorder,
    private val syncScheduler: SyncScheduler,
) : ViewModel() {

    private data class RecordingState(val isRecording: Boolean = false, val notice: Notice? = null)

    private val recording = MutableStateFlow(RecordingState())
    private var startJob: Job? = null

    val uiState: StateFlow<MemoListUiState> =
        combine(repository.observeAll(), recording) { memos, recording ->
            MemoListUiState(memos, recording.isRecording, recording.notice)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MemoListUiState())

    fun startRecording() {
        if (recording.value.isRecording) return
        recording.value = RecordingState(isRecording = true)
        startJob = viewModelScope.launch {
            if (!memoRecorder.start()) {
                recording.value = RecordingState(notice = Notice.COULD_NOT_START)
            }
        }
    }

    /** Also called when the user leaves the app, because Android mutes the microphone in the background. */
    fun stopRecording() {
        if (!recording.value.isRecording) return
        recording.value = RecordingState()
        viewModelScope.launch {
            // A very fast stop must not overtake the start.
            startJob?.join()
            if (!memoRecorder.stopAndSave()) {
                recording.update { it.copy(notice = it.notice ?: Notice.NOTHING_RECORDED) }
            }
        }
    }

    fun onPermissionDenied() {
        recording.value = RecordingState(notice = Notice.PERMISSION_DENIED)
    }

    fun retry(memoId: String) {
        viewModelScope.launch {
            val result = repository.apply(memoId, MemoEvent.UserRetry)
            if (result is TransitionResult.Applied) syncScheduler.schedule(memoId)
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val container = (checkNotNull(this[APPLICATION_KEY]) as MemoApp).container
                MemoListViewModel(
                    repository = container.repository,
                    memoRecorder = container.memoRecorder,
                    syncScheduler = container.syncScheduler,
                )
            }
        }
    }
}
