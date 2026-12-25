package com.sumitbagvar.purebit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sumitbagvar.purebit.data.tr
import com.sumitbagvar.purebit.dsp.Curve
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Tone.Raised).padding(18.dp),
    content = content
)

@Composable
fun RoundIcon(
    icon: ImageVector, label: String, modifier: Modifier = Modifier, size: Dp = 48.dp, glyph: Dp = 24.dp,
    tint: Color = Tone.Cream, onClick: () -> Unit
) = Box(
    modifier.size(size).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
    contentAlignment = Alignment.Center
) { Icon(icon, label, Modifier.size(glyph), tint = tint) }

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, quiet: Boolean = false, onClick: () -> Unit) {
    val ink = if (quiet) Tone.Cream else Tone.Ink
    Row(
        modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp))
            .background(if (quiet) Tone.Lifted else Tone.Brass)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(22.dp), tint = ink)
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = Type.Item, color = ink, textAlign = TextAlign.Center)
    }
}

@Composable
fun Chip(text: String, chosen: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp))
        .background(if (chosen) Tone.Brass else Tone.Lifted)
        .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp),
    contentAlignment = Alignment.Center
) { Text(text, style = Type.Item, color = if (chosen) Tone.Ink else Tone.Cream, maxLines = 1) }

@Composable
fun SwitchRow(title: String, hint: String?, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    Column(Modifier.weight(1f).padding(end = 14.dp)) {
        Text(title, style = Type.Item)
        if (hint != null) Text(hint, style = Type.Small, color = Tone.Mist)
    }
    Toggle(on, null)
}

@Composable
fun Toggle(on: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) = Switch(
    on, onChange, modifier,
    colors = SwitchDefaults.colors(
        checkedThumbColor = Tone.Ink, checkedTrackColor = Tone.Brass, checkedBorderColor = Tone.Brass,
        uncheckedThumbColor = Tone.Mist, uncheckedTrackColor = Tone.Lifted, uncheckedBorderColor = Tone.Line
    )
)

@Composable
fun LinkRow(icon: ImageVector, title: String, hint: String?, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    Icon(icon, null, Modifier.size(24.dp), tint = Tone.Teal)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(title, style = Type.Item)
        if (hint != null) Text(hint, style = Type.Small, color = Tone.Mist)
    }
    Icon(Icons.ChevronRight, null, Modifier.size(22.dp), tint = Tone.Mist)
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    RoundIcon(Icons.ChevronLeft, tr("पीछे", "Back"), glyph = 30.dp, onClick = onBack)
    Text(title, Modifier.weight(1f).padding(start = 4.dp), style = Type.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    trailing()
}

/** Slider that can grow either way from its middle when [from] is negative. */
@Composable
fun LevelSlider(
    label: String, value: Float, from: Float, to: Float, step: Float, text: String,
    modifier: Modifier = Modifier, onChange: (Float) -> Unit
) {
    val now by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    fun snap(v: Float) = ((v / step).roundToInt() * step).coerceIn(from, to)
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = Type.Item)
            Text(text, style = Type.Digits, color = if (abs(value) < 0.01f && from < 0) Tone.Mist else Tone.Brass)
        }
        Canvas(
            Modifier.fillMaxWidth().height(40.dp)
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(value, from..to)
                    setProgress { v ->
                        change(snap(v))
                        true
                    }
                }
                .pointerInput(from, to) {
                    detectTapGestures(onDoubleTap = { if (from < 0) change(0f) }) { p ->
                        change(snap(from + (to - from) * ((p.x - 12.dp.toPx()) / (size.width - 24.dp.toPx())).coerceIn(0f, 1f)))
                    }
                }
                .pointerInput(from, to) {
                    var raw = 0f
                    detectHorizontalDragGestures(onDragStart = { raw = now }) { c, d ->
                        c.consume()
                        raw = (raw + d / (size.width - 24.dp.toPx()) * (to - from)).coerceIn(from, to)
                        val s = snap(raw)
                        if (s != now) change(s)
                    }
                }
        ) {
            val pad = 12.dp.toPx()
            val y = size.height / 2
            fun x(v: Float) = pad + (size.width - 2 * pad) * (v - from) / (to - from)
            val thick = 6.dp.toPx()
            drawLine(Tone.Line, Offset(pad, y), Offset(size.width - pad, y), thick, StrokeCap.Round)
            val origin = if (from < 0) 0f else from
            drawLine(Tone.Brass, Offset(x(origin), y), Offset(x(value), y), thick, StrokeCap.Round)
            if (from < 0) drawCircle(Tone.Mist, 2.dp.toPx(), Offset(x(0f), y - 12.dp.toPx()))
            drawCircle(Tone.Cream, 11.dp.toPx(), Offset(x(value), y))
            drawCircle(Tone.Raised, 4.dp.toPx(), Offset(x(value), y))
        }
    }
}

fun signed(v: Float): String {
    val r = (v * 2).roundToInt() / 2f
    val t = if (r % 1f == 0f) r.toInt().toString() else r.toString()
    return if (r > 0) "+$t" else t
}

/** The tuning curve. With [handles], each of the ten bands can be dragged up and down. */
@Composable
fun CurveView(
    gains: FloatArray, modifier: Modifier = Modifier, active: Boolean = true,
    handles: List<Float>? = null, onHandle: (Int, Float) -> Unit = { _, _ -> }
) {
    val measurer = rememberTextMeasurer()
    val values by rememberUpdatedState(handles)
    val move by rememberUpdatedState(onHandle)
    val range = 13f
    fun fx(f: Float) = (ln(f / 20f) / ln(1000f))
    val touch = if (handles == null) Modifier else Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            val i = Curve.EQ_FREQS.indices.minBy { abs(fx(Curve.EQ_FREQS[it]) * size.width - down.position.x) }
            var v = values?.get(i) ?: 0f
            while (true) {
                val e = awaitPointerEvent()
                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) break
                v = (v - (c.position.y - c.previousPosition.y) / size.height * 2 * range).coerceIn(-9f, 9f)
                c.consume()
                move(i, (v * 2).roundToInt() / 2f)
            }
        }
    }
    val ink = if (active) Tone.Brass else Tone.Mist
    Canvas(modifier.semantics { contentDescription = tr("आवाज़ की ट्यूनिंग का ग्राफ़", "Tuning graph") }.then(touch)) {
        val base = size.height - 22.dp.toPx()
        fun y(g: Float) = base / 2 - g / range * (base / 2)
        for (g in intArrayOf(-10, -5, 0, 5, 10)) drawLine(
            Tone.Line.copy(alpha = if (g == 0) 1f else 0.45f), Offset(0f, y(g.toFloat())), Offset(size.width, y(g.toFloat())),
            if (g == 0) 1.5.dp.toPx() else 1.dp.toPx()
        )
        for ((f, t) in listOf(60f to "60", 250f to "250", 1000f to "1k", 4000f to "4k", 12000f to "12k")) {
            val l = measurer.measure(t, Type.Digits.copy(fontSize = Type.Small.fontSize * 0.86f, color = Tone.Mist))
            drawText(l, topLeft = Offset(fx(f) * size.width - l.size.width / 2, base + 4.dp.toPx()))
        }
        val line = Path()
        for (i in gains.indices) {
            val x = fx(Curve.GRID[i]) * size.width
            if (i == 0) line.moveTo(0f, y(gains[0]))
            line.lineTo(x, y(gains[i]))
        }
        line.lineTo(size.width, y(gains.last()))
        val fill = Path().apply {
            addPath(line)
            lineTo(size.width, base)
            lineTo(0f, base)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(ink.copy(alpha = 0.30f), Color.Transparent), 0f, base))
        drawPath(line, ink, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        handles?.forEachIndexed { i, v ->
            val x = fx(Curve.EQ_FREQS[i]) * size.width
            drawLine(Tone.Line, Offset(x, y(9f)), Offset(x, y(-9f)), 1.dp.toPx())
            drawCircle(Tone.Ground, 11.dp.toPx(), Offset(x, y(v)))
            drawCircle(if (v == 0f) Tone.Mist else Tone.Teal, 8.dp.toPx(), Offset(x, y(v)))
        }
    }
}

@Composable
fun Seek(position: Long, duration: Long, tint: Color, onSeek: (Long) -> Unit, onPreview: (Long?) -> Unit) {
    val total by rememberUpdatedState(duration)
    val at by rememberUpdatedState(position)
    val done by rememberUpdatedState(onSeek)
    Canvas(
        Modifier.fillMaxWidth().height(36.dp)
            .semantics {
                contentDescription = tr("गाने में आगे-पीछे", "Position in song")
                progressBarRangeInfo = ProgressBarRangeInfo(position.toFloat(), 0f..duration.coerceAtLeast(1).toFloat())
                setProgress { v ->
                    done(v.toLong())
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { p -> if (total > 0) done((p.x / size.width * total).toLong().coerceIn(0, total)) }
            }
            .pointerInput(Unit) {
                var v = 0f
                detectHorizontalDragGestures(
                    onDragStart = { v = at.toFloat() },
                    onDragEnd = {
                        if (total > 0) done(v.toLong())
                        onPreview(null)
                    },
                    onDragCancel = { onPreview(null) }
                ) { c, d ->
                    c.consume()
                    v = (v + d / size.width * total).coerceIn(0f, total.toFloat())
                    onPreview(v.toLong())
                }
            }
    ) {
        val y = size.height / 2
        val h = 5.dp.toPx()
        val part = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
        drawRoundRect(Tone.Cream.copy(alpha = 0.2f), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h))
        drawRoundRect(tint, Offset(0f, y - h / 2), Size(size.width * part, h), CornerRadius(h))
        drawCircle(Tone.Cream, 7.dp.toPx(), Offset((size.width * part).coerceIn(7.dp.toPx(), size.width - 7.dp.toPx()), y))
    }
}

@Composable
fun Empty(icon: ImageVector, title: String, hint: String, action: String? = null, onAction: () -> Unit = {}) = Column(
    Modifier.fillMaxWidth().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally
) {
    Icon(icon, null, Modifier.size(44.dp), tint = Tone.Teal)
    Spacer(Modifier.height(14.dp))
    Text(title, style = Type.Title, textAlign = TextAlign.Center)
    Text(hint, color = Tone.Mist, textAlign = TextAlign.Center)
    if (action != null) {
        Spacer(Modifier.height(18.dp))
        BigButton(action, onClick = onAction)
    }
}

@Composable
fun Notice(text: String, action: String? = null, calm: Boolean = false, onAction: () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, if (calm) Tone.Line else Tone.Coral.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
        .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    Text(text, Modifier.weight(1f), style = Type.Small)
    if (action != null) Text(
        action, Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onAction).padding(12.dp),
        style = Type.Item, color = Tone.Brass
    )
}
