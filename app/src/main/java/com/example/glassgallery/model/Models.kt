package com.example.glassgallery.model

import android.net.Uri

/** Special album key for the Favorites collection. */
const val FAVORITES_KEY = "__favorites__"

data class Photo(
    val id: Long,
    val uri: Uri,
    val name: String,
    val album: String,
    val dateMillis: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    /** Lowercase text used by search: name + album + readable date. */
    val searchKey: String
)

data class Album(
    val key: String,
    val title: String,
    val coverUri: Uri,
    val count: Int
)

/** One row of the Library grid: either a date header or a photo. */
sealed class LibraryItem {
    abstract val stableKey: String

    data class Header(val label: String, val day: Long) : LibraryItem() {
        override val stableKey: String get() = "h$day"
    }

    data class PhotoItem(val photo: Photo) : LibraryItem() {
        override val stableKey: String get() = "p${photo.id}"
    }
}
