package org.signalscout.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale

data class LogEntry(
    val kind: ObservationKind,
    val title: String,
    val subtitle: String,
    val rssi: Int?,
    val timeText: String,
    val locationText: String
)

class LogAdapter : RecyclerView.Adapter<LogAdapter.Holder>() {

    private val items = mutableListOf<LogEntry>()

    fun submit(newItems: List<LogEntry>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_log_entry, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

    override fun getItemCount(): Int = items.size

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val iconBg: View = view.findViewById(R.id.log_icon_bg)
        private val icon: ImageView = view.findViewById(R.id.log_icon)
        private val title: TextView = view.findViewById(R.id.log_title)
        private val subtitle: TextView = view.findViewById(R.id.log_subtitle)
        private val signal: TextView = view.findViewById(R.id.log_signal)
        private val quality: TextView = view.findViewById(R.id.log_quality)
        private val time: TextView = view.findViewById(R.id.log_time)
        private val location: TextView = view.findViewById(R.id.log_location)

        fun bind(entry: LogEntry) {
            val context = itemView.context
            val isWifi = entry.kind == ObservationKind.WIFI
            iconBg.setBackgroundResource(
                if (isWifi) R.drawable.bg_icon_circle_wifi else R.drawable.bg_icon_circle_cell
            )
            icon.setImageResource(if (isWifi) R.drawable.ic_wifi else R.drawable.ic_cell)
            icon.setColorFilter(
                ContextCompat.getColor(
                    context,
                    if (isWifi) R.color.wifi_icon_tint else R.color.cell_icon_tint
                )
            )

            title.text = entry.title
            subtitle.text = entry.subtitle

            val rssi = entry.rssi
            if (rssi != null) {
                val q = qualityFor(entry.kind, rssi)
                signal.text = context.getString(R.string.signal_dbm, rssi)
                signal.setTextColor(ContextCompat.getColor(context, q.second))
                quality.text = context.getString(q.first)
            } else {
                signal.text = context.getString(R.string.info_unavailable)
                signal.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                quality.text = ""
            }

            time.text = entry.timeText
            location.text = entry.locationText
        }

        private fun qualityFor(kind: ObservationKind, rssi: Int): Pair<Int, Int> =
            when (kind) {
                ObservationKind.WIFI -> when {
                    rssi >= -55 -> R.string.quality_excellent to R.color.chip_good_text
                    rssi >= -67 -> R.string.quality_good to R.color.chip_good_text
                    rssi >= -78 -> R.string.quality_fair to R.color.chip_warn_text
                    else -> R.string.quality_weak to R.color.chip_bad_text
                }
                ObservationKind.CELL -> when {
                    rssi >= -85 -> R.string.quality_excellent to R.color.chip_good_text
                    rssi >= -95 -> R.string.quality_good to R.color.chip_good_text
                    rssi >= -105 -> R.string.quality_fair to R.color.chip_warn_text
                    else -> R.string.quality_weak to R.color.chip_bad_text
                }
            }
    }
}
