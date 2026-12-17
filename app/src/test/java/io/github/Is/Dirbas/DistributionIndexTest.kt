package io.github.Is.Dirbas

import androidx.compose.runtime.mutableStateListOf
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class DistributionIndexTest {
    private fun word(i: Int, weight: Double = 1.0) = Word("w$i", "слово$i", weight = weight)

    @Test fun pileMapsEachDrawBijectivelyWithoutReadingCardsEvenAtMaxCapacity() {
        val words = object : AbstractList<Word>() {
            override val size = MAX_WORDS_PER_LIST
            override fun get(index: Int): Word = error("PILE must not traverse or read cards")
        }
        for (excluded in listOf(0, 1, words.size / 2, words.lastIndex)) {
            repeat(words.lastIndex) { draw ->
                val index = pickNextIndex(words, DistributionMode.PILE, excluded, FixedRandom(draw, words.lastIndex))
                assertEquals(if (draw < excluded) draw else draw + 1, index)
            }
        }
    }

    @Test fun progressiveUsesThreeRankGroupsWithoutReadingCards() {
        val words = object : AbstractList<Word>() {
            override val size = MAX_WORDS_PER_LIST
            override fun get(index: Int): Word = error("PROGRESSIVE must not traverse or read cards")
        }
        assertEquals(1, pickNextIndex(words, DistributionMode.PROGRESSIVE, 0, FixedRandom(fraction = 0.0)))
        assertTrue(pickNextIndex(words, DistributionMode.PROGRESSIVE, 35,
            FixedRandom(fraction = 0.7)) in 30..59)
        assertTrue(pickNextIndex(words, DistributionMode.PROGRESSIVE, words.lastIndex,
            FixedRandom(fraction = 0.99)) in 60 until words.lastIndex)
    }

    @Test fun emptySingleAndStalePreviousIndicesAreHandled() {
        val noDraw = FixedRandom()
        assertEquals(-1, pickNextIndex(emptyList(), DistributionMode.PILE, random = noDraw))
        assertEquals(0, pickNextIndex(listOf(word(0)), DistributionMode.PILE, 0, noDraw))
        val words = listOf(word(0), word(1), word(2))
        assertEquals(2, pickNextIndex(words, DistributionMode.PILE, 3, FixedRandom(2, 3)))
        assertEquals(0, pickNextIndex(words, DistributionMode.PILE, random = FixedRandom(0, 3)))
    }

    @Test fun adaptiveRoulettePreservesWeightsAndSkipsPreviousEvenWithDuplicateText() {
        val words = listOf(word(1), word(1, 9.0), word(1, 2.0))
        assertEquals(0, pickNextIndex(words, DistributionMode.ADAPTIVE, 2, FixedRandom(fraction = 0.09)))
        assertEquals(1, pickNextIndex(words, DistributionMode.ADAPTIVE, 2, FixedRandom(fraction = 0.11)))
        assertEquals(2, pickNextIndex(words, DistributionMode.ADAPTIVE, 1, FixedRandom(fraction = 0.99)))
    }

    @Test fun weightedIndicesMatchOriginalRouletteAcrossProgressiveThresholds() {
        val random = Random(111)
        for (size in listOf(2, 30, 31, 60, 61, 89, 90, 91, 101)) {
            val words = List(size) { word(it, weight = 1.0 + it % 10) }
            for (mode in listOf(DistributionMode.PROGRESSIVE, DistributionMode.ADAPTIVE)) {
                for (excluded in setOf(-1, 0, size / 2, size - 1)) {
                    val indices = words.indices.filter { it != excluded }
                    val weights = indices.map { computeEffectiveWeight(it + 1, size, mode, words[it]) }
                    repeat(20) {
                        val fraction = random.nextDouble()
                        var roll = fraction * weights.sum()
                        val expected = indices.zip(weights).firstOrNull { (_, weight) ->
                            roll -= weight
                            roll <= 0.0
                        }?.first ?: indices.last()
                        assertEquals(expected, pickNextIndex(words, mode, excluded, FixedRandom(fraction = fraction)))
                    }
                }
            }
        }
    }

    @Test fun corruptNonFiniteAdaptiveWeightsFallBackWithoutRepeatingPrevious() {
        val words = listOf(word(0, Double.NaN), word(1, 9.0), word(2))
        assertEquals(2, pickNextIndex(words, DistributionMode.ADAPTIVE, 1, FixedRandom(1, 2)))
    }

    @Test fun restoredPileRoundExcludesThePositionNotTheCardText() {
        val list = WordList(1, "Test", mutableStateListOf(word(1), word(1)), DistributionMode.PILE)
        var session = TrainingRound.start(list, false)
        repeat(5) { turn ->
            val previous = session.index
            session = TrainingRound.restore(session.save())
            session.advance(turn, list)
            assertEquals(1 - previous, session.index)
        }
    }

    @Test fun reportsSelectionP95OnRealListAtMaxCapacity() {
        val words = mutableStateListOf<Word>().apply {
            addAll(List(MAX_WORDS_PER_LIST) { word(it, 1.0 + it % 10) })
        }
        for (mode in listOf(DistributionMode.PILE, DistributionMode.PROGRESSIVE, DistributionMode.ADAPTIVE)) {
            val random = Random(712)
            var previous = -1
            repeat(256) { previous = pickNextIndex(words, mode, previous, random) }
            val samples = if (mode == DistributionMode.PILE) 20_000 else 512
            val timings = LongArray(samples) {
                val started = System.nanoTime()
                val next = pickNextIndex(words, mode, previous, random)
                val elapsed = System.nanoTime() - started
                assertTrue(next in words.indices && next != previous)
                previous = next
                elapsed
            }
            timings.sort()
            val p95 = timings[(95 * samples + 99) / 100 - 1] / 1_000_000.0
            println("Selection $mode: ${words.size} cards, $samples samples, p95 = $p95 ms")
        }
    }

    private class FixedRandom(
        private val draw: Int? = null,
        private val expectedBound: Int? = null,
        private val fraction: Double? = null
    ) : Random() {
        override fun nextBits(bitCount: Int): Int = error("Unexpected random call")
        override fun nextInt(until: Int): Int {
            assertEquals(expectedBound, until)
            return checkNotNull(draw)
        }
        override fun nextDouble(): Double = checkNotNull(fraction)
    }
}
