
package app.zipper.lock

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.sin

@Composable
fun ZipperScreen(onUnlocked: () -> Unit = {}) {
    val context = LocalContext.current
    val vibrator = remember { context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }

    var lastHapticProgress by remember { mutableFloatStateOf(0f) }

    fun triggerTick() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator?.vibrate(VibrationEffect.createOneShot(8, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(8)
        }
    }

    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()) }
    val currentTime = remember { timeFormat.format(Date()) }
    val currentDate = remember { dateFormat.format(Date()) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0F172A),
                        Color(0xFF1E1B4B),
                        Color(0xFF311042),
                        Color(0xFF020617)
                    )
                )
            )
    ) {
        // Clock and Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = currentTime,
                fontSize = 68.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = currentDate,
                fontSize = 16.sp,
                color = Color(0xFFCBD5E1)
            )
            Spacer(modifier = Modifier.height(24.dp))
            // Search / Hint pill
            Box(
                modifier = Modifier
                    .background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 24.dp, vertical = 10.dp)
            ) {
                Text(
                    text = if (progress.value < 0.1f) "Pull down zipper to unlock" else "Release to bounce back",
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 14.sp
                )
            }
        }

        // Native Zipper Canvas
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val screenHeight = constraints.maxHeight.toFloat()
            val screenWidth = constraints.maxWidth.toFloat()
            val centerX = screenWidth / 2f

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(screenHeight) {
                        detectVerticalDragGestures(
                            onDragStart = { triggerTick() },
                            onDragEnd = {
                                scope.launch {
                                    if (progress.value >= 0.8f) {
                                        triggerTick()
                                        progress.animateTo(1f, tween(250))
                                        onUnlocked()
                                    } else {
                                        progress.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessLow
                                            )
                                        )
                                    }
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val newProgress = (progress.value + dragAmount / screenHeight).coerceIn(0f, 1f)
                                scope.launch { progress.snapTo(newProgress) }

                                if (kotlin.math.abs(newProgress - lastHapticProgress) > 0.025f) {
                                    lastHapticProgress = newProgress
                                    triggerTick()
                                }
                            }
                        )
                    }
            ) {
                val currentY = progress.value * screenHeight
                drawFabricAndTeeth(centerX, screenWidth, screenHeight, currentY)
                drawGoldSlider(centerX, currentY)
            }
        }
    }
}

private fun DrawScope.drawFabricAndTeeth(centerX: Float, width: Float, height: Float, splitY: Float) {
    val toothHeight = 24f
    val toothWidth = 36f
    val toothCount = (height / toothHeight).toInt() + 1

    val fabricPaint = Brush.horizontalGradient(
        0.0f to Color(0xFF1E293B),
        0.48f to Color(0xFF0F172A),
        0.52f to Color(0xFF0F172A),
        1.0f to Color(0xFF1E293B)
    )

    // Left fabric
    val leftPath = Path().apply {
        moveTo(0f, 0f)
        lineTo(if (splitY > 0) 0f else centerX - 12f, 0f)
        lineTo(centerX - 12f, splitY)
        lineTo(centerX - 12f, height)
        lineTo(0f, height)
        close()
    }
    drawPath(leftPath, fabricPaint)

    // Right fabric
    val rightPath = Path().apply {
        moveTo(width, 0f)
        lineTo(if (splitY > 0) width else centerX + 12f, 0f)
        lineTo(centerX + 12f, splitY)
        lineTo(centerX + 12f, height)
        lineTo(width, height)
        close()
    }
    drawPath(rightPath, fabricPaint)

    // Draw Teeth
    val toothSilver = Color(0xFFE2E8F0)
    val toothDark = Color(0xFF64748B)

    for (i in 0..toothCount) {
        val y = i * toothHeight
        if (y < splitY - 40f) continue // Unzipped open area

        val openRatio = if (y < splitY + 120f) ((splitY + 120f - y) / 160f).coerceIn(0f, 1f) else 0f
        val spread = openRatio * 180f

        // Left tooth
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(toothSilver, toothDark)),
            topLeft = Offset(centerX - toothWidth - spread, y),
            size = Size(toothWidth, toothHeight * 0.75f),
            cornerRadius = CornerRadius(6f, 6f)
        )

        // Right tooth (slightly offset vertically for interlocking look)
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(toothSilver, toothDark)),
            topLeft = Offset(centerX + spread, y + toothHeight * 0.4f),
            size = Size(toothWidth, toothHeight * 0.75f),
            cornerRadius = CornerRadius(6f, 6f)
        )
    }
}

private fun DrawScope.drawGoldSlider(centerX: Float, sliderY: Float) {
    val goldLight = Color(0xFFFFE082)
    val goldBase = Color(0xFFFFB300)
    val goldDark = Color(0xFFB57C00)

    val sliderWidth = 72f
    val sliderHeight = 90f
    val sliderTop = sliderY - 20f

    // 1. Slider Body
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(goldLight, goldBase, goldDark)),
        topLeft = Offset(centerX - sliderWidth / 2f, sliderTop),
        size = Size(sliderWidth, sliderHeight),
        cornerRadius = CornerRadius(14f, 14f)
    )

    // Highlight ridge
    drawRoundRect(
        color = Color.White.copy(alpha = 0.5f),
        topLeft = Offset(centerX - 10f, sliderTop + 8f),
        size = Size(20f, sliderHeight - 16f),
        cornerRadius = CornerRadius(8f, 8f)
    )

    // 2. Puller connector
    drawRect(
        color = goldDark,
        topLeft = Offset(centerX - 12f, sliderTop + sliderHeight - 6f),
        size = Size(24f, 22f)
    )

    // 3. Metallic Puller Tab & Ring
    val pullerTop = sliderTop + sliderHeight + 12f
    val pullerWidth = 48f
    val pullerHeight = 96f

    drawRoundRect(
        brush = Brush.verticalGradient(listOf(goldLight, goldBase, goldDark)),
        topLeft = Offset(centerX - pullerWidth / 2f, pullerTop),
        size = Size(pullerWidth, pullerHeight),
        cornerRadius = CornerRadius(18f, 18f)
    )

    // Cutout hole in puller ring
    drawCircle(
        color = Color(0xFF0F172A),
        radius = 14f,
        center = Offset(centerX, pullerTop + pullerHeight - 28f)
    )
}
