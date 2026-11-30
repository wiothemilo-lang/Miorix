package com.miorix.app.data

import kotlinx.serialization.Serializable

@Serializable
data class SearchHit(
    val id: String,
    val title: String,
    val source: String,
    val author: String = "",
    val cover: String = "",
    val summary: String = ""
)

@Serializable
data class ChapterInfo(
    val id: String,
    val seriesId: String,
    val title: String,
    val number: Float,
    val language: String = "",
    val group: String = ""
)

@Serializable
data class PageInfo(
    val index: Int,
    val url: String,
    val headers: Map<String, String> = emptyMap()
)

@Serializable
data class StoredChapter(
    val id: String,
    val title: String,
    val number: Float,
    var downloaded: Boolean = false,
    var path: String = "",
    var pageCount: Int = 0,
    var read: Boolean = false
)

@Serializable
data class StoredSeries(
    val id: String,
    val source: String,
    val title: String,
    val author: String = "",
    val cover: String = "",
    val chapters: MutableList<StoredChapter> = mutableListOf()
)

@Serializable
data class LibraryData(
    val series: MutableList<StoredSeries> = mutableListOf()
)
