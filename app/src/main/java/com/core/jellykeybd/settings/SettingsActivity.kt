package com.core.jellykeybd.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.core.jellykeybd.ime.ScreenshotClips
import androidx.lifecycle.ViewModelProvider
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.saveable.rememberSaveable
import com.core.jellykeybd.BuildConfig
import com.core.jellykeybd.data.KeyboardPreferences
import com.core.jellykeybd.data.KeyboardTheme
import com.core.jellykeybd.data.KoreanLayout
import com.core.jellykeybd.data.PreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .42f)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val repository = PreferencesRepository(this)
        val learningBackup = ViewModelProvider(this)[LearningBackupViewModel::class.java]
        setContent {
            val preferences by repository.values.collectAsState(KeyboardPreferences())
            val scope = rememberCoroutineScope()
            val screenshotPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                scope.launch { repository.screenshotClips(ScreenshotClips.hasFullAccess(this@SettingsActivity)) }
            }
            var sample by remember { mutableStateOf("") }
            var license by remember { mutableStateOf<String?>(null) }
            var resetPersonal by remember { mutableStateOf(false) }
            var restorePersonal by rememberSaveable { mutableStateOf(false) }
            val backupState by learningBackup.state.collectAsState()
            val createBackup = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/octet-stream")
            ) { uri -> uri?.let(learningBackup::backup) }
            val openBackup = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri -> uri?.let(learningBackup::restore) }
            var fontScale by remember(preferences.fontScale) { mutableFloatStateOf(preferences.fontScale) }
            var interval by remember(preferences.tapInterval) { mutableFloatStateOf(preferences.tapInterval.toFloat()) }
            val dark = preferences.theme == KeyboardTheme.DARK ||
                (preferences.theme == KeyboardTheme.SYSTEM && isSystemInDarkTheme())
            val colors = if (dark) darkColorScheme(primary = Color(0xffdac8ff))
            else lightColorScheme(primary = Color(0xff51378b))
            MaterialTheme(colorScheme = colors) {
                Surface {
                    Column(
                        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing)
                            .verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Jelly Keyboard", style = MaterialTheme.typography.headlineMedium)
                        Button(onClick = { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }) {
                            Text("시스템에서 키보드 활성화")
                        }
                        OutlinedButton(onClick = { getSystemService(InputMethodManager::class.java).showInputMethodPicker() }) {
                            Text("사용할 키보드 선택")
                        }
                        OutlinedTextField(sample, { sample = it }, Modifier.fillMaxWidth(), label = { Text("입력 테스트") })
                        SettingsGroup("자판과 추천어") {
                            Text("한글 자판", style = MaterialTheme.typography.titleMedium)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                KoreanLayout.entries.forEach { layout ->
                                    FilterChip(
                                        selected = preferences.koreanLayout == layout,
                                        onClick = { scope.launch { repository.koreanLayout(layout) } },
                                        label = { Text(layout.label) }
                                    )
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("추천어 표시")
                                Switch(preferences.showSuggestions, { scope.launch { repository.suggestions(it) } })
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("개인화 학습", Modifier.weight(1f))
                                Switch(preferences.learnSuggestions, { scope.launch { repository.learning(it) } },
                                    enabled = preferences.showSuggestions)
                            }
                            Text("확정한 단어와 선택한 추천어를 기기에만 저장해요. 민감한 입력란은 학습하지 않아요.",
                                style = MaterialTheme.typography.bodySmall)
                            Text("학습 데이터 관리", style = MaterialTheme.typography.titleMedium)
                            Text("백업 파일에는 학습한 단어가 포함되며 암호화되지 않아요. 안전한 곳에 보관해 주세요.",
                                style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    enabled = backupState.progress == null,
                                    onClick = { createBackup.launch("JellyKeyboard.jkbbackup") }
                                ) { Text("백업") }
                                OutlinedButton(
                                    enabled = backupState.progress == null,
                                    onClick = { restorePersonal = true }
                                ) { Text("복원") }
                            }
                            TextButton(enabled = backupState.progress == null,
                                onClick = { resetPersonal = true }) { Text("개인화 사전 초기화") }
                            backupState.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        }
                        SettingsGroup("클립보드") {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("스크린샷 자동 추가", Modifier.weight(1f))
                                Switch(preferences.screenshotClipsSince > 0L, { enabled ->
                                    if (!enabled) scope.launch { repository.screenshotClips(false) }
                                    else if (ScreenshotClips.hasFullAccess(this@SettingsActivity)) {
                                        scope.launch { repository.screenshotClips(true) }
                                    } else screenshotPermission.launch(ScreenshotClips.permissions())
                                })
                            }
                            Text("새 스크린샷만 클립보드에 추가해요. 자동 감지에는 전체 사진 접근 권한이 필요하며, 일반 사진은 가져오지 않아요.",
                                style = MaterialTheme.typography.bodySmall)
                            if (preferences.screenshotClipsSince > 0L && !ScreenshotClips.hasFullAccess(this@SettingsActivity)) {
                                TextButton(onClick = { screenshotPermission.launch(ScreenshotClips.permissions()) }) { Text("사진 접근 권한 허용") }
                            }
                        }
                        SettingsGroup("화면") {
                            Text("테마", style = MaterialTheme.typography.titleMedium)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                KeyboardTheme.entries.forEach { theme ->
                                    FilterChip(preferences.theme == theme, { scope.launch { repository.theme(theme) } },
                                        label = { Text(theme.label) })
                                }
                            }
                            Text("키 글자 크기 ${(fontScale * 100).roundToInt()}%")
                            Slider(fontScale, { fontScale = it }, valueRange = .8f..1.3f, steps = 4,
                                onValueChangeFinished = { scope.launch { repository.font(fontScale) } })
                        }
                        SettingsGroup("입력 동작") {
                            Text("키 입력 햅틱")
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("끄기", "기본", "강하게").forEachIndexed { index, label ->
                                    FilterChip(preferences.haptics == index, { scope.launch { repository.haptics(index) } },
                                        label = { Text(label) })
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("삭제 키를 길게 눌러 연속 삭제", Modifier.weight(1f))
                                Switch(preferences.repeatDelete, { scope.launch { repository.repeat(it) } })
                            }
                            Text("천지인 연속 입력 간격 ${interval.roundToInt()}ms")
                            Slider(interval, { interval = it }, valueRange = 300f..1200f, steps = 17,
                                onValueChangeFinished = { scope.launch { repository.interval(interval.roundToInt()) } })
                        }
                        OutlinedButton(onClick = { scope.launch { repository.resetPlacements() } }) {
                            Text("모든 화면의 키보드 크기 초기화")
                        }
                        TextButton(onClick = {
                            scope.launch {
                                license = withContext(Dispatchers.IO) {
                                    listOf("apache-2.0.txt", "suggestions/NOTICE.txt", "suggestions/ko-README.txt", "suggestions/en-README.txt").joinToString("\n\n") { path ->
                                        assets.open(path).bufferedReader().use { it.readText() }
                                    }
                                }
                            }
                        }) { Text("오픈소스 라이선스") }
                        Text("버전 ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (resetPersonal) {
                    AlertDialog(onDismissRequest = { resetPersonal = false },
                        title = { Text("개인화 사전 초기화") },
                        text = { Text("학습한 모든 단어를 삭제해요. 기본 사전과 클립보드는 유지돼요.") },
                        confirmButton = { TextButton(onClick = {
                            resetPersonal = false
                            learningBackup.reset()
                        }) { Text("초기화") } },
                        dismissButton = { TextButton(onClick = { resetPersonal = false }) { Text("취소") } })
                }
                if (restorePersonal) {
                    AlertDialog(
                        onDismissRequest = { restorePersonal = false },
                        title = { Text("학습 데이터 복원") },
                        text = { Text("기존 학습 데이터가 백업 파일의 데이터로 교체돼요. 기본 사전과 클립보드는 유지돼요.") },
                        confirmButton = { TextButton(onClick = {
                            restorePersonal = false
                            openBackup.launch(arrayOf("*/*"))
                        }) { Text("파일 선택") } },
                        dismissButton = { TextButton(onClick = { restorePersonal = false }) { Text("취소") } }
                    )
                }
                backupState.progress?.let { message ->
                    Dialog(
                        onDismissRequest = {},
                        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
                    ) {
                        Surface(shape = MaterialTheme.shapes.large) {
                            Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator()
                                Text(message, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
                license?.let { text ->
                    AlertDialog(
                        onDismissRequest = { license = null },
                        title = { Text("오픈소스 라이선스") },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                Text("AndroidX (Compose, DataStore, Activity, Core, CustomView)\nKotlin 및 kotlinx.coroutines\n\n$text")
                            }
                        },
                        confirmButton = { TextButton(onClick = { license = null }) { Text("닫기") } }
                    )
                }
            }
        }
    }
}

