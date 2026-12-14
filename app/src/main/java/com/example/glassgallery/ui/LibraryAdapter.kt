package com.example.glassgallery.ui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.glassgallery.R
import com.example.glassgallery.databinding.ItemHeaderBinding
import com.example.glassgallery.databinding.ItemPhotoBinding
import com.example.glassgallery.model.LibraryItem
import com.example.glassgallery.model.Photo

class LibraryAdapter(
    private val spanProvider: () -> Int,
    private val onClick: (Photo) -> Unit,
    private val onLongClick: (Photo) -> Unit
) : ListAdapter<LibraryItem, RecyclerView.ViewHolder>(DIFF) {

    class HeaderVH(val binding: ItemHeaderBinding) : RecyclerView.ViewHolder(binding.root)
    class PhotoVH(val binding: ItemPhotoBinding) : RecyclerView.ViewHolder(binding.root)

    private var recycler: RecyclerView? = null
    private var selectionMode = false
    private var selectedIds: Set<Long> = emptySet()
    private var favoriteIds: Set<Long> = emptySet()

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        recycler = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        if (recycler === recyclerView) recycler = null
    }

    fun isHeader(position: Int): Boolean =
        position in 0 until itemCount && getItem(position) is LibraryItem.Header

    fun setSelection(mode: Boolean, ids: Set<Long>) {
        selectionMode = mode
        selectedIds = HashSet(ids)
        notifyItemRangeChanged(0, itemCount, PAYLOAD_OVERLAY)
    }

    fun setFavorites(ids: Set<Long>) {
        favoriteIds = HashSet(ids)
        notifyItemRangeChanged(0, itemCount, PAYLOAD_OVERLAY)
    }

    /** Call after the number of columns changed. */
    fun notifyLayoutChanged() {
        notifyItemRangeChanged(0, itemCount, PAYLOAD_LAYOUT)
    }

    override fun getItemViewType(position: Int): Int =
        if (getItem(position) is LibraryItem.Header) TYPE_HEADER else TYPE_PHOTO

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderVH(ItemHeaderBinding.inflate(inflater, parent, false))
        } else {
            PhotoVH(ItemPhotoBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is LibraryItem.Header -> (holder as HeaderVH).binding.label.text = item.label
            is LibraryItem.PhotoItem -> {
                val h = holder as PhotoVH
                val photo = item.photo
                applySize(h)
                loadThumb(h, photo)
                applyOverlay(h, photo)
                h.itemView.setOnClickListener { onClick(photo) }
                h.itemView.setOnLongClickListener {
                    onLongClick(photo)
                    true
                }
            }
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position)
            return
        }
        val item = getItem(position)
        if (holder is PhotoVH && item is LibraryItem.PhotoItem) {
            if (payloads.contains(PAYLOAD_LAYOUT)) {
                applySize(holder)
                loadThumb(holder, item.photo)
            }
            applyOverlay(holder, item.photo)
        }
    }

    private fun cellSize(holder: PhotoVH): Int {
        val rv = recycler
        val width = if (rv != null && rv.width > 0) {
            rv.width - rv.paddingLeft - rv.paddingRight
        } else {
            holder.itemView.resources.displayMetrics.widthPixels
        }
        return width / spanProvider().coerceAtLeast(1)
    }

    private fun applySize(holder: PhotoVH) {
        val lp = holder.itemView.layoutParams as ViewGroup.MarginLayoutParams
        val height = cellSize(holder) - lp.leftMargin - lp.rightMargin
        if (height > 0 && lp.height != height) {
            lp.height = height
            holder.itemView.layoutParams = lp
        }
    }

    private fun loadThumb(holder: PhotoVH, photo: Photo) {
        val px = cellSize(holder).coerceAtLeast(96)
        holder.binding.image.load(photo.uri) {
            size(px)
            crossfade(120)
        }
    }

    private fun applyOverlay(holder: PhotoVH, photo: Photo) {
        val b = holder.binding
        val selected = selectedIds.contains(photo.id)
        b.dim.isVisible = selected
        b.favBadge.isVisible = favoriteIds.contains(photo.id) && !selectionMode
        b.check.isVisible = selectionMode
        if (selectionMode) {
            b.check.setImageResource(if (selected) R.drawable.ic_check_circle else R.drawable.ic_radio_off)
            b.check.setColorFilter(if (selected) BLUE else Color.WHITE)
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_PHOTO = 1
        private const val PAYLOAD_OVERLAY = "overlay"
        private const val PAYLOAD_LAYOUT = "layout"
        private val BLUE = Color.parseColor("#0A84FF")

        val DIFF = object : DiffUtil.ItemCallback<LibraryItem>() {
            override fun areItemsTheSame(oldItem: LibraryItem, newItem: LibraryItem) =
                oldItem.stableKey == newItem.stableKey

            override fun areContentsTheSame(oldItem: LibraryItem, newItem: LibraryItem) =
                oldItem == newItem
        }
    }
}
