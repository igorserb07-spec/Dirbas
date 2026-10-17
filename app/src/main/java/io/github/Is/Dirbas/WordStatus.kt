package io.github.Is.Dirbas

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

// Границы вокруг WEIGHT_START = 1.0 (см. Distribution.kt).
// Строгие `<`/`>` - ровно 0.3 и ровно 1.5 попадают в MEDIUM.
const val STATUS_GOOD_THRESHOLD = 0.3
const val STATUS_BAD_THRESHOLD = 1.5

enum class WordStatus { GOOD, MEDIUM, BAD }

fun statusOf(weight: Double): WordStatus = when {
    weight < STATUS_GOOD_THRESHOLD -> WordStatus.GOOD
    weight > STATUS_BAD_THRESHOLD -> WordStatus.BAD
    else -> WordStatus.MEDIUM
}

/**
 * Подкрашивает фон карточки оттенком статуса.
 *
 * `lerp` с 0.28, а не чистый цвет: насыщенный зелёный/красный конфликтует
 * с тёмной темой и снижает контраст текста. 0.28 - «видно, но не кричит».
 * `@Composable` обязателен: читаем `MaterialTheme`.
 */

@Composable
fun wordStatusContainerColor(weight: Double): Color {
    val base = MaterialTheme.colorScheme.surfaceVariant
    val tint = when (statusOf(weight)) {
        WordStatus.GOOD -> Color(0xFF4CAF50)
        WordStatus.MEDIUM -> Color(0xFFFFB300)
        WordStatus.BAD -> Color(0xFFE53935)
    }
    return lerp(base, tint, 0.28f)
}