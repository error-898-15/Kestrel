// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.icons

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.kestrel.core.designsystem.parseAccentHex
import com.kestrel.domain.model.CustomPlayerIcon
import com.kestrel.domain.model.CustomVectorStroke
import com.kestrel.domain.model.IconRenderStyle
import com.kestrel.domain.model.IconStrokeCapStyle
import com.kestrel.domain.model.VectorPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Reusable zero-lag Jetpack Compose Canvas renderer for any [CustomPlayerIcon].
 * Scales cleanly from 16dp to 128dp with zero bitmap allocations.
 */
@Composable
fun CustomVectorIconCanvas(
    icon: CustomPlayerIcon,
    tint: Color,
    modifier: Modifier = Modifier,
    overrideStrokeWidthDp: Float? = null,
    overrideCapStyle: IconStrokeCapStyle? = null
) {
    val resolvedTint = remember(icon.colorHex, tint) {
        val hex = icon.colorHex?.trim()
        if (!hex.isNullOrBlank()) parseAccentHex(hex, fallback = tint) else tint
    }
    val cap = when (overrideCapStyle ?: icon.capStyle) {
        IconStrokeCapStyle.ROUND -> StrokeCap.Round
        IconStrokeCapStyle.BUTT -> StrokeCap.Butt
        IconStrokeCapStyle.SQUARE -> StrokeCap.Square
    }
    val join = when (overrideCapStyle ?: icon.capStyle) {
        IconStrokeCapStyle.ROUND -> StrokeJoin.Round
        IconStrokeCapStyle.BUTT -> StrokeJoin.Miter
        IconStrokeCapStyle.SQUARE -> StrokeJoin.Bevel
    }
    val baseStrokeDp = (overrideStrokeWidthDp ?: icon.strokeWidthDp).coerceIn(0.8f, 8f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val basePx = (baseStrokeDp.dp.toPx() * (minOf(w, h) / 28.dp.toPx()).coerceIn(0.55f, 3.2f))

        icon.strokes.forEach { stroke ->
            if (stroke.points.size < 2) return@forEach
            val path = Path().apply {
                val first = stroke.points.first()
                moveTo(first.x * w, first.y * h)
                for (i in 1 until stroke.points.size) {
                    val pt = stroke.points[i]
                    lineTo(pt.x * w, pt.y * h)
                }
                if (stroke.closed) close()
            }
            val color = resolvedTint.copy(alpha = (resolvedTint.alpha * stroke.alpha).coerceIn(0f, 1f))
            if (stroke.filled) {
                drawPath(path = path, color = color, style = Fill)
            } else {
                val strokePx = (basePx * stroke.strokeWidthScale).coerceAtLeast(1.2f)
                val dashEffect = if (stroke.dashed) {
                    PathEffect.dashPathEffect(floatArrayOf(strokePx * 2.4f, strokePx * 1.9f), 0f)
                } else {
                    null
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(
                        width = strokePx,
                        cap = cap,
                        join = join,
                        pathEffect = dashEffect
                    )
                )
            }
        }
    }
}

/**
 * Built-in searchable Default Icon Library covering Player Controls, Audio, Display,
 * Server, Network, Cloud, System, Files, Security, Media, Arrows, and Devices.
 */
object DefaultIconLibrary {

    val categories: List<String> = listOf(
        "All",
        "Player Controls",
        "Audio",
        "Display",
        "Server",
        "Network",
        "Cloud",
        "System",
        "Files",
        "Security",
        "Media",
        "Arrows",
        "Devices"
    )

    private fun line(x1: Float, y1: Float, x2: Float, y2: Float, scale: Float = 1f) =
        CustomVectorStroke(listOf(VectorPoint(x1, y1), VectorPoint(x2, y2)), closed = false, strokeWidthScale = scale)

    private fun poly(vararg coords: Pair<Float, Float>, closed: Boolean = false, filled: Boolean = false) =
        CustomVectorStroke(coords.map { VectorPoint(it.first, it.second) }, closed = closed, filled = filled)

    private fun circle(cx: Float, cy: Float, r: Float, filled: Boolean = false) =
        CustomVectorStroke(IconGeometryEngine.buildCirclePoints(cx, cy, r, 32), closed = true, filled = filled)

    private fun rect(l: Float, t: Float, r: Float, b: Float, cr: Float = 0.06f, filled: Boolean = false) =
        CustomVectorStroke(IconGeometryEngine.buildRoundedRectPoints(l, t, r, b, cr), closed = true, filled = filled)

    private fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float) =
        CustomVectorStroke(IconGeometryEngine.buildArcPoints(cx, cy, r, start, sweep, 16), closed = false)

    private fun sunRays(cx: Float, cy: Float, innerR: Float, outerR: Float, count: Int): List<CustomVectorStroke> =
        List(count) { i ->
            val rad = (2.0 * PI * i) / count
            line(
                cx + innerR * cos(rad).toFloat(),
                cy + innerR * sin(rad).toFloat(),
                cx + outerR * cos(rad).toFloat(),
                cy + outerR * sin(rad).toFloat()
            )
        }

    private fun speakerBody() = poly(
        0.16f to 0.38f, 0.34f to 0.38f, 0.54f to 0.20f,
        0.54f to 0.80f, 0.34f to 0.62f, 0.16f to 0.62f,
        closed = true
    )

    private fun serverRack(stacks: Int = 3, withBaseNode: Boolean = true): List<CustomVectorStroke> = buildList {
        val gap = 0.04f
        val topStart = 0.12f
        val rackHeight = if (withBaseNode) 0.19f else 0.22f
        for (i in 0 until stacks) {
            val top = topStart + i * (rackHeight + gap)
            val bot = top + rackHeight
            val midY = (top + bot) * 0.5f
            add(rect(0.16f, top, 0.84f, bot, cr = 0.045f))
            add(circle(0.27f, midY, 0.032f))
            add(line(0.60f, midY - 0.03f, 0.60f, midY + 0.03f))
            add(line(0.68f, midY - 0.03f, 0.68f, midY + 0.03f))
            add(line(0.76f, midY - 0.03f, 0.76f, midY + 0.03f))
        }
        if (withBaseNode) {
            val baseBottom = topStart + stacks * (rackHeight + gap) - gap
            add(line(0.50f, baseBottom, 0.50f, 0.85f))
            add(line(0.22f, 0.88f, 0.44f, 0.88f))
            add(line(0.56f, 0.88f, 0.78f, 0.88f))
            add(circle(0.50f, 0.88f, 0.048f))
        }
    }

    val allIcons: List<CustomPlayerIcon> by lazy {
        listOf(
            // --- Player Controls ---
            CustomPlayerIcon("lib_play_classic", "Play Classic", "Player Controls", listOf(poly(0.28f to 0.18f, 0.82f to 0.50f, 0.28f to 0.82f, closed = true))),
            CustomPlayerIcon("lib_play_circle", "Play Circle", "Player Controls", listOf(circle(0.50f, 0.50f, 0.38f), poly(0.42f to 0.34f, 0.68f to 0.50f, 0.42f to 0.66f, closed = true))),
            CustomPlayerIcon("lib_play_rounded", "Play Soft", "Player Controls", listOf(poly(0.28f to 0.22f, 0.78f to 0.50f, 0.28f to 0.78f, closed = true)), style = IconRenderStyle.ROUNDED),
            CustomPlayerIcon("lib_play_filled", "Play Solid", "Player Controls", listOf(poly(0.28f to 0.18f, 0.82f to 0.50f, 0.28f to 0.82f, closed = true, filled = true)), style = IconRenderStyle.FILLED),
            CustomPlayerIcon("lib_pause_bars", "Pause Bars", "Player Controls", listOf(rect(0.26f, 0.20f, 0.43f, 0.80f, 0.05f), rect(0.57f, 0.20f, 0.74f, 0.80f, 0.05f))),
            CustomPlayerIcon("lib_pause_minimal", "Pause Minimal", "Player Controls", listOf(line(0.35f, 0.20f, 0.35f, 0.80f, 1.5f), line(0.65f, 0.20f, 0.65f, 0.80f, 1.5f))),
            CustomPlayerIcon("lib_pause_circle", "Pause Ring", "Player Controls", listOf(circle(0.50f, 0.50f, 0.38f), line(0.41f, 0.35f, 0.41f, 0.65f, 1.2f), line(0.59f, 0.35f, 0.59f, 0.65f, 1.2f))),
            CustomPlayerIcon("lib_next_track", "Next Track", "Player Controls", listOf(poly(0.22f to 0.22f, 0.64f to 0.50f, 0.22f to 0.78f, closed = true), line(0.76f, 0.22f, 0.76f, 0.78f, 1.3f))),
            CustomPlayerIcon("lib_prev_track", "Previous Track", "Player Controls", listOf(poly(0.78f to 0.22f, 0.36f to 0.50f, 0.78f to 0.78f, closed = true), line(0.24f, 0.22f, 0.24f, 0.78f, 1.3f))),
            CustomPlayerIcon("lib_fast_forward", "Fast Forward", "Player Controls", listOf(poly(0.16f to 0.26f, 0.48f to 0.50f, 0.16f to 0.74f, closed = true), poly(0.52f to 0.26f, 0.84f to 0.50f, 0.52f to 0.74f, closed = true))),
            CustomPlayerIcon("lib_rewind_double", "Rewind Double", "Player Controls", listOf(poly(0.84f to 0.26f, 0.52f to 0.50f, 0.84f to 0.74f, closed = true), poly(0.48f to 0.26f, 0.16f to 0.50f, 0.48f to 0.74f, closed = true))),
            CustomPlayerIcon("lib_skip_back_10", "Rewind 10s Arc", "Player Controls", listOf(arc(0.50f, 0.54f, 0.32f, -60f, 285f), poly(0.32f to 0.20f, 0.50f to 0.22f, 0.44f to 0.36f))),
            CustomPlayerIcon("lib_skip_fwd_10", "Forward 10s Arc", "Player Controls", listOf(arc(0.50f, 0.54f, 0.32f, -120f, -285f), poly(0.68f to 0.20f, 0.50f to 0.22f, 0.56f to 0.36f))),
            CustomPlayerIcon("lib_stop_square", "Stop Square", "Player Controls", listOf(rect(0.24f, 0.24f, 0.76f, 0.76f, 0.08f))),

            // --- Audio ---
            CustomPlayerIcon("lib_vol_high", "Volume High", "Audio", listOf(speakerBody(), arc(0.58f, 0.50f, 0.14f, -45f, 90f), arc(0.58f, 0.50f, 0.26f, -50f, 100f))),
            CustomPlayerIcon("lib_vol_med", "Volume Medium", "Audio", listOf(speakerBody(), arc(0.58f, 0.50f, 0.16f, -45f, 90f))),
            CustomPlayerIcon("lib_vol_low", "Volume Low", "Audio", listOf(speakerBody())),
            CustomPlayerIcon("lib_vol_mute", "Volume Mute", "Audio", listOf(speakerBody(), line(0.66f, 0.38f, 0.86f, 0.62f), line(0.86f, 0.38f, 0.66f, 0.62f))),
            CustomPlayerIcon("lib_vol_bars", "Audio Equalizer", "Audio", listOf(line(0.22f, 0.38f, 0.22f, 0.62f, 1.3f), line(0.36f, 0.22f, 0.36f, 0.78f, 1.3f), line(0.50f, 0.30f, 0.50f, 0.70f, 1.3f), line(0.64f, 0.18f, 0.64f, 0.82f, 1.3f), line(0.78f, 0.36f, 0.78f, 0.64f, 1.3f))),
            CustomPlayerIcon("lib_headphones", "Headphones", "Audio", listOf(arc(0.50f, 0.54f, 0.32f, 180f, 180f), rect(0.14f, 0.54f, 0.28f, 0.78f, 0.06f), rect(0.72f, 0.54f, 0.86f, 0.78f, 0.06f))),
            CustomPlayerIcon("lib_vol_plus", "Volume Boost", "Audio", listOf(speakerBody(), line(0.66f, 0.50f, 0.86f, 0.50f), line(0.76f, 0.40f, 0.76f, 0.60f))),
            CustomPlayerIcon("lib_vol_broken", "Volume Dashed", "Audio", listOf(speakerBody(), arc(0.58f, 0.50f, 0.16f, -45f, 90f).copy(dashed = true), arc(0.58f, 0.50f, 0.28f, -50f, 100f).copy(dashed = true)), style = IconRenderStyle.BROKEN_LINE),

            // --- Display & Brightness ---
            CustomPlayerIcon("lib_sun_classic", "Brightness Sun", "Display", listOf(circle(0.50f, 0.50f, 0.18f)) + sunRays(0.50f, 0.50f, 0.26f, 0.40f, 8)),
            CustomPlayerIcon("lib_sun_12", "Sunburst 12", "Display", listOf(circle(0.50f, 0.50f, 0.16f)) + sunRays(0.50f, 0.50f, 0.25f, 0.40f, 12)),
            CustomPlayerIcon("lib_sun_half", "Contrast Half Sun", "Display", listOf(circle(0.50f, 0.50f, 0.18f), circle(0.50f, 0.50f, 0.10f, filled = true)) + sunRays(0.50f, 0.50f, 0.26f, 0.40f, 8)),
            CustomPlayerIcon("lib_fullscreen", "Fullscreen Corners", "Display", listOf(poly(0.18f to 0.36f, 0.18f to 0.18f, 0.36f to 0.18f), poly(0.64f to 0.18f, 0.82f to 0.18f, 0.82f to 0.36f), poly(0.82f to 0.64f, 0.82f to 0.82f, 0.64f to 0.82f), poly(0.36f to 0.82f, 0.18f to 0.82f, 0.18f to 0.64f))),
            CustomPlayerIcon("lib_pip", "Picture in Picture", "Display", listOf(rect(0.14f, 0.22f, 0.86f, 0.78f, 0.08f), rect(0.50f, 0.48f, 0.78f, 0.70f, 0.05f, filled = true))),
            CustomPlayerIcon("lib_aspect", "Aspect Ratio", "Display", listOf(rect(0.14f, 0.24f, 0.86f, 0.76f, 0.07f), poly(0.24f to 0.42f, 0.24f to 0.34f, 0.34f to 0.34f), poly(0.76f to 0.58f, 0.76f to 0.66f, 0.66f to 0.66f))),

            // --- Server ---
            CustomPlayerIcon("lib_server_3", "Server Rack 3U", "Server", serverRack(3, true)),
            CustomPlayerIcon("lib_server_2", "Server Rack 2U", "Server", serverRack(2, true)),
            CustomPlayerIcon("lib_server_compact", "Server Stack", "Server", serverRack(3, false)),
            CustomPlayerIcon("lib_server_db", "Database Cylinder", "Server", listOf(rect(0.22f, 0.18f, 0.78f, 0.34f, 0.12f), line(0.22f, 0.26f, 0.22f, 0.74f), line(0.78f, 0.26f, 0.78f, 0.74f), arc(0.50f, 0.50f, 0.28f, 15f, 150f), arc(0.50f, 0.72f, 0.28f, 15f, 150f))),
            CustomPlayerIcon("lib_server_hex", "Hexagon Server", "Server", listOf(poly(0.50f to 0.10f, 0.85f to 0.30f, 0.85f to 0.70f, 0.50f to 0.90f, 0.15f to 0.70f, 0.15f to 0.30f, closed = true), rect(0.32f, 0.34f, 0.68f, 0.46f, 0.03f), rect(0.32f, 0.54f, 0.68f, 0.66f, 0.03f))),

            // --- Network & Cloud ---
            CustomPlayerIcon("lib_wifi", "Wi-Fi Signal", "Network", listOf(arc(0.50f, 0.76f, 0.44f, -135f, 90f), arc(0.50f, 0.76f, 0.29f, -135f, 90f), arc(0.50f, 0.76f, 0.15f, -135f, 90f), circle(0.50f, 0.78f, 0.045f, filled = true))),
            CustomPlayerIcon("lib_nodes", "Mesh Network", "Network", listOf(circle(0.50f, 0.24f, 0.09f), circle(0.24f, 0.72f, 0.09f), circle(0.76f, 0.72f, 0.09f), line(0.45f, 0.32f, 0.29f, 0.64f), line(0.55f, 0.32f, 0.71f, 0.64f), line(0.33f, 0.72f, 0.67f, 0.72f))),
            CustomPlayerIcon("lib_cloud_outline", "Cloud Stream", "Cloud", listOf(arc(0.34f, 0.56f, 0.18f, 90f, 180f), arc(0.52f, 0.44f, 0.22f, 185f, 170f), arc(0.70f, 0.58f, 0.15f, -80f, 170f), line(0.32f, 0.74f, 0.70f, 0.74f))),
            CustomPlayerIcon("lib_cloud_down", "Cloud Download", "Cloud", listOf(arc(0.34f, 0.48f, 0.16f, 100f, 175f), arc(0.52f, 0.38f, 0.20f, 185f, 170f), arc(0.70f, 0.50f, 0.14f, -80f, 170f), line(0.50f, 0.54f, 0.50f, 0.84f), poly(0.38f to 0.72f, 0.50f to 0.84f, 0.62f to 0.72f))),

            // --- Media, Subtitles & Watch Party ---
            CustomPlayerIcon("lib_cc_box", "Subtitles CC", "Media", listOf(rect(0.14f, 0.24f, 0.86f, 0.76f, 0.09f), line(0.26f, 0.54f, 0.54f, 0.54f), line(0.62f, 0.54f, 0.74f, 0.54f), line(0.26f, 0.66f, 0.42f, 0.66f), line(0.50f, 0.66f, 0.74f, 0.66f))),
            CustomPlayerIcon("lib_watch_party", "Watch Party People", "Media", listOf(circle(0.38f, 0.34f, 0.11f), arc(0.38f, 0.78f, 0.22f, 195f, 150f), circle(0.68f, 0.38f, 0.09f), arc(0.68f, 0.78f, 0.18f, 200f, 140f))),
            CustomPlayerIcon("lib_playlist", "Episodes Queue", "Media", listOf(line(0.18f, 0.28f, 0.78f, 0.28f), line(0.18f, 0.48f, 0.62f, 0.48f), line(0.18f, 0.68f, 0.52f, 0.68f), poly(0.64f to 0.56f, 0.84f to 0.68f, 0.64f to 0.80f, closed = true))),
            CustomPlayerIcon("lib_chat_bubble", "Party Chat", "Media", listOf(rect(0.16f, 0.20f, 0.84f, 0.68f, 0.12f), poly(0.30f to 0.68f, 0.24f to 0.84f, 0.46f to 0.68f))),

            // --- System, Security, Files, Arrows & Devices ---
            CustomPlayerIcon("lib_gear", "Settings Gear", "System", listOf(circle(0.50f, 0.50f, 0.16f), circle(0.50f, 0.50f, 0.30f)) + sunRays(0.50f, 0.50f, 0.30f, 0.40f, 8)),
            CustomPlayerIcon("lib_sliders", "Equalizer Tune", "System", listOf(line(0.20f, 0.30f, 0.80f, 0.30f), circle(0.36f, 0.30f, 0.06f, filled = true), line(0.20f, 0.50f, 0.80f, 0.50f), circle(0.64f, 0.50f, 0.06f, filled = true), line(0.20f, 0.70f, 0.80f, 0.70f), circle(0.42f, 0.70f, 0.06f, filled = true))),
            CustomPlayerIcon("lib_lock", "Screen Lock", "Security", listOf(rect(0.24f, 0.46f, 0.76f, 0.82f, 0.08f), arc(0.50f, 0.46f, 0.17f, 180f, 180f), circle(0.50f, 0.64f, 0.05f, filled = true))),
            CustomPlayerIcon("lib_shield", "Shield Guard", "Security", listOf(poly(0.50f to 0.14f, 0.80f to 0.26f, 0.76f to 0.62f, 0.50f to 0.86f, 0.24f to 0.62f, 0.20f to 0.26f, closed = true))),
            CustomPlayerIcon("lib_folder", "Media Folder", "Files", listOf(poly(0.14f to 0.26f, 0.40f to 0.26f, 0.48f to 0.36f, 0.86f to 0.36f, 0.86f to 0.78f, 0.14f to 0.78f, closed = true))),
            CustomPlayerIcon("lib_cast", "Cast Screen", "Devices", listOf(rect(0.16f, 0.22f, 0.84f, 0.76f, 0.07f), arc(0.18f, 0.76f, 0.14f, -90f, 90f), arc(0.18f, 0.76f, 0.26f, -90f, 90f), circle(0.20f, 0.74f, 0.035f, filled = true))),
            CustomPlayerIcon("lib_more_dots", "More Options", "Arrows", listOf(circle(0.24f, 0.50f, 0.065f, filled = true), circle(0.50f, 0.50f, 0.065f, filled = true), circle(0.76f, 0.50f, 0.065f, filled = true))),
            CustomPlayerIcon("lib_back_arrow", "Back Arrow", "Arrows", listOf(line(0.80f, 0.50f, 0.22f, 0.50f), poly(0.44f to 0.26f, 0.22f to 0.50f, 0.44f to 0.74f)))
        )
    }

    fun search(query: String, category: String = "All", style: IconRenderStyle = IconRenderStyle.OUTLINE): List<CustomPlayerIcon> {
        val q = query.trim().lowercase()
        return allIcons.asSequence()
            .filter { category == "All" || it.category.equals(category, ignoreCase = true) }
            .filter { q.isEmpty() || it.name.lowercase().contains(q) || it.category.lowercase().contains(q) }
            .map { icon -> if (style == IconRenderStyle.OUTLINE) icon else IconGeometryEngine.applyStylePreset(icon, style) }
            .toList()
    }
}
