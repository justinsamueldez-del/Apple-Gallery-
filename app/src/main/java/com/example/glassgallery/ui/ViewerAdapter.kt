package com.example.glassgallery.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.glassgallery.databinding.ItemViewerPageBinding
import com.example.glassgallery.model.Photo

class ViewerAdapter(
    private val onTap: () -> Unit,
    private val onDrag: (Float) -> Unit,
    private val onDismiss: () -> Unit
) : RecyclerView.Adapter<ViewerAdapter.VH>() {

    class VH(val binding: ItemViewerPageBinding) : RecyclerView.ViewHolder(binding.root)

    private var photos: List<Photo> = emptyList()

    fun setPhotos(list: List<Photo>) {
        photos = list
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = photos.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemViewerPageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.zoom.onSingleTap = { onTap() }
        binding.zoom.onDrag = { dy -> onDrag(dy) }
        binding.zoom.onDismiss = { onDismiss() }
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val zoom = holder.binding.zoom
        zoom.setImageDrawable(null)
        zoom.resetZoom()
        zoom.load(photos[position].uri) {
            size(2400)
        }
    }

    override fun onViewRecycled(holder: VH) {
        super.onViewRecycled(holder)
        holder.binding.zoom.resetZoom()
    }
}
