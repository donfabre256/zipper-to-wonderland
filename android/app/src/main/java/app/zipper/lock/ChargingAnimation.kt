

package app.zipper.lock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.BatteryManager
import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/* ---------------------------------------------------------------------------------------------
 * Charging animations: a video plays inside the zipper fabric while the charger is plugged in,
 * with the neon battery badge showing the phone's real battery percentage on top.
 * Videos live in res/raw as charge_1.mp4 ... charge_6.mp4.
 * ------------------------------------------------------------------------------------------- */

internal data class ChargeAnimation(val raw: String, val title: String)

internal val CHARGE_ANIMATIONS = listOf(
    ChargeAnimation("charge_1", "Power Cell"),
    ChargeAnimation("charge_2", "Turbo Ring"),
    ChargeAnimation("charge_3", "Blue Flame"),
    ChargeAnimation("charge_4", "Planet Line"),
    ChargeAnimation("charge_5", "Neon Circuit"),
    ChargeAnimation("charge_6", "Storm Bolt"),
)

/** Time choices for the charging animation, in seconds. 0 = stays until you tap it. */
internal val CHARGE_TIMES = listOf(3, 4, 5, 10, 15, 30, 0)

internal fun chargeTimeLabel(seconds: Int) = if (seconds == 0) "until tapped" else "${seconds}s"

/** Width / height of the battery badge. */
internal const val BADGE_RATIO = 1000f / 420f

/** Which charging animation is on (0 = off, 1..6 = CHARGE_ANIMATIONS). Saved on this phone. */
internal object ChargeSettings {
    private const val PREFS = "charging_animation"
    private const val CHOICE = "choice"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun choice(context: Context): Int = prefs(context).getInt(CHOICE, 1).coerceIn(0, CHARGE_ANIMATIONS.size)

    private const val SECONDS = "seconds"

    /** How long the animation stays if not tapped. 0 = stays until tapped. Default 4 seconds. */
    fun seconds(context: Context): Int = prefs(context).getInt(SECONDS, 4).let { if (it in CHARGE_TIMES) it else 4 }

    fun setSeconds(context: Context, seconds: Int) {
        prefs(context).edit().putInt(SECONDS, seconds).apply()
    }

    fun setChoice(context: Context, choice: Int) {
        prefs(context).edit().putInt(CHOICE, choice.coerceIn(0, CHARGE_ANIMATIONS.size)).apply()
    }

    /** "raw:charge_N" for the video player, or null when off or the video file is missing from the app. */
    fun video(context: Context, choice: Int): String? {
        val anim = CHARGE_ANIMATIONS.getOrNull(choice - 1) ?: return null
        val id = context.resources.getIdentifier(anim.raw, "raw", context.packageName)
        return if (id != 0) "raw:${anim.raw}" else null
    }
}

/* ------------------------------------ real battery level ------------------------------------ */

internal data class BatteryInfo(val level: Int, val charging: Boolean)

private fun batteryFrom(intent: Intent?): BatteryInfo? {
    if (intent == null) return null
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
    if (level < 0 || scale <= 0) return null
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
    val charging = plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING
    return BatteryInfo((level * 100f / scale).roundToInt().coerceIn(0, 100), charging)
}

private fun register(context: Context, receiver: BroadcastReceiver?): Intent? = try {
    val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
    else context.registerReceiver(receiver, filter)
} catch (_: Exception) { null }

private fun readBattery(context: Context): BatteryInfo {
    batteryFrom(register(context, null))?.let { return it }
    val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    val level = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0
    return BatteryInfo(level.coerceIn(0, 100), false)
}

/** Live battery level and charger state. Android sends an update on every 1% change and on plug / unplug. */
@Composable
internal fun rememberBattery(): BatteryInfo {
    val context = LocalContext.current.applicationContext
    var info by remember { mutableStateOf(readBattery(context)) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) { batteryFrom(intent)?.let { info = it } }
        }
        batteryFrom(register(context, receiver))?.let { info = it }
        onDispose { try { context.unregisterReceiver(receiver) } catch (_: Exception) { } }
    }
    return info
}

/* --------------------------------------- the badge -------------------------------------------- */

private class BadgeText {
    private val face = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD_ITALIC)
    private fun paint(style: android.graphics.Paint.Style, color: Int) =
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            textSkewX = -0.14f
            this.style = style
            this.color = color
            strokeJoin = android.graphics.Paint.Join.ROUND
        }
    val glow = paint(android.graphics.Paint.Style.STROKE, 0xFF1E6BFF.toInt())
    val edge = paint(android.graphics.Paint.Style.STROKE, 0xFF06134A.toInt())
    val rim = paint(android.graphics.Paint.Style.STROKE, 0xFF3F8CFF.toInt())
    val fill = paint(android.graphics.Paint.Style.FILL, 0xFFFFFFFF.toInt())
    val all = listOf(glow, edge, rim, fill)
}

/**
 * The neon battery badge: glowing green battery that fills to the real level, a blue neon pill
 * with the percentage in big chrome digits, a blue lightning bolt and green / blue light swooshes.
 * Drawn in code, so it stays sharp on every screen and costs nothing to ship.
 */
@Composable
internal fun ChargingBadge(level: Int, modifier: Modifier = Modifier) {
    val motion = rememberInfiniteTransition(label = "charge")
    val pulse by motion.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse"
    )
    val wave by motion.animateFloat(
        0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "wave"
    )
    val spark by motion.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "spark"
    )
    val text = remember { BadgeText() }
    val shown = level.coerceIn(0, 100)
    Canvas(modifier) {
        val s = size.width / 1000f
        withTransform({ scale(s, s, Offset.Zero) }) {
            drawBadge(shown, pulse, wave, spark, text)
        }
    }
}

private fun DrawScope.glowPath(path: Path, brush: Brush, width: Float, glow: Float) {
    val round = { w: Float -> Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    drawPath(path, brush, alpha = 0.10f * glow, style = round(width * 6f))
    drawPath(path, brush, alpha = 0.25f * glow, style = round(width * 3f))
    drawPath(path, brush, style = round(width))
    drawPath(path, Color.White, alpha = 0.55f * glow, style = round(width * 0.35f))
}

private fun polygon(vararg points: Float) = Path().apply {
    moveTo(points[0], points[1])
    var i = 2
    while (i < points.size) { lineTo(points[i], points[i + 1]); i += 2 }
    close()
}

private val Metal = Brush.horizontalGradient(
    listOf(Color(0xFF3A3F47), Color(0xFFF2F5F9), Color(0xFF7D848E), Color(0xFFFFFFFF), Color(0xFF353940)),
    startX = 80f, endX = 250f,
)

private fun DrawScope.drawBadge(level: Int, pulse: Float, wave: Float, spark: Float, text: BadgeText) {
    val glow = 0.75f + 0.25f * pulse

    // Light swooshes around the badge (drawn first, the pill covers their inner part).
    val green = Brush.verticalGradient(listOf(Color(0xFFC8FF3A), Color(0xFF39FF2A), Color(0xFF0FD14A)), startY = 30f, endY = 400f)
    glowPath(Path().apply { arcTo(Rect(15f, 35f, 520f, 395f), 75f, 255f, true) }, green, 9f, glow)
    val blue = Brush.horizontalGradient(listOf(Color(0xFF00E5FF), Color(0xFF1F6BFF)), startX = 600f, endX = 1000f)
    glowPath(Path().apply { arcTo(Rect(380f, 60f, 1000f, 382f), 15f, 80f, true) }, blue, 6f, glow)

    // Neon pill.
    val pill = Path().apply { addRoundRect(RoundRect(230f, 95f, 975f, 325f, CornerRadius(115f))) }
    drawPath(pill, Color(0xEB030A18))
    val border = Brush.horizontalGradient(
        listOf(Color(0xFF5BFF2E), Color(0xFF00E5FF), Color(0xFF1F6BFF)), startX = 230f, endX = 975f
    )
    glowPath(pill, border, 7f, glow)
    drawRoundRect(
        border, Offset(248f, 112f), Size(709f, 196f), CornerRadius(98f),
        alpha = 0.35f, style = Stroke(2.5f)
    )
    // Bright flare on the top edge.
    drawCircle(
        Brush.radialGradient(listOf(Color.White, Color(0xFF3FA2FF), Color.Transparent), Offset(890f, 96f), 46f),
        46f, Offset(890f, 96f), alpha = 0.6f + 0.4f * pulse,
    )

    // Battery: green glow, glass, liquid at the real level, metal caps, white bolt.
    drawRoundRect(Color(0xFF39FF2A), Offset(70f, 60f), Size(190f, 300f), CornerRadius(40f), alpha = 0.16f * glow)
    val body = Path().apply { addRoundRect(RoundRect(88f, 90f, 242f, 330f, CornerRadius(22f))) }
    drawPath(body, Color(0x8010401A))
    val liquidTop = 330f - 240f * level / 100f
    clipPath(body) {
        val liquid = Path().apply {
            moveTo(88f, 330f)
            lineTo(88f, liquidTop)
            var x = 88f
            while (x <= 242f) {
                val y = if (level >= 100) liquidTop else liquidTop + sin(x * 0.06f + wave) * 6f
                lineTo(x, y)
                x += 6f
            }
            lineTo(242f, 330f)
            close()
        }
        drawPath(
            liquid,
            Brush.verticalGradient(listOf(Color(0xFFDDFF3A), Color(0xFF3CF21A), Color(0xFF0EA80E)), startY = liquidTop, endY = 330f),
        )
        // Rising bubbles.
        for (i in 0 until 4) {
            val t = (spark + i * 0.25f) % 1f
            val y = 325f - t * (325f - liquidTop)
            if (y > liquidTop + 6f) drawCircle(Color.White, 4f + i, Offset(110f + i * 36f, y), alpha = 0.35f * (1f - t))
        }
    }
    drawRoundRect(Color.White, Offset(102f, 104f), Size(16f, 200f), CornerRadius(8f), alpha = 0.26f)
    drawRoundRect(Color.White, Offset(218f, 110f), Size(8f, 190f), CornerRadius(4f), alpha = 0.12f)
    drawPath(body, Color(0xAAB8FFB0), style = Stroke(4f))
    drawRoundRect(Metal, Offset(132f, 38f), Size(66f, 26f), CornerRadius(8f))
    for (top in listOf(60f, 316f)) {
        drawRoundRect(Metal, Offset(80f, top), Size(170f, 42f), CornerRadius(14f))
        drawLine(Color.Black, Offset(90f, top + 14f), Offset(240f, top + 14f), 3f, alpha = 0.35f)
        drawLine(Color.Black, Offset(90f, top + 28f), Offset(240f, top + 28f), 3f, alpha = 0.35f)
    }
    val bolt = polygon(182f, 122f, 128f, 220f, 162f, 220f, 146f, 300f, 206f, 192f, 170f, 192f, 194f, 122f)
    glowPath(bolt, Brush.linearGradient(listOf(Color(0xFF7CFF4A), Color(0xFF7CFF4A))), 4f, glow)
    drawPath(bolt, Color.White, alpha = 0.85f + 0.15f * pulse)

    // Blue lightning bolt on the right end.
    val bigBolt = polygon(965f, 5f, 885f, 140f, 928f, 140f, 878f, 262f, 995f, 110f, 948f, 110f, 992f, 5f)
    val boltBrush = Brush.verticalGradient(listOf(Color(0xFFCFF6FF), Color(0xFF2EA8FF), Color(0xFF1450FF)), startY = 5f, endY = 262f)
    glowPath(bigBolt, boltBrush, 4f, glow)
    drawPath(bigBolt, boltBrush)

    // Twinkling sparks.
    val sparks = listOf(100f to 140f, 300f to 70f, 60f to 300f, 520f to 360f, 860f to 360f, 720f to 60f)
    sparks.forEachIndexed { i, (x, y) ->
        val a = (sin((spark + i / 6f) * 2f * PI.toFloat()) + 1f) / 2f
        drawCircle(if (i % 2 == 0) Color(0xFF7CFF4A) else Color(0xFF4FB8FF), 3.5f, Offset(x, y), alpha = a)
    }

    // Percentage in chrome digits with a dark blue outline and blue glow.
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val number = level.toString()
        var big = 182f
        var small = 112f
        fun widths(): Pair<Float, Float> {
            text.all.forEach { it.textSize = big }
            val wn = text.fill.measureText(number)
            text.all.forEach { it.textSize = small }
            return wn to text.fill.measureText("%")
        }
        var (wn, wp) = widths()
        val room = 610f
        if (wn + wp + 10f > room) {
            val f = room / (wn + wp + 10f)
            big *= f; small *= f
            val again = widths(); wn = again.first; wp = again.second
        }
        val startX = 268f + (room - (wn + wp + 10f)) / 2f
        val baseline = 210f + big * 0.36f
        fun run(value: String, x: Float, textSize: Float) {
            text.all.forEach { it.textSize = textSize }
            text.glow.strokeWidth = textSize * 0.15f
            text.glow.alpha = (70 + 60 * pulse).toInt()
            native.drawText(value, x, baseline, text.glow)
            text.edge.strokeWidth = textSize * 0.09f
            native.drawText(value, x, baseline, text.edge)
            text.rim.strokeWidth = textSize * 0.045f
            native.drawText(value, x, baseline, text.rim)
            text.fill.shader = android.graphics.LinearGradient(
                0f, baseline - textSize * 0.75f, 0f, baseline,
                intArrayOf(0xFFFFFFFF.toInt(), 0xFFE6EEFF.toInt(), 0xFF98B1EE.toInt()), null,
                android.graphics.Shader.TileMode.CLAMP,
            )
            native.drawText(value, x, baseline, text.fill)
        }
        run(number, startX, big)
        run("%", startX + wn + 10f, small)
    }
}

/* ------------------------------------- picker dialog ------------------------------------------ */

private val thumbCache = HashMap<String, ImageBitmap>()

private suspend fun chargeThumb(context: Context, raw: String): ImageBitmap? = withContext(Dispatchers.IO) {
    synchronized(thumbCache) { thumbCache[raw] }?.let { return@withContext it }
    val id = context.resources.getIdentifier(raw, "raw", context.packageName)
    if (id == 0) return@withContext null
    val retriever = MediaMetadataRetriever()
    try {
        context.resources.openRawResourceFd(id).use { retriever.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
        val frame = retriever.getFrameAtTime(1_500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        if (frame == null) null else {
            val w = 180
            val h = (frame.height * w / frame.width.toFloat()).toInt().coerceAtLeast(1)
            val small = Bitmap.createScaledBitmap(frame, w, h, true)
            if (small !== frame) frame.recycle()
            small.asImageBitmap().also { synchronized(thumbCache) { thumbCache[raw] = it } }
        }
    } catch (_: Exception) {
        null
    } finally {
        try { retriever.release() } catch (_: Exception) { }
    }
}

private val PickGreen = Color(0xFF39FF14)
private val PickBlue = Color(0xFF2EA8FF)

@Composable
private fun ChargeTile(index: Int, selected: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val anim = CHARGE_ANIMATIONS.getOrNull(index - 1)
    val thumb by produceState<ImageBitmap?>(null, anim) { value = anim?.let { chargeThumb(context, it.raw) } }
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.clip(shape).border(if (selected) 2.dp else 1.dp, if (selected) PickGreen else Color.White.copy(alpha = 0.18f), shape)
            .clickable(onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.56f).clip(RoundedCornerShape(9.dp)).background(Color(0xFF151B2E)),
            contentAlignment = Alignment.Center,
        ) {
            val picture = thumb
            if (picture != null) Image(bitmap = picture, contentDescription = anim?.title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(if (anim == null) "OFF" else "⚡", color = Color.White.copy(alpha = 0.7f), fontWeight = FontWeight.Bold)
        }
        Text(
            anim?.title ?: "Off", color = if (selected) PickGreen else Color.White, fontSize = 11.sp, maxLines = 1,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Choose the charging animation; Preview plays it full screen for a few seconds without a charger. */
@Composable
internal fun ChargingAnimationDialog(
    choice: Int,
    level: Int,
    seconds: Int,
    onSeconds: (Int) -> Unit,
    onPick: (Int) -> Unit,
    onPreview: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0A0F1F),
        title = { Text("Charging animation", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Plays full screen, without the zipper, when you plug in the charger (even inside other apps) and when you press the power button while charging. Shows your real battery level.",
                    color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp,
                )
                ChargingBadge(level, Modifier.fillMaxWidth().aspectRatio(BADGE_RATIO))
                Text("Stays on screen (tap it to close sooner)", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CHARGE_TIMES.forEach { t ->
                        val on = t == seconds
                        Text(
                            if (t == 0) "Until tapped" else "$t sec",
                            color = if (on) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp))
                                .background(if (on) PickGreen else Color.White.copy(alpha = 0.12f))
                                .clickable { onSeconds(t) }.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.heightIn(max = 420.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(CHARGE_ANIMATIONS.size + 1) { i -> ChargeTile(i, selected = i == choice) { onPick(i) } }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("DONE", color = PickBlue, fontWeight = FontWeight.Bold) } },
        dismissButton = {
            TextButton(onPreview, enabled = choice > 0) {
                Text("PREVIEW", color = if (choice > 0) PickGreen else Color.Gray, fontWeight = FontWeight.Bold)
            }
        },
    )
}

