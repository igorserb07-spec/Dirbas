package io.github.Is.Dirbas

// Универсальная модель курса из каталога.
// Не привязана к конкретному вузу.
data class CatalogCourse(
    val id: String,
    val title: String,
    val author: String,
    val description: String,
    val words: List<Word>,
    val sourceLang: String = "en",
    val targetLang: String = "ru"
)