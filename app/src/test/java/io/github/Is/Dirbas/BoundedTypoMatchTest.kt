package io.github.Is.Dirbas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BoundedTypoMatchTest {
    @Test
    fun acceptsOnlyTheOriginalErrorBudgetAtLengthBoundaries() {
        assertFalse(isTypoMatch("roka", "ruka"))
        assertTrue(isTypoMatch("rouka", "routa"))
        assertFalse(isTypoMatch("blxxbird", "bluebird"))
        assertTrue(isTypoMatch("blxxbirds", "bluebirds"))
        assertFalse(isTypoMatch("blxxbirxx", "bluebirds"))
        assertFalse(isTypoMatch("bluebirds", "bluebirds"))
    }

    @Test
    fun handlesInsertionsAndDeletionsAtBothEndsOfTheBand() {
        assertTrue(isTypoMatch("Xorange", "orange"))
        assertTrue(isTypoMatch("orang", "orange"))
        assertTrue(isTypoMatch("bluebird", "XbluebirdY"))
        assertTrue(isTypoMatch("XbluebirdsY", "bluebirds"))
        assertFalse(isTypoMatch("blue", "bluebirds"))
        assertTrue(isTypoMatch("перевд", "перевод"))
    }

    @Test
    fun checksVeryLongAnswersWithoutAllocatingACellForEachPairOfCharacters() {
        val correct = "учебная фраза ".repeat(8_000).trimEnd()
        assertEquals(AnswerStatus.CORRECT, gradeAnswer(correct.uppercase(), correct))
        assertEquals(AnswerStatus.TYPO, gradeAnswer("x" + correct.dropLast(1), correct))
        assertEquals(AnswerStatus.WRONG, gradeAnswer("xyz" + correct.dropLast(3), correct))
        assertEquals(AnswerStatus.WRONG, gradeAnswer("x" + correct, correct, acceptTypos = false))
    }

    @Test
    fun agreesWithFullMatrixAcrossDeterministicSamples() {
        val random = Random(23)
        val alphabet = "abcабв"
        repeat(2_500) {
            val expected = buildString { repeat(random.nextInt(1, 22)) { append(alphabet.random(random)) } }
            val input = StringBuilder(expected)
            repeat(random.nextInt(0, 6)) {
                val i = random.nextInt(input.length + 1)
                when (random.nextInt(3)) {
                    0 -> input.insert(i, alphabet.random(random))
                    1 -> if (i < input.length) input.deleteCharAt(i)
                    2 -> if (i < input.length) input.setCharAt(i, alphabet.random(random))
                }
            }
            val maxTypos = when (expected.length) {
                in 1..4 -> 0
                in 5..8 -> 1
                else -> 2
            }
            assertEquals(
                "$input vs $expected",
                referenceDistance(input.toString(), expected) in 1..maxTypos,
                isTypoMatch(input.toString(), expected)
            )
        }
    }

    private fun referenceDistance(first: String, second: String): Int {
        val table = Array(first.length + 1) { i ->
            IntArray(second.length + 1) { j -> if (i == 0) j else if (j == 0) i else 0 }
        }
        for (i in 1..first.length) {
            for (j in 1..second.length) {
                val substitution = if (first[i - 1] == second[j - 1]) 0 else 1
                table[i][j] = minOf(table[i - 1][j] + 1, table[i][j - 1] + 1, table[i - 1][j - 1] + substitution)
            }
        }
        return table[first.length][second.length]
    }
}
