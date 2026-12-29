package com.snapdock.dynamic.launcher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

data class DockSlotItem(
    val slotNumber: Int,
    var assignedPackage: String? = null
)

class DynamicDockAdapter(
    private val slots: MutableList<DockSlotItem>,
    private val resolveApp: (String?) -> AppModel?,
    private val onSlotClick: (position: Int, slot: DockSlotItem) -> Unit,
    private val onSlotLongClick: (position: Int, slot: DockSlotItem) -> Unit
) : RecyclerView.Adapter<DynamicDockAdapter.DockViewHolder>() {

    class DockViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val iconView: ImageView = itemView.findViewById(R.id.ivDockIcon)
        val labelView: TextView = itemView.findViewById(R.id.tvDockLabel)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DockViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.dock_item, parent, false)
        return DockViewHolder(view)
    }

    override fun onBindViewHolder(holder: DockViewHolder, position: Int) {
        val slot = slots[position]
        val assignedApp = resolveApp(slot.assignedPackage)

        if (assignedApp != null) {
            holder.iconView.setImageDrawable(assignedApp.appIcon)
            holder.labelView.text = assignedApp.appName
        } else {
            holder.iconView.setImageResource(android.R.drawable.ic_menu_add)
            holder.labelView.text = "App ${slot.slotNumber}"
        }

        holder.itemView.setOnClickListener {
            val adapterPos = holder.bindingAdapterPosition
            if (adapterPos != RecyclerView.NO_POSITION) {
                onSlotClick(adapterPos, slots[adapterPos])
            }
        }

        holder.itemView.setOnLongClickListener {
            val adapterPos = holder.bindingAdapterPosition
            if (adapterPos != RecyclerView.NO_POSITION) {
                onSlotLongClick(adapterPos, slots[adapterPos])
            }
            true
        }
    }

    override fun getItemCount(): Int = slots.size

    fun addSlot(slot: DockSlotItem) {
        val index = slots.size
        slots.add(slot)
        notifyItemInserted(index)
    }
}
