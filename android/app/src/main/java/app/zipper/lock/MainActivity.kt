package app.zipper.lock

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                ZipperScreen(
                    onUnlocked = {
                        Toast.makeText(this, "Unlocked!", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }
}
