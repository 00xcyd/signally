package org.signalscout.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale

class ObservationAdapter : RecyclerView.Adapter<ObservationAdapter.Holder>() {

    private data class ChipStyle(val bgRes: Int, val textColorRes: Int)

    private val items = mutableListOf<Observation>()
    private val expandedKeys = mutableSetOf<String>()

    fun submit(newItems: List<Observation>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    fun expand(position: Int) {
        val item = items.getOrNull(position) ?: return
        if (expandedKeys.add(keyOf(item))) {
            notifyItemChanged(position)
        }
    }

    fun refresh() {
        notifyDataSetChanged()
    }

    private fun keyOf(observation: Observation): String = when (observation.kind) {
        ObservationKind.WIFI -> "wifi:${observation.bssid ?: observation.title}"
        ObservationKind.CELL ->
            "cell:${observation.network}:${observation.cidPci}:${observation.registered}"
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_observation, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val expanded = expandedKeys.contains(keyOf(item))
        holder.bind(item, expanded) {
            val currentPosition = holder.bindingAdapterPosition
            if (currentPosition != RecyclerView.NO_POSITION) {
                val current = items.getOrNull(currentPosition)
                if (current != null) {
                    val key = keyOf(current)
                    if (!expandedKeys.add(key)) {
                        expandedKeys.remove(key)
                    }
                    notifyItemChanged(currentPosition)
                }
            }
        }
    }

    override fun getItemCount(): Int = items.size

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val iconBg: View = view.findViewById(R.id.item_icon_bg)
        private val icon: ImageView = view.findViewById(R.id.item_icon)
        private val title: TextView = view.findViewById(R.id.item_title)
        private val subtitle: TextView = view.findViewById(R.id.item_subtitle)
        private val signal: TextView = view.findViewById(R.id.item_signal)
        private val quality: TextView = view.findViewById(R.id.item_quality)
        private val chevron: ImageView = view.findViewById(R.id.item_chevron)
        private val chipSecurity: TextView = view.findViewById(R.id.chip_security)
        private val chipFlag1: TextView = view.findViewById(R.id.chip_flag1)
        private val chipFlag2: TextView = view.findViewById(R.id.chip_flag2)
        private val chipState: TextView = view.findViewById(R.id.chip_state)
        private val detailsPanel: LinearLayout = view.findViewById(R.id.details_panel)

        fun bind(observation: Observation, expanded: Boolean, onToggle: () -> Unit) {
            val context = itemView.context
            val isWifi = observation.kind == ObservationKind.WIFI

            if (isWifi) {
                iconBg.setBackgroundResource(R.drawable.bg_icon_circle_wifi)
                icon.setImageResource(R.drawable.ic_wifi)
                icon.setColorFilter(ContextCompat.getColor(context, R.color.wifi_icon_tint))
            } else {
                iconBg.setBackgroundResource(R.drawable.bg_icon_circle_cell)
                icon.setImageResource(R.drawable.ic_cell)
                icon.setColorFilter(ContextCompat.getColor(context, R.color.cell_icon_tint))
            }

            title.text = observation.title
            subtitle.text = subtitleFor(observation)

            val rssi = observation.rssi
            if (rssi != null) {
                val signalQuality = qualityFor(observation.kind, rssi)
                signal.text = context.getString(R.string.signal_dbm, rssi)
                signal.setTextColor(ContextCompat.getColor(context, signalQuality.textColorRes))
                quality.text = context.getString(signalQuality.labelRes)
            } else {
                signal.text = context.getString(R.string.info_unavailable)
                signal.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                quality.text = ""
            }

            bindChips(observation, isWifi)

            detailsPanel.visibility = if (expanded) View.VISIBLE else View.GONE
            chevron.rotation = if (expanded) 180f else 0f
            chevron.contentDescription = context.getString(
                if (expanded) R.string.collapse_details else R.string.expand_details
            )

            if (expanded) {
                bindDetails(observation)
            } else {
                detailsPanel.removeAllViews()
            }

            itemView.setOnClickListener { onToggle() }
        }

        private fun bindChips(observation: Observation, isWifi: Boolean) {
            val context = itemView.context
            listOf(chipSecurity, chipFlag1, chipFlag2, chipState).forEach {
                it.visibility = View.GONE
            }

            if (isWifi) {
                val security = observation.security?.takeIf { it.isNotBlank() }
                if (security != null) {
                    val style = when (security.uppercase(Locale.US)) {
                        "WPA3", "WPA2" -> ChipStyle(R.drawable.bg_chip_good, R.color.chip_good_text)
                        "WPA" -> ChipStyle(R.drawable.bg_chip_warn, R.color.chip_warn_text)
                        "WEP", "OPEN" -> ChipStyle(R.drawable.bg_chip_bad, R.color.chip_bad_text)
                        else -> ChipStyle(R.drawable.bg_chip_neutral, R.color.chip_neutral_text)
                    }
                    setChip(chipSecurity, security, style)
                }

                val flags = observation.flags.orEmpty()
                    .split(" ")
                    .filter { it.isNotBlank() }
                    .filterNot { it.equals("OPEN", true) && security.equals("Open", true) }

                if (flags.isNotEmpty()) {
                    setChip(chipFlag1, flags[0], flagStyle(flags[0]))
                }
                if (flags.size == 2) {
                    setChip(chipFlag2, flags[1], flagStyle(flags[1]))
                } else if (flags.size > 2) {
                    setChip(
                        chipFlag2,
                        flags.drop(1).joinToString(" · "),
                        flagStyle(flags[1])
                    )
                }
            } else {
                val registered = observation.registered == true
                val style = if (registered) {
                    ChipStyle(R.drawable.bg_chip_good, R.color.chip_good_text)
                } else {
                    ChipStyle(R.drawable.bg_chip_neutral, R.color.chip_neutral_text)
                }
                setChip(
                    chipState,
                    context.getString(if (registered) R.string.chip_registered else R.string.chip_neighbor),
                    style
                )
            }
        }

        private fun flagStyle(flag: String): ChipStyle = when (flag.uppercase(Locale.US)) {
            "WEP", "OPEN" -> ChipStyle(R.drawable.bg_chip_bad, R.color.chip_bad_text)
            "WPS", "TKIP" -> ChipStyle(R.drawable.bg_chip_warn, R.color.chip_warn_text)
            else -> ChipStyle(R.drawable.bg_chip_neutral, R.color.chip_neutral_text)
        }

        private fun setChip(chip: TextView, text: String, style: ChipStyle) {
            chip.visibility = View.VISIBLE
            chip.text = text
            chip.setBackgroundResource(style.bgRes)
            chip.setTextColor(ContextCompat.getColor(chip.context, style.textColorRes))
        }

        private fun subtitleFor(observation: Observation): String {
            if (observation.kind == ObservationKind.WIFI) {
                val parts = listOfNotNull(
                    observation.bssid?.takeIf { it.isNotBlank() },
                    observation.channel?.let { "ch $it" },
                    observation.security?.takeIf { it.isNotBlank() }
                )
                return parts.joinToString(" · ").ifBlank { observation.details }
            }

            val parts = mutableListOf<String>()
            AreaLookup.labelFor(itemView.context, observation.latitude, observation.longitude)
                ?.takeIf { it.isNotBlank() }
                ?.let { parts += it }
            observation.lacTac
                ?.takeIf { it.isNotBlank() && it != "?" }
                ?.let { parts += "LAC/TAC $it" }
            observation.cidPci
                ?.takeIf { it.isNotBlank() && it != "?" }
                ?.let { parts += "Cell $it" }
            return parts.joinToString(" · ").ifBlank { observation.network ?: observation.title }
        }

        private fun bindDetails(observation: Observation) {
            val context = itemView.context
            val inflater = LayoutInflater.from(context)
            val unavailable = context.getString(R.string.info_unavailable)
            val rows = mutableListOf<DetailRow>()

            fun orUnavailable(value: String?): String =
                value?.takeIf { it.isNotBlank() && it != "?" } ?: unavailable

            if (observation.kind == ObservationKind.WIFI) {
                rows += DetailRow(
                    R.drawable.ic_wifi,
                    R.string.label_ssid,
                    observation.ssid?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.ssid_hidden)
                )
                rows += DetailRow(
                    R.drawable.ic_tag,
                    R.string.label_bssid,
                    orUnavailable(observation.bssid)
                )
                rows += DetailRow(
                    R.drawable.ic_router,
                    R.string.label_vendor,
                    vendorText(observation)
                )
                val channelText = when {
                    observation.channel != null && observation.frequencyMhz != null ->
                        context.getString(
                            R.string.channel_frequency,
                            observation.channel,
                            observation.frequencyMhz
                        )
                    observation.channel != null -> observation.channel.toString()
                    observation.frequencyMhz != null -> "${observation.frequencyMhz} MHz"
                    else -> unavailable
                }
                rows += DetailRow(R.drawable.ic_channel, R.string.label_channel, channelText)
                rows += signalRow(observation)
                rows += DetailRow(
                    R.drawable.ic_security,
                    R.string.label_security,
                    orUnavailable(observation.security)
                )
                rows += DetailRow(
                    R.drawable.ic_warning,
                    R.string.label_flags,
                    observation.flags?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.info_none)
                )
            } else {
                rows += DetailRow(
                    R.drawable.ic_cell,
                    R.string.label_network,
                    orUnavailable(observation.network)
                )
                val area = AreaLookup.labelFor(
                    context,
                    observation.latitude,
                    observation.longitude
                )
                rows += DetailRow(
                    R.drawable.ic_pin,
                    R.string.label_area,
                    area ?: context.getString(R.string.area_unavailable)
                )
                val mcc = observation.mcc
                val mnc = observation.mnc
                val mccMnc = if (
                    !mcc.isNullOrBlank() && !mnc.isNullOrBlank() && mcc != "?" && mnc != "?"
                ) {
                    context.getString(R.string.mcc_mnc, mcc, mnc)
                } else {
                    unavailable
                }
                rows += DetailRow(R.drawable.ic_tag, R.string.label_mcc_mnc, mccMnc)
                rows += DetailRow(
                    R.drawable.ic_channel,
                    R.string.label_lac_tac,
                    orUnavailable(observation.lacTac)
                )
                rows += DetailRow(
                    R.drawable.ic_pin,
                    R.string.label_cid_pci,
                    orUnavailable(observation.cidPci)
                )
                rows += signalRow(observation)
                rows += DetailRow(
                    R.drawable.ic_check,
                    R.string.label_state,
                    context.getString(
                        if (observation.registered == true) {
                            R.string.state_registered
                        } else {
                            R.string.state_neighbor
                        }
                    )
                )
            }

            rows += DetailRow(R.drawable.ic_pin, R.string.label_location, locationText(observation))
            rows += DetailRow(
                R.drawable.ic_clock,
                R.string.label_observed,
                formatTimestamp(observation.timestampUtc)
            )

            detailsPanel.removeAllViews()
            rows.forEach { row ->
                val rowView = inflater.inflate(R.layout.item_detail_row, detailsPanel, false)
                rowView.findViewById<ImageView>(R.id.detail_icon).setImageResource(row.iconRes)
                rowView.findViewById<TextView>(R.id.detail_label).setText(row.labelRes)
                rowView.findViewById<TextView>(R.id.detail_value).text = row.value
                detailsPanel.addView(rowView)
            }
        }

        private fun signalRow(observation: Observation): DetailRow {
            val context = itemView.context
            val rssi = observation.rssi
            val value = if (rssi == null) {
                context.getString(R.string.info_unavailable)
            } else {
                val signalQuality = qualityFor(observation.kind, rssi)
                "${context.getString(R.string.signal_dbm, rssi)} · " +
                    context.getString(signalQuality.labelRes)
            }
            return DetailRow(R.drawable.ic_signal, R.string.label_rssi, value)
        }

        private fun vendorText(observation: Observation): String {
            val context = itemView.context
            if (ExportUtils.isRandomized(observation)) {
                return context.getString(R.string.vendor_randomized)
            }
            return ExportUtils.vendorFor(observation)
                ?: context.getString(R.string.vendor_unknown)
        }

        private fun locationText(observation: Observation): String {
            val context = itemView.context
            val latitude = observation.latitude
            val longitude = observation.longitude
            if (latitude == null || longitude == null) {
                return context.getString(R.string.info_unavailable)
            }
            val accuracy = observation.accuracyM
            return if (accuracy != null && !accuracy.isNaN()) {
                context.getString(
                    R.string.location_format,
                    latitude,
                    longitude,
                    accuracy.toDouble()
                )
            } else {
                context.getString(R.string.location_format_no_accuracy, latitude, longitude)
            }
        }

        private fun formatTimestamp(timestampUtc: String): String {
            if (timestampUtc.isBlank()) {
                return itemView.context.getString(R.string.info_unavailable)
            }
            return timestampUtc.replace("T", " ").replace("Z", " UTC")
        }
    }

    private data class DetailRow(val iconRes: Int, val labelRes: Int, val value: String)

    private data class Quality(val labelRes: Int, val textColorRes: Int)

    private fun qualityFor(kind: ObservationKind, rssi: Int): Quality = when (kind) {
        ObservationKind.WIFI -> when {
            rssi >= -55 -> Quality(R.string.quality_excellent, R.color.chip_good_text)
            rssi >= -67 -> Quality(R.string.quality_good, R.color.chip_good_text)
            rssi >= -78 -> Quality(R.string.quality_fair, R.color.chip_warn_text)
            else -> Quality(R.string.quality_weak, R.color.chip_bad_text)
        }
        ObservationKind.CELL -> when {
            rssi >= -85 -> Quality(R.string.quality_excellent, R.color.chip_good_text)
            rssi >= -95 -> Quality(R.string.quality_good, R.color.chip_good_text)
            rssi >= -105 -> Quality(R.string.quality_fair, R.color.chip_warn_text)
            else -> Quality(R.string.quality_weak, R.color.chip_bad_text)
        }
    }
}
