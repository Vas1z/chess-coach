package studio.vas1z.chesscoach

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import studio.vas1z.chesscoach.core.Curriculum

class MainActivity : ComponentActivity() {
    private val vm: ChessViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ChessCoach(vm) }
    }

    override fun onStart() { super.onStart(); vm.foreground(true) }
    override fun onStop() { vm.foreground(false); super.onStop() }
}

@Composable
fun ChessTheme(settings: Settings, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = when (settings.theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val palette = when (settings.palette) {
        Palette.BLUE -> listOf(0xFF315D76, 0xFFCBE8FC, 0xFFABCCE2, 0xFFEEF6FC, 0xFF101D27)
        Palette.LAVENDER -> listOf(0xFF655486, 0xFFE9DDF7, 0xFFD3BFF4, 0xFFF9F3FE, 0xFF211A2D)
        Palette.SAND -> listOf(0xFF755735, 0xFFF0E0CC, 0xFFE8C99D, 0xFFFBF4E9, 0xFF261C10)
        Palette.MONO -> listOf(0xFF484E4B, 0xFFE1E5E3, 0xFFBCC7C1, 0xFFF4F6F5, 0xFF181C1A)
        else -> listOf(0xFF3D644D, 0xFFDCEBDD, 0xFFADD2B2, 0xFFF5F8F1, 0xFF141E17)
    }.map { Color(it) }
    val (primary, soft, accent, surface, charcoal) = palette
    val colors = when {
        settings.palette == Palette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(primary = accent, onPrimary = charcoal, primaryContainer = primary,
            onPrimaryContainer = soft, secondary = soft, onSecondary = charcoal, secondaryContainer = primary,
            onSecondaryContainer = soft, tertiary = Color(0xFFE5C584), onTertiary = charcoal,
            tertiaryContainer = Color(0xFF55472E), onTertiaryContainer = Color(0xFFFCE4B6), background = charcoal,
            surface = charcoal, onSurface = surface, surfaceContainer = Color(0xFF253128), surfaceContainerHigh = Color(0xFF2C3B30))
        else -> lightColorScheme(primary = primary, onPrimary = Color.White, primaryContainer = soft,
            onPrimaryContainer = charcoal, secondary = primary, onSecondary = Color.White, secondaryContainer = soft,
            onSecondaryContainer = charcoal, tertiary = Color(0xFF786136), onTertiary = Color.White,
            tertiaryContainer = Color(0xFFF2DFB2), onTertiaryContainer = Color(0xFF3D2D13), surface = surface,
            background = surface, onSurface = charcoal, surfaceContainer = Color(0xFFEAF0E8), surfaceContainerHigh = soft)
    }
    MaterialTheme(colorScheme = colors, content = content)
}

private data class Tab(val path: String, val label: String)
private val tabs = listOf(Tab("home", "Главная"), Tab("learn", "Обучение"), Tab("progress", "Прогресс"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChessCoach(vm: ChessViewModel) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val matches by vm.matches.collectAsStateWithLifecycle()
    val solved by vm.solved.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val reduceMotion = vm.limitedDevice || settings.mode == AnalysisMode.ECO
    val boardSettings = remember(settings, reduceMotion) { if (reduceMotion) settings.copy(animate = false) else settings }
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: "home"
    val activeProfile = profile
    val focusedMatch = entry?.arguments?.getString("id")?.takeIf {
        route in listOf("play/{id}", "review/{id}", "result/{id}")
    }
    LaunchedEffect(focusedMatch) {
        if (focusedMatch != null) vm.open(focusedMatch) else session.match?.let { vm.leave(it.id) }
    }

    ChessTheme(settings) {
        val snack = remember { SnackbarHostState() }
        LaunchedEffect(message) {
            message?.let { snack.showSnackbar(it); vm.clearMessage() }
        }
        val title = when (route) {
            "home" -> "ChessCoach"
            "learn" -> "Шахматные фишки"
            "progress" -> "Прогресс"
            "play/{id}" -> if (session.match?.calibration == true) "Калибровка" else "Тренировка"
            "result/{id}" -> "Результат партии"
            "review/{id}" -> "Разбор партии"
            "lesson/{id}" -> "Урок"
            "calibration" -> "Определение рейтинга"
            "calibration-result" -> "Результаты калибровки"
            "recommendations" -> "Персональные уроки"
            "history" -> "История партий"
            "settings" -> "Настройки"
            "palette" -> "Цвета и тема"
            "pieces" -> "Шахматные фигуры"
            "about" -> "О приложении"
            else -> "ChessCoach"
        }
        val tab = tabs.any { it.path == route }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title, maxLines = 1) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                    navigationIcon = {
                        if (!tab) IconButton(onClick = { nav.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад")
                        }
                    },
                    actions = {
                        if (tab) IconButton(onClick = { nav.navigate("settings") }) {
                            Icon(Icons.Default.Settings, "Настройки")
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snack) },
            bottomBar = {
                if (tab && activeProfile?.introduced == true) NavigationBar {
                    tabs.forEachIndexed { index, item ->
                        NavigationBarItem(selected = route == item.path, onClick = {
                            nav.navigate(item.path) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }, label = { Text(item.label) }, icon = {
                            Icon(listOf(Icons.Default.Home, Icons.Default.Info, Icons.Default.Star)[index], null)
                        })
                    }
                }
            },
        ) { padding ->
            NavHost(nav, "home", Modifier.padding(padding),
                enterTransition = { if (reduceMotion) EnterTransition.None else androidx.compose.animation.fadeIn() },
                exitTransition = { if (reduceMotion) ExitTransition.None else androidx.compose.animation.fadeOut() },
            ) {
                composable("home") {
                    if (activeProfile == null) LoadingPage()
                    else if (!activeProfile.introduced) IntroPage(
                        start = { vm.introduce(); nav.navigate("calibration") }, skip = vm::introduce)
                    else HomePage(activeProfile, matches, settings, train = { vm.begin(false) { nav.navigate("play/$it") } },
                        calibration = { nav.navigate("calibration") }, lessons = { nav.navigate("learn") },
                        recommendations = { nav.navigate("recommendations") }, resume = { nav.navigate("play/$it") })
                }
                composable("learn") { LessonsPage(solved) { nav.navigate("lesson/$it") } }
                composable("progress") {
                    val rows by vm.analyses.collectAsStateWithLifecycle()
                    val attempts by vm.attempts.collectAsStateWithLifecycle()
                    val hints by vm.hints.collectAsStateWithLifecycle()
                    activeProfile?.let { p ->
                        ProgressPage(p, matches, rows, attempts, hints, solved,
                            history = { nav.navigate("history") }, recommendations = { nav.navigate("recommendations") })
                    }
                }
                composable("calibration") {
                    activeProfile?.let { p ->
                        CalibrationPage(p, start = { vm.begin(true) { nav.navigate("play/$it") } },
                            result = { nav.navigate("calibration-result") })
                    }
                }
                composable("calibration-result") {
                    val rows by vm.analyses.collectAsStateWithLifecycle()
                    activeProfile?.let { p ->
                        CalibrationResultPage(p, matches, rows) { nav.navigate("recommendations") }
                    }
                }
                composable("play/{id}") { back ->
                    val id = back.arguments?.getString("id").orEmpty()
                    Box {
                        val match = session.match?.takeIf { it.id == id }
                        if (match == null) LoadingPage()
                        else GamePage(match, session, boardSettings, activeProfile ?: Profile(), vm, result = {
                            nav.navigate("result/$id") { popUpTo("play/{id}") { inclusive = true } }
                        })
                    }
                }
                composable("result/{id}") { back ->
                    val id = back.arguments?.getString("id").orEmpty()
                    Box {
                        val match = session.match?.takeIf { it.id == id }
                        if (match == null) LoadingPage() else ResultPage(match, session, vm::retry,
                            review = { nav.navigate("review/$id") },
                            next = {
                                if (match.calibration) {
                                    nav.navigate(if ((activeProfile?.calibration ?: 0) >= 3) "calibration-result" else "calibration") {
                                        popUpTo("home")
                                    }
                                } else nav.popBackStack("home", inclusive = false)
                            })
                    }
                }
                composable("review/{id}") { back ->
                    val id = back.arguments?.getString("id").orEmpty()
                    Box {
                        session.match?.takeIf { it.id == id }?.let { ReviewPage(it, session, boardSettings, vm::retry) } ?: LoadingPage()
                    }
                }
                composable("lesson/{id}") { back ->
                    val id = back.arguments?.getString("id")
                    Curriculum.lessons.firstOrNull { it.id == id }?.let { LessonPage(it, boardSettings, solved, vm::taskSolved) }
                }
                composable("recommendations") {
                    val rows by vm.analyses.collectAsStateWithLifecycle()
                    val attempts by vm.attempts.collectAsStateWithLifecycle()
                    RecommendationsPage(matches, rows, attempts, solved) { nav.navigate("lesson/$it") }
                }
                composable("history") {
                    HistoryPage(matches, open = { id, complete ->
                        nav.navigate(if (complete) "review/$id" else "play/$id")
                    })
                }
                composable("settings") {
                    SettingsPage(settings, vm, palette = { nav.navigate("palette") }, pieces = { nav.navigate("pieces") },
                        about = { nav.navigate("about") })
                }
                composable("palette") { ColorsPage(settings, vm::updateSettings) }
                composable("pieces") { PiecesPage(settings, vm::updateSettings) }
                composable("about") { AboutPage() }
            }
        }
    }
}
