package app.zipper.lock

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.google.android.gms.ads.MobileAds

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this) {}
        setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    ZipperScreen(
                        onUnlocked = {
                            Toast.makeText(this@MainActivity, "Unlocked!", Toast.LENGTH_SHORT).show()
                        }
                    )
                    NativeAdCard(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                    )
                }
            }
        }
    }
}
