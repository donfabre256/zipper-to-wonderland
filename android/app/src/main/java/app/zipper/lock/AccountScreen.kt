package app.zipper.lock

import android.app.Activity
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** ISO-8601 helpers that also work on Android 7 (java.time needs Android 8). */
fun isoNow(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
    .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())

fun parseIsoMillis(text: String): Long = runCatching {
    var s = text.trim().replace(Regex("\\.\\d+"), "")
    if (s.endsWith("Z")) s = s.dropLast(1) + "+0000"
    s = s.replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).parse(s)?.time ?: 0L
}.getOrDefault(0L)

private val Gold = Color(0xFFF5C451)

@Composable
fun AccountScreen(auth: CloudAuth, billing: PlayBilling, onClose: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val session = auth.session.value
    val busy = auth.busy.value || billing.busy.value

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1020), Color(0xFF1B1035), Color.Black)))) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Account", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClose) { Text("Close", color = Color.White) }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold)

                PremiumCard(billing, session != null, activity)

                when {
                    session == null -> SignInForm(auth, busy) {
                        CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(auth.googleSignInUrl()))
                    }
                    auth.recoveryMode.value -> NewPasswordForm(auth, busy)
                    else -> ProfileCard(auth, busy)
                }

                listOfNotNull(auth.notice.value, billing.notice.value).forEach {
                    Text(it, color = Color.White.copy(0.85f), fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().background(Color.White.copy(0.08f), RoundedCornerShape(12.dp)).padding(12.dp))
                }
                if (session != null) {
                    OutlinedButton({ scope.launch { auth.signOut() } }, Modifier.fillMaxWidth(), enabled = !busy) {
                        Text("Sign out", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Color.White.copy(0.07f), RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content,
    )
}

@Composable
private fun PremiumCard(billing: PlayBilling, signedIn: Boolean, activity: Activity?) {
    Card {
        Text("Zipper Premium", color = Gold, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (billing.active.value) {
            val until = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(billing.expiresAt.longValue))
            Text("Active until $until. Every skin is unlocked and ads are removed.", color = Color.White)
            OutlinedButton({ activity?.let(billing::manageSubscription) }, Modifier.fillMaxWidth()) {
                Text("Manage subscription", color = Color.White)
            }
        } else {
            Text("All skins unlocked · No ads · ${billing.price.value}", color = Color.White)
            Button(
                { activity?.let(billing::subscribe) }, Modifier.fillMaxWidth(), enabled = signedIn,
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black),
            ) { Text(if (signedIn) "Subscribe for ${billing.price.value}" else "Sign in to subscribe", fontWeight = FontWeight.Bold) }
            if (signedIn) TextButton({ billing.restorePurchases() }) { Text("Restore purchase", color = Color.White) }
        }
    }
}

@Composable
private fun SignInForm(auth: CloudAuth, busy: Boolean, onGoogle: () -> Unit) {
    val scope = rememberCoroutineScope()
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Card {
        Text(if (creating) "Create account" else "Sign in", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text("Your account keeps your subscription safe on any phone.", color = Color.White.copy(0.7f), fontSize = 12.sp)
        Button(onGoogle, Modifier.fillMaxWidth(), enabled = !busy,
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) {
            Text("Continue with Google", fontWeight = FontWeight.SemiBold)
        }
        Text("or", color = Color.White.copy(0.6f), modifier = Modifier.align(Alignment.CenterHorizontally))
        if (creating) Field(name, { name = it }, "Name")
        Field(email, { email = it }, "Email", KeyboardType.Email)
        Field(password, { password = it }, "Password", KeyboardType.Password, secret = true)
        Button(
            {
                scope.launch {
                    if (creating) auth.signUp(name, email, password) else auth.signIn(email, password)
                }
            },
            Modifier.fillMaxWidth(), enabled = !busy && email.contains("@") && password.length >= 6,
        ) { Text(if (creating) "Create account" else "Sign in") }
        Row {
            TextButton({ creating = !creating }) {
                Text(if (creating) "Have an account? Sign in" else "New here? Create account", color = Color.White, fontSize = 12.sp)
            }
            Spacer(Modifier.weight(1f))
            if (!creating) TextButton({ scope.launch { auth.sendPasswordReset(email) } }, enabled = !busy && email.contains("@")) {
                Text("Forgot password?", color = Color.White, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun NewPasswordForm(auth: CloudAuth, busy: Boolean) {
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    Card {
        Text("Choose a new password", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Field(password, { password = it }, "New password", KeyboardType.Password, secret = true)
        Button({ scope.launch { auth.updatePassword(password) } }, Modifier.fillMaxWidth(), enabled = !busy && password.length >= 6) {
            Text("Save password")
        }
    }
}

@Composable
private fun ProfileCard(auth: CloudAuth, busy: Boolean) {
    val scope = rememberCoroutineScope()
    var name by remember(auth.profile.value) { mutableStateOf(auth.profile.value?.displayName.orEmpty()) }
    Card {
        Text("Signed in as ${auth.session.value?.email.orEmpty()}", color = Color.White, fontWeight = FontWeight.SemiBold)
        Field(name, { name = it }, "Display name")
        Button({ scope.launch { auth.updateProfile(name) } }, Modifier.fillMaxWidth(), enabled = !busy && name.isNotBlank()) {
            Text("Save profile")
        }
    }
}

@Composable
private fun Field(
    value: String, onChange: (String) -> Unit, label: String,
    type: KeyboardType = KeyboardType.Text, secret: Boolean = false,
) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
            focusedLabelColor = Gold, unfocusedLabelColor = Color.White.copy(0.6f),
            focusedBorderColor = Gold, unfocusedBorderColor = Color.White.copy(0.3f), cursorColor = Gold,
        ),
    )
}
