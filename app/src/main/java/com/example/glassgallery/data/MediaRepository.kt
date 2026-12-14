package com.example.glassgallery.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.example.glassgallery.model.Album
import com.example.glassgallery.model.FAVORITES_KEY
import com.example.glassgallery.model.Photo
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object MediaRepository {

    fun loadPhotos(context: Context): List<Photo> {
        val photos = ArrayList<Photo>()
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI

        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT
        )
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"

        val zone = ZoneId.systemDefault()
        val keyFormat = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy MMM", Locale.getDefault())

        context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val widthCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
            val heightCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val name = c.getString(nameCol) ?: ""
                val album = c.getString(albumCol) ?: "Other"
                val taken = c.getLong(takenCol)
                val added = c.getLong(addedCol) * 1000L
                val date = if (taken > 0) taken else added
                val day = Instant.ofEpochMilli(date).atZone(zone).toLocalDate()
                val key = "$name $album ${day.format(keyFormat)}".lowercase()

                photos.add(
                    Photo(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        name = name,
                        album = album,
                        dateMillis = date,
                        sizeBytes = c.getLong(sizeCol),
                        width = c.getInt(widthCol),
                        height = c.getInt(heightCol),
                        searchKey = key
                    )
                )
            }
        }
        photos.sortByDescending { it.dateMillis }
        return photos
    }

    fun buildAlbums(photos: List<Photo>, favoriteIds: Set<Long>): List<Album> {
        val result = ArrayList<Album>()
        val favorites = photos.filter { favoriteIds.contains(it.id) }
        if (favorites.isNotEmpty()) {
            result.add(Album(FAVORITES_KEY, "Favorites", favorites.first().uri, favorites.size))
        }
        val real = photos.groupBy { it.album }
            .map { (name, items) -> Album(name, name, items.first().uri, items.size) }
            .sortedBy { it.title.lowercase() }
        result.addAll(real)
        return result
    }
}
