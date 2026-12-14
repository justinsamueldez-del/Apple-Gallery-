package com.example.glassgallery.data

import android.content.Context

/** Remembers favorites and the number of grid columns. */
class AppPrefs(context: Context) {

    private val prefs = context.getSharedPreferences("glass_gallery", Context.MODE_PRIVATE)

    private val favorites: MutableSet<Long> =
        (prefs.getStringSet(KEY_FAVORITES, emptySet()) ?: emptySet())
            .mapNotNull { it.toLongOrNull() }
            .toMutableSet()

    var columns: Int
        get() = prefs.getInt(KEY_COLUMNS, 3).coerceIn(2, 6)
        set(value) {
            prefs.edit().putInt(KEY_COLUMNS, value.coerceIn(2, 6)).apply()
        }

    fun favoriteIds(): Set<Long> = favorites

    fun isFavorite(id: Long): Boolean = favorites.contains(id)

    /** Returns true if the photo is now a favorite. */
    fun toggle(id: Long): Boolean {
        val nowFavorite = if (favorites.contains(id)) {
            favorites.remove(id)
            false
        } else {
            favorites.add(id)
            true
        }
        save()
        return nowFavorite
    }

    fun setFavorite(ids: Collection<Long>, favorite: Boolean) {
        if (favorite) favorites.addAll(ids) else favorites.removeAll(ids.toSet())
        save()
    }

    private fun save() {
        prefs.edit()
            .putStringSet(KEY_FAVORITES, favorites.map { it.toString() }.toSet())
            .apply()
    }

    companion object {
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_COLUMNS = "columns"
    }
}
