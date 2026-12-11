package studio.vas1z.chesscoach

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import studio.vas1z.chesscoach.core.Color
import studio.vas1z.chesscoach.core.Kind
import studio.vas1z.chesscoach.core.Piece
import studio.vas1z.chesscoach.core.Position

@Composable
fun SettingsPage(settings: Settings, vm: ChessViewModel, palette: () -> Unit, pieces: () -> Unit, about: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf("") }
    var importUri by remember { mutableStateOf<Uri?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(vm::export)
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        importUri = uri
        if (uri != null) confirm = "import"
    }
    ScreenColumn {
        Panel {
            SectionTitle("Внешний вид")
            TextButton(palette) { Text("Цвета и тема · ${settings.palette.label}") }
            TextButton(pieces) { Text("Фигуры · ${settings.pieces.label}") }
            if (vm.limitedDevice || settings.mode == AnalysisMode.ECO) Text("Анимация фигур отключена в экономичном режиме.")
            else ToggleRow("Анимация фигур", settings.animate) { vm.updateSettings(settings.copy(animate = it)) }
            ToggleRow("Тактильная обратная связь", settings.haptic) { vm.updateSettings(settings.copy(haptic = it)) }
        }
        Panel {
            SectionTitle("Режим анализа")
            if (vm.limitedDevice) Text("Тренировка использует ускоренный анализ. Выбранный режим влияет на глубину разбора партии.")
            AnalysisMode.entries.forEach { option ->
                RadioRow(option.label, option == settings.mode) { vm.updateSettings(settings.copy(mode = option)) }
            }
        }
        Panel {
            SectionTitle("Прогресс")
            TextButton({ export.launch("ChessCoach-прогресс.json") }) { Text("Экспортировать прогресс") }
            TextButton({ import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                Text("Импортировать прогресс")
            }
            TextButton({ confirm = "calibration" }) { Text("Повторить калибровку") }
            TextButton({ confirm = "reset" }) { Text("Сбросить прогресс") }
        }
        TextButton(about) { Text("О приложении и лицензиях") }
    }
    when (confirm) {
        "reset" -> ConfirmDialog("Сбросить прогресс?", "Партии, уроки и внутренний рейтинг будут удалены.", { confirm = "" }) {
            confirm = ""; vm.reset()
        }
        "calibration" -> ConfirmDialog("Начать калибровку заново?", "Для новой оценки нужно сыграть три партии.", { confirm = "" }) {
            confirm = ""; vm.resetCalibration()
        }
        "import" -> ConfirmDialog("Восстановить прогресс?", "Архив заменит текущий прогресс ChessCoach.", { confirm = "" }) {
            confirm = ""; importUri?.let(vm::import); importUri = null
        }
    }
}

@Composable
private fun ToggleRow(title: String, enabled: Boolean, toggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(checked = enabled, onCheckedChange = toggle)
    }
}

@Composable
private fun RadioRow(title: String, selected: Boolean, select: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.RadioButton, onClick = select),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RadioButton(selected = selected, onClick = null)
        Text(title)
    }
}

@Composable
fun ColorsPage(settings: Settings, update: (Settings) -> Unit) {
    ScreenColumn {
        Panel {
            SectionTitle("Тема")
            ThemeMode.entries.forEach { option ->
                RadioRow(option.label, option == settings.theme) { update(settings.copy(theme = option)) }
            }
        }
        Panel {
            SectionTitle("Палитра")
            Palette.entries.forEach { option ->
                RadioRow(option.label, option == settings.palette) { update(settings.copy(palette = option)) }
            }
        }
        val position = remember { Position.fromFen() }
        Chessboard(position, settings, Modifier.fillMaxWidth())
    }
}

@Composable
fun PiecesPage(settings: Settings, update: (Settings) -> Unit) {
    ScreenColumn {
        PieceSet.entries.forEach { set ->
            ElevatedCard(onClick = { update(settings.copy(pieces = set)) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RadioRow(set.label, settings.pieces == set) { update(settings.copy(pieces = set)) }
                    Color.entries.forEach { color ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Kind.entries.forEach { kind ->
                                PieceIcon(Piece(color, kind), set, Modifier.weight(1f).aspectRatio(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AboutPage() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var licenseAsset by rememberSaveable { mutableStateOf<String?>(null) }
    ScreenColumn {
        Headline("ChessCoach", "Vas1z Studio · версия 1.0.1")
        Panel {
            SectionTitle("Конфиденциальность")
            Text("Регистрация не требуется. Партии, рейтинг, результаты уроков и настройки хранятся на устройстве.")
            Text("Экспорт и импорт используют системный выбор файла. Место хранения выбираешь ты.")
        }
        Panel {
            SectionTitle("Лицензии")
            Text("Stockfish 19 и сеть NNUE распространяются по GNU GPL версии 3. Kotlin, AndroidX, Compose, Material 3, Room, DataStore и Coroutines — Apache 2.0.")
            Text("Шахматные фигуры, иконка и уроки подготовлены для ChessCoach.")
            TextButton({ licenseAsset = "GPL-3.0.txt" }) { Text("Читать GNU GPLv3") }
            TextButton({ licenseAsset = "Apache-2.0.txt" }) { Text("Читать Apache License 2.0") }
            TextButton({ licenseAsset = "THIRD_PARTY_NOTICES.md" }) { Text("Уведомления об авторских правах") }
        }
    }
    licenseAsset?.let { asset ->
        val license = remember(asset) { context.assets.open(asset).bufferedReader().use { it.readText() } }
        AlertDialog(onDismissRequest = { licenseAsset = null }, title = { Text("Сторонние лицензии") },
            text = { Text(license, Modifier.heightIn(max = 420.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) },
            confirmButton = { TextButton({ licenseAsset = null }) { Text("Закрыть") } })
    }
}
