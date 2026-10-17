package io.github.Is.Dirbas

object PublicCatalog : CatalogProvider {
    override val providerName = "Демо-курсы"

    override fun getCourses(): List<CatalogCourse> {
        return listOf(
            CatalogCourse(
                id = "demo_general",
                title = "Demo: Базовая лексика",
                author = "Система",
                description = "Пример базового набора слов для демонстрации работы каталога.",
                words = listOf(
                    Word("apple", "яблоко", "ˈæp.əl"),
                    Word("house", "дом", "haʊs")
                )
            )
        )
    }
}