package app.zipper.lock

import android.app.Activity
import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.min

private const val UNLOCK_THRESHOLD = 0.8f

/** "res:name" -> bundled drawable, otherwise a web URL. */
 fun skinModel(context: Context, src: String): Any {
    if (src.startsWith("res:")) return context.resources.getIdentifier(src.removePrefix("res:"), "drawable", context.packageName)
    val name = "web_" + src.substringAfterLast('/').substringBeforeLast('.').lowercase().replace('-', '_')
    val id = context.resources.getIdentifier(name, "drawable", context.packageName)
    return if (id != 0) id else src
}



private suspend fun loadBitmap(context: Context, loader: ImageLoader, src: String): ImageBitmap? {
    val req = ImageRequest.Builder(context).data(skinModel(context, src)).allowHardware(false).build()
    val r = loader.execute(req) as? SuccessResult ?: return null
    return (r.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
}

private data class Hardware(val cover: ImageBitmap?, val tooth: ImageBitmap?, val pull: ImageBitmap?)

@Composable
fun ZipperScreen(onUnlocked: () -> Unit = {}) {
    val context = LocalContext.current
    val activity = context as? Activity
    val vibrator = remember { context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }
    val scope = rememberCoroutineScope()
    val access = remember { SkinAccess(context) }
    val loader = remember { ImageLoader(context) }
    val density = LocalDensity.current

    var skin by remember { mutableStateOf(PHOTO_SKINS.firstOrNull { it.id == access.selected && access.isUnlocked(PHOTO_SKINS.indexOf(it), it.id) } ?: PHOTO_SKINS[0]) }
    var hw by remember { mutableStateOf(Hardware(null, null, null)) }
    LaunchedEffect(skin.id) {
        hw = Hardware(null, null, null)
        hw = Hardware(loadBitmap(context, loader, skin.cover), loadBitmap(context, loader, skin.tooth), loadBitmap(context, loader, skin.pull))
    }

    val progress = remember { Animatable(0f) }
    val swing = remember { Animatable(0f) }
    var dragging by remember { mutableStateOf(false) }
    var showPack by remember { mutableStateOf(false) }
    var pendingUnlock by remember { mutableStateOf<PhotoSkin?>(null) }
    var accessTick by remember { mutableIntStateOf(0) }
    var lastTooth by remember { mutableIntStateOf(0) }

    fun tick() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) vibrator?.vibrate(VibrationEffect.createOneShot(6, 60))
        else @Suppress("DEPRECATION") vibrator?.vibrate(6)
    }

    // Idle bounce hint
    val bounce = remember { Animatable(0f) }
    LaunchedEffect(dragging, progress.value == 0f) {
        while (!dragging && progress.value == 0f) {
            bounce.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 120f)); bounce.animateTo(0f, spring(stiffness = 120f))
            kotlinx.coroutines.delay(1600)
        }
    }

    val now = remember { Date() }
    val time = remember { SimpleDateFormat("HH:mm", Locale.getDefault()).format(now) }
    val date = remember { SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(now) }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1020), Color(0xFF1B1035), Color.Black))) ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            val top = with(density) { 46.dp.toPx() }
            val range = h - top - with(density) { 150.dp.toPx() }
            val pullH = with(density) { 140.dp.toPx() }
            val toothW = with(density) { 30.dp.toPx() }

            Canvas(
                Modifier.fillMaxSize().pointerInput(range) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val pullY = top + progress.value * range
                        if (abs(down.position.x - w / 2) > pullH * 0.6f || down.position.y < pullY - pullH * 0.3f || down.position.y > pullY + pullH * 1.2f) return@awaitEachGesture
                        dragging = true; tick()
                        val grab = down.position.y - pullY
                        var lastY = down.position.y
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            c.consume()
                            val p = ((c.position.y - grab - top) / range).coerceIn(0f, 1f)
                            val vel = c.position.y - lastY; lastY = c.position.y
                            scope.launch { progress.snapTo(p); swing.animateTo((-vel * 0.9f).coerceIn(-25f, 25f), spring(stiffness = 400f)) }
                            val t = (p * 60).toInt(); if (t != lastTooth) { lastTooth = t; tick() }
                        }
                        dragging = false
                        scope.launch { swing.animateTo(0f, spring(dampingRatio = 0.25f, stiffness = 60f)) }
                        scope.launch {
                            if (progress.value >= UNLOCK_THRESHOLD) { progress.animateTo(1.15f, spring(dampingRatio = 0.9f)); onUnlocked(); progress.snapTo(0f) }
                            else progress.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 200f))
                        }
                    }
                }
            ) {
                val pullY = top + (progress.value * range) + bounce.value * 18f
                val cx = w / 2
                val openAt = { y: Float -> ((pullY - y) / (h * 0.9f)).coerceIn(0f, 1f).let { it * it.coerceAtMost(1f) } * cx * 1.05f + if (y < pullY) 2f else 0f }

                // Fabric halves split in a V
                hw.cover?.let { img -> drawHalves(img, cx, h, pullY, openAt) }
                    ?: drawRect(Color(0xFF111827))
                // Seam shadow along the track
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(0.55f), Color.Transparent), cx - toothW * 2, cx + toothW * 2), Offset(cx - toothW * 2, pullY), Size(toothW * 4, h - pullY))

                // Teeth
                hw.tooth?.let { t ->
                    val tw = toothW; val th = tw * t.height / t.width; val step = th * 0.5f
                    var y = 0f; var i = 0
                    while (y < h) {
                        val o = openAt(y + th / 2)
                        val left = i % 2 == 0
                        val x = if (left) cx - tw * 0.92f - o else cx - tw * 0.08f + o
                        // cast shadow
                        drawImage(t, IntOffset.Zero, IntSize(t.width, t.height), IntOffset((x + 4).toInt(), (y + 6).toInt()), IntSize(tw.toInt(), th.toInt()), alpha = 0.5f, colorFilter = ColorFilter.tint(Color.Black))
                        if (left) drawImage(t, IntOffset.Zero, IntSize(t.width, t.height), IntOffset(x.toInt(), y.toInt()), IntSize(tw.toInt(), th.toInt()))
                        else scale(-1f, 1f, Offset(x + tw / 2, y + th / 2)) { drawImage(t, IntOffset.Zero, IntSize(t.width, t.height), IntOffset(x.toInt(), y.toInt()), IntSize(tw.toInt(), th.toInt())) }
                        y += step; i++
                    }
                }

                // Puller with pendulum swing
                hw.pull?.let { p ->
                    val ph = pullH; val pw = ph * p.width / p.height
                    rotate(swing.value, Offset(cx, pullY)) {
                        drawImage(p, IntOffset.Zero, IntSize(p.width, p.height), IntOffset((cx - pw / 2 + 10).toInt(), (pullY - ph * 0.15f + 16).toInt()), IntSize(pw.toInt(), ph.toInt()), alpha = 0.55f, colorFilter = ColorFilter.tint(Color.Black))
                        drawImage(p, IntOffset.Zero, IntSize(p.width, p.height), IntOffset((cx - pw / 2).toInt(), (pullY - ph * 0.15f).toInt()), IntSize(pw.toInt(), ph.toInt()))
                    }
                }
            }
        }

        // Clock
        Column(Modifier.fillMaxWidth().padding(top = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(time, fontSize = 68.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(date, fontSize = 15.sp, color = Color.White.copy(alpha = 0.85f))
        }
        if (progress.value == 0f && !dragging) {
            Text("Drag down to unzip", color = Color.White, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.Center).offset(y = 80.dp).background(Color.Black.copy(0.4f), RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 6.dp))
        }

        // Skin pack button
        Text("🎨 Skins", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = 120.dp)
                .background(Color.Black.copy(0.5f), RoundedCornerShape(20.dp)).clickable { showPack = true }.padding(horizontal = 14.dp, vertical = 8.dp))

        if (showPack) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(0.6f)).clickable { showPack = false }) {
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.78f)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Color(0xFF101018)).clickable(enabled = false) {}.padding(14.dp)) {
                    Text("Skin Pack", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("First skin free · watch an ad to unlock others for 24 hours", color = Color.White.copy(0.6f), fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    key(accessTick) {
                        LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            PHOTO_SKINS.forEachIndexed { index, s ->
                                if (index > 0 && index % 4 == 0) item(span = { GridItemSpan(maxLineSpan) }) { NativeAdCard() }
                                item(key = s.id) {
                                    val unlocked = access.isUnlocked(index, s.id)
                                    Box(Modifier.aspectRatio(0.62f).clip(RoundedCornerShape(14.dp))
                                        .border(if (s.id == skin.id) 3.dp else 1.dp, if (s.id == skin.id) Color.White else Color.White.copy(0.2f), RoundedCornerShape(14.dp))
                                        .clickable { if (unlocked) { skin = s; access.selected = s.id; showPack = false } else pendingUnlock = s }) {
                                        AsyncImage(skinModel(context, s.preview), s.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                        val label = when { index < FREE_SKIN_COUNT -> "Free"; unlocked -> "${access.remainingMs(s.id) / 3_600_000}h left"; else -> "🔒 Watch Ad" }
                                        Text("${s.name}\n$label", color = Color.White, fontSize = 10.sp,
                                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(0.6f)).padding(4.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        pendingUnlock?.let { s ->
            AlertDialog(onDismissRequest = { pendingUnlock = null },
                title = { Text("Unlock ${s.name}") },
                text = { Text("Watch an ad to unlock this skin for 24 hours.") },
                confirmButton = { TextButton({
                    pendingUnlock = null
                    if (activity != null) showRewardedAd(activity, onReward = {
                        access.grant(s.id); skin = s; access.selected = s.id; accessTick++; showPack = false
                        Toast.makeText(context, "${s.name} unlocked for 24 hours", Toast.LENGTH_SHORT).show()
                    }, onFail = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() })
                }) { Text("Watch Ad to Unlock for 24 Hours") } },
                dismissButton = { TextButton({ pendingUnlock = null }) { Text("Cancel") } })
        }
    }
}

/** Draws the fabric as two halves that part in a V above the slider. */
private fun DrawScope.drawHalves(img: ImageBitmap, cx: Float, h: Float, pullY: Float, openAt: (Float) -> Float) {
    val w = size.width
    val sc = maxOf(w / img.width, h / img.height)
    val dw = img.width * sc; val dh = img.height * sc
    val ox = (w - dw) / 2; val oy = (h - dh) / 2
    val steps = 24
    for (side in 0..1) {
        val path = Path().apply {
            val edge = if (side == 0) 0f else w
            moveTo(edge, 0f)
            for (k in 0..steps) { val y = pullY * k / steps; lineTo(if (side == 0) cx - openAt(y) else cx + openAt(y), y) }
            lineTo(cx, h); lineTo(edge, h); close()
        }
        clipPath(path) {
            val shift = if (side == 0) -openAt(0f) * 0.25f else openAt(0f) * 0.25f
            translate(shift) { drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset(ox.toInt(), oy.toInt()), IntSize(dw.toInt(), dh.toInt())) }
        }
    }
}
