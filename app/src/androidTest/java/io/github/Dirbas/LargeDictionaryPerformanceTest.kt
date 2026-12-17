package io.github.Is.Dirbas

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.system.measureNanoTime

/** Run on a disposable low-RAM emulator or dedicated test device. Never opens the live repository. */
@RunWith(AndroidJUnit4::class)
class LargeDictionaryPerformanceTest {
    @Test fun loadsAndTrainsOnTwentyThousandSyntheticCards() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = File(context.cacheDir, "perf-${java.util.UUID.randomUUID()}").apply { check(mkdir()) }
        val file = File(dir, "lists.json")
        try {
            val data = listOf(StoredList(1, "Synthetic", List(20_000) {
                StoredWord("Wort $it", "Перевод $it " + "фраза ".repeat(30), "test", 0.6)
            }))
            val save = measureNanoTime { WordListStorage(file).apply { load(); save(data) } }
            val cardModels = androidx.compose.runtime.mutableStateListOf<Word>()
            val load = measureNanoTime {
                val decoded = WordListStorage(file).load()!!.single().words
                assertEquals(data.single().words, decoded)
                cardModels.addAll(decoded.map { Word(it.english, it.russian, it.transcription, it.weight) })
            }
            val list = WordList(1, "Synthetic", cardModels, DistributionMode.PILE)
            val round = TrainingRound.start(list, false)
            val timing = measureNanoTime {
                repeat(500) { round.advance(round.turn, list) }
            }
            assertEquals(20_000, list.words.size)
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            Log.i("DirbasPerf", "heap=${manager.memoryClass}MB lowRam=${manager.isLowRamDevice} " +
                "bytes=${file.length()} save=${save / 1e6}ms load=${load / 1e6}ms 500 advances=${timing / 1e6}ms")
        } finally {
            file.delete()
            dir.delete()
        }
    }
}
