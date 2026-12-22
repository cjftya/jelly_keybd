package com.core.jellykeybd.settings

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.core.jellykeybd.ime.SuggestionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Retains progress on rotation and prevents concurrent backup, restore and reset. */
class LearningBackupViewModel(application: Application) : AndroidViewModel(application) {
    data class State(val progress: String? = null, val message: String? = null)
    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()
    private val repository = SuggestionRepository.get(application)

    fun backup(uri: Uri) = run("학습 데이터 백업 중…", "학습 데이터를 백업했어요.",
        "백업하지 못했어요. 저장 공간과 파일 접근 권한을 확인해 주세요.") {
        repository.backupPersonal(uri)
    }

    fun restore(uri: Uri) = run("학습 데이터 복원 중…", "학습 데이터를 복원했어요.",
        "복원하지 못했어요. 백업 파일을 확인해 주세요.") {
        repository.restorePersonal(uri)
    }

    fun reset() = run("학습 데이터 초기화 중…", "개인화 사전을 초기화했어요.",
        "초기화하지 못했어요. 다시 시도해 주세요.") { repository.clearPersonal() }

    private fun run(progress: String, success: String, failure: String, action: () -> Unit) {
        if (_state.value.progress != null) return
        _state.value = State(progress = progress)
        viewModelScope.launch {
            val message = try {
                withContext(Dispatchers.IO) { action() }
                success
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failure
            }
            _state.value = State(message = message)
        }
    }
}
