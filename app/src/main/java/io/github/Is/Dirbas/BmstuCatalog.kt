package io.github.Is.Dirbas

object BmstuCatalog : CatalogProvider {
    override val providerName = "МГТУ им. Баумана"

    override fun getCourses(): List<CatalogCourse> {
        // ВАЖНО: В публичной версии (на GitHub) этот список будет пустым.
        // Ты добавишь сюда реальные данные только у себя на компьютере.
        return emptyList()

        /*
           ЛОКАЛЬНО РАСКОММЕНТИРУЙ И ВСТАВЬ РЕАЛЬНЫЕ ДАННЫЕ:
           return listOf(
               CatalogCourse(
                   id = "bmstu_it",
                   title = "МГТУ: Введение в ИТ",
                   author = "Кафедра ИУ",
                   description = "Официальный список слов.",
                   words = listOf(Word("algorithm", "алгоритм"))
               )
           )
        */
    }
}