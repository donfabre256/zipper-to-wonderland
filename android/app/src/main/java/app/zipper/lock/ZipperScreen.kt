package app.zipper.lock

import android.content.Context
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
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

data class ZipperSkin(
    val id: String,
    val name: String,
    val isFree: Boolean,
    val gradientColors: List<Color>,
    val imageUrl: String? = null,
    val teethColor: Color = Color(0xFFD4AF37),
    val pullerColor: Color = Color(0xFFFFD700)
)

val AVAILABLE_SKINS = listOf(
    // 1st skin is free
    ZipperSkin(
        id = "classic_gold",
        name = "Classic Gold",
        isFree = true,
        gradientColors = listOf(Color(0xFF0F172A), Color(0xFF1E1B4B), Color(0xFF311042), Color(0xFF020617)),
        teethColor = Color(0xFFD4AF37),
        pullerColor = Color(0xFFFFD700)
    ),
    // Remaining skins are locked
    ZipperSkin(
        id = "cursed_clash",
        name = "Cursed Clash",
        isFree = false,
        gradientColors = listOf(Color(0xFF0A0A23), Color(0xFF8B0000), Color(0xFF000033)),
        teethColor = Color(0xFF00E5FF),
        pullerColor = Color(0xFFFF1744)
    ),
    ZipperSkin(
        id = "molten_lava",
        name = "Molten Lava",
        isFree = false,
        gradientColors = listOf(Color(0xFF2B0000), Color(0xFFFF3D00), Color(0xFF1A0000)),
        teethColor = Color(0xFFFF9100),
        pullerColor = Color(0xFFFF3D00)
    ),
    ZipperSkin(
        id = "ice_dragon",
        name = "Ice Dragon",
        isFree = false,
        gradientColors = listOf(Color(0xFF001F3F), Color(0xFF0074D9), Color(0xFF7FDBFF)),
        teethColor = Color(0xFFE0F7FA),
        pullerColor = Color(0xFF80DEEA)
    ),
    ZipperSkin(
        id = "emerald_luxe",
        name = "Emerald",
        isFree = false,
        gradientColors = listOf(Color(0xFF002B11), Color(0xFF007A3D), Color(0xFF001A0A)),
        teethColor = Color(0xFF50C878),
        pullerColor = Color(0xFF2ECC71)
    )
)

@Composable
fun ZipperScreen(onUnlocked: () -> Unit = {}) {
    val context = LocalContext.current
    val vibrator = remember { context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }

    var selectedSkin by remember { mutableStateOf(AVAILABLE_SKINS[0]) }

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

    Box(modifier = Modifier.fillMaxSize()) {
        // Background wallpaper
        if (selectedSkin.imageUrl != null) {
            AsyncImage(
                model = selectedSkin.imageUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(selectedSkin.gradientColors))
            )
        }

        // Clock and Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 54.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = currentTime,
                fontSize = 64.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = currentDate,
                fontSize = 15.sp,
                color = Color.White.copy(alpha = 0.8f)
            )
            Spacer(modifier = Modifier.height(16.dp))

            // Puller guide pill
            Box(
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (progress.value < 0.1f) "Pull down zipper to unlock" else "Release to zip back",
                    color = Color.White,
                    fontSize = 13.sp
                )
            }
        }

        // Skin Selector Bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 90.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Choose Skin (1st Free)",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 24.dp)
            ) {
                items(AVAILABLE_SKINS) { skin ->
                    val isSelected = skin.id == selectedSkin.id
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable {
                            if (skin.isFree) {
                                selectedSkin = skin
                            } else {
                                Toast.makeText(
                                    context,
                                    "${skin.name} is locked! Watch an ad to unlock.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(skin.gradientColors))
                                .border(
                                    width = if (isSelected) 3.dp else 1.dp,
                                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.3f),
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!skin.isFree) {
                                Text(text = "🔒", fontSize = 16.sp)
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = skin.name,
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.6f),
                            fontSize = 10.sp
                        )
                    }
                }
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
                                    if (progress.value > 0.8f) {
                                        progress.animateTo(1f, spring(dampingRatio = 0.8f))
                                        onUnlocked()
                                    } else {
                                        progress.animateTo(0f, spring(dampingRatio = 0.7f))
                                    }
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val newProgress = (progress.value + dragAmount / (screenHeight * 0.75f)).coerceIn(0f, 1f)
                                scope.launch {
                                    progress.snapTo(newProgress)
                                }
                                triggerTick()
                            }
                        )
                    }
            ) {
                val pullY = progress.value * (screenHeight * 0.75f) + 180f
                val teethGap = 28f
                val toothWidth = 32f
                val toothHeight = 14f

                // Draw zipper track
                var y = 180f
                var toothIndex = 0
                while (y < screenHeight) {
                    val isOpen = y < pullY
                    val spread = if (isOpen) {
                        val factor = ((pullY - y) / 120f).coerceIn(0f, 1f)
                        factor * (screenWidth * 0.42f)
                    } else 0f

                    // Left tooth
                    if (toothIndex % 2 == 0) {
                        drawRoundRect(
                            color = selectedSkin.teethColor,
                            topLeft = Offset(centerX - toothWidth - spread, y),
                            size = Size(toothWidth, toothHeight),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    } else {
                        // Right tooth
                        drawRoundRect(
                            color = selectedSkin.teethColor.copy(alpha = 0.9f),
                            topLeft = Offset(centerX + spread, y),
                            size = Size(toothWidth, toothHeight),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    }

                    y += teethGap
                    toothIndex++
                }

                // Zipper Slider & Pull Tab
                drawRoundRect(
                    color = selectedSkin.pullerColor,
                    topLeft = Offset(centerX - 24f, pullY - 20f),
                    size = Size(48f, 54f),
                    cornerRadius = CornerRadius(10f, 10f)
                )

                drawRoundRect(
                    color = selectedSkin.pullerColor.copy(alpha = 0.95f),
                    topLeft = Offset(centerX - 14f, pullY + 34f),
                    size = Size(28f, 70f),
                    cornerRadius = CornerRadius(8f, 8f)
                )

                drawCircle(
                    color = Color.Black.copy(alpha = 0.4f),
                    radius = 6f,
                    center = Offset(centerX, pullY + 84f)
                )
            }
        }
    }
}
