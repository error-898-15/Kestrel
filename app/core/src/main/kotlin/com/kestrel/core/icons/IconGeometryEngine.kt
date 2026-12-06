// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.icons

import com.kestrel.domain.model.CustomPlayerIcon
import com.kestrel.domain.model.CustomVectorStroke
import com.kestrel.domain.model.IconRenderStyle
import com.kestrel.domain.model.IconStrokeCapStyle
import com.kestrel.domain.model.VectorPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure on-device computational geometry engine for Kestrel Icon Creator Studio.
 * Runs completely offline on Dispatchers.Default in < 15ms with zero lag or API keys.
 *
 * Pipeline:
 * 1. Bounding-box centering & aspect-preserving normalization into [0.14..0.86] canvas space.
 * 2. Ramer–Douglas–Peucker (RDP) tremor removal.
 * 3. Geometric primitive recognition & snapping (circles, triangles/play arrows, rounded rects,
 *    strict horizontal/vertical axes).
 * 4. Chaikin corner-cutting curve smoothing.
 * 5. Generation of 12 distinct professional vector variations preserving the user's drawn concept.
 */
object IconGeometryEngine {

    /**
     * Generates 12 distinct refined vector designs from a rough freehand finger sketch.
     */
    fun generateVariations(
        rawStrokes: List<CustomVectorStroke>,
        baseName: String = "Custom Icon",
        category: String = "Player Controls",
        baseStrokeWidthDp: Float = 2.4f,
        colorHex: String? = null
    ): List<CustomPlayerIcon> {
        val validStrokes = rawStrokes.filter { it.points.size >= 2 }
        if (validStrokes.isEmpty()) return emptyList()

        val normalized = normalizeToCanvas(validStrokes, padding = 0.16f)
        val cleanBase = normalized.map { refineStroke(it, angularSnap = false, smoothIterations = 2) }
        val geometricBase = normalized.map { refineStroke(it, angularSnap = true, smoothIterations = 0) }
        val ultraSmoothBase = normalized.map { refineStroke(it, angularSnap = false, smoothIterations = 3) }
        val balancedBase = applyGentleSymmetry(cleanBase)

        return listOf(
            // 1. Clean Outline
            CustomPlayerIcon(
                id = "var_outline_${System.nanoTime()}",
                name = "$baseName • Outline",
                category = category,
                strokes = cleanBase.map { it.copy(filled = false, dashed = false, strokeWidthScale = 1.0f) },
                style = IconRenderStyle.OUTLINE,
                strokeWidthDp = baseStrokeWidthDp,
                capStyle = IconStrokeCapStyle.ROUND,
                colorHex = colorHex
            ),
            // 2. Filled Solid
            CustomPlayerIcon(
                id = "var_filled_${System.nanoTime()}",
                name = "$baseName • Filled",
                category = category,
                strokes = cleanBase.mapIndexed { idx, stroke ->
                    val shouldFill = stroke.closed || isNearlyClosed(stroke.points) || (idx == 0 && cleanBase.size == 1)
                    stroke.copy(
                        closed = shouldFill,
                        filled = shouldFill,
                        dashed = false,
                        strokeWidthScale = 1.15f
                    )
                },
                style = IconRenderStyle.FILLED,
                strokeWidthDp = baseStrokeWidthDp,
                capStyle = IconStrokeCapStyle.ROUND,
                colorHex = colorHex
            ),
            // 3. Soft Rounded
            CustomPlayerIcon(
                id = "var_rounded_${System.nanoTime()}",
                name = "$baseName • Rounded",
                category = category,
                strokes = ultraSmoothBase.map { it.copy(filled = false, dashed = false, strokeWidthScale = 1.12f) },
                style = IconRenderStyle.ROUNDED,
                strokeWidthDp = baseStrokeWidthDp * 1.08f,
                capStyle = IconStrokeCapStyle.ROUND,
                colorHex = colorHex
            ),
            // 4. Bold Heavy
            CustomPlayerIcon(
                id = "var_bold_${System.nanoTime()}",
                name = "$baseName • Bold",
                category = category,
                strokes = cleanBase.map { it.copy(filled = false, dashed = false, strokeWidthScale = 1.65f) },
                style = IconRenderStyle.BOLD,
                strokeWidthDp = (baseStrokeWidthDp * 1.45f).coerceAtMost(5.5f),
                capStyle = IconStrokeCapStyle.ROUND,
                colorHex = colorHex
            ),
            // 5. Minimal Thin
            CustomPlayerIcon(
                id = "var_minimal_${System.nanoTime()}",
                name = "$baseName • Minimal",
                category = category,
                strokes = cleanBase.map { it.copy(filled = false, dashed = false, strokeWidthScale = 0.62f) },
                style = IconRenderStyle.MINIMAL,
                strokeWidthDp = (baseStrokeWidthDp * 0.65f).coerceAtLeast(1.1f),
                capStyle = IconStrokeCapStyle.ROUND,
                colorHex = colorHex
            ),
            // 6. Broken / Dashed Line
            CustomPlayerIcon(
                id = "var_broken_${System.nanoTime()}",
                name = "$baseName • Broken Line",
                category = category,
                strokes = cleanBase.map { it.copy(filled = false, dashed = true, strokeWidthScale = 1.05f) },
                style = IconRenderStyle.BROKEN_LINE,
                strokeWidthDp = baseStrokeWidthDp,
                capStyle = IconStrokeCapStyle.ROUND,
                colorHex = colorHex
            ),
            // 7. Dual-Tone Glow (soft inner tint + sharp outer rim)
            CustomPlayerIcon(
                id = "var_dualtone_${System.nanoTime()}",
                name = "$baseName • Dual Tone",
                category = category,
                strokes = buildList {
                    cleanBase.forEach { s ->
                        if (s.closed || isNearlyClosed(s.points)) {
                            add(s.copy(closed = true, filled = true, alpha = 0.24f, strokeWidthScale = 0.8f))
                        }
                        add(s.copy(filled = false, alpha = 1.0f, strokeWidthScale = 1.05f))
                    }
                },
                style = IconRenderStyle.DUAL_TONE,
                strokeWidthDp = baseStrokeWidthDp,
                capStyle = IconStrokeCapStyle.ROUND,
                colorHex = colorHex
            ),
            // 8. Sharp Geometric (crisp snapped angles)
            CustomPlayerIcon(
                id = "var_geometric_${System.nanoTime()}",
                name = "$baseName • Geometric",
                category = category,
                strokes = geometricBase.map { it.copy(filled = false, dashed = false, strokeWidthScale = 1.05f) },
                style = IconRenderStyle.SHARP_GEOMETRIC,
                strokeWidthDp = baseStrokeWidthDp,
                capStyle = IconStrokeCapStyle.SQUARE,
                colorHex = colorHex
            ),
            // 9. Double Contour (parallel scaled inner line)
            CustomPlayerIcon(
                id = "var_double_${System.nanoTime()}",
                name = "$baseName • Double Line",
                category = category,
                strokes = buildList {
                    addAll(cleanBase.map { it.copy(strokeWidthScale = 1.0f, alpha = 1.0f) })
                    addAll(
                        scaleStrokesAroundCenter(cleanBase, 0.78f).map {
                            it.copy(strokeWidthScale = 0.65f, alpha = 0.58f)
                        }
                    )
                },
                style = IconRenderStyle.DOUBLE_CONTOUR,
                strokeWidthDp = baseStrokeWidthDp,
                capStyle = IconStrokeCapStyle.ROUND,
                colorHex = colorHex
            ),
            // 10. Circle Badge Frame
            CustomPlayerIcon(
                id = "var_circle_badge_${System.nanoTime()}",
                name = "$baseName • Circle Badge",
                category = category,
                strokes = buildList {
                    add(
                        CustomVectorStroke(
                            points = buildCirclePoints(0.5f, 0.5f, 0.42f, 44),
                            closed = true,
                            filled = false,
                            strokeWidthScale = 0.92f
                        )
                    )
                    addAll(scaleStrokesAroundCenter(cleanBase, 0.64f))
                },
                style = IconRenderStyle.CIRCLE_BADGE,
                strokeWidthDp = baseStrokeWidthDp,
                capStyle = IconStrokeCapStyle.ROUND,
                colorHex = colorHex
            ),
            // 11. Squircle Badge Frame
            CustomPlayerIcon(
                id = "var_squircle_badge_${System.nanoTime()}",
                name = "$baseName • Squircle",
                category = category,
                strokes = buildList {
                    add(
                        CustomVectorStroke(
                            points = buildRoundedRectPoints(0.10f, 0.10f, 0.90f, 0.90f, 0.22f),
                            closed = true,
                            filled = false,
                            strokeWidthScale = 0.92f
                        )
                    )
                    addAll(scaleStrokesAroundCenter(cleanBase, 0.64f))
                },
                style = IconRenderStyle.SQUIRCLE_BADGE,
                strokeWidthDp = baseStrokeWidthDp,
                capStyle = IconStrokeCapStyle.ROUND,
                colorHex = colorHex
            ),
            // 12. Axis-Balanced Symmetry
            CustomPlayerIcon(
                id = "var_symmetry_${System.nanoTime()}",
                name = "$baseName • Balanced",
                category = category,
                strokes = balancedBase.map { it.copy(filled = false, dashed = false, strokeWidthScale = 1.08f) },
                style = IconRenderStyle.SYMMETRY,
                strokeWidthDp = baseStrokeWidthDp,
                capStyle = IconStrokeCapStyle.ROUND,
                colorHex = colorHex
            )
        )
    }

    /**
     * Applies a style preset cleanly to any existing or library icon.
     */
    fun applyStylePreset(icon: CustomPlayerIcon, style: IconRenderStyle): CustomPlayerIcon {
        val baseStrokes = icon.strokes.map { it.copy(alpha = 1f, dashed = false, filled = false, strokeWidthScale = 1f) }
        return when (style) {
            IconRenderStyle.OUTLINE -> icon.copy(style = style, strokes = baseStrokes)
            IconRenderStyle.FILLED -> icon.copy(
                style = style,
                strokes = baseStrokes.map { s ->
                    val fill = s.closed || isNearlyClosed(s.points)
                    s.copy(closed = fill, filled = fill, strokeWidthScale = 1.1f)
                }
            )
            IconRenderStyle.ROUNDED -> icon.copy(
                style = style,
                capStyle = IconStrokeCapStyle.ROUND,
                strokes = baseStrokes.map { s ->
                    if (s.points.size >= 3) {
                        s.copy(points = chaikinSmooth(s.points, s.closed, iterations = 2), strokeWidthScale = 1.1f)
                    } else s
                }
            )
            IconRenderStyle.BOLD -> icon.copy(
                style = style,
                strokes = baseStrokes.map { it.copy(strokeWidthScale = 1.65f) }
            )
            IconRenderStyle.MINIMAL -> icon.copy(
                style = style,
                strokes = baseStrokes.map { it.copy(strokeWidthScale = 0.62f) }
            )
            IconRenderStyle.BROKEN_LINE -> icon.copy(
                style = style,
                strokes = baseStrokes.map { it.copy(dashed = true, strokeWidthScale = 1.05f) }
            )
            IconRenderStyle.DUAL_TONE -> icon.copy(
                style = style,
                strokes = buildList {
                    baseStrokes.forEach { s ->
                        if (s.closed || isNearlyClosed(s.points)) {
                            add(s.copy(closed = true, filled = true, alpha = 0.24f))
                        }
                        add(s)
                    }
                }
            )
            IconRenderStyle.CIRCLE_BADGE -> icon.copy(
                style = style,
                strokes = buildList {
                    add(CustomVectorStroke(buildCirclePoints(0.5f, 0.5f, 0.42f, 44), closed = true))
                    addAll(scaleStrokesAroundCenter(baseStrokes, 0.64f))
                }
            )
            IconRenderStyle.SQUIRCLE_BADGE -> icon.copy(
                style = style,
                strokes = buildList {
                    add(CustomVectorStroke(buildRoundedRectPoints(0.10f, 0.10f, 0.90f, 0.90f, 0.22f), closed = true))
                    addAll(scaleStrokesAroundCenter(baseStrokes, 0.64f))
                }
            )
            IconRenderStyle.DOUBLE_CONTOUR -> icon.copy(
                style = style,
                strokes = baseStrokes + scaleStrokesAroundCenter(baseStrokes, 0.78f).map {
                    it.copy(strokeWidthScale = 0.65f, alpha = 0.55f)
                }
            )
            IconRenderStyle.SHARP_GEOMETRIC -> icon.copy(
                style = style,
                capStyle = IconStrokeCapStyle.SQUARE,
                strokes = baseStrokes.map { refineStroke(it, angularSnap = true, smoothIterations = 0) }
            )
            IconRenderStyle.SYMMETRY -> icon.copy(
                style = style,
                strokes = applyGentleSymmetry(baseStrokes)
            )
        }
    }

    private fun refineStroke(
        stroke: CustomVectorStroke,
        angularSnap: Boolean,
        smoothIterations: Int
    ): CustomVectorStroke {
        val raw = stroke.points
        if (raw.size < 2) return stroke

        val closed = stroke.closed || isNearlyClosed(raw)

        // 1. Check if the user drew a rough circle/oval
        if (closed && raw.size >= 8) {
            val circleMatch = tryFitCircle(raw)
            if (circleMatch != null) {
                val (cx, cy, r) = circleMatch
                return stroke.copy(
                    points = buildCirclePoints(cx, cy, r, segments = 40),
                    closed = true
                )
            }
        }

        // 2. Simplify hand tremor with Ramer–Douglas–Peucker
        val simplified = rdpSimplify(raw, epsilon = if (angularSnap) 0.036f else 0.022f)

        // 3. Snap clean triangles (e.g. Play arrow) or rectangles (e.g. Server rack)
        if (closed) {
            val poly = if (simplified.size > 2 && dist(simplified.first(), simplified.last()) < 0.09f) {
                simplified.dropLast(1)
            } else {
                simplified
            }
            if (poly.size == 3) {
                val snappedTri = snapTriangle(poly)
                val finalPts = if (smoothIterations > 0 && !angularSnap) {
                    chaikinSmooth(snappedTri, closed = true, iterations = min(smoothIterations, 1))
                } else snappedTri
                return stroke.copy(points = finalPts, closed = true)
            }
            if (poly.size == 4 && isRoughlyAxisAlignedRect(poly)) {
                val minX = poly.minOf { it.x }
                val maxX = poly.maxOf { it.x }
                val minY = poly.minOf { it.y }
                val maxY = poly.maxOf { it.y }
                val cornerR = if (angularSnap) 0f else min(maxX - minX, maxY - minY) * 0.16f
                val rectPts = if (cornerR > 0.01f) {
                    buildRoundedRectPoints(minX, minY, maxX, maxY, cornerR)
                } else {
                    listOf(
                        VectorPoint(minX, minY),
                        VectorPoint(maxX, minY),
                        VectorPoint(maxX, maxY),
                        VectorPoint(minX, maxY)
                    )
                }
                return stroke.copy(points = rectPts, closed = true)
            }
        }

        // 4. Snap near-horizontal or near-vertical straight line segments
        val axisSnapped = snapStraightSegments(simplified, angleThresholdDeg = if (angularSnap) 18f else 11f)

        // 5. Optional Chaikin corner-cutting for smooth fluid arcs
        val finalPoints = if (smoothIterations > 0 && axisSnapped.size >= 3) {
            chaikinSmooth(axisSnapped, closed = closed, iterations = smoothIterations)
        } else {
            axisSnapped
        }

        return stroke.copy(points = finalPoints, closed = closed)
    }

    private fun normalizeToCanvas(
        strokes: List<CustomVectorStroke>,
        padding: Float
    ): List<CustomVectorStroke> {
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        strokes.forEach { s ->
            s.points.forEach { p ->
                if (p.x < minX) minX = p.x
                if (p.x > maxX) maxX = p.x
                if (p.y < minY) minY = p.y
                if (p.y > maxY) maxY = p.y
            }
        }
        val width = (maxX - minX).coerceAtLeast(0.001f)
        val height = (maxY - minY).coerceAtLeast(0.001f)
        val targetSpan = (1f - padding * 2f).coerceAtLeast(0.2f)
        val scale = targetSpan / max(width, height)
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f

        return strokes.map { s ->
            s.copy(
                points = s.points.map { p ->
                    VectorPoint(
                        x = ((p.x - cx) * scale + 0.5f).coerceIn(0.04f, 0.96f),
                        y = ((p.y - cy) * scale + 0.5f).coerceIn(0.04f, 0.96f)
                    )
                }
            )
        }
    }

    private fun isNearlyClosed(points: List<VectorPoint>): Boolean {
        if (points.size < 4) return false
        val pathLen = points.zipWithNext { a, b -> dist(a, b) }.sum()
        if (pathLen < 0.12f) return false
        val endGap = dist(points.first(), points.last())
        return endGap < max(0.11f, pathLen * 0.14f)
    }

    private fun tryFitCircle(points: List<VectorPoint>): Triple<Float, Float, Float>? {
        val cx = points.map { it.x }.average().toFloat()
        val cy = points.map { it.y }.average().toFloat()
        val radii = points.map { hypot(it.x - cx, it.y - cy) }
        val meanR = radii.average().toFloat()
        if (meanR < 0.04f) return null
        val variance = radii.map { (it - meanR) * (it - meanR) }.average()
        val relStdDev = sqrt(variance).toFloat() / meanR
        return if (relStdDev < 0.14f) Triple(cx, cy, meanR) else null
    }

    private fun snapTriangle(tri: List<VectorPoint>): List<VectorPoint> {
        // Snap vertical left edge if close (e.g., Play button triangle)
        val sortedByX = tri.sortedBy { it.x }
        val p0 = sortedByX[0]
        val p1 = sortedByX[1]
        val p2 = sortedByX[2]
        return if (abs(p0.x - p1.x) < 0.12f && p2.x - p0.x > 0.15f) {
            val avgLeftX = (p0.x + p1.x) * 0.5f
            val topY = min(p0.y, p1.y)
            val botY = max(p0.y, p1.y)
            val midY = (topY + botY) * 0.5f
            listOf(
                VectorPoint(avgLeftX, topY),
                VectorPoint(p2.x, midY),
                VectorPoint(avgLeftX, botY)
            )
        } else {
            tri
        }
    }

    private fun isRoughlyAxisAlignedRect(poly: List<VectorPoint>): Boolean {
        var axisEdges = 0
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            val angle = abs(atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble()) * 180.0 / PI)
            val nearH = angle < 16.0 || abs(angle - 180.0) < 16.0
            val nearV = abs(angle - 90.0) < 16.0
            if (nearH || nearV) axisEdges++
        }
        return axisEdges >= 3
    }

    private fun snapStraightSegments(
        points: List<VectorPoint>,
        angleThresholdDeg: Float
    ): List<VectorPoint> {
        if (points.size < 2) return points
        val out = mutableListOf(points.first())
        for (i in 1 until points.size) {
            val prev = out.last()
            val cur = points[i]
            val dx = cur.x - prev.x
            val dy = cur.y - prev.y
            val angle = abs(atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
            val snapped = when {
                angle < angleThresholdDeg || abs(angle - 180f) < angleThresholdDeg ->
                    VectorPoint(cur.x, prev.y)
                abs(angle - 90f) < angleThresholdDeg ->
                    VectorPoint(prev.x, cur.y)
                else -> cur
            }
            out.add(snapped)
        }
        return out
    }

    private fun rdpSimplify(points: List<VectorPoint>, epsilon: Float): List<VectorPoint> {
        if (points.size <= 2) return points
        var maxDist = 0f
        var index = 0
        val start = points.first()
        val end = points.last()
        for (i in 1 until points.lastIndex) {
            val d = perpendicularDistance(points[i], start, end)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }
        return if (maxDist > epsilon) {
            val left = rdpSimplify(points.subList(0, index + 1), epsilon)
            val right = rdpSimplify(points.subList(index, points.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun perpendicularDistance(p: VectorPoint, a: VectorPoint, b: VectorPoint): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-6f) return dist(p, a)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    private fun chaikinSmooth(
        points: List<VectorPoint>,
        closed: Boolean,
        iterations: Int
    ): List<VectorPoint> {
        var cur = points
        repeat(iterations) {
            if (cur.size < 3) return cur
            val next = mutableListOf<VectorPoint>()
            if (!closed) next.add(cur.first())
            val count = if (closed) cur.size else cur.size - 1
            for (i in 0 until count) {
                val p0 = cur[i]
                val p1 = cur[(i + 1) % cur.size]
                next.add(VectorPoint(0.75f * p0.x + 0.25f * p1.x, 0.75f * p0.y + 0.25f * p1.y))
                next.add(VectorPoint(0.25f * p0.x + 0.75f * p1.x, 0.25f * p0.y + 0.75f * p1.y))
            }
            if (!closed) next.add(cur.last())
            cur = next
        }
        return cur
    }

    private fun applyGentleSymmetry(strokes: List<CustomVectorStroke>): List<CustomVectorStroke> {
        return strokes.map { s ->
            val cx = s.points.map { it.x }.average().toFloat()
            val shift = (0.5f - cx) * 0.35f
            s.copy(
                points = s.points.map { p ->
                    VectorPoint((p.x + shift).coerceIn(0.06f, 0.94f), p.y)
                }
            )
        }
    }

    private fun scaleStrokesAroundCenter(
        strokes: List<CustomVectorStroke>,
        factor: Float
    ): List<CustomVectorStroke> = strokes.map { s ->
        s.copy(
            points = s.points.map { p ->
                VectorPoint(
                    x = 0.5f + (p.x - 0.5f) * factor,
                    y = 0.5f + (p.y - 0.5f) * factor
                )
            }
        )
    }

    private fun dist(a: VectorPoint, b: VectorPoint): Float = hypot(a.x - b.x, a.y - b.y)

    fun buildCirclePoints(cx: Float, cy: Float, r: Float, segments: Int = 36): List<VectorPoint> =
        List(segments) { i ->
            val theta = (2.0 * PI * i) / segments
            VectorPoint(
                x = cx + r * cos(theta).toFloat(),
                y = cy + r * sin(theta).toFloat()
            )
        }

    fun buildArcPoints(
        cx: Float,
        cy: Float,
        r: Float,
        startDeg: Float,
        sweepDeg: Float,
        segments: Int = 18
    ): List<VectorPoint> = List(segments + 1) { i ->
        val deg = startDeg + (sweepDeg * i / segments)
        val rad = deg * PI / 180.0
        VectorPoint(
            x = cx + r * cos(rad).toFloat(),
            y = cy + r * sin(rad).toFloat()
        )
    }

    fun buildRoundedRectPoints(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        radius: Float
    ): List<VectorPoint> {
        val r = radius.coerceIn(0f, min(right - left, bottom - top) * 0.45f)
        if (r <= 0.005f) {
            return listOf(
                VectorPoint(left, top),
                VectorPoint(right, top),
                VectorPoint(right, bottom),
                VectorPoint(left, bottom)
            )
        }
        return buildList {
            addAll(buildArcPoints(right - r, top + r, r, -90f, 90f, 6))
            addAll(buildArcPoints(right - r, bottom - r, r, 0f, 90f, 6))
            addAll(buildArcPoints(left + r, bottom - r, r, 90f, 90f, 6))
            addAll(buildArcPoints(left + r, top + r, r, 180f, 90f, 6))
        }
    }
}
