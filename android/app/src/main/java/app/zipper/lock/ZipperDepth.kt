package app.zipper.lock

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext

/**
 * Phone tilt for the 3D "floating above the glass" look, from -1 to 1 on each screen axis.
 * The sensor only runs while [active] is true (lock screen visible), so battery cost stays tiny.
 * The resting angle slowly re-centres, so however you hold the phone the zipper settles in the middle.
 */
@Composable
internal fun rememberTilt(active: Boolean): State<Offset> {
    val context = LocalContext.current
    val tilt = remember { mutableStateOf(Offset.Zero) }
    DisposableEffect(active) {
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val windows = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (!active || sensors == null || sensor == null) {
            tilt.value = Offset.Zero
            onDispose { }
        } else {
            val listener = object : SensorEventListener {
                var baseX = Float.NaN
                var baseY = Float.NaN
                var smoothX = 0f
                var smoothY = 0f
                override fun onSensorChanged(event: SensorEvent) {
                    val ax = event.values[0]
                    val ay = event.values[1]
                    @Suppress("DEPRECATION")
                    val rotation = windows?.defaultDisplay?.rotation ?: Surface.ROTATION_0
                    // Turn the sensor's device axes into screen axes, so landscape tilts the right way too.
                    val sx: Float
                    val sy: Float
                    when (rotation) {
                        Surface.ROTATION_90 -> { sx = -ay; sy = ax }
                        Surface.ROTATION_180 -> { sx = -ax; sy = -ay }
                        Surface.ROTATION_270 -> { sx = ay; sy = -ax }
                        else -> { sx = ax; sy = ay }
                    }
                    if (baseX.isNaN()) { baseX = sx; baseY = sy }
                    baseX += (sx - baseX) * 0.004f
                    baseY += (sy - baseY) * 0.004f
                    val tx = ((sx - baseX) / 3.5f).coerceIn(-1f, 1f)
                    val ty = ((sy - baseY) / 3.5f).coerceIn(-1f, 1f)
                    smoothX += (tx - smoothX) * 0.18f
                    smoothY += (ty - smoothY) * 0.18f
                    tilt.value = Offset(-smoothX, smoothY)
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
            onDispose {
                sensors.unregisterListener(listener)
                tilt.value = Offset.Zero
            }
        }
    }
    return tilt
}

/**
 * Thick-cloth look on the opened edges: a soft shadow the fabric casts onto the wallpaper,
 * a dark underside where the cloth folds back, and a thin light rim on top.
 * [unit] is 1dp in pixels. Matches the V shape used by the photo and video fabric.
 */
internal fun DrawScope.drawFabricDepth(cx: Float, pullY: Float, openAt: (Float) -> Float, unit: Float, tilt: Offset) {
    val opened = openAt(0f)
    if (pullY <= 1f || opened < 1f) return
    val fade = (opened / (unit * 40f)).coerceIn(0f, 1f)
    for (side in 0..1) {
        val sign = if (side == 0) -1f else 1f // left edge sits at cx - gap, right at cx + gap
        val towardGap = -sign
        fun edge(shift: Float, dy: Float = 0f) = Path().apply {
            for (step in 0..24) {
                val y = pullY * step / 24
                val x = cx + sign * openAt(y) + shift
                if (step == 0) moveTo(x, y + dy) else lineTo(x, y + dy)
            }
        }
        // Shadow falls into the gap, shifting a little with tilt like a real light above the phone.
        val lean = -tilt.x * unit * 3f
        for ((width, alpha) in listOf(16f to 0.10f, 9f to 0.16f, 4f to 0.24f)) {
            drawPath(
                edge(towardGap * unit * width / 2f + lean, unit * 3f), Color.Black.copy(alpha = alpha * fade),
                style = Stroke(unit * width, cap = StrokeCap.Round)
            )
        }
        // Underside of the folded cloth, just inside the edge.
        drawPath(edge(-towardGap * unit * 3f), Color.Black.copy(alpha = 0.30f * fade), style = Stroke(unit * 5f))
        // Light rim; the side facing the light (tilt) is brighter.
        val rim = (0.32f + tilt.x * sign * 0.18f).coerceIn(0.12f, 0.55f)
        drawPath(edge(0f), Color.White.copy(alpha = rim * fade), style = Stroke(unit * 1.5f, cap = StrokeCap.Round))
    }
}

/** Draws [content] (teeth and slider) with a moving metal shine that only lands on their pixels. */
internal fun DrawScope.withMetalShine(tilt: Offset, content: DrawScope.() -> Unit) {
    val canvas = drawContext.canvas
    canvas.saveLayer(Rect(Offset.Zero, size), Paint())
    content()
    val w = size.width
    val h = size.height
    val center = Offset(w / 2f + tilt.x * w * 0.35f, h * (0.38f + tilt.y * 0.35f))
    val reach = Offset(w * 0.5f, h * 0.22f)
    drawRect(
        Brush.linearGradient(
            0f to Color.Transparent,
            0.42f to Color.White.copy(alpha = 0.05f),
            0.5f to Color.White.copy(alpha = 0.42f),
            0.58f to Color.White.copy(alpha = 0.05f),
            1f to Color.Transparent,
            start = center - reach, end = center + reach,
        ),
        blendMode = BlendMode.SrcAtop,
    )
    // A faint darker band on the far side gives the metal some roundness.
    drawRect(
        Brush.verticalGradient(
            listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f)),
            startY = h * (0.55f + tilt.y * 0.2f), endY = h,
        ),
        blendMode = BlendMode.SrcAtop,
    )
    canvas.restore()
}
