package studio.vas1z.chesscoach

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AppJourneyTest {
    @get:Rule val device = createAndroidComposeRule<MainActivity>()

    @Test fun trainingReviewAndLesson() {
        device.waitUntil(30_000) { visible("Отложить калибровку") || visible("Начать тренировку") }
        if (visible("Отложить калибровку")) {
            shot("01-onboarding")
            device.onNodeWithText("Отложить калибровку").performScrollTo().performClick()
        }
        device.waitUntil(30_000) { visible("Начать тренировку") }
        shot("02-home")
        device.onNodeWithText("Начать тренировку").performClick()
        device.waitUntil(30_000) { device.onAllNodesWithContentDescription("e2, пешка, белые").fetchSemanticsNodes().isNotEmpty() }
        shot("03-training")
        device.onNodeWithText("Подсказка").performScrollTo().performClick()
        device.onNodeWithText("Показать ход").performClick()
        device.waitUntil(120_000) { device.onAllNodesWithText("Рекомендованный ход", substring = true).fetchSemanticsNodes().isNotEmpty() }
        val pawn = device.onNodeWithContentDescription("e2, пешка, белые").performScrollTo()
        val from = pawn.fetchSemanticsNode().boundsInRoot.center
        val to = device.onNodeWithContentDescription("e4, пусто").fetchSemanticsNode().boundsInRoot.center
        device.onRoot().performTouchInput { swipe(from, to, durationMillis = 350) }
        device.waitUntil(45_000) { device.onAllNodesWithContentDescription("e4, пешка, белые").fetchSemanticsNodes().isNotEmpty() && visible("Твой ход") }
        device.onNodeWithText("Отмена хода").performScrollTo().performClick()
        device.waitUntil(35_000) { device.onAllNodesWithContentDescription("e2, пешка, белые").fetchSemanticsNodes().isNotEmpty() && visible("Твой ход") }
        device.activityRule.scenario.recreate()
        device.waitUntil(35_000) { device.onAllNodesWithContentDescription("e2, пешка, белые").fetchSemanticsNodes().isNotEmpty() }
        device.onNodeWithText("Сдаться").performScrollTo().performClick()
        device.onNodeWithText("Подтвердить").performClick()
        device.onNodeWithText("Результат партии").performScrollTo().performClick()
        device.waitUntil(35_000) { visible("Разобрать партию") }
        shot("04-result")
        device.onNodeWithText("Разобрать партию").performScrollTo().performClick()
        device.waitUntil(35_000) { visible("Начальная позиция") }
        shot("05-review")
        device.onNodeWithContentDescription("Назад").performClick()
        device.onNodeWithText("На главную").performScrollTo().performClick()
        device.onNodeWithText("Обучение").performClick()
        device.onNodeWithText("Конь").performScrollTo().performClick()
        device.onNodeWithText("Перейти к практике").performScrollTo().performClick()
        shot("06-lesson")
        device.onNodeWithContentDescription("g1, конь, белые").performScrollTo().performClick()
        device.onNodeWithContentDescription("f3, пусто").performClick()
        device.onNodeWithText("Верно").performScrollTo().assertIsDisplayed()
        device.onNodeWithContentDescription("Назад").performClick()
        device.onNodeWithContentDescription("Настройки").performClick()
        device.onNodeWithText("Цвета и тема", substring = true).performScrollTo().performClick()
        device.onNodeWithText("Тёмная").performClick()
        device.onNodeWithText("Цвета устройства").performScrollTo().performClick()
        shot("07-dark-theme")
        device.onNodeWithContentDescription("Назад").performClick()
        device.onNodeWithText("Фигуры", substring = true).performScrollTo().performClick()
        device.onNodeWithText("Минимализм").performScrollTo().performClick()
        shot("08-pieces")
    }

    private fun visible(text: String): Boolean = device.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun shot(name: String) {
        val image = device.onRoot().captureToImage().asAndroidBitmap()
        val directory = File(device.activity.filesDir, "screenshots").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { output -> check(image.compress(Bitmap.CompressFormat.PNG, 100, output)) }
    }
}
