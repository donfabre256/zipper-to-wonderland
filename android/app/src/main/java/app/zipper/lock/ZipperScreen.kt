package app.zipper.lock

import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.layout.size

import androidx.compose.foundation.verticalScroll

import android.annotation.SuppressLint
import android.app.Activity
import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.format.DateFormat
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.pow

/** Keeps buttons and text off Samsung curved edges and rounded corners; wallpaper still fills them. */
private val EDGE_SAFE = 28.dp

private const val UNLOCK_THRESHOLD = 0.8f

/** Bundled resource names mirror the original asset names; remote URLs remain only as fallback metadata. */
fun skinModel(context: Context, src: String): Any {
    if (src.startsWith("res:")) return context.resources.getIdentifier(src.removePrefix("res:"), "drawable", context.packageName)
    if (!src.startsWith("https://")) return src
    val name = "web_" + src.substringAfterLast('/').substringBeforeLast('.').lowercase().replace('-', '_')
    val id = context.resources.getIdentifier(name, "drawable", context.packageName)
    return if (id != 0) id else src
}

@Composable
fun ZipperScreen(
    resetKey: Int = 0,
    mode: LockMode = LockMode.WAKE_TO_ZIPPER,
    onUnlocked: () -> Unit = {},
    onAuthenticate: (onResult: (Boolean) -> Unit) -> Unit = { it(true) },
    onModeChange: (LockMode) -> Unit = {},
    premium: Boolean = false,
    onOpenAccount: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val vibrator = remember { context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }
    val scope = rememberCoroutineScope()
    val access = remember { SkinAccess(context) }
    // Premium loads a moment after launch. Until it does, trust the last confirmed status so
    // a Premium user's chosen skin (custom ones included) is never swapped for the free skin.
    if (premium) access.rememberPremium()
    access.premium = premium || access.recentlyPremium()
    var hideText by remember { mutableStateOf(access.hideText) }
    val customStore = remember { CustomSkinStore(context.applicationContext) }
    var customPhoto by remember { mutableStateOf(customStore.skin(false)) }
    var customVideo by remember { mutableStateOf(customStore.skin(true)) }
    var importing by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    // Follows the current window, so it also reacts to foldables, split screen and rotation.
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    val wideWindow = configuration.screenWidthDp >= 600
    val buttonBottom = if (landscape) 28.dp else 120.dp

    // Always reopen on the skin the user last chose. Premium status loads a moment later,
    // so the skin is never dropped just because the subscription check hasn't finished yet.
    var skin by remember {
        mutableStateOf(customStore.catalog().firstOrNull { it.id == access.selected } ?: PHOTO_SKINS[0])
    }
    // Charging animation: while the charger is in, a video plays inside the zipper with the real battery %.
    val battery = rememberBattery()
    var chargeChoice by remember { mutableIntStateOf(ChargeSettings.choice(context)) }
    var showChargePicker by remember { mutableStateOf(false) }
    var chargePreviewUntil by remember { mutableLongStateOf(0L) }
    LaunchedEffect(chargePreviewUntil) {
        if (chargePreviewUntil != 0L) {
            kotlinx.coroutines.delay((chargePreviewUntil - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            chargePreviewUntil = 0L
        }
    }
    val chargeVideo = remember(chargeChoice) { ChargeSettings.video(context, chargeChoice) }
    var testing by remember { mutableStateOf(false) }
    val charging = chargeVideo != null && !testing && (battery.charging || chargePreviewUntil != 0L)
    // Same teeth and puller as the chosen skin; only the fabric shows the charging video.
    val shownSkin = if (charging) skin.copy(video = chargeVideo) else skin
    var hw by remember { mutableStateOf<SkinHardware?>(null) }
    var videoFrame by remember(skin.cover) { mutableStateOf(false) }
    LaunchedEffect(skin.cover) {
        // Keep the previous complete skin visible until the next bundled skin is decoded.
        SkinImageCache.get(context, skin)?.let { hw = it }
    }

    val progress = remember { Animatable(0f) }
    val swing = remember { Animatable(0f) }
    var dragging by remember { mutableStateOf(false) }
    // Finger position while dragging; pointer scopes cannot call Animatable suspend functions.
    var dragP by remember { mutableFloatStateOf(0f) }
    var dragSwing by remember { mutableFloatStateOf(0f) }
    val shownP = if (dragging) dragP else progress.value
    val shownSwing = if (dragging) dragSwing else swing.value
    var showPack by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showDevOptions by remember { mutableStateOf(false) }
    val secretTaps = remember { SecretTapCounter() }
    // 3D effects: phone tilt (only while the zipper is on screen) and how far the puller is "lifted".
    val tilt = rememberTilt(active = !showPack && !showSettings && progress.value < 1f)
    val lift by androidx.compose.animation.core.animateFloatAsState(
        if (dragging) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 400f)
    )
    var showWallpaper by remember { mutableStateOf(false) }
    // Skin picked with "Wallpaper only": goes to the wallpaper, the zipper keeps its own skin.
    var wallpaperSkin by remember { mutableStateOf<PhotoSkin?>(null) }
    LaunchedEffect(showWallpaper) { if (!showWallpaper) wallpaperSkin = null }
    var showPrivacy by remember { mutableStateOf(false) }
    var settingWallpaper by remember { mutableStateOf(false) }
    var usage by remember { mutableStateOf(SkinUsage.get(context)) }
    var verified by remember { mutableStateOf(false) }
    var loadingRewardedAd by remember { mutableStateOf(false) }
    var pendingUnlock by remember { mutableStateOf<PhotoSkin?>(null) }
    // Locked skin being tried out on the real zipper before watching the ad (nothing is saved).
    var testSkin by remember { mutableStateOf<PhotoSkin?>(null) }
    SideEffect { testing = testSkin != null }
    var accessTick by remember { mutableIntStateOf(0) }
    // Skin waiting for the "Use it on: zipper / wallpaper / both" choice.
    var applyChoice by remember { mutableStateOf<PhotoSkin?>(null) }
    fun startTest(selected: PhotoSkin) {
        pendingUnlock = null
        showPack = false
        testSkin = selected
        skin = selected
        scope.launch { progress.snapTo(0f); swing.snapTo(0f) }
    }

    /** Ends the try-out: back to the user's own skin, and offer the ad again for the tested one. */
    fun endTest(offerUnlock: Boolean = true) {
        val tested = testSkin ?: return
        testSkin = null
        skin = customStore.catalog().firstOrNull { it.id == access.selected }
            ?.takeIf { access.isUnlocked(skinAccessIndex(it), it.id) } ?: PHOTO_SKINS.first()
        scope.launch { progress.snapTo(0f); swing.snapTo(0f) }
        if (offerUnlock) pendingUnlock = tested
    }

    // Phone Back button / back gesture: close whatever is open, one step at a time.
    // With nothing open, Back falls through to MainActivity (sends the lock to the background).
    BackHandler(enabled = testSkin != null || applyChoice != null || pendingUnlock != null || showPrivacy || showWallpaper || showSettings || showPack) {
        when {
            testSkin != null -> endTest()
            applyChoice != null -> applyChoice = null
            pendingUnlock != null -> pendingUnlock = null
            showPrivacy -> showPrivacy = false
            showWallpaper -> showWallpaper = false
            showSettings -> showSettings = false
            else -> showPack = false
        }
    }
    var lastTooth by remember { mutableIntStateOf(0) }
    var lastHapticAt by remember { mutableLongStateOf(0L) }

    fun chooseSkin(selected: PhotoSkin) {
        if (access.isUnlocked(skinAccessIndex(selected), selected.id)) {
            // Ask where to use it: zipper only, wallpaper only, or both.
            showPack = false
            applyChoice = selected
        } else pendingUnlock = selected
    }

    fun importMedia(uris: List<android.net.Uri>, video: Boolean) {
        if (uris.isEmpty() || importing) return
        if (video && uris.size > MAX_LOOP_VIDEOS) {
            Toast.makeText(context, "Using the first $MAX_LOOP_VIDEOS videos.", Toast.LENGTH_SHORT).show()
        }
        importing = true
        scope.launch {
            try {
                val saved = customStore.savePickedMedia(uris, video)
                if (video) customVideo = saved else customPhoto = saved
                chooseSkin(saved)
            } catch (_: Exception) {
                Toast.makeText(context, "Could not save this ${if (video) "video" else "photo"}. Try another file or check free space.", Toast.LENGTH_LONG).show()
            } finally { importing = false }
        }
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { importMedia(listOfNotNull(it), false) }
    // Pick 1 to 5 videos; they play one after another in a loop inside the zipper.
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { importMedia(it, true) }

    // Power button / new lock cycle: always come back to the closed zipper, never to a menu
    // that was left open (skin pack, settings, wallpaper or unlock dialogs).
    LaunchedEffect(resetKey) {
        showPack = false
        showSettings = false
        showPrivacy = false
        if (!settingWallpaper) showWallpaper = false
        pendingUnlock = null
        showChargePicker = false
        chargePreviewUntil = 0L
        endTest(offerUnlock = false)
    }

    // Only a genuinely new lock cycle or mode change closes the zipper. Unlock handover leaves it open.
    LaunchedEffect(resetKey, mode) {
        dragging = false
        dragP = 0f
        dragSwing = 0f
        lastTooth = 0
        verified = false
        progress.snapTo(0f)
        swing.snapTo(0f)
    }

    fun tick(force: Boolean = false) {
        val now = SystemClockCompat.elapsedRealtime()
        if (!force && now - lastHapticAt < 32L) return
        lastHapticAt = now
        ZipSound.tick()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) vibrator?.vibrate(VibrationEffect.createOneShot(6, 60))
        else @Suppress("DEPRECATION") vibrator?.vibrate(6)
    }

    val bounce = remember { Animatable(0f) }
    LaunchedEffect(dragging, progress.value == 0f) {
        while (!dragging && progress.value == 0f) {
            bounce.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 120f))
            bounce.animateTo(0f, spring(stiffness = 120f))
            kotlinx.coroutines.delay(1600)
        }
    }

    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            kotlinx.coroutines.delay(1000L)
        }
    }
    val time = remember(now) {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        SimpleDateFormat(pattern, Locale.getDefault()).format(now)
    }
    val date = remember(now) { SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(now) }
    LaunchedEffect(now.time, resetKey, premium) {
        if (testSkin != null) return@LaunchedEffect
        // Show the free skin only while the chosen one is really locked, but keep the choice saved
        // so it comes back as soon as Premium loads or the skin is unlocked again.
        val chosen = customStore.catalog().firstOrNull { it.id == access.selected } ?: PHOTO_SKINS.first()
        skin = if (access.isUnlocked(skinAccessIndex(chosen), chosen.id, now.time)) chosen else PHOTO_SKINS.first()
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (mode != LockMode.ALWAYS_ON) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1020), Color(0xFF1B1035), Color.Black))))
        }
        WallpaperBackdrop()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            // Landscape (tablets, unfolded foldables, phones on their side): the zipper still runs
            // top to bottom, but the puller and teeth shrink so a short screen still has room to drag.
            val wide = w > h
            val top = with(density) { (if (wide) 20.dp else 46.dp).toPx() }
            val basePull = with(density) { (if (skin.classic) 150.dp else 210.dp).toPx() }
            val pullH = if (wide) minOf(basePull, h * 0.26f) else basePull
            val sizeRatio = pullH / basePull
            val reserve = if (wide) minOf(with(density) { 150.dp.toPx() }, h * 0.22f) else with(density) { 150.dp.toPx() }
            val range = (h - top - reserve).coerceAtLeast(1f)
            val toothW = with(density) { (if (skin.classic) 22.dp else 50.dp).toPx() } * sizeRatio.coerceAtLeast(0.6f)

            shownSkin.video?.let { source ->
                key(source) {
                    VideoSkinFabric(
                        source = source,
                        progress = shownP,
                        pullY = top + shownP * range + bounce.value * 18f,
                        active = !showPack && !showSettings && shownP < 1f,
                        modifier = Modifier.fillMaxSize(),
                        onFrame = { videoFrame = it },
                        onError = { Toast.makeText(context, "This video cannot play; showing its photo preview.", Toast.LENGTH_LONG).show() },
                    )
                }
            }

            Canvas(
                Modifier.fillMaxSize().pointerInput(range, w, top, pullH) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (mode == LockMode.VERIFY_BEFORE_UNZIP && !verified && testSkin == null) {
                            down.consume()
                            onAuthenticate { verified = it }
                            return@awaitEachGesture
                        }
                        val pullY = top + progress.value * range
                        if (abs(down.position.x - w / 2) > pullH * 0.7f ||
                            down.position.y < pullY - pullH * 0.3f ||
                            down.position.y > pullY + pullH * 1.2f
                        ) return@awaitEachGesture

                        down.consume()
                        dragP = progress.value
                        dragSwing = 0f
                        dragging = true
                        scope.launch { bounce.snapTo(0f) }
                        tick(force = true)
                        val grab = down.position.y - pullY
                        var lastY = down.position.y
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            val p = ((change.position.y - grab - top) / range).coerceIn(0f, 1f)
                            val velocity = change.position.y - lastY
                            lastY = change.position.y
                            // Direct updates in the gesture coroutine keep the slider under the finger.
                            dragP = p
                            dragSwing = (-velocity * 0.75f).coerceIn(-22f, 22f)
                            val tooth = (p * 60).toInt()
                            if (tooth != lastTooth) {
                                lastTooth = tooth
                                if (tooth % 2 == 0) tick()
                            }
                        }
                        val releasedAt = dragP
                        val releasedSwing = dragSwing
                        scope.launch {
                            swing.snapTo(releasedSwing)
                            swing.animateTo(0f, spring(dampingRatio = 0.25f, stiffness = 60f))
                        }
                        scope.launch {
                            progress.snapTo(releasedAt)
                            dragging = false
                            if (releasedAt >= UNLOCK_THRESHOLD) {
                                progress.animateTo(1f, tween(170, easing = FastOutSlowInEasing))
                                if (testSkin != null) {
                                    kotlinx.coroutines.delay(900) // let them see it fully open
                                    endTest()
                                } else onUnlocked()
                            } else {
                                progress.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 220f))
                            }
                        }
                    }
                }
            ) {
                val pullY = top + shownP * range + bounce.value * 18f
                val cx = w / 2
                val openAt = { y: Float ->
                    if (y >= pullY) 0f
                    else {
                        val t = ((pullY - y) / pullY.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        cx * (shownP.coerceIn(0f, 1f) * 1.25f) * t.pow(0.85f)
                    }
                }

                hw?.let { current ->
                    // 3D: the zipper floats a few dp above the glass and slides against the wallpaper as you tilt.
                    val unit = density.density
                    val tiltNow = tilt.value
                    val par = Offset(tiltNow.x * unit * 7f, tiltNow.y * unit * 7f)
                    // Shadows sit on the fabric, so they move less than the raised metal.
                    val shadowShift = Offset(-par.x * 0.6f, -par.y * 0.6f)

                    if (shownSkin.video == null || !videoFrame) drawHalves(current.cover, cx, h, pullY, openAt)
                    drawFabricDepth(cx, pullY, openAt, unit, tiltNow)

                    val tooth = current.tooth
                    val tw = toothW
                    val th = (tw * tooth.height / tooth.width).coerceIn(tw * 0.45f, tw)
                    val step = if (skin.classic) with(density) { 12.dp.toPx() } * sizeRatio.coerceAtLeast(0.6f) else th * 0.5f
                    val destination = IntSize(tw.toInt().coerceAtLeast(1), th.toInt().coerceAtLeast(1))
                    fun eachTooth(block: (x: Float, y: Float, angle: Float, left: Boolean) -> Unit) {
                        var y = 0f
                        var index = 0
                        while (y < h) {
                            val opening = openAt(y + th / 2)
                            val left = index % 2 == 0
                            val x = if (left) cx - tw * 0.92f - opening else cx - tw * 0.08f + opening
                            val angle = if (y < pullY) {
                                atan2(openAt(y - 4f) - openAt(y + 4f), 8f) * 180f / Math.PI.toFloat() * if (left) 1f else -1f
                            } else 0f
                            block(x, y, angle, left)
                            y += step
                            index++
                        }
                    }

                    val pull = current.pull
                    val ph = pullH * (1f + lift * 0.05f)
                    val pw = ph * pull.width / pull.height
                    val pullOrigin = IntOffset((cx - pw / 2).toInt(), (pullY - ph * 0.15f).toInt())
                    val pullSize = IntSize(pw.toInt().coerceAtLeast(1), ph.toInt().coerceAtLeast(1))

                    translate(par.x, par.y) {
                        drawTrack(cx, h, pullY, toothW, openAt, tapeColor(skin.id))
                        // Pass 1: shadows, outside the shine layer so they stay dark.
                        eachTooth { x, y, angle, _ ->
                            rotate(angle, Offset(x + tw / 2, y + th / 2)) {
                                drawImage(
                                    current.toothShadow, IntOffset.Zero,
                                    IntSize(current.toothShadow.width, current.toothShadow.height),
                                    IntOffset((x + 3f + shadowShift.x).toInt(), (y + 4f + shadowShift.y).toInt()), destination,
                                    alpha = 0.42f, filterQuality = FilterQuality.High
                                )
                            }
                        }
                        // The puller's shadow drops further and softens when you grab it, as if lifted toward you.
                        rotate(shownSwing, Offset(cx, pullY)) {
                            drawImage(
                                current.pullShadow, IntOffset.Zero,
                                IntSize(current.pullShadow.width, current.pullShadow.height),
                                IntOffset(
                                    (pullOrigin.x + 8 + lift * unit * 10f + shadowShift.x).toInt(),
                                    (pullOrigin.y + 11 + lift * unit * 14f + shadowShift.y).toInt()
                                ),
                                pullSize, alpha = 0.5f - lift * 0.14f, filterQuality = FilterQuality.High
                            )
                        }
                        // Pass 2: metal teeth and slider with a moving shine.
                        withMetalShine(tiltNow) {
                            eachTooth { x, y, angle, left ->
                                rotate(angle, Offset(x + tw / 2, y + th / 2)) {
                                    val drawTooth = {
                                        drawImage(
                                            tooth, IntOffset.Zero, IntSize(tooth.width, tooth.height),
                                            IntOffset(x.toInt(), y.toInt()), destination,
                                            filterQuality = FilterQuality.High
                                        )
                                    }
                                    if (left) drawTooth()
                                    else scale(-1f, 1f, Offset(x + tw / 2, y + th / 2)) { drawTooth() }
                                }
                            }
                            rotate(shownSwing, Offset(cx, pullY)) {
                                drawImage(
                                    pull, IntOffset.Zero, IntSize(pull.width, pull.height),
                                    pullOrigin, pullSize, filterQuality = FilterQuality.High
                                )
                            }
                        }
                    }
                } ?: drawRect(Color(0xFF111827))
            }

            // Neon battery badge with the real level; fades away as soon as you start unzipping.
            if (charging) {
                val badgeAlpha = (1f - shownP * 4f).coerceIn(0f, 1f)
                if (badgeAlpha > 0f) ChargingBadge(
                    battery.level,
                    (if (wide) Modifier.align(Alignment.CenterEnd).padding(end = 20.dp).fillMaxWidth(0.38f)
                    else Modifier.align(Alignment.Center).widthIn(max = 460.dp).fillMaxWidth(0.9f))
                        .aspectRatio(BADGE_RATIO)
                        .graphicsLayer { alpha = badgeAlpha },
                )
            }
        }

        // In landscape the clock moves to the left so it never sits on top of the zipper.
        if (!hideText) {
            if (landscape) Column(
                Modifier.align(Alignment.TopStart).displayCutoutPadding().padding(start = EDGE_SAFE, top = 24.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(time, fontSize = 54.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(date, fontSize = 14.sp, color = Color.White.copy(alpha = 0.85f))
            } else Column(Modifier.fillMaxWidth().displayCutoutPadding().padding(top = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(time, fontSize = 68.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(date, fontSize = 15.sp, color = Color.White.copy(alpha = 0.85f))
            }
        }
        Text(
            if (hideText) "⚙" else "⚙ Settings", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.TopEnd).displayCutoutPadding().padding(top = 18.dp, end = EDGE_SAFE)
                .background(Color.Black.copy(0.5f), RoundedCornerShape(20.dp)).clickable { showSettings = true }
                .padding(horizontal = 12.dp, vertical = 7.dp)
        )

        if (!hideText && progress.value == 0f && !dragging) {
            val hint = when {
                testSkin != null -> "Testing — drag down to try it"
                mode == LockMode.VERIFY_BEFORE_UNZIP && verified -> "Verified — drag down to unzip"
                mode == LockMode.VERIFY_BEFORE_UNZIP -> "Touch zipper for fingerprint or PIN"
                else -> "Drag down to unzip"
            }
            Text(
                hint, color = Color.White, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.Center).offset(y = if (landscape) 48.dp else 80.dp)
                    .background(Color.Black.copy(0.4f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        if (!hideText) Text(
            "Open phone", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().displayCutoutPadding().padding(start = EDGE_SAFE, bottom = buttonBottom)
                .background(Color.Black.copy(0.5f), RoundedCornerShape(20.dp)).clickable { if (testSkin != null) endTest() else onUnlocked() }
                .padding(horizontal = 14.dp, vertical = 8.dp)
        )

        Text(
            if (hideText) "🎨" else "🎨 Skins", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().displayCutoutPadding().padding(end = EDGE_SAFE, bottom = buttonBottom)
                .background(Color.Black.copy(0.5f), RoundedCornerShape(20.dp)).clickable { showPack = true }
                .padding(horizontal = 14.dp, vertical = 8.dp)
        )

        if (showPack) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(0.6f)).clickable { showPack = false }) {
                Column(
                    Modifier.align(Alignment.BottomCenter).widthIn(max = 760.dp).fillMaxWidth()
                        .fillMaxHeight(if (landscape) 0.94f else 0.78f)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Color(0xFF101018))
                        .clickable(enabled = false) {}.padding(14.dp)
                ) {
                    Text("Skin Pack", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(if (premium) "Premium · every skin unlocked" else "First skin free · watch an ad to unlock others for 24 hours", color = Color.White.copy(0.6f), fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (usage.usesWallpaper) Text(
                            "🖼 Set as wallpaper",
                            color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.background(Color(0xFF2A3FD1), RoundedCornerShape(20.dp))
                                .clickable { showWallpaper = true }.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                    // Banner gets its own row under the buttons, so it never covers text or skins.
                    if (!premium) {
                        Spacer(Modifier.height(8.dp))
                        BannerAdSlot()
                    }
                    Spacer(Modifier.height(10.dp))
                    key(accessTick) {
                        LazyVerticalGrid(
                            // 6 columns on wide screens keeps "banner ad after every 6 skins" on full rows.
                            GridCells.Fixed(if (wideWindow) 6 else 3),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            for (videoSection in listOf(false, true)) {
                            item(key = if (videoSection) "title-video" else "title-photo", span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    if (videoSection) "🎬 Video skins" else "🖼 Photo skins",
                                    color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = if (videoSection) 8.dp else 0.dp)
                                )
                            }
                            (if (videoSection) VIDEO_SKINS else PHOTO_SKINS).forEachIndexed { position, itemSkin ->
                                val index = skinAccessIndex(itemSkin)
                                // One banner ad after every 2 full rows (6 skins), so rows are never split.
                                if (!premium && position > 0 && position % 6 == 0) item(
                                    key = "ad-${if (videoSection) "v" else "p"}-$position",
                                    span = { GridItemSpan(maxLineSpan) },
                                ) {
                                    GridBannerAd(
                                        "grid-${if (videoSection) "v" else "p"}-$position",
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                            .border(1.dp, Color.White.copy(0.2f), RoundedCornerShape(14.dp))
                                    )
                                }
                                item(key = itemSkin.id) {
                                    val unlocked = access.isUnlocked(index, itemSkin.id)
                                    Box(
                                        Modifier.aspectRatio(if (landscape) 0.8f else 0.62f).clip(RoundedCornerShape(14.dp))
                                            .border(
                                                if (itemSkin.id == skin.id) 3.dp else 1.dp,
                                                if (itemSkin.id == skin.id) Color.White else Color.White.copy(0.2f),
                                                RoundedCornerShape(14.dp)
                                            )
                                            .clickable {
                                                if (unlocked) {
                                                    showPack = false
                                                    applyChoice = itemSkin
                                                } else pendingUnlock = itemSkin
                                            }
                                    ) {
                                        AsyncImage(
                                            skinModel(context, itemSkin.preview), itemSkin.name,
                                            Modifier.fillMaxSize(), contentScale = ContentScale.Crop
                                        )
                                        val label = when {
                                            index < FREE_SKIN_COUNT -> "Free"
                                            premium -> "Premium"
                                            unlocked -> "${access.remainingMs(itemSkin.id) / 3_600_000}h left"
                                            else -> (access.adsNeeded(itemSkin.id) - access.adsWatched(itemSkin.id)).let { if (it > 1) "🔒 Watch $it Ads" else "🔒 Watch Ad" }
                                        }
                                        Text(
                                            "${itemSkin.name}\n$label", color = Color.White, fontSize = 10.sp,
                                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                                .background(Color.Black.copy(0.6f)).padding(4.dp)
                                        )
                                    }
                                }
                            }
                            if (!videoSection) item(key = "upload-photo") {
                                CustomMediaCard(customPhoto, false, skin.id, access, importing,
                                    onPick = { photoPicker.launch(arrayOf("image/*")) },
                                    onSelect = { customPhoto?.let { chooseSkin(it) } })
                            }
                            if (videoSection) item(key = "upload-video") {
                                CustomMediaCard(customVideo, true, skin.id, access, importing,
                                    onPick = { videoPicker.launch(arrayOf("video/*")) },
                                    onSelect = { customVideo?.let { chooseSkin(it) } })
                            }
                            }
                        }
                    }
                }
            }
        }

        if (showWallpaper) {
            val wpSkin = wallpaperSkin ?: skin
            val isVideo = wpSkin.video != null
            fun applyPhoto(target: WallpaperTarget) {
                if (settingWallpaper) return
                settingWallpaper = true
                val chosen = wpSkin
                scope.launch {
                    val error = setPhotoWallpaper(context, chosen, target)
                    settingWallpaper = false
                    showWallpaper = false
                    Toast.makeText(context, error ?: "Wallpaper set to ${chosen.name}", Toast.LENGTH_LONG).show()
                }
            }
            AlertDialog(
                onDismissRequest = { if (!settingWallpaper) showWallpaper = false },
                title = { Text("Set as wallpaper") },
                text = {
                    Column {
                        Text(
                            if (settingWallpaper) "Setting wallpaper…"
                            else if (isVideo) "Play \"${wpSkin.name}\" as a moving wallpaper. Android will show a preview — tap Set wallpaper there."
                            else "Where should \"${wpSkin.name}\" appear?"
                        )
                        if (isVideo && !settingWallpaper) {
                            TextButton({
                                showWallpaper = false
                                val note = if (activity != null) openVideoWallpaper(activity, wpSkin) else "Could not open wallpaper settings."
                                if (note != null) Toast.makeText(context, note, Toast.LENGTH_LONG).show()
                            }) { Text("🎬 Set moving wallpaper") }
                            TextButton({ applyPhoto(WallpaperTarget.BOTH) }) { Text("🖼 Use a still picture instead") }
                        } else if (!settingWallpaper) {
                            TextButton({ applyPhoto(WallpaperTarget.HOME) }) { Text("Home screen") }
                            TextButton({ applyPhoto(WallpaperTarget.LOCK) }) { Text("Lock screen") }
                            TextButton({ applyPhoto(WallpaperTarget.BOTH) }) { Text("Both") }
                        }
                    }
                },
                confirmButton = { TextButton({ if (!settingWallpaper) showWallpaper = false }) { Text("Cancel") } },
            )
        }

        if (showDevOptions) DevOptionsDialog(onClose = { showDevOptions = false })

        if (showSettings) {
            // Neon gamer settings: black panel, glowing blue and red rows.
            AlertDialog(
                onDismissRequest = { showSettings = false },
                modifier = Modifier.neonGlow(NeonBlue, 28.dp),
                containerColor = NeonPanel,
                titleContentColor = NeonBlue,
                textContentColor = NeonText,
                shape = RoundedCornerShape(28.dp),
                title = {
                    Text(
                        "SETTINGS", fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp, color = NeonBlue,
                        // Tap 7 times in a row: hidden Developer options.
                        modifier = Modifier.clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) { if (secretTaps.tap()) { showSettings = false; showDevOptions = true } },
                    )
                },
                text = {
                    Column(
                        Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        // The chosen skin, photo, video or your own, is saved on the phone and comes
                        // back after the app closes, the phone restarts or the power button is pressed.
                        Row(
                            Modifier.fillMaxWidth().neonCard(NeonBlue)
                                .clickable { showSettings = false; showPack = true }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(44.dp, 72.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, NeonBlue, RoundedCornerShape(8.dp))) {
                                AsyncImage(
                                    skinModel(context, skin.preview), skin.name,
                                    Modifier.fillMaxSize(), contentScale = ContentScale.Crop
                                )
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text("My lock screen skin", fontWeight = FontWeight.SemiBold, color = NeonText)
                                Text(skin.name, fontSize = 13.sp, color = NeonBlue)
                                Text("Saved. Stays on even if the app closes or the phone restarts.", fontSize = 11.sp, color = NeonSub)
                            }
                            Text("Change", fontWeight = FontWeight.Bold, color = NeonBlue)
                        }
                        Row(
                            Modifier.fillMaxWidth().neonCard(NeonRed)
                                .clickable { hideText = !hideText; access.hideText = hideText }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            NeonDot(NeonRed)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text("Hide clock and text", fontWeight = FontWeight.SemiBold, color = NeonText)
                                Text("Show only the skin and the zipper.", fontSize = 12.sp, color = NeonSub)
                            }
                            Switch(
                                checked = hideText, onCheckedChange = { hideText = it; access.hideText = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = NeonBlue, checkedTrackColor = NeonBlue.copy(alpha = 0.35f),
                                    checkedBorderColor = NeonBlue, uncheckedThumbColor = NeonSub,
                                    uncheckedTrackColor = NeonPanel, uncheckedBorderColor = NeonSub,
                                ),
                            )
                        }
                        SettingsLink(
                            "Charging animation",
                            CHARGE_ANIMATIONS.getOrNull(chargeChoice - 1)?.let { "${it.title} · plays in the zipper with your battery %" } ?: "Off",
                            NeonRed,
                        ) { showChargePicker = true }
                        if (usage.usesZipper) Text(
                            "POWER BUTTON & UNZIP", fontWeight = FontWeight.Bold, fontSize = 12.sp,
                            letterSpacing = 2.sp, color = NeonRed, modifier = Modifier.padding(top = 4.dp),
                        )
                        if (usage.usesZipper) LockMode.values().forEachIndexed { i, option ->
                            val (title, description) = when (option) {
                                LockMode.WAKE_TO_ZIPPER -> "Wake to zipper" to
                                    "Power off as usual. Power on shows the zipper; pull down, then confirm your phone lock."
                                LockMode.VERIFY_BEFORE_UNZIP -> "Verify before unzip" to
                                    "Touch the zipper for fingerprint or PIN first, then pull down to open the phone."
                                LockMode.ALWAYS_ON -> "Always-on zipper" to
                                    "The zipper appears as soon as the screen goes off and stays visible. Uses more battery."
                            }
                            val glow = if (i % 2 == 0) NeonBlue else NeonRed
                            Row(
                                Modifier.fillMaxWidth().neonCard(glow, strong = mode == option)
                                    .clickable { onModeChange(option) }.padding(horizontal = 6.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = mode == option, onClick = { onModeChange(option) },
                                    colors = RadioButtonDefaults.colors(selectedColor = glow, unselectedColor = NeonSub),
                                )
                                Column {
                                    Text(title, fontWeight = FontWeight.SemiBold, color = NeonText)
                                    Text(description, fontSize = 12.sp, color = NeonSub)
                                }
                            }
                        }
                        SettingsLink("Keep Zipper Lock running", "Stop the phone from closing the app to save battery.", NeonBlue) {
                            openKeepRunningSettings(context)
                        }
                        SettingsLink("Privacy policy", "What the app stores and why.", NeonRed) {
                            showSettings = false; showPrivacy = true
                        }
                        SettingsLink("Contact support", "Email us. Phone and app details are added for you.", NeonBlue) {
                            emailSupport(context)
                        }
                    }
                },
                confirmButton = {
                    TextButton({ showSettings = false }) { Text("DONE", color = NeonBlue, fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton({ showSettings = false; onOpenAccount() }) {
                        Text(if (premium) "Account · Premium" else "Account & Premium", color = NeonRed, fontWeight = FontWeight.Bold)
                    }
                },
            )
        }

        if (showChargePicker) ChargingAnimationDialog(
            choice = chargeChoice,
            level = battery.level,
            onPick = { chargeChoice = it; ChargeSettings.setChoice(context, it) },
            onPreview = {
                showChargePicker = false
                showSettings = false
                chargePreviewUntil = android.os.SystemClock.elapsedRealtime() + 12_000L
            },
            onDismiss = { showChargePicker = false },
        )

        applyChoice?.let { chosen ->
            fun apply(option: SkinUsage) {
                applyChoice = null
                if (option == SkinUsage.WALLPAPER_ONLY) {
                    // Wallpaper only: the zipper keeps the skin it already has.
                    wallpaperSkin = chosen
                    showWallpaper = true
                    return
                }
                skin = chosen
                access.selected = chosen.id
                usage = option
                SkinUsage.set(context, option)
                if (option.usesWallpaper) { wallpaperSkin = chosen; showWallpaper = true }
            }
            AlertDialog(
                onDismissRequest = { applyChoice = null },
                title = { Text("Use ${chosen.name} on") },
                text = {
                    Column(
                        Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            SkinUsage.ZIPPER_ONLY to "🤐  Zipper lock only",
                            SkinUsage.WALLPAPER_ONLY to "🖼  Wallpaper only",
                            SkinUsage.BOTH to "✨  Zipper and wallpaper",
                        ).forEach { (option, label) ->
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                    .background(if (usage == option) Color(0xFF2A3FD1) else Color(0xFF2A2A38))
                                    .clickable { apply(option) }.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(label, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(option.description, color = Color.White.copy(0.7f), fontSize = 12.sp)
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton({ applyChoice = null }) { Text("Cancel") } },
            )
        }

        if (showPrivacy) {
            AlertDialog(
                onDismissRequest = { showPrivacy = false },
                title = { Text("Privacy policy") },
                text = {
                    Text(PRIVACY_POLICY, fontSize = 13.sp,
                        modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()))
                },
                confirmButton = { TextButton({ showPrivacy = false }) { Text("OK") } },
                dismissButton = { TextButton({ emailSupport(context, "Privacy request") }) { Text("Email us") } },
            )
        }

        if (loadingRewardedAd) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Loading rewarded ad") },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(14.dp))
                        Text("Please wait while an ad loads.")
                    }
                },
                confirmButton = {},
            )
        }

        testSkin?.let { tested ->
            Row(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().displayCutoutPadding().padding(top = 8.dp)
                    .background(Color(0xCC2A3FD1), RoundedCornerShape(20.dp)).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Testing ${tested.name}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                TextButton({ endTest() }) { Text("Done", color = Color.White) }
            }
        }

        pendingUnlock?.let { selected ->
            AlertDialog(
                onDismissRequest = { pendingUnlock = null },
                title = { Text("Unlock ${selected.name}") },
                text = {
                    val left = access.adsNeeded(selected.id) - access.adsWatched(selected.id)
                    Text(if (access.adsNeeded(selected.id) > 1)
                        "This skin needs ${access.adsNeeded(selected.id)} ads. $left left to unlock for 24 hours. Premium removes ads."
                    else "Watch an ad to unlock this skin for 24 hours. Premium unlocks every skin with no ads.")
                },
                confirmButton = {
                    TextButton({
                        pendingUnlock = null
                        if (activity != null) showRewardedAd(activity, onLoading = { loadingRewardedAd = it }, onReward = {
                            if (!access.recordAd(selected.id)) {
                                accessTick++
                                pendingUnlock = selected
                                Toast.makeText(context, "1 more ad to unlock ${selected.name}", Toast.LENGTH_SHORT).show()
                                return@showRewardedAd
                            }
                            accessTick++
                            showPack = false
                            Toast.makeText(context, "${selected.name} unlocked for 24 hours", Toast.LENGTH_SHORT).show()
                            applyChoice = selected
                        }, onFail = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() })
                    }) { Text("Watch Ad") }
                },
                dismissButton = {
                    Row {
                        TextButton({ startTest(selected) }) { Text("Test it") }
                        TextButton({ pendingUnlock = null; onOpenAccount() }) { Text("Go Premium") }
                        TextButton({ pendingUnlock = null }) { Text("Cancel") }
                    }
                }
            )
        }
    }
}

@Composable
private fun CustomMediaCard(
    skin: PhotoSkin?, video: Boolean, selectedId: String, access: SkinAccess, importing: Boolean,
    onPick: () -> Unit, onSelect: () -> Unit,
) {
    val context = LocalContext.current
    Box(
        Modifier.aspectRatio(androidx.compose.ui.platform.LocalConfiguration.current.let { if (it.screenWidthDp > it.screenHeightDp) 0.8f else 0.62f })
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(if (skin?.id == selectedId) 3.dp else 1.dp,
                MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .clickable(enabled = skin != null && !importing, onClick = onSelect)
    ) {
        if (skin != null) AsyncImage(skinModel(context, skin.preview), skin.name,
            Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(if (video) "▶" else "＋", fontSize = 32.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.Center))
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (skin != null) Text(
                if (access.premium) "Premium" else if (access.isUnlocked(skinAccessIndex(skin), skin.id)) "${access.remainingMs(skin.id) / 3_600_000}h left" else "🔒 Watch ${access.adsNeeded(skin.id) - access.adsWatched(skin.id)} ads",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface)
            TextButton(onClick = onPick, enabled = !importing) {
                Text(if (importing) "Saving…" else if (video) {
                    if (skin == null) "Pick up to 5 videos" else "Change videos"
                } else if (skin == null) "Upload photo" else "Change photo", fontSize = 11.sp)
            }
        }
    }
}

@Composable
@SuppressLint("MissingPermission") // Older Android may permit wallpaper reads; failures use the public built-in fallback.
private fun WallpaperBackdrop() {
    val context = LocalContext.current
    val wallpaper = remember {
        val manager = WallpaperManager.getInstance(context)
        // Android 13+ restricts personal wallpaper reads. Never request broad file access for a background.
        val personal = if (Build.VERSION.SDK_INT < 33) runCatching { manager.drawable }.getOrNull() else null
        personal ?: runCatching { manager.builtInDrawable }.getOrNull()
    }
    if (wallpaper == null) return
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { viewContext ->
            ImageView(viewContext).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageDrawable(wallpaper)
            }
        },
        update = { it.setImageDrawable(wallpaper) },
    )
}

private fun tapeColor(id: String): Color = if (id.startsWith("video-")) Color(0xFF0A1630) else when (id) {
    "cursed" -> Color(0xFF2A3FD1)
    "inferno" -> Color(0xFF1F6BE0)
    "clash" -> Color(0xFF1A1A1A)
    "frost", "ice-dragon", "sapphire" -> Color(0xFF17345C)
    "lava", "fire-dragon", "blood-drip" -> Color(0xFF491B17)
    "diamond", "onyx", "leather-silver", "silver-bullet" -> Color(0xFF252932)
    "emerald", "toxic-slime" -> Color(0xFF183D2A)
    "ruby", "streetwear" -> Color(0xFF521D2B)
    "amethyst" -> Color(0xFF39264F)
    "rose-gold" -> Color(0xFF70444C)
    "pearl-silk", "pearl-white", "candy" -> Color(0xFF77727B)
    else -> Color(0xFF514223)
}

/** Two fabric tapes follow the moving seam; the photographed teeth sit above them. */
private fun DrawScope.drawTrack(
    cx: Float,
    h: Float,
    pullY: Float,
    toothW: Float,
    openAt: (Float) -> Float,
    tape: Color,
) {
    for (side in listOf(-1f, 1f)) {
        val path = Path()
        var y = 0f
        while (y <= h) {
            val x = cx + side * (openAt(y) + toothW * 0.28f)
            if (y == 0f) path.moveTo(x, y) else path.lineTo(x, y)
            y = (y + 24f).coerceAtMost(h)
            if (y == h) {
                path.lineTo(cx + side * (openAt(h) + toothW * 0.28f), h)
                break
            }
        }
        drawPath(path, Color.Black.copy(alpha = 0.5f), style = Stroke(width = toothW * 0.9f, join = StrokeJoin.Round))
        drawPath(path, tape, style = Stroke(width = toothW * 0.6f, join = StrokeJoin.Round))
    }
    drawRect(
        Brush.horizontalGradient(
            listOf(Color.Transparent, Color.Black.copy(0.4f), Color.Transparent),
            cx - toothW * 2, cx + toothW * 2
        ),
        Offset(cx - toothW * 2, pullY), Size(toothW * 4, (h - pullY).coerceAtLeast(0f))
    )
}

/** Draws the fabric as two halves that part in a V above the slider. */
private fun DrawScope.drawHalves(img: ImageBitmap, cx: Float, h: Float, pullY: Float, openAt: (Float) -> Float) {
    val w = size.width
    val scale = maxOf(w / img.width, h / img.height)
    val dw = img.width * scale
    val dh = img.height * scale
    val ox = (w - dw) / 2
    val oy = (h - dh) / 2
    val steps = 24
    for (side in 0..1) {
        val path = Path().apply {
            val edge = if (side == 0) 0f else w
            moveTo(edge, 0f)
            for (step in 0..steps) {
                val y = pullY * step / steps
                lineTo(if (side == 0) cx - openAt(y) else cx + openAt(y), y)
            }
            lineTo(cx, h)
            lineTo(edge, h)
            close()
        }
        clipPath(path) {
            val shift = if (side == 0) -openAt(0f) * 0.25f else openAt(0f) * 0.25f
            translate(shift) {
                drawImage(
                    img, IntOffset.Zero, IntSize(img.width, img.height),
                    IntOffset(ox.toInt(), oy.toInt()), IntSize(dw.toInt(), dh.toInt()),
                    filterQuality = FilterQuality.High
                )
            }
        }
    }
}

/** Small indirection keeps elapsed-realtime access testable and works on every supported API. */
private object SystemClockCompat {
    fun elapsedRealtime(): Long = android.os.SystemClock.elapsedRealtime()
}

/** Support inbox shown in the app. Change it here if you use a different address. */
const val SUPPORT_EMAIL = "makulafabre@gmail.com"

val PRIVACY_POLICY = """
Zipper Lock Screen respects your privacy.

On your phone only
- Your chosen skin, lock settings and unlock timers are saved on this phone.
- Photos and videos you pick for your own skins are copied into the app's private storage on this phone. They are never uploaded.

Account (optional)
- If you sign in with Google or email, we store your email address, display name and avatar so your account and Premium work on your devices.

Ads
- Google AdMob shows ads and may use your advertising ID and basic device information to show and measure ads. You can reset or limit your advertising ID in your phone's Google settings.

Payments
- Premium is billed by Google Play. We never see your card details.

Permissions
- "Display over other apps" and the lock notification let the zipper appear when you press the power button. The app does not read your messages, contacts or files.

We do not sell your personal information.

Delete your data
- Uninstalling the app removes everything saved on your phone. To delete your account, email us from the address you signed in with.

Contact: $SUPPORT_EMAIL
""".trimIndent()

// Neon gamer settings colours.
private val NeonBlue = Color(0xFF00D4FF)
private val NeonRed = Color(0xFFFF2D55)
private val NeonPanel = Color(0xFF07070F)
private val NeonCardFill = Color(0xFF0E0E1C)
private val NeonText = Color(0xFFF0F5FF)
private val NeonSub = Color(0xFF8CA6CC)

/** Soft outer glow drawn as fading strokes. Works on every Android version (no blur needed). */
private fun Modifier.neonGlow(color: Color, radius: androidx.compose.ui.unit.Dp, strength: Float = 1f) = drawBehind {
    val r = radius.toPx()
    for (i in 1..4) {
        val grow = i * 2.5.dp.toPx()
        drawRoundRect(
            color = color.copy(alpha = 0.16f * strength / i),
            topLeft = Offset(-grow, -grow),
            size = Size(size.width + grow * 2, size.height + grow * 2),
            cornerRadius = CornerRadius(r + grow, r + grow),
            style = Stroke(width = 2.5.dp.toPx()),
        )
    }
}

/** Dark card with a glowing neon edge. */
private fun Modifier.neonCard(color: Color, strong: Boolean = true): Modifier {
    val shape = RoundedCornerShape(16.dp)
    return this.neonGlow(color, 16.dp, if (strong) 1f else 0.4f)
        .clip(shape).background(NeonCardFill, shape)
        .border(if (strong) 2.dp else 1.dp, if (strong) color else color.copy(alpha = 0.5f), shape)
}

@Composable
private fun NeonDot(color: Color) {
    Box(Modifier.size(26.dp).neonGlow(color, 13.dp).border(2.dp, color, RoundedCornerShape(13.dp)))
}

@Composable
private fun SettingsLink(title: String, description: String, glow: Color = NeonBlue, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().neonCard(glow).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NeonDot(glow)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = NeonText)
            Text(description, fontSize = 12.sp, color = NeonSub)
        }
        Text("›", fontSize = 22.sp, color = glow)
    }
}

/** Opens an email to support with the app version, phone model and Android version already filled in. */
internal fun emailSupport(context: Context, subject: String = "Zipper Lock help") {
    val version = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (_: Exception) { "?" }
    val body = "\n\n\n---\nApp version: $version\nPhone: ${Build.MANUFACTURER} ${Build.MODEL}\nAndroid: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    val intent = android.content.Intent(android.content.Intent.ACTION_SENDTO,
        android.net.Uri.parse("mailto:$SUPPORT_EMAIL?subject=" + android.net.Uri.encode(subject) + "&body=" + android.net.Uri.encode(body)))
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    try { context.startActivity(intent) }
    catch (_: Exception) { Toast.makeText(context, "No email app found. Write to $SUPPORT_EMAIL", Toast.LENGTH_LONG).show() }
}

/** Battery settings where the user can let Zipper Lock run without being closed. Needs no extra permission. */
internal fun openKeepRunningSettings(context: Context) {
    val candidates = listOf(
        android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}")),
    )
    for (intent in candidates) {
        try {
            context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            Toast.makeText(context, "Find Zipper Lock and choose \"Don't optimize\" or \"Unrestricted\".", Toast.LENGTH_LONG).show()
            return
        } catch (_: Exception) { }
    }
    Toast.makeText(context, "Open Settings > Battery and allow Zipper Lock to run in the background.", Toast.LENGTH_LONG).show()
}
