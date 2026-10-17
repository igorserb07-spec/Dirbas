package io.github.Is.Dirbas

import androidx.compose.runtime.mutableStateListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test


class LogicTest {

    // ─── 1. Тесты для защиты от опечаток ─────────────────────────────────────

    @Test
    fun `test_typo_exact_match`() {
        // Точное совпадение (без опечаток)
        assertFalse("Точное совпадение не должно считаться опечаткой",
            isTypoMatch("apple", "apple"))
    }

    @Test
    fun `test_typo_short_words`() {
        // В словах до 4 букв опечатки не прощаются (cat vs car)
        assertFalse("Короткие слова должны требовать точного ввода",
            isTypoMatch("car", "cat"))
        assertFalse(isTypoMatch("bat", "cat"))
    }

    @Test
    fun `test_typo_medium_words`() {
        // В словах от 5 до 8 букв прощаем 1 ошибку
        assertTrue("1 опечатка в среднем слове должна прощаться",
            isTypoMatch("aplle", "apple")) // перестановка
        assertTrue(isTypoMatch("aple", "apple"))  // пропуск буквы
        assertFalse("2 опечатки в среднем слове не прощаются",
            isTypoMatch("apl", "apple"))
    }

    @Test
    fun `test_typo_long_words`() {
        // В словах длиннее 8 букв прощаем 2 ошибки
        val word = "algorithm" // 9 букв
        assertTrue(isTypoMatch("algorythm", word)) // 1 ошибка
        assertTrue(isTypoMatch("algorythmX", word)) // 2 ошибки (замена + вставка)
        assertFalse(isTypoMatch("algoX", word)) // 3 ошибки (не прощаем)
    }

    // ─── 2. Тесты для изменения веса ─────────────────────────────────────────

    @Test
    fun `test_weight_correct_answer_decreases`() {
        val word = Word("apple", "яблоко", weight = 1.0)
        adjustWeightOnAnswer(word, correct = true)
        // 1.0 * 0.7 = 0.7
        assertEquals(0.7, word.weight, 0.001)
    }

    @Test
    fun `test_weight_wrong_answer_increases`() {
        val word = Word("apple", "яблоко", weight = 1.0)
        adjustWeightOnAnswer(word, correct = false)
        // 1.0 * 1.4 = 1.4
        assertEquals(1.4, word.weight, 0.001)
    }

    @Test
    fun `test_weight_min_max_limits`() {
        val word = Word("apple", "яблоко", weight = 0.5)

        // Проверяем нижнюю границу (0.1)
        repeat(10) { adjustWeightOnAnswer(word, correct = true) }
        assertEquals("Вес не должен упасть ниже минимума", 0.1, word.weight, 0.001)

        // Проверяем верхнюю границу (10.0)
        repeat(20) { adjustWeightOnAnswer(word, correct = false) }
        assertEquals("Вес не должен превысить максимум", 10.0, word.weight, 0.001)
    }

    // ─── 3. Тесты для выбора следующего слова ────────────────────────────────

    @Test
    fun `test_pick_next_word_empty_list`() {
        val list = WordList(1, "Empty", mutableStateListOf(), DistributionMode.PILE)
        val next = pickNextWord(list, null)
        assertEquals("Из пустого списка должно возвращаться null", null, next)
    }

    @Test
    fun `test_pick_next_word_one_item`() {
        val word = Word("apple", "яблоко")
        val list = WordList(1, "One", mutableStateListOf(word), DistributionMode.PILE)

        // Даже если это предыдущее слово, из списка с одним словом нужно вернуть его же
        val next = pickNextWord(list, word)
        assertEquals("Из списка с 1 словом возвращается это же слово", word, next)
    }

    @Test
    fun `test_pick_next_word_avoids_previous`() {
        val word1 = Word("apple", "яблоко")
        val word2 = Word("house", "дом")
        val list = WordList(1, "Two", mutableStateListOf(word1, word2), DistributionMode.PILE)

        // Если предыдущее было word1, 100 раз подряд должно выпадать только word2
        repeat(100) {
            val next = pickNextWord(list, word1)
            assertEquals("Предыдущее слово не должно выпадать", word2, next)
        }
    }

    @Test
    fun `test_statistical_probability_adaptive`() {
        // Создаем 2 слова. Вес первого 1.0, вес второго 9.0.
        val easyWord = Word("easy", "легкий", weight = 1.0)
        val hardWord = Word("hard", "сложный", weight = 9.0)
        val list = WordList(1, "Test", mutableStateListOf(easyWord, hardWord), DistributionMode.ADAPTIVE)

        var easyCount = 0
        var hardCount = 0

        // Симулируем 10 000 выборов
        repeat(10000) {
            val picked = pickNextWord(list, null)
            if (picked === easyWord) easyCount++ else hardCount++
        }

        // Так как вес hardWord в 9 раз больше, вероятность его выбора ~90%.
        // Допускаем погрешность, проверяем, что он выпал хотя бы 80% раз.
        val hardPercentage = hardCount / 10000.0
        assertTrue("Тяжелое слово должно выпадать в 80-90% случаев, выпало: ${hardPercentage * 100}%",
            hardPercentage > 0.80)
    }


// ─── 4. Тесты для прогрессивного распределения ───────────────────────────

@Test
fun `test_progressive_small_list_weights`() {
    // В списках до 90 слов работают фиксированные "полки"
    val word = Word("test", "тест")
    val total = 50

    // Первые 30 слов (ранг 1..30) имеют вес 1.0
    assertEquals(1.0, computeEffectiveWeight(1, total, DistributionMode.PROGRESSIVE, word), 0.001)
    assertEquals(1.0, computeEffectiveWeight(30, total, DistributionMode.PROGRESSIVE, word), 0.001)

    // Слова с 31 по 60 имеют вес 0.5
    assertEquals(0.5, computeEffectiveWeight(31, total, DistributionMode.PROGRESSIVE, word), 0.001)
    assertEquals(0.5, computeEffectiveWeight(50, total, DistributionMode.PROGRESSIVE, word), 0.001)
}

@Test
fun `test_progressive_large_list_weights`() {
    // В списках от 90 слов веса нормируются так, чтобы сумма была ~100
    val word = Word("test", "тест")
    val total = 100 // >= 90

    // Первые 30: 60.0 / 30 = 2.0
    assertEquals(2.0, computeEffectiveWeight(1, total, DistributionMode.PROGRESSIVE, word), 0.001)

    // С 31 по 60: 20.0 / 30 = 0.666...
    val expectedMiddle = 20.0 / 30.0
    assertEquals(expectedMiddle, computeEffectiveWeight(31, total, DistributionMode.PROGRESSIVE, word), 0.001)

    // С 61 и далее: 20.0 / (100 - 60) = 20.0 / 40 = 0.5
    assertEquals(0.5, computeEffectiveWeight(61, total, DistributionMode.PROGRESSIVE, word), 0.001)
}

@Test
fun `test_progressive_statistics_first_words_appear_more_often`() {
    // Проверяем статистику: слова в начале списка должны выпадать чаще
    val list = WordList(1, "Prog", mutableStateListOf(), DistributionMode.PROGRESSIVE)

    // Создаем 60 слов. Первые 30 (вес 1.0) и следующие 30 (вес 0.5)
    repeat(60) { index ->
        list.words.add(Word("word$index", "слово$index"))
    }

    var firstHalfCount = 0
    var secondHalfCount = 0

    repeat(3000) {
        val picked = pickNextWord(list, null)!!
        // Ищем индекс выбранного слова. Если < 30, значит это первая половина
        val index = list.words.indexOf(picked)
        if (index < 30) firstHalfCount++ else secondHalfCount++
    }

    // Так как вес первых 30 слов в 2 раза больше (1.0 против 0.5),
    // они должны выпадать примерно в 2 раза чаще.
    // Проверяем, что их выпало хотя бы в 1.5 раза больше.
    assertTrue("Первые слова должны выпадать чаще", firstHalfCount > secondHalfCount * 1.5)
}

// ─── 5. Тест на максимальный размер списка ───────────────────────────────

@Test
fun `test_pick_next_word_at_max_capacity`() {
    // Создаем список, полностью забитый под завязку
    val list = WordList(1, "Max", mutableStateListOf(), DistributionMode.ADAPTIVE)

    // Добавляем ровно MAX_WORDS_PER_LIST слов
    repeat(MAX_WORDS_PER_LIST) { index ->
        // Даем всем разный вес, чтобы проверить вычисления на больших числах
        list.words.add(Word("w$index", "с$index", weight = (index % 10) + 1.0))
    }

    assertEquals(MAX_WORDS_PER_LIST, list.words.size)

    // Пытаемся выбрать слово. Алгоритм не должен упасть по таймауту или выдать исключение
    val picked = pickNextWord(list, null)
    assertTrue("Выбор из максимального списка не должен возвращать null", picked != null)

    // Проверяем, что предыдущее слово исключается даже в таком огромном списке
    val nextPicked = pickNextWord(list, picked)
    assertTrue(nextPicked !== picked)
}
}