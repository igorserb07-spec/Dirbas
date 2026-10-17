package io.github.Is.Dirbas

interface CatalogProvider {
    val providerName: String
    fun getCourses(): List<CatalogCourse>
}