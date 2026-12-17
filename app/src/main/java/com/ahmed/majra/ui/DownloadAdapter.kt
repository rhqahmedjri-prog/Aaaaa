package com.ahmed.majra.ui

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ahmed.majra.R
import com.ahmed.majra.data.DownloadItem
import com.ahmed.majra.databinding.ItemDownloadBinding
import com.ahmed.majra.util.FormatUtils

class DownloadAdapter(
    private val onOpen: (DownloadItem) -> Unit,
    private val onShare: (DownloadItem) -> Unit,
    private val onCopyUrl: (DownloadItem) -> Unit,
    private val onPauseResume: (DownloadItem) -> Unit,
    private val onDelete: (DownloadItem) -> Unit,
    private val onStartDrag: (RecyclerView.ViewHolder) -> Unit
) : ListAdapter<DownloadItem, DownloadAdapter.VH>(DIFF) {

    inner class VH(val b: ItemDownloadBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        return VH(ItemDownloadBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
        val ctx = holder.b.root.context
        val b = holder.b

        b.tvTitle.text = item.title
        b.btnCopyUrl.setOnClickListener { onCopyUrl(item) }
        b.btnDelete.setOnClickListener { onDelete(item) }

        when (item.status) {
            DownloadItem.STATUS_COMPLETED -> {
                b.tvMeta.text = "${ctx.getString(R.string.status_downloaded)} • ${FormatUtils.formatBytes(item.totalSizeBytes)}"
                b.progressBar.visibility = View.GONE
                b.ivDragHandle.visibility = View.GONE
                b.btnActionPrimary.text = ctx.getString(R.string.act_open)
                b.btnActionPrimary.setOnClickListener { onOpen(item) }
                b.btnActionShare.visibility = View.VISIBLE
                b.btnActionShare.setOnClickListener { onShare(item) }
                b.btnDelete.visibility = View.VISIBLE
            }
            DownloadItem.STATUS_DOWNLOADING -> {
                val extra = listOf(item.speedText, item.etaText).filter { it.isNotBlank() }.joinToString(" • ")
                b.tvMeta.text = if (extra.isNotBlank()) "${item.progress}% • $extra" else "${item.progress}%"
                b.progressBar.visibility = View.VISIBLE
                b.progressBar.progress = item.progress
                b.ivDragHandle.visibility = View.GONE
                b.btnActionPrimary.text = ctx.getString(R.string.act_pause)
                b.btnActionPrimary.setOnClickListener { onPauseResume(item) }
                b.btnActionShare.visibility = View.GONE
                b.btnDelete.visibility = View.GONE
            }
            DownloadItem.STATUS_PAUSED -> {
                b.tvMeta.text = ctx.getString(R.string.status_paused)
                b.progressBar.visibility = View.VISIBLE
                b.progressBar.progress = item.progress
                b.ivDragHandle.visibility = View.VISIBLE
                b.btnActionPrimary.text = ctx.getString(R.string.act_resume)
                b.btnActionPrimary.setOnClickListener { onPauseResume(item) }
                b.btnActionShare.visibility = View.GONE
                b.btnDelete.visibility = View.VISIBLE
            }
            DownloadItem.STATUS_FAILED -> {
                b.tvMeta.text = "${ctx.getString(R.string.status_failed)}: ${item.errorMessage}"
                b.progressBar.visibility = View.GONE
                b.ivDragHandle.visibility = View.GONE
                b.btnActionPrimary.text = ctx.getString(R.string.act_retry)
                b.btnActionPrimary.setOnClickListener { onPauseResume(item) }
                b.btnActionShare.visibility = View.GONE
                b.btnDelete.visibility = View.VISIBLE
            }
            else -> {
                b.tvMeta.text = ctx.getString(R.string.status_queued)
                b.progressBar.visibility = View.VISIBLE
                b.progressBar.progress = item.progress
                b.ivDragHandle.visibility = View.VISIBLE
                b.btnActionPrimary.text = ctx.getString(R.string.act_pause)
                b.btnActionPrimary.setOnClickListener { onPauseResume(item) }
                b.btnActionShare.visibility = View.GONE
                b.btnDelete.visibility = View.VISIBLE
            }
        }

        b.ivDragHandle.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                onStartDrag(holder)
            }
            false
        }
    }

    companion object {
        val DIFF = object : DiffUtil.ItemCallback<DownloadItem>() {
            override fun areItemsTheSame(a: DownloadItem, b: DownloadItem) = a.id == b.id
            override fun areContentsTheSame(a: DownloadItem, b: DownloadItem) = a == b
        }
    }
}
