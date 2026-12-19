package org.signalscout.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan

/**
 * Offline interactive survey map. Everything is rendered locally with no tile
 * server and no network access.
 *
 * Modes:
 *  - 2D: flat coordinate-grid plot (ARTEX light style).
 *  - 3D: perspective tilt with two-finger rotate; grid and pins are projected
 *    onto a ground plane with a vanishing horizon.
 *  - Satellite: bundled NASA Blue Marble world imagery plus a higher-detail
 *    NASA Landsat mosaic for the Lagos region.
 *  - Terrain: bundled NASA ASTER shaded-relief world and Lagos relief.
 */
class SurveyMapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class MapMode { TWO_D, THREE_D, SATELLITE, TERRAIN }

    var onSelectionChanged: ((Observation?) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity

    private var observations: List<Observation> = emptyList()
    private var selected: Observation? = null

    private var deviceLat: Double? = null
    private var deviceLon: Double? = null
    private var deviceAccuracy: Float? = null
    private var userAdjusted = false
    private var fitted = false
    private var autoRegional = false

    private var mode = MapMode.TWO_D

    // Camera, in normalized Web Mercator coordinates ([0,1], y down).
    private var centerX = 0.5
    private var centerY = 0.5
    private var worldPx = 512.0

    // 3D camera.
    private var tiltDeg = 54.0
    private var bearingDeg = -24.0

    // Bundled raster basemaps (decoded lazily when a raster mode is used).
    private var satWorld: Bitmap? = null
    private var satLagos: Bitmap? = null
    private var satGhana: Bitmap? = null
    private var terrainWorld: Bitmap? = null
    private var terrainLagos: Bitmap? = null
    private var terrainGhana: Bitmap? = null

    // Device artwork for map pins (bundled locally).
    private var iconRouterGeneric: Bitmap? = null
    private var iconRouterHuawei: Bitmap? = null
    private var iconRouterZte: Bitmap? = null
    private var iconCellTower: Bitmap? = null
    private var iconsLoaded = false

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
        textSize = 9f * scaledDensity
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
        textSize = 11f * scaledDensity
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
        textSize = 10f * scaledDensity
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
        textSize = 10f * scaledDensity
        isFakeBoldText = true
    }
    private val rasterPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val badgeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val badgeBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val badgeClipPath = Path()
    private val clusterTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val skyPaint = Paint()
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33000000
        style = Paint.Style.FILL
    }
    private val pinStemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val compassBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xF2FFFFFF.toInt()
        style = Paint.Style.FILL
    }
    private val compassStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE5E5E5.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val compassArrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0A0A0A.toInt()
        style = Paint.Style.FILL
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
                panBy(-distanceX, -distanceY)
                userAdjusted = true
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

    // Two-finger gesture state (pinch zoom + rotate in 3D).
    private var multiTouch = false
    private var lastSpan = 0f
    private var lastAngle = 0f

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

    fun currentMode(): MapMode = mode

    fun setMode(newMode: MapMode) {
        if (mode == newMode) return
        val previous = mode
        mode = newMode
        if (newMode == MapMode.THREE_D) {
            bearingDeg = -24.0
            tiltDeg = 54.0
        }
        if (newMode == MapMode.SATELLITE || newMode == MapMode.TERRAIN) {
            ensureRasters()
            if (width > 0) {
                val span = width * metersPerPixel()
                if (span < RASTER_REGIONAL_TRIGGER_M) {
                    val targetWorldPx = width * EARTH_CIRC *
                        max(0.05, cos(Math.toRadians(centerLat()))) / RASTER_REGIONAL_SPAN_M
                    worldPx = targetWorldPx.coerceIn(
                        MIN_WORLD_PX,
                        rasterMaxWorldPx(RASTER_MIN_SPAN_M)
                    )
                    autoRegional = true
                    userAdjusted = true
                }
            }
        } else if ((previous == MapMode.SATELLITE || previous == MapMode.TERRAIN) &&
            autoRegional
        ) {
            autoRegional = false
            fitted = false
            fitToObservations()
            return
        }
        invalidate()
    }

    /**
     * Sets the device's own position (drawn as a "You" marker). Passing nulls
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
        if (width == 0 || height == 0) {
            fitted = false
            return
        }
        userAdjusted = false
        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        observations.forEach { observation ->
            val lat = observation.latitude
            val lon = observation.longitude
            if (lat != null && lon != null) {
                xs.add(mercX(lon))
                ys.add(mercY(lat))
            }
        }
        val devLat = deviceLat
        val devLon = deviceLon
        if (devLat != null && devLon != null) {
            xs.add(mercX(devLon))
            ys.add(mercY(devLat))
        }

        if (xs.isEmpty()) {
            centerX = 0.5
            centerY = 0.5
            worldPx = width.toDouble()
            fitted = true
            invalidate()
            return
        }

        val minX = xs.min()
        val maxX = xs.max()
        val minY = ys.min()
        val maxY = ys.max()
        centerX = (minX + maxX) / 2.0
        centerY = (minY + maxY) / 2.0

        val spanX = max(MIN_SPAN_MERC, maxX - minX)
        val spanY = max(MIN_SPAN_MERC, maxY - minY)
        val padding = if (mode == MapMode.THREE_D) 2.0 else 1.5
        val pxForX = width / (spanX * padding)
        val pxForY = height / (spanY * padding)
        val upper = if (mode == MapMode.SATELLITE || mode == MapMode.TERRAIN) {
            rasterMaxWorldPx(RASTER_FIT_MIN_SPAN_M)
        } else {
            MAX_WORLD_PX
        }
        worldPx = min(pxForX, pxForY).coerceIn(MIN_WORLD_PX, upper)
        autoRegional = false
        clampCenter()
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
        if (event.pointerCount >= 2) {
            multiTouch = true
            val dx = event.getX(1) - event.getX(0)
            val dy = event.getY(1) - event.getY(0)
            val span = hypot(dx, dy)
            val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
            when (event.actionMasked) {
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE -> {
                    if (lastSpan > 0f && span > 0f) {
                        val factor = span / lastSpan
                        if (factor.isFinite() && factor > 0f) {
                            userAdjusted = true
                            zoomAround((event.getX(0) + event.getX(1)) / 2f,
                                (event.getY(0) + event.getY(1)) / 2f, factor)
                        }
                        if (mode == MapMode.THREE_D) {
                            var delta = angle - lastAngle
                            while (delta > 180f) delta -= 360f
                            while (delta < -180f) delta += 360f
                            bearingDeg = normalizeBearing(bearingDeg + delta)
                            invalidate()
                        }
                    }
                    lastSpan = span
                    lastAngle = angle
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    lastSpan = 0f
                }
            }
            return true
        }
        if (multiTouch) {
            if (event.actionMasked == MotionEvent.ACTION_UP ||
                event.actionMasked == MotionEvent.ACTION_CANCEL
            ) {
                multiTouch = false
                lastSpan = 0f
            }
            return true
        }
        gestureDetector.onTouchEvent(event)
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        if (!hasAnchor() && mode == MapMode.TWO_D) return

        when (mode) {
            MapMode.TWO_D -> draw2D(canvas)
            MapMode.THREE_D -> draw3D(canvas)
            MapMode.SATELLITE -> drawRasterMode(canvas, satellite = true)
            MapMode.TERRAIN -> drawRasterMode(canvas, satellite = false)
        }
        drawScaleBar(canvas)
        if (mode == MapMode.THREE_D) drawCompass(canvas)
    }

    private fun hasAnchor(): Boolean =
        hasDeviceLocation() || observations.any { it.latitude != null && it.longitude != null }

    // ---------------------------------------------------------------- 2D mode

    private fun draw2D(canvas: Canvas) {
        canvas.drawColor(0xFFFAFAFA.toInt())
        drawGridFlat(canvas)
        drawAccuracyFlat(canvas)
        drawMarkersFlat(canvas)
        drawDeviceFlat(canvas)
    }

    private fun drawGridFlat(canvas: Canvas) {
        if (worldPx <= 0.0) return
        val topLeft = unprojectFlat(0f, 0f)
        val bottomRight = unprojectFlat(width.toFloat(), height.toFloat())
        val latTop = topLeft.first
        val latBottom = bottomRight.first
        val lonLeft = topLeft.second
        val lonRight = bottomRight.second

        val stepMeters = niceMeters(max(1.0, metersPerPixel() * 130.0))
        val cosLat = max(0.01, cos(Math.toRadians(centerLat())))
        val stepLat = stepMeters / 111320.0
        val stepLon = stepMeters / (111320.0 * cosLat)
        if (stepLat <= 0.0 || stepLon <= 0.0) return

        // Longitude lines (vertical on a north-up mercator plot).
        var lon = ceil(lonLeft / stepLon) * stepLon
        var guard = 0
        while (lon <= lonRight && guard < 200) {
            val x = (width / 2.0 + (mercX(lon) - centerX) * worldPx).toFloat()
            if (x >= 0f && x <= width) {
                canvas.drawLine(x, 0f, x, height.toFloat(), gridPaint)
                canvas.drawText(
                    formatDegrees(lon, stepLon),
                    x + 3f * density,
                    12f * density,
                    gridLabelPaint
                )
            }
            lon += stepLon
            guard++
        }

        // Latitude lines.
        var lat = ceil(latBottom / stepLat) * stepLat
        guard = 0
        while (lat <= latTop && guard < 200) {
            val y = (height / 2.0 + (mercY(lat) - centerY) * worldPx).toFloat()
            if (y >= 0f && y <= height) {
                canvas.drawLine(0f, y, width.toFloat(), y, gridPaint)
                canvas.drawText(
                    formatDegrees(lat, stepLat),
                    3f * density,
                    y - 3f * density,
                    gridLabelPaint
                )
            }
            lat += stepLat
            guard++
        }
    }

    private fun drawAccuracyFlat(canvas: Canvas) {
        observations.forEach { observation ->
            val lat = observation.latitude ?: return@forEach
            val lon = observation.longitude ?: return@forEach
            val accuracy = observation.accuracyM?.toDouble() ?: return@forEach
            if (accuracy <= 0.0 || accuracy.isNaN()) return@forEach
            val center = projectFlat(lat, lon)
            val radiusDp = accuracyRadiusPx(lat, accuracy).toFloat()
                .coerceIn(2f * density, 600f * density)
            accuracyPaint.color = if (observation.kind == ObservationKind.WIFI) {
                0x146D28D9
            } else {
                0x142563EB
            }
            canvas.drawCircle(center.x, center.y, radiusDp, accuracyPaint)
        }
        drawDeviceAccuracyFlat(canvas)
    }

    private fun drawDeviceAccuracyFlat(canvas: Canvas) {
        val lat = deviceLat ?: return
        val lon = deviceLon ?: return
        val accuracy = deviceAccuracy?.toDouble() ?: return
        if (accuracy <= 0.0 || accuracy.isNaN()) return
        val center = projectFlat(lat, lon)
        val radius = accuracyRadiusPx(lat, accuracy).toFloat()
            .coerceIn(2f * density, 600f * density)
        accuracyPaint.color = 0x1F7C3AED
        canvas.drawCircle(center.x, center.y, radius, accuracyPaint)
    }

    private data class FlatCluster(
        val x: Float,
        val y: Float,
        val items: MutableList<Observation>
    )

    private fun flatClusters(): List<FlatCluster> {
        val threshold = 30f * density
        val result = ArrayList<FlatCluster>()
        observations.forEach { observation ->
            val lat = observation.latitude ?: return@forEach
            val lon = observation.longitude ?: return@forEach
            val p = projectFlat(lat, lon)
            val match = result.firstOrNull { hypot(it.x - p.x, it.y - p.y) <= threshold }
            if (match != null) {
                match.items.add(observation)
            } else {
                result.add(FlatCluster(p.x, p.y, mutableListOf(observation)))
            }
        }
        return result
    }

    private fun drawMarkersFlat(canvas: Canvas) {
        flatClusters().forEach { cluster ->
            val containsSelected = cluster.items.any { it === selected }
            if (cluster.items.size == 1) {
                val observation = cluster.items[0]
                val isWifi = observation.kind == ObservationKind.WIFI
                val isSelected = observation === selected
                val radius = (if (isSelected) 16f else 13f) * density
                val color = if (isWifi) wifiColor else cellColor
                drawDeviceBadge(canvas, cluster.x, cluster.y, radius, color, markerIcon(observation))
                if (isSelected) {
                    canvas.drawCircle(cluster.x, cluster.y, radius + 4f * density, selectedRing)
                    drawLabel(canvas, observation, cluster.x, cluster.y)
                }
            } else {
                val radius = 15f * density
                markerFill.color = 0xFF0A0A0A.toInt()
                canvas.drawCircle(cluster.x, cluster.y, radius, markerFill)
                canvas.drawCircle(cluster.x, cluster.y, radius, markerStroke)
                if (containsSelected) {
                    canvas.drawCircle(cluster.x, cluster.y, radius + 4f * density, selectedRing)
                }
                clusterTextPaint.textSize = 12f * scaledDensity
                val textY = cluster.y -
                    (clusterTextPaint.descent() + clusterTextPaint.ascent()) / 2f
                canvas.drawText(cluster.items.size.toString(), cluster.x, textY, clusterTextPaint)
            }
        }
    }

    private fun drawDeviceBadge(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        color: Int,
        icon: Bitmap?
    ) {
        badgeFill.color = Color.WHITE
        canvas.drawCircle(cx, cy, radius, badgeFill)
        val borderWidth = 2.2f * density
        val clipRadius = radius - borderWidth
        if (icon != null) {
            canvas.save()
            badgeClipPath.reset()
            badgeClipPath.addCircle(cx, cy, clipRadius, Path.Direction.CW)
            canvas.clipPath(badgeClipPath)
            val inset = radius * 0.06f
            val left = cx - radius + inset
            val top = cy - radius + inset
            val right = cx + radius - inset
            val bottom = cy + radius - inset
            canvas.drawBitmap(icon, null, RectF(left, top, right, bottom), rasterPaint)
            canvas.restore()
        } else {
            markerFill.color = color
            canvas.drawCircle(cx, cy, clipRadius * 0.55f, markerFill)
        }
        badgeBorder.color = color
        badgeBorder.strokeWidth = borderWidth
        canvas.drawCircle(cx, cy, radius - borderWidth / 2f, badgeBorder)
    }

    private fun markerIcon(observation: Observation): Bitmap? {
        if (!iconsLoaded) {
            iconRouterGeneric = loadIcon("dev_router_generic.png")
            iconRouterHuawei = loadIcon("dev_router_huawei.png")
            iconRouterZte = loadIcon("dev_router_zte.png")
            iconCellTower = loadIcon("dev_cell_tower.png")
            iconsLoaded = true
        }
        if (observation.kind == ObservationKind.CELL) return iconCellTower
        val vendor = ExportUtils.vendorFor(observation)?.uppercase(java.util.Locale.US) ?: ""
        return when {
            vendor.contains("HUAWEI") -> iconRouterHuawei ?: iconRouterGeneric
            vendor.contains("ZTE") -> iconRouterZte ?: iconRouterGeneric
            else -> iconRouterGeneric
        }
    }

    private fun loadIcon(name: String): Bitmap? = try {
        context.assets.open(name).use { BitmapFactory.decodeStream(it) }
    } catch (e: Exception) {
        null
    }

    private fun drawDeviceFlat(canvas: Canvas) {
        val lat = deviceLat ?: return
        val lon = deviceLon ?: return
        val center = projectFlat(lat, lon)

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
        if (top < 0f) top = center.y + 14f * density
        canvas.drawRoundRect(
            left, top, left + textWidth + padding * 2, top + textHeight + padding * 2,
            3f * density, 3f * density, labelBg
        )
        canvas.drawText(label, left + padding, top + textHeight, deviceLabelPaint)
    }

    // ---------------------------------------------------- Satellite / Terrain

    private fun drawRasterMode(canvas: Canvas, satellite: Boolean) {
        canvas.drawColor(if (satellite) 0xFF0E2238.toInt() else 0xFFDFE9E6.toInt())
        if (satellite) {
            ensureRasters()
            satWorld?.let { drawMercRaster(canvas, it, 0.0, 1.0, 0.0, 1.0) }
            satLagos?.let { drawMercRaster(canvas, it, LAGOS_X0, LAGOS_X1, LAGOS_Y0, LAGOS_Y1) }
            satGhana?.let { drawMercRaster(canvas, it, GHANA_X0, GHANA_X1, GHANA_Y0, GHANA_Y1) }
        } else {
            ensureRasters()
            terrainWorld?.let { drawMercRaster(canvas, it, 0.0, 1.0, 0.0, 1.0) }
            terrainLagos?.let {
                drawMercRaster(canvas, it, LAGOS_X0, LAGOS_X1, LAGOS_Y0, LAGOS_Y1)
            }
            terrainGhana?.let {
                drawMercRaster(canvas, it, GHANA_X0, GHANA_X1, GHANA_Y0, GHANA_Y1)
            }
        }
        drawAccuracyFlat(canvas)
        drawMarkersFlat(canvas)
        drawDeviceFlat(canvas)
    }

    /**
     * Draws the visible intersection of a raster whose georeference is the
     * mercator rectangle (x0..x1, y0..y1) in normalized world coordinates.
     */
    private fun drawMercRaster(
        canvas: Canvas,
        bitmap: Bitmap,
        x0: Double,
        x1: Double,
        y0: Double,
        y1: Double
    ) {
        val bw = bitmap.width
        val bh = bitmap.height
        if (bw <= 0 || bh <= 0) return
        val left = width / 2.0 + (x0 - centerX) * worldPx
        val top = height / 2.0 + (y0 - centerY) * worldPx
        val right = width / 2.0 + (x1 - centerX) * worldPx
        val bottom = height / 2.0 + (y1 - centerY) * worldPx
        if (right <= 0.0 || left >= width || bottom <= 0.0 || top >= height) return

        val visLeft = max(0.0, left)
        val visTop = max(0.0, top)
        val visRight = min(width.toDouble(), right)
        val visBottom = min(height.toDouble(), bottom)
        if (visRight <= visLeft || visBottom <= visTop) return

        val u0 = ((visLeft - left) / (right - left)).coerceIn(0.0, 1.0) * bw
        val u1 = ((visRight - left) / (right - left)).coerceIn(0.0, 1.0) * bw
        val v0 = ((visTop - top) / (bottom - top)).coerceIn(0.0, 1.0) * bh
        val v1 = ((visBottom - top) / (bottom - top)).coerceIn(0.0, 1.0) * bh
        val ix0 = floor(u0).toInt().coerceIn(0, bw - 1)
        val ix1 = ceil(u1).toInt().coerceIn(ix0 + 1, bw)
        val iy0 = floor(v0).toInt().coerceIn(0, bh - 1)
        val iy1 = ceil(v1).toInt().coerceIn(iy0 + 1, bh)

        val dLeft = (left + (ix0.toDouble() / bw) * (right - left)).toFloat()
        val dTop = (top + (iy0.toDouble() / bh) * (bottom - top)).toFloat()
        val dRight = (left + (ix1.toDouble() / bw) * (right - left)).toFloat()
        val dBottom = (top + (iy1.toDouble() / bh) * (bottom - top)).toFloat()
        val src = Rect(ix0, iy0, ix1, iy1)
        val dst = RectF(dLeft, dTop, dRight, dBottom)
        canvas.drawBitmap(bitmap, src, dst, rasterPaint)
    }

    private fun ensureRasters() {
        when (mode) {
            MapMode.SATELLITE -> {
                if (satWorld == null) satWorld = loadRaster("sat_world.jpg")
                if (satLagos == null) satLagos = loadRaster("sat_lagos.jpg")
                if (satGhana == null) satGhana = loadRaster("sat_ghana.jpg")
            }
            MapMode.TERRAIN -> {
                if (terrainWorld == null) terrainWorld = loadRaster("terrain_world.jpg")
                if (terrainLagos == null) terrainLagos = loadRaster("terrain_lagos.jpg")
                if (terrainGhana == null) terrainGhana = loadRaster("terrain_ghana.jpg")
            }
            else -> Unit
        }
    }

    private fun loadRaster(name: String): Bitmap? = try {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
            inScaled = false
        }
        context.assets.open(name).use { BitmapFactory.decodeStream(it, null, options) }
    } catch (e: Exception) {
        null
    }

    // ---------------------------------------------------------------- 3D mode

    private fun draw3D(canvas: Canvas) {
        val horizon = (originY() - focal3D() / tan(tiltRad())).toFloat()
        canvas.drawColor(0xFFFAFAFA.toInt())
        if (horizon > 0f) {
            skyPaint.shader = LinearGradient(
                0f, 0f, 0f, horizon,
                0xFFE7E2FF.toInt(), 0xFFF7F6FF.toInt(), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, width.toFloat(), horizon + 1f, skyPaint)
            skyPaint.shader = null
        }
        drawGrid3D(canvas)
        drawAccuracy3D(canvas)
        drawMarkers3D(canvas)
        drawDevice3D(canvas)
    }

    /**
     * Ground point in camera-view coordinates (rx right, ry away from camera).
     */
    private fun groundToScreen3D(gx: Double, gy: Double, elevationPx: Float = 0f): PointF? {
        val b = Math.toRadians(bearingDeg)
        val t = tiltRad()
        val cosB = cos(b)
        val sinB = sin(b)
        val vx = gx * cosB - gy * sinB
        val vy = gx * sinB + gy * cosB
        val rx = vx
        val ry = -vy
        val focal = focal3D()
        if (focal <= 0.0) return null
        val denom = focal + ry * sin(t)
        if (denom <= focal * 0.06) return null
        val persp = focal / denom
        val sx = (originX() + rx * persp).toFloat()
        val sy = (originY() - ry * cos(t) * persp - elevationPx).toFloat()
        return PointF(sx, sy)
    }

    private fun project3D(lat: Double, lon: Double): PointF? {
        val gx = (mercX(lon) - centerX) * worldPx
        val gy = (mercY(lat) - centerY) * worldPx
        return groundToScreen3D(gx, gy)
    }

    private fun projectMerc3D(mx: Double, my: Double): PointF? =
        groundToScreen3D((mx - centerX) * worldPx, (my - centerY) * worldPx)

    private fun unproject3DMerc(sx: Float, sy: Float): Pair<Double, Double> {
        val focal = focal3D()
        val t = tiltRad()
        val b = Math.toRadians(bearingDeg)
        val ay = originY() - sy
        val denom = focal + ay * tan(t)
        val p = if (denom > 1e-6) focal / denom else 0.02
        val rx = (sx - originX()) / p
        val ry = if (cos(t) > 1e-6) ay / (p * cos(t)) else 0.0
        val vx = rx
        val vy = -ry
        val cosB = cos(b)
        val sinB = sin(b)
        val gx = vx * cosB + vy * sinB
        val gy = -vx * sinB + vy * cosB
        return (centerX + gx / worldPx) to (centerY + gy / worldPx)
    }

    private fun drawGrid3D(canvas: Canvas) {
        val farY = height * GRID_FAR_TOP_FRACTION
        val samples = listOf(
            0f to farY, width / 2f to farY, width.toFloat() to farY,
            0f to height.toFloat(), width / 2f to height.toFloat(),
            width.toFloat() to height.toFloat()
        )
        var minLon = Double.MAX_VALUE
        var maxLon = -Double.MAX_VALUE
        var minLat = Double.MAX_VALUE
        var maxLat = -Double.MAX_VALUE
        samples.forEach { (sx, sy) ->
            val (mx, my) = unproject3DMerc(sx, sy)
            val lon = lonFromMercX(mx.coerceIn(0.0, 1.0))
            val lat = latFromMercY(my.coerceIn(0.0, 1.0))
            if (lon < minLon) minLon = lon
            if (lon > maxLon) maxLon = lon
            if (lat < minLat) minLat = lat
            if (lat > maxLat) maxLat = lat
        }
        if (minLon >= maxLon || minLat >= maxLat) return

        val stepMeters = niceMeters(max(1.0, metersPerPixel() * 120.0))
        val cosLat = max(0.01, cos(Math.toRadians(centerLat())))
        val stepLat = stepMeters / 111320.0
        val stepLon = stepMeters / (111320.0 * cosLat)
        if (stepLat <= 0.0 || stepLon <= 0.0) return

        gridPaint.color = 0xFFE2E8F0.toInt()
        gridPaint.strokeWidth = 1f * density

        var lon = ceil(minLon / stepLon) * stepLon
        var guard = 0
        while (lon <= maxLon && guard < 120) {
            val a = project3D(maxLat + stepLat * 0.5, lon)
            val b = project3D(minLat - stepLat * 0.5, lon)
            if (a != null && b != null) {
                canvas.drawLine(a.x, a.y, b.x, b.y, gridPaint)
            }
            lon += stepLon
            guard++
        }
        var lat = ceil(minLat / stepLat) * stepLat
        guard = 0
        while (lat <= maxLat && guard < 120) {
            val a = project3D(lat, minLon - stepLon * 0.5)
            val b = project3D(lat, maxLon + stepLon * 0.5)
            if (a != null && b != null) {
                canvas.drawLine(a.x, a.y, b.x, b.y, gridPaint)
            }
            lat += stepLat
            guard++
        }
        gridPaint.color = 0xFFE5E5E5.toInt()
    }

    private fun drawAccuracy3D(canvas: Canvas) {
        observations.forEach { observation ->
            val lat = observation.latitude ?: return@forEach
            val lon = observation.longitude ?: return@forEach
            val accuracy = observation.accuracyM?.toDouble() ?: return@forEach
            if (accuracy <= 0.0 || accuracy.isNaN()) return@forEach
            accuracyPaint.color = if (observation.kind == ObservationKind.WIFI) {
                0x206D28D9
            } else {
                0x202563EB
            }
            drawGroundCircle3D(canvas, lat, lon, accuracy, accuracyPaint)
        }
        val lat = deviceLat
        val lon = deviceLon
        val accuracy = deviceAccuracy?.toDouble()
        if (lat != null && lon != null && accuracy != null && accuracy > 0.0 && !accuracy.isNaN()) {
            accuracyPaint.color = 0x297C3AED
            drawGroundCircle3D(canvas, lat, lon, accuracy, accuracyPaint)
        }
    }

    private fun drawGroundCircle3D(
        canvas: Canvas,
        lat: Double,
        lon: Double,
        accuracyM: Double,
        paint: Paint
    ) {
        val cx = mercX(lon)
        val cy = mercY(lat)
        val metersPerMerc = EARTH_CIRC * max(0.01, cos(Math.toRadians(lat)))
        val rMerc = (accuracyM / metersPerMerc).coerceAtMost(0.2)
        val path = Path()
        var started = false
        var valid = true
        val segments = 28
        for (i in 0 until segments) {
            val angle = 2.0 * PI * i / segments
            val p = projectMerc3D(cx + rMerc * cos(angle), cy + rMerc * sin(angle))
            if (p == null) {
                valid = false
                break
            }
            if (!started) {
                path.moveTo(p.x, p.y)
                started = true
            } else {
                path.lineTo(p.x, p.y)
            }
        }
        if (valid && started) {
            path.close()
            canvas.drawPath(path, paint)
        }
    }

    private fun pinScale(p: PointF): Float {
        val rel = ((p.y - height) / height.toFloat()).coerceIn(-1f, 0.2f)
        return (1f + rel * 0.45f).coerceIn(0.55f, 1.0f)
    }

    private fun drawMarkers3D(canvas: Canvas) {
        val located = observations.filter { it.latitude != null && it.longitude != null }
        val ordered = located.sortedBy { it === selected }
        ordered.forEach { observation ->
            val ground = project3D(observation.latitude!!, observation.longitude!!) ?: return@forEach
            val isWifi = observation.kind == ObservationKind.WIFI
            val color = if (isWifi) wifiColor else cellColor
            val scale = pinScale(ground)
            val isSelected = observation === selected
            val stem = 30f * density * scale
            val headRadius = (if (isSelected) 16f else 13f) * density * scale
            val headX = ground.x
            val headY = ground.y - stem

            canvas.drawOval(
                ground.x - 7.5f * density * scale,
                ground.y - 2.4f * density * scale,
                ground.x + 7.5f * density * scale,
                ground.y + 2.4f * density * scale,
                shadowPaint
            )
            pinStemPaint.color = color
            pinStemPaint.strokeWidth = 2.2f * density * scale
            canvas.drawLine(ground.x, ground.y, headX, headY, pinStemPaint)
            drawDeviceBadge(canvas, headX, headY, headRadius, color, markerIcon(observation))
            if (isSelected) {
                canvas.drawCircle(
                    headX, headY, headRadius + 4f * density * scale, selectedRing
                )
                drawLabelAt(canvas, labelTextFor(observation), headX, headY)
            }
        }
    }

    private fun drawDevice3D(canvas: Canvas) {
        val lat = deviceLat ?: return
        val lon = deviceLon ?: return
        val ground = project3D(lat, lon) ?: return
        val scale = pinScale(ground)
        val stem = 22f * density * scale
        val headRadius = 7f * density * scale
        val headX = ground.x
        val headY = ground.y - stem

        canvas.drawOval(
            ground.x - 6.5f * density * scale,
            ground.y - 2.2f * density * scale,
            ground.x + 6.5f * density * scale,
            ground.y + 2.2f * density * scale,
            shadowPaint
        )
        pinStemPaint.color = deviceColor
        pinStemPaint.strokeWidth = 2.2f * density * scale
        canvas.drawLine(ground.x, ground.y, headX, headY, pinStemPaint)
        canvas.drawCircle(headX, headY, headRadius * 1.4f, deviceHalo)
        deviceRing.alpha = 90
        canvas.drawCircle(headX, headY, headRadius * 1.8f, deviceRing)
        deviceRing.alpha = 255
        canvas.drawCircle(headX, headY, headRadius, deviceFill)
        canvas.drawCircle(headX, headY, headRadius, markerStroke)

        val label = context.getString(R.string.map_you)
        drawLabelText(canvas, label, headX, headY, deviceLabelPaint)
    }

    private fun drawCompass(canvas: Canvas) {
        val cx = 24f * density
        val cy = 24f * density
        val r = 14f * density
        canvas.drawCircle(cx, cy, r, compassBg)
        canvas.drawCircle(cx, cy, r, compassStroke)
        canvas.save()
        canvas.rotate(bearingDeg.toFloat(), cx, cy)
        val path = Path()
        path.moveTo(cx, cy - 9f * density)
        path.lineTo(cx - 4f * density, cy + 4f * density)
        path.lineTo(cx, cy + 1.5f * density)
        path.lineTo(cx + 4f * density, cy + 4f * density)
        path.close()
        canvas.drawPath(path, compassArrow)
        canvas.restore()
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF6D28D9.toInt()
            textSize = 8f * scaledDensity
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("N", cx, cy + r + 9f * density, textPaint)
    }

    // ------------------------------------------------------------ Shared draw

    private fun labelTextFor(observation: Observation): String =
        if (observation.kind == ObservationKind.WIFI) {
            observation.ssid?.takeIf { it.isNotBlank() } ?: "(hidden)"
        } else {
            listOfNotNull(observation.network, observation.cidPci).joinToString(" ")
        }

    private fun drawLabel(canvas: Canvas, observation: Observation, cx: Float, cy: Float) {
        val text = labelTextFor(observation)
        if (text.isBlank()) return
        val padding = 4f * density
        val textWidth = labelPaint.measureText(text)
        val textHeight = labelPaint.textSize
        var left = cx + 14f * density
        var top = cy - textHeight - 8f * density
        if (left + textWidth + padding * 2 > width) {
            left = cx - textWidth - padding * 2 - 14f * density
        }
        if (top < 0f) top = cy + 12f * density
        canvas.drawRoundRect(
            left, top, left + textWidth + padding * 2, top + textHeight + padding * 2,
            4f * density, 4f * density, labelBg
        )
        canvas.drawText(text, left + padding, top + textHeight, labelPaint)
    }

    private fun drawLabelAt(canvas: Canvas, text: String, cx: Float, cy: Float) {
        if (text.isBlank()) return
        drawLabelText(canvas, text, cx, cy, labelPaint)
    }

    private fun drawLabelText(canvas: Canvas, text: String, cx: Float, cy: Float, paint: Paint) {
        val padding = 4f * density
        val textWidth = paint.measureText(text)
        val textHeight = paint.textSize
        var left = cx + 14f * density
        var top = cy - textHeight - 8f * density
        if (left + textWidth + padding * 2 > width) {
            left = cx - textWidth - padding * 2 - 14f * density
        }
        if (top < 0f) top = cy + 12f * density
        canvas.drawRoundRect(
            left, top, left + textWidth + padding * 2, top + textHeight + padding * 2,
            4f * density, 4f * density, labelBg
        )
        canvas.drawText(text, left + padding, top + textHeight, paint)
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
            left + barPx, bottom - 4f * density, left + barPx, bottom + 4f * density, scaleBarPaint
        )

        val label = if (chosen >= 1_000) {
            "${(chosen / 1_000).toInt()} km"
        } else {
            "${chosen.toInt()} m"
        }
        canvas.drawText(label, left, bottom - 7f * density, scaleTextPaint)
    }

    // ---------------------------------------------------- Interaction helpers

    private fun selectAt(x: Float, y: Float) {
        val hitRadius = 26f * density
        if (mode != MapMode.THREE_D) {
            val cluster = flatClusters().firstOrNull { hypot(it.x - x, it.y - y) <= hitRadius }
            if (cluster != null && cluster.items.size > 1) {
                userAdjusted = true
                zoomAround(cluster.x, cluster.y, 2.2f)
                if (selected != null) {
                    selected = null
                    onSelectionChanged?.invoke(null)
                }
                return
            }
            val best = cluster?.items?.firstOrNull()
            if (best !== selected) {
                selected = best
                invalidate()
                onSelectionChanged?.invoke(selected)
            }
            return
        }

        var best: Observation? = null
        var bestDistance = hitRadius
        observations.forEach { observation ->
            val lat = observation.latitude ?: return@forEach
            val lon = observation.longitude ?: return@forEach
            val point = screenHeadPosition(lat, lon) ?: return@forEach
            val distance = hypot(point.x - x, point.y - y)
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

    private fun screenHeadPosition(lat: Double, lon: Double): PointF? {
        if (mode != MapMode.THREE_D) return projectFlat(lat, lon)
        val ground = project3D(lat, lon) ?: return null
        val scale = pinScale(ground)
        return PointF(ground.x, ground.y - 30f * density * scale)
    }

    private fun panBy(fingerDx: Float, fingerDy: Float) {
        val b = Math.toRadians(if (mode == MapMode.THREE_D) bearingDeg else 0.0)
        val cosB = cos(b)
        val sinB = sin(b)
        val verticalFactor = if (mode == MapMode.THREE_D) 1.0 / max(0.2, cos(tiltRad())) else 1.0
        val fy = fingerDy * verticalFactor
        val gdx = -fingerDx * cosB - fy * sinB
        val gdy = fingerDx * sinB - fy * cosB
        centerX += gdx / worldPx
        centerY += gdy / worldPx
        clampCenter()
        invalidate()
    }

    private fun zoomAround(focusX: Float, focusY: Float, factor: Float) {
        val before = unprojectMerc(focusX, focusY)
        val upper = if (mode == MapMode.SATELLITE || mode == MapMode.TERRAIN) {
            rasterMaxWorldPx(RASTER_MIN_SPAN_M)
        } else {
            MAX_WORLD_PX
        }
        worldPx = (worldPx * factor).coerceIn(MIN_WORLD_PX, upper)
        val after = unprojectMerc(focusX, focusY)
        centerX += before.first - after.first
        centerY += before.second - after.second
        clampCenter()
        invalidate()
    }

    private fun unprojectMerc(x: Float, y: Float): Pair<Double, Double> =
        if (mode == MapMode.THREE_D) {
            unproject3DMerc(x, y)
        } else {
            (centerX + (x - width / 2.0) / worldPx) to (centerY + (y - height / 2.0) / worldPx)
        }

    private fun unprojectFlat(x: Float, y: Float): Pair<Double, Double> {
        val lat = latFromMercY(
            (centerY + (y - height / 2.0) / worldPx).coerceIn(0.0, 1.0)
        )
        val lon = lonFromMercX(
            (centerX + (x - width / 2.0) / worldPx).coerceIn(-0.5, 1.5)
        )
        return lat to lon
    }

    private fun projectFlat(lat: Double, lon: Double): PointF {
        val x = width / 2.0 + (mercX(lon) - centerX) * worldPx
        val y = height / 2.0 + (mercY(lat) - centerY) * worldPx
        return PointF(x.toFloat(), y.toFloat())
    }

    private fun clampCenter() {
        centerX = centerX.coerceIn(0.0, 1.0)
        centerY = centerY.coerceIn(0.0, 1.0)
    }

    private fun centerLat(): Double = latFromMercY(centerY)

    private fun metersPerPixel(): Double {
        val cosLat = cos(Math.toRadians(centerLat()))
        if (cosLat < 0.000001) return 0.0
        return EARTH_CIRC * cosLat / worldPx
    }

    private fun accuracyRadiusPx(lat: Double, accuracyM: Double): Double {
        val cosLat = max(0.01, cos(Math.toRadians(lat)))
        return accuracyM / (EARTH_CIRC * cosLat) * worldPx
    }

    private fun rasterMaxWorldPx(minSpanMeters: Double): Double =
        width * EARTH_CIRC * max(0.05, cos(Math.toRadians(centerLat()))) / minSpanMeters

    private fun focal3D(): Double = height * 0.95
    private fun originX(): Double = width / 2.0
    private fun originY(): Double = height * 0.66
    private fun tiltRad(): Double = Math.toRadians(tiltDeg)

    private fun normalizeBearing(deg: Double): Double {
        var value = deg
        while (value > 180.0) value -= 360.0
        while (value < -180.0) value += 360.0
        return value
    }

    private fun niceMeters(target: Double): Double {
        for (step in METER_STEPS) {
            if (step >= target) return step
        }
        return METER_STEPS.last()
    }

    private fun formatDegrees(value: Double, step: Double): String {
        val decimals = when {
            step >= 1.0 -> 0
            step >= 0.1 -> 1
            step >= 0.01 -> 2
            step >= 0.001 -> 3
            step >= 0.0001 -> 4
            else -> 5
        }
        return String.format(java.util.Locale.US, "%.${decimals}f", value)
    }

    private fun mercX(lon: Double): Double = (lon + 180.0) / 360.0

    private fun mercY(lat: Double): Double {
        val clamped = lat.coerceIn(-85.0511, 85.0511)
        val siny = sin(Math.toRadians(clamped))
        return 0.5 - ln((1 + siny) / (1 - siny)) / (4 * PI)
    }

    private fun latFromMercY(my: Double): Double {
        val value = my.coerceIn(0.0, 1.0)
        return Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * value))))
    }

    private fun lonFromMercX(mx: Double): Double = mx * 360.0 - 180.0

    companion object {
        private const val EARTH_CIRC = 40_075_016.686
        private const val MIN_SPAN_MERC = 2.0e-6
        private const val MIN_WORLD_PX = 128.0
        private const val MAX_WORLD_PX = 2.0e9
        private const val GRID_FAR_TOP_FRACTION = 0.10f
        private const val RASTER_MIN_SPAN_M = 6_000.0
        private const val RASTER_FIT_MIN_SPAN_M = 12_000.0
        private const val RASTER_REGIONAL_SPAN_M = 28_000.0
        private const val RASTER_REGIONAL_TRIGGER_M = 15_000.0

        // Normalized Web Mercator bounds of the bundled NASA Landsat / ASTER
        // mosaic for the Lagos region. Tile range z12 x 2079..2093, y 1968..1977.
        private const val LAGOS_WEST = 2.724609375
        private const val LAGOS_EAST = 4.04296875
        private const val LAGOS_NORTH = 7.0136679275666305
        private const val LAGOS_SOUTH = 6.1405547824503
        private val LAGOS_X0 = (LAGOS_WEST + 180.0) / 360.0
        private val LAGOS_X1 = (LAGOS_EAST + 180.0) / 360.0
        private val LAGOS_Y0: Double = run {
            val siny = sin(Math.toRadians(LAGOS_NORTH))
            0.5 - ln((1 + siny) / (1 - siny)) / (4 * PI)
        }
        private val LAGOS_Y1: Double = run {
            val siny = sin(Math.toRadians(LAGOS_SOUTH))
            0.5 - ln((1 + siny) / (1 - siny)) / (4 * PI)
        }

        // Bundled NASA Landsat / ASTER mosaic for the Greater Accra (Ghana)
        // region. Tile range z12 x 2041..2050, y 1981..1987.
        private const val GHANA_WEST = -0.615234375
        private const val GHANA_EAST = 0.263671875
        private const val GHANA_NORTH = 5.87833210967432
        private const val GHANA_SOUTH = 5.266007882805496
        private val GHANA_X0 = (GHANA_WEST + 180.0) / 360.0
        private val GHANA_X1 = (GHANA_EAST + 180.0) / 360.0
        private val GHANA_Y0: Double = run {
            val siny = sin(Math.toRadians(GHANA_NORTH))
            0.5 - ln((1 + siny) / (1 - siny)) / (4 * PI)
        }
        private val GHANA_Y1: Double = run {
            val siny = sin(Math.toRadians(GHANA_SOUTH))
            0.5 - ln((1 + siny) / (1 - siny)) / (4 * PI)
        }

        private val METER_STEPS = doubleArrayOf(
            1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0,
            1_000.0, 2_000.0, 5_000.0, 10_000.0, 20_000.0, 50_000.0,
            100_000.0, 200_000.0, 500_000.0, 1_000_000.0, 2_000_000.0, 5_000_000.0
        )

        private val DISTANCES = doubleArrayOf(
            5.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0,
            1_000.0, 2_000.0, 5_000.0, 10_000.0, 20_000.0,
            50_000.0, 100_000.0, 200_000.0, 500_000.0, 1_000_000.0
        )
    }
}
