package org.signalscout.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Offline survey map. Plots observations by latitude/longitude on a plain
 * canvas with a coordinate grid and a scale bar. No tile server and no network
 * access, which keeps the app free of the INTERNET permission.
 */
class SurveyMapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onSelectionChanged: ((Observation?) -> Unit)? = null

    private val density = resources.displayMetrics.density

    private var observations: List<Observation> = emptyList()
    private var selected: Observation? = null

    private var deviceLat: Double? = null
    private var deviceLon: Double? = null
    private var deviceAccuracy: Float? = null
    private var userAdjusted = false

    private var centerLat = 0.0
    private var centerLon = 0.0
    private var pxPerDegLon = 2_000f
    private var fitted = false

    private val wifiColor = 0xFF6D28D9.toInt()
    private val cellColor = 0xFF2563EB.toInt()
    private val deviceColor = 0xFF0A0A0A.toInt()

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE5E5E5.toInt()
        strokeWidth = 1f * density
        style = Paint.Style.STROKE
    }
    private val gridLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFA3A3A3.toInt()
        textSize = 9f * density
    }
    private val accuracyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val markerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val markerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val selectedRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = 0xFF0A0A0A.toInt()
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0A0A0A.toInt()
        textSize = 11f * density
        isFakeBoldText = true
    }
    private val labelBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xF2FFFFFF.toInt()
    }
    private val scaleBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF404040.toInt()
        strokeWidth = 2f * density
        style = Paint.Style.STROKE
    }
    private val scaleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF404040.toInt()
        textSize = 10f * density
    }
    private val deviceFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = deviceColor
        style = Paint.Style.FILL
    }
    private val deviceHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val deviceRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = deviceColor
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val deviceLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0A0A0A.toInt()
        textSize = 10f * density
        isFakeBoldText = true
    }

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                userAdjusted = true
                centerLon -= (distanceX / pxPerDegLon).toDouble()
                centerLat += (distanceY / latPxPerDeg()).toDouble()
                invalidate()
                return true
            }

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                performClick()
                selectAt(e.x, e.y)
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                userAdjusted = true
                zoomAround(e.x, e.y, 1.8f)
                return true
            }
        }
    )

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                userAdjusted = true
                zoomAround(detector.focusX, detector.focusY, detector.scaleFactor)
                return true
            }
        }
    )

    init {
        isClickable = true
    }

    fun setObservations(items: List<Observation>) {
        observations = items
        selected = null
        fitted = false
        if (width > 0 && height > 0) {
            fitToObservations()
        }
        invalidate()
    }

    fun selectedObservation(): Observation? = selected

    fun hasDeviceLocation(): Boolean = deviceLat != null && deviceLon != null

    private fun hasAnchor(): Boolean =
        hasDeviceLocation() || observations.any { it.latitude != null && it.longitude != null }

    /**
     * Sets the device's own position (drawn as a "You" dot). Passing nulls
     * clears it. The view refits automatically unless the user has panned or
     * zoomed since the last fit.
     */
    fun setDeviceLocation(lat: Double?, lon: Double?, accuracyM: Float?) {
        deviceLat = lat
        deviceLon = lon
        deviceAccuracy = accuracyM
        if (!userAdjusted) {
            fitToObservations()
        } else {
            invalidate()
        }
    }

    fun fitToObservations() {
        // Before the first layout the view has no size; fitting then would
        // clamp the scale to MIN_SCALE. Leave fitted=false so onSizeChanged
        // performs the real fit.
        if (width == 0 || height == 0) {
            fitted = false
            return
        }
        userAdjusted = false
        val points = observations
            .filter { it.latitude != null && it.longitude != null }
            .map { it.latitude!! to it.longitude!! }
            .toMutableList()
        val devLat = deviceLat
        val devLon = deviceLon
        if (devLat != null && devLon != null) {
            points += devLat to devLon
        }

        if (points.isEmpty()) {
            centerLat = 0.0
            centerLon = 0.0
            pxPerDegLon = 2_000f
            fitted = true
            invalidate()
            return
        }

        val minLat = points.minOf { it.first }
        val maxLat = points.maxOf { it.first }
        val minLon = points.minOf { it.second }
        val maxLon = points.maxOf { it.second }

        centerLat = (minLat + maxLat) / 2.0
        centerLon = (minLon + maxLon) / 2.0

        val latSpan = max(MIN_SPAN_DEG, maxLat - minLat)
        val lonSpan = max(MIN_SPAN_DEG, maxLon - minLon)
        val padding = 1.5

        val scaleForLon = (width / (lonSpan * padding)).toFloat()
        val scaleForLat =
            (height / (latSpan * padding)).toFloat() * cos(Math.toRadians(centerLat)).toFloat()

        pxPerDegLon = min(scaleForLon, scaleForLat).coerceIn(MIN_SCALE, MAX_SCALE)
        fitted = true
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!fitted || !userAdjusted) {
            fitToObservations()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        scaleDetector.onTouchEvent(event)
        if (!scaleDetector.isInProgress) {
            gestureDetector.onTouchEvent(event)
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        // Nothing meaningful to plot until there is a device fix or at least
        // one located observation; avoid drawing a grid around 0,0.
        if (!hasAnchor()) return

        drawGrid(canvas)
        drawAccuracyCircles(canvas)
        drawMarkers(canvas)
        drawDeviceLocation(canvas)
        drawScaleBar(canvas)
    }

    private fun drawGrid(canvas: Canvas) {
        val step = gridStepDegrees()
        if (step <= 0.0) return

        val halfLon = (width / 2f) / pxPerDegLon
        val halfLat = (height / 2f) / latPxPerDeg()
        val leftLon = centerLon - halfLon
        val rightLon = centerLon + halfLon
        val bottomLat = centerLat - halfLat
        val topLat = centerLat + halfLat

        var lon = ceil(leftLon / step) * step
        while (lon <= rightLon) {
            val x = project(centerLat, lon).x
            canvas.drawLine(x, 0f, x, height.toFloat(), gridPaint)
            canvas.drawText(formatDegrees(lon, step), x + 3f * density, 12f * density, gridLabelPaint)
            lon += step
        }

        var lat = ceil(bottomLat / step) * step
        while (lat <= topLat) {
            val y = project(lat, centerLon).y
            canvas.drawLine(0f, y, width.toFloat(), y, gridPaint)
            canvas.drawText(formatDegrees(lat, step), 3f * density, y - 3f * density, gridLabelPaint)
            lat += step
        }
    }

    private fun drawAccuracyCircles(canvas: Canvas) {
        val metersPerPixel = metersPerPixel()
        if (metersPerPixel <= 0.0) return

        observations.forEach { observation ->
            val lat = observation.latitude ?: return@forEach
            val lon = observation.longitude ?: return@forEach
            val accuracy = observation.accuracyM?.toDouble() ?: return@forEach
            if (accuracy <= 0.0 || accuracy.isNaN()) return@forEach

            val center = project(lat, lon)
            val radius = (accuracy / metersPerPixel).toFloat()
                .coerceIn(2f * density, 600f * density)

            accuracyPaint.color = if (observation.kind == ObservationKind.WIFI) {
                0x146D28D9
            } else {
                0x142563EB
            }
            canvas.drawCircle(center.x, center.y, radius, accuracyPaint)
        }

        val devLat = deviceLat
        val devLon = deviceLon
        val devAccuracy = deviceAccuracy?.toDouble()
        if (devLat != null && devLon != null && devAccuracy != null &&
            devAccuracy > 0.0 && !devAccuracy.isNaN()
        ) {
            val center = project(devLat, devLon)
            val radius = (devAccuracy / metersPerPixel).toFloat()
                .coerceIn(2f * density, 600f * density)
            accuracyPaint.color = 0x1F7C3AED
            canvas.drawCircle(center.x, center.y, radius, accuracyPaint)
        }
    }

    private fun drawDeviceLocation(canvas: Canvas) {
        val lat = deviceLat ?: return
        val lon = deviceLon ?: return
        val center = project(lat, lon)

        deviceRing.alpha = 70
        canvas.drawCircle(center.x, center.y, 15f * density, deviceRing)
        deviceRing.alpha = 255
        canvas.drawCircle(center.x, center.y, 10f * density, deviceHalo)
        canvas.drawCircle(center.x, center.y, 10f * density, deviceRing)
        canvas.drawCircle(center.x, center.y, 6.5f * density, deviceFill)

        val label = context.getString(R.string.map_you)
        val padding = 3f * density
        val textWidth = deviceLabelPaint.measureText(label)
        val textHeight = deviceLabelPaint.textSize
        var left = center.x + 15f * density
        var top = center.y - textHeight / 2f - padding
        if (left + textWidth + padding * 2 > width) {
            left = center.x - textWidth - padding * 2 - 15f * density
        }
        if (top < 0f) {
            top = center.y + 14f * density
        }

        canvas.drawRoundRect(
            left,
            top,
            left + textWidth + padding * 2,
            top + textHeight + padding * 2,
            3f * density,
            3f * density,
            labelBg
        )
        canvas.drawText(label, left + padding, top + textHeight, deviceLabelPaint)
    }

    private fun drawMarkers(canvas: Canvas) {
        val located = observations.filter { it.latitude != null && it.longitude != null }
        val ordered = located.sortedBy { it === selected }

        ordered.forEach { observation ->
            val center = project(observation.latitude!!, observation.longitude!!)
            val isWifi = observation.kind == ObservationKind.WIFI
            val radius = if (observation === selected) 9f * density else 6.5f * density

            markerFill.color = if (isWifi) wifiColor else cellColor
            canvas.drawCircle(center.x, center.y, radius, markerFill)
            canvas.drawCircle(center.x, center.y, radius, markerStroke)

            if (observation === selected) {
                canvas.drawCircle(center.x, center.y, radius + 5f * density, selectedRing)
                drawLabel(canvas, observation, center)
            }
        }
    }

    private fun drawLabel(canvas: Canvas, observation: Observation, center: PointF) {
        val text = if (observation.kind == ObservationKind.WIFI) {
            observation.ssid?.takeIf { it.isNotBlank() } ?: "(hidden)"
        } else {
            listOfNotNull(observation.network, observation.cidPci).joinToString(" ")
        }
        if (text.isBlank()) return

        val padding = 4f * density
        val textWidth = labelPaint.measureText(text)
        val textHeight = labelPaint.textSize

        var left = center.x + 12f * density
        var top = center.y - textHeight - 8f * density
        if (left + textWidth + padding * 2 > width) {
            left = center.x - textWidth - padding * 2 - 12f * density
        }
        if (top < 0f) {
            top = center.y + 10f * density
        }

        canvas.drawRoundRect(
            left,
            top,
            left + textWidth + padding * 2,
            top + textHeight + padding * 2,
            4f * density,
            4f * density,
            labelBg
        )
        canvas.drawText(text, left + padding, top + textHeight, labelPaint)
    }

    private fun drawScaleBar(canvas: Canvas) {
        val metersPerPixel = metersPerPixel()
        if (metersPerPixel <= 0.0) return

        var chosen = DISTANCES.last()
        for (distance in DISTANCES) {
            val px = distance / metersPerPixel
            if (px in 55.0..190.0) {
                chosen = distance
                break
            }
        }

        val barPx = (chosen / metersPerPixel).toFloat()
        val left = 16f * density
        val bottom = height - 18f * density

        canvas.drawLine(left, bottom, left + barPx, bottom, scaleBarPaint)
        canvas.drawLine(left, bottom - 4f * density, left, bottom + 4f * density, scaleBarPaint)
        canvas.drawLine(
            left + barPx,
            bottom - 4f * density,
            left + barPx,
            bottom + 4f * density,
            scaleBarPaint
        )

        val label = if (chosen >= 1_000) {
            "${(chosen / 1_000).toInt()} km"
        } else {
            "${chosen.toInt()} m"
        }
        canvas.drawText(label, left, bottom - 7f * density, scaleTextPaint)
    }

    private fun selectAt(x: Float, y: Float) {
        val hitRadius = 20f * density
        var best: Observation? = null
        var bestDistance = hitRadius

        observations.forEach { observation ->
            val lat = observation.latitude ?: return@forEach
            val lon = observation.longitude ?: return@forEach
            val point = project(lat, lon)
            val distance = kotlin.math.hypot(point.x - x, point.y - y)
            if (distance <= bestDistance) {
                bestDistance = distance
                best = observation
            }
        }

        if (best !== selected) {
            selected = best
            invalidate()
            onSelectionChanged?.invoke(selected)
        }
    }

    private fun zoomAround(focusX: Float, focusY: Float, factor: Float) {
        val before = unproject(focusX, focusY)
        pxPerDegLon = (pxPerDegLon * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        val after = unproject(focusX, focusY)
        centerLat += before.first - after.first
        centerLon += before.second - after.second
        invalidate()
    }

    private fun project(lat: Double, lon: Double): PointF {
        val x = width / 2f + ((lon - centerLon) * pxPerDegLon).toFloat()
        val y = height / 2f - ((lat - centerLat) * latPxPerDeg()).toFloat()
        return PointF(x, y)
    }

    private fun unproject(x: Float, y: Float): Pair<Double, Double> {
        val lat = centerLat - ((y - height / 2f) / latPxPerDeg()).toDouble()
        val lon = centerLon + ((x - width / 2f) / pxPerDegLon).toDouble()
        return lat to lon
    }

    private fun latPxPerDeg(): Float {
        val cosLat = cos(Math.toRadians(centerLat)).toFloat()
        return if (cosLat < 0.01f) pxPerDegLon / 0.01f else pxPerDegLon / cosLat
    }

    private fun metersPerPixel(): Double {
        val cosLat = cos(Math.toRadians(centerLat))
        if (cosLat < 0.000001) return 0.0
        return METERS_PER_DEGREE * cosLat / pxPerDegLon
    }

    private fun gridStepDegrees(): Double {
        if (pxPerDegLon <= 0f) return 0.0
        val target = 110.0 / pxPerDegLon
        val exponent = floor(log10(target))
        val base = 10.0.pow(exponent)
        val multiplier = when {
            base * 1.0 >= target -> 1.0
            base * 2.0 >= target -> 2.0
            base * 5.0 >= target -> 5.0
            else -> 10.0
        }
        return base * multiplier
    }

    private fun formatDegrees(value: Double, step: Double): String {
        val decimals = when {
            step >= 1.0 -> 0
            step >= 0.1 -> 1
            step >= 0.01 -> 2
            step >= 0.001 -> 3
            else -> 4
        }
        return String.format(java.util.Locale.US, "%.${decimals}f", value)
    }

    companion object {
        private const val METERS_PER_DEGREE = 111_320.0
        private const val MIN_SPAN_DEG = 0.0008
        private const val MIN_SCALE = 300f
        private const val MAX_SCALE = 400_000f

        private val DISTANCES = doubleArrayOf(
            5.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0,
            1_000.0, 2_000.0, 5_000.0, 10_000.0, 20_000.0,
            50_000.0, 100_000.0
        )
    }
}
