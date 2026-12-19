package org.signalscout.app

import android.os.Bundle
import android.content.SharedPreferences
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.math.roundToInt

class LearnActivity : AppCompatActivity() {

    private data class Lesson(
        val iconRes: Int,
        val iconBgRes: Int,
        val iconTintRes: Int,
        val titleRes: Int,
        val summaryRes: Int,
        val severityRes: Int,
        val severityBgRes: Int,
        val severityTextRes: Int,
        val sections: List<Triple<Int, Int, Int>>
    )

    private lateinit var prefs: SharedPreferences

    private val lessons = listOf(
        Lesson(
            iconRes = R.drawable.ic_wifi,
            iconBgRes = R.drawable.bg_icon_circle_bad,
            iconTintRes = R.color.icon_bad_tint,
            titleRes = R.string.lesson_wep_title,
            summaryRes = R.string.lesson_wep_summary,
            severityRes = R.string.lesson_wep_severity,
            severityBgRes = R.drawable.bg_chip_bad,
            severityTextRes = R.color.chip_bad_text,
            sections = listOf(
                Triple(R.string.lesson_how_it_works, R.string.lesson_wep_how, R.drawable.ic_channel),
                Triple(R.string.lesson_why_it_is_weak, R.string.lesson_wep_why, R.drawable.ic_warning),
                Triple(R.string.lesson_what_to_do, R.string.lesson_wep_fix, R.drawable.ic_check)
            )
        ),
        Lesson(
            iconRes = R.drawable.ic_key,
            iconBgRes = R.drawable.bg_icon_circle_bad,
            iconTintRes = R.color.icon_bad_tint,
            titleRes = R.string.lesson_wps_title,
            summaryRes = R.string.lesson_wps_summary,
            severityRes = R.string.lesson_wps_severity,
            severityBgRes = R.drawable.bg_chip_bad,
            severityTextRes = R.color.chip_bad_text,
            sections = listOf(
                Triple(R.string.lesson_how_it_works, R.string.lesson_wps_how, R.drawable.ic_channel),
                Triple(R.string.lesson_why_it_is_weak, R.string.lesson_wps_why, R.drawable.ic_warning),
                Triple(R.string.lesson_what_to_do, R.string.lesson_wps_fix, R.drawable.ic_check)
            )
        ),
        Lesson(
            iconRes = R.drawable.ic_warning,
            iconBgRes = R.drawable.bg_icon_circle_warn,
            iconTintRes = R.color.icon_warn_tint,
            titleRes = R.string.lesson_tkip_title,
            summaryRes = R.string.lesson_tkip_summary,
            severityRes = R.string.lesson_tkip_severity,
            severityBgRes = R.drawable.bg_chip_warn,
            severityTextRes = R.color.chip_warn_text,
            sections = listOf(
                Triple(R.string.lesson_how_it_works, R.string.lesson_tkip_how, R.drawable.ic_channel),
                Triple(R.string.lesson_why_it_is_weak, R.string.lesson_tkip_why, R.drawable.ic_warning),
                Triple(R.string.lesson_what_to_do, R.string.lesson_tkip_fix, R.drawable.ic_check)
            )
        ),
        Lesson(
            iconRes = R.drawable.ic_wifi,
            iconBgRes = R.drawable.bg_icon_circle_bad,
            iconTintRes = R.color.icon_bad_tint,
            titleRes = R.string.lesson_open_title,
            summaryRes = R.string.lesson_open_summary,
            severityRes = R.string.lesson_open_severity,
            severityBgRes = R.drawable.bg_chip_bad,
            severityTextRes = R.color.chip_bad_text,
            sections = listOf(
                Triple(R.string.lesson_how_it_works, R.string.lesson_open_how, R.drawable.ic_channel),
                Triple(R.string.lesson_why_it_is_weak, R.string.lesson_open_why, R.drawable.ic_warning),
                Triple(R.string.lesson_what_to_do, R.string.lesson_open_fix, R.drawable.ic_check)
            )
        ),
        Lesson(
            iconRes = R.drawable.ic_security,
            iconBgRes = R.drawable.bg_icon_circle_good,
            iconTintRes = R.color.icon_good_tint,
            titleRes = R.string.lesson_wpa3_title,
            summaryRes = R.string.lesson_wpa3_summary,
            severityRes = R.string.lesson_wpa3_severity,
            severityBgRes = R.drawable.bg_chip_good,
            severityTextRes = R.color.chip_good_text,
            sections = listOf(
                Triple(R.string.lesson_how_it_works, R.string.lesson_wpa3_how, R.drawable.ic_channel),
                Triple(R.string.lesson_why_it_is_weak, R.string.lesson_wpa3_why, R.drawable.ic_warning),
                Triple(R.string.lesson_what_to_do, R.string.lesson_wpa3_fix, R.drawable.ic_check)
            )
        )
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_learn)

        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)

        findViewById<View>(R.id.learn_back).setOnClickListener { finish() }

        val scroll = findViewById<ScrollView>(R.id.learn_scroll)
        scroll.post { scroll.scrollTo(0, 0) }

        buildLessons()
        setupWpsDemo()
        setupDictionaryDemo()
        setupChecklist()
    }

    private fun buildLessons() {
        val container = findViewById<LinearLayout>(R.id.lessons_container)
        val inflater = LayoutInflater.from(this)

        lessons.forEachIndexed { index, lesson ->
            val card = inflater.inflate(R.layout.item_lesson, container, false)
            val iconBg = card.findViewById<View>(R.id.lesson_icon_bg)
            val icon = card.findViewById<ImageView>(R.id.lesson_icon)
            val title = card.findViewById<TextView>(R.id.lesson_title)
            val summary = card.findViewById<TextView>(R.id.lesson_summary)
            val severity = card.findViewById<TextView>(R.id.lesson_severity)
            val chevron = card.findViewById<ImageView>(R.id.lesson_chevron)
            val body = card.findViewById<LinearLayout>(R.id.lesson_body)

            iconBg.setBackgroundResource(lesson.iconBgRes)
            icon.setImageResource(lesson.iconRes)
            icon.setColorFilter(ContextCompat.getColor(this, lesson.iconTintRes))
            title.setText(lesson.titleRes)
            summary.setText(lesson.summaryRes)
            severity.setText(lesson.severityRes)
            severity.setBackgroundResource(lesson.severityBgRes)
            severity.setTextColor(ContextCompat.getColor(this, lesson.severityTextRes))

            lesson.sections.forEachIndexed { sectionIndex, (labelRes, textRes, sectionIconRes) ->
                body.addView(
                    buildSectionRow(
                        label = getString(labelRes),
                        text = getString(textRes),
                        iconRes = sectionIconRes,
                        showTopMargin = sectionIndex > 0
                    )
                )
            }

            var expanded = index == 0
            fun render() {
                body.visibility = if (expanded) View.VISIBLE else View.GONE
                chevron.rotation = if (expanded) 180f else 0f
            }
            render()

            card.setOnClickListener {
                expanded = !expanded
                render()
            }
            container.addView(card)
        }
    }

    private fun buildSectionRow(
        label: String,
        text: String,
        iconRes: Int,
        showTopMargin: Boolean
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = if (showTopMargin) dp(10) else 0 }
        }

        val icon = ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(ContextCompat.getColor(this@LearnActivity, R.color.brand))
            layoutParams = LinearLayout.LayoutParams(dp(15), dp(15)).apply {
                topMargin = dp(2)
            }
        }

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply { marginStart = dp(8) }
        }

        val labelView = TextView(this).apply {
            this.text = label
            setTextColor(ContextCompat.getColor(this@LearnActivity, R.color.brand))
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
        }

        val bodyView = TextView(this).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(this@LearnActivity, R.color.text_secondary))
            textSize = 13f
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) }
        }

        texts.addView(labelView)
        texts.addView(bodyView)
        row.addView(icon)
        row.addView(texts)
        return row
    }

    private fun setupWpsDemo() {
        val seek = findViewById<SeekBar>(R.id.wps_speed)
        val result = findViewById<TextView>(R.id.wps_result)

        fun update() {
            val speed = seek.progress + 1
            val seconds = WPS_EFFECTIVE_PINS.toDouble() / speed
            result.text = getString(R.string.demo_wps_result, speed, formatDuration(seconds))
        }

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) = update()
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        update()
    }

    private fun formatDuration(seconds: Double): String = when {
        seconds < 60 -> getString(R.string.duration_seconds, seconds)
        seconds < 3600 -> getString(R.string.duration_minutes, seconds / 60)
        seconds < 86_400 -> getString(R.string.duration_hours, seconds / 3600)
        else -> getString(R.string.duration_days, seconds / 86_400)
    }

    private fun setupDictionaryDemo() {
        val button = findViewById<TextView>(R.id.demo_dict_run)
        val result = findViewById<TextView>(R.id.demo_dict_result)

        button.setOnClickListener {
            button.isEnabled = false
            button.alpha = 0.6f
            result.visibility = View.VISIBLE
            result.text = getString(R.string.demo_dict_running)

            lifecycleScope.launch {
                val outcome = withContext(Dispatchers.Default) { runSyntheticDemo() }
                result.text = if (outcome.found != null) {
                    getString(
                        R.string.demo_dict_result_found,
                        outcome.found,
                        outcome.attempts,
                        outcome.elapsedMs
                    )
                } else {
                    getString(R.string.demo_dict_result_none, outcome.attempts)
                }
                button.isEnabled = true
                button.alpha = 1f
            }
        }
    }

    private data class DemoOutcome(val found: String?, val attempts: Int, val elapsedMs: Long)

    private fun runSyntheticDemo(): DemoOutcome {
        val ssid = DEMO_SSID
        val targetPassphrase = DEMO_PASSPHRASE
        val candidates = DEMO_WORDLIST

        val targetPmk = derivePmk(targetPassphrase, ssid)
        val started = System.currentTimeMillis()
        var attempts = 0

        for (candidate in candidates) {
            attempts++
            val candidatePmk = derivePmk(candidate, ssid)
            if (candidatePmk.contentEquals(targetPmk)) {
                return DemoOutcome(
                    found = candidate,
                    attempts = attempts,
                    elapsedMs = (System.currentTimeMillis() - started).coerceAtLeast(1)
                )
            }
        }

        return DemoOutcome(
            found = null,
            attempts = attempts,
            elapsedMs = (System.currentTimeMillis() - started).coerceAtLeast(1)
        )
    }

    private fun derivePmk(passphrase: String, ssid: String): ByteArray {
        val spec = PBEKeySpec(passphrase.toCharArray(), ssid.toByteArray(Charsets.UTF_8), 4096, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun setupChecklist() {
        val progress = findViewById<TextView>(R.id.checklist_progress)
        val boxes = CHECKLIST_IDS.map { findViewById<CheckBox>(it) }

        fun persist() {
            val done = boxes.count { it.isChecked }
            progress.text = getString(R.string.checklist_progress, done, boxes.size)
            prefs.edit().apply {
                boxes.forEach { box ->
                    putBoolean("check_${box.id}", box.isChecked)
                }
            }.apply()
        }

        boxes.forEach { box ->
            box.isChecked = prefs.getBoolean("check_${box.id}", false)
            box.setOnClickListener { persist() }
        }

        val done = boxes.count { it.isChecked }
        progress.text = getString(R.string.checklist_progress, done, boxes.size)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val PREFS_NAME = "learn_checklist"
        private const val WPS_EFFECTIVE_PINS = 10_000_000
        private const val DEMO_SSID = "DemoLab"
        private const val DEMO_PASSPHRASE = "sunshine"

        private val DEMO_WORDLIST = listOf(
            "password", "12345678", "qwerty123", "letmein1", "welcome1",
            "sunshine", "football", "iloveyou", "admin123", "changeme",
            "dragon12", "monkey12", "abc12345", "trustno1", "baseball",
            "princess", "shadow12", "master12", "superman", "passw0rd"
        )

        private val CHECKLIST_IDS = listOf(
            R.id.check_wpa3,
            R.id.check_wps_off,
            R.id.check_tkip_off,
            R.id.check_password,
            R.id.check_firmware,
            R.id.check_guest
        )
    }
}
