package com.example.glassgallery.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.glassgallery.databinding.ItemAlbumBinding
import com.example.glassgallery.model.Album

class AlbumAdapter(
    private val onClick: (Album) -> Unit
) : ListAdapter<Album, AlbumAdapter.VH>(DIFF) {

    class VH(val binding: ItemAlbumBinding) : RecyclerView.ViewHolder(binding.root)

    private var recycler: RecyclerView? = null

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        recycler = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        if (recycler === recyclerView) recycler = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemAlbumBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val album = getItem(position)
        val b = holder.binding

        // Square cover, two columns
        val rv = recycler
        val rvWidth = if (rv != null && rv.width > 0) {
            rv.width - rv.paddingLeft - rv.paddingRight
        } else {
            holder.itemView.resources.displayMetrics.widthPixels
        }
        val lp = holder.itemView.layoutParams as ViewGroup.MarginLayoutParams
        val side = rvWidth / 2 - lp.leftMargin - lp.rightMargin
        if (side > 0 && b.cover.layoutParams.height != side) {
            b.cover.layoutParams.height = side
            b.cover.requestLayout()
        }

        b.cover.load(album.coverUri) {
            size(side.coerceAtLeast(96))
            crossfade(120)
        }
        b.title.text = album.title
        b.count.text = album.count.toString()
        holder.itemView.setOnClickListener { onClick(album) }
    }

    companion object {
        val DIFF = object : DiffUtil.ItemCallback<Album>() {
            override fun areItemsTheSame(oldItem: Album, newItem: Album) = oldItem.key == newItem.key
            override fun areContentsTheSame(oldItem: Album, newItem: Album) = oldItem == newItem
        }
    }
}
