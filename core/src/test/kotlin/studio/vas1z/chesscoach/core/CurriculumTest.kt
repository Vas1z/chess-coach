package studio.vas1z.chesscoach.core

import org.junit.Assert.*
import org.junit.Test

class CurriculumTest {
    @Test fun everyOriginalPracticeAndDemoIsLegal() {
        val lessons = Curriculum.lessons
        val tasks = lessons.flatMap { it.tasks }
        assertTrue("Всего уроков: ${lessons.size}", lessons.size >= 40)
        assertTrue("Всего заданий: ${tasks.size}", tasks.size >= 150)
        assertEquals(lessons.size, lessons.map { it.id }.toSet().size)
        assertEquals(tasks.size, tasks.map { it.id }.toSet().size)
        for (lesson in lessons) {
            assertTrue(lesson.id, lesson.tasks.isNotEmpty())
            val start = Position.fromFen(lesson.demoFen)
            assertFalse(lesson.id, start.inCheck(start.turn.other))
            assertEquals(lesson.id, lesson.demo.size, Uci.legalVariation(start, lesson.demo).size)
        }
        for (task in tasks) {
            val position = Position.fromFen(task.fen)
            assertFalse(task.id, position.inCheck(position.turn.other))
            assertTrue(task.id, task.answers.isNotEmpty())
            for (answer in task.answers) assertTrue(task.id, task.accepts(position.move(answer)))
            if (task.prompt == "Поставь мат в один ход.") {
                val expected = position.legalMoves().filter {
                    val after = position.play(it)
                    after.inCheck() && after.legalMoves().isEmpty()
                }.map { it.uci }.toSet()
                assertEquals(task.id, expected, task.answers)
            }
        }
        println("ChessCoach curriculum: ${lessons.size} lessons, ${tasks.size} checked exercises")
    }
}
