package app.zipper.lock

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import coil.compose.AsyncImage
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.launch

@Composable
fun AccountScreen(activity: Activity, auth: CloudAuth, billing: PlayBilling, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var createAccount by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var displayName by remember(auth.profile.value) { mutableStateOf(auth.profile.value?.displayName.orEmpty()) }
    var avatarUrl by remember(auth.profile.value) { mutableStateOf(auth.profile.value?.avatarUrl.orEmpty()) }
    BackHandler(onBack = onClose)
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFF1D79C))) {
    Surface(Modifier.fillMaxSize(), color = Color(0xFF101018), contentColor = Color.White) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().imePadding().fillMaxSize()
            .verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Your account", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClose) { Text("Close") }
            }
            Text("Keep your profile private. Gallery photos and videos stay on this phone.", color = Color.White.copy(0.65f))
            if (auth.recoveryMode.value) {
                Text("Set a new password", fontWeight = FontWeight.Bold)
                OutlinedTextField(password, { password = it }, label = { Text("New password") },
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Button({ scope.launch { auth.updatePassword(password); password = "" } },
                    enabled = !auth.busy.value && password.length >= 8) { Text("Save password") }
            } else if (auth.session.value == null) {
                Text(if (createAccount) "Create an account" else "Sign in", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                if (createAccount) OutlinedTextField(displayName, { displayName = it }, label = { Text("Display name") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(password, { password = it }, label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Button(onClick = { scope.launch {
                    if (createAccount) auth.signUp(displayName, email, password) else auth.signIn(email, password)
                    password = ""
                } }, enabled = !auth.busy.value && email.isNotBlank() && password.length >= 8,
                    modifier = Modifier.fillMaxWidth()) { Text(if (createAccount) "Create account" else "Sign in") }
                OutlinedButton(onClick = { scope.launch {
                    if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) {
                        auth.notice.value = "Google sign-in needs the app's Google client configuration before release."
                        return@launch
                    }
                    try {
                        val option = GetGoogleIdOption.Builder().setFilterByAuthorizedAccounts(false)
                            .setServerClientId(BuildConfig.GOOGLE_WEB_CLIENT_ID).setAutoSelectEnabled(false).build()
                        val result = CredentialManager.create(activity).getCredential(activity,
                            GetCredentialRequest.Builder().addCredentialOption(option).build())
                        val token = GoogleIdTokenCredential.createFrom(result.credential.data).idToken
                        auth.signInWithGoogleToken(token)
                    } catch (_: Exception) { auth.notice.value = "Google sign-in was cancelled or unavailable. Try email sign-in." }
                } }, enabled = !auth.busy.value, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFF131314), contentColor = Color(0xFFE3E3E3)),
                    border = BorderStroke(1.dp, Color(0xFF8E918F))) {
                    Image(painterResource(R.drawable.ic_google), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Continue with Google", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({ createAccount = !createAccount }) { Text(if (createAccount) "Already have an account?" else "Create account") }
                    TextButton({ scope.launch { auth.sendPasswordReset(email) } }, enabled = email.isNotBlank() && !auth.busy.value) { Text("Forgot password?") }
                }
            } else {
                auth.profile.value?.avatarUrl?.let { AsyncImage(it, "Profile avatar", Modifier.size(64.dp)) }
                Text(auth.session.value?.email.orEmpty(), color = Color.White.copy(0.7f))
                OutlinedTextField(displayName, { displayName = it }, label = { Text("Display name") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(avatarUrl, { avatarUrl = it }, label = { Text("Avatar image URL (optional)") }, modifier = Modifier.fillMaxWidth())
                Text("Use an HTTPS address for your avatar.", fontSize = 12.sp, color = Color.White.copy(0.6f))
                Button({ scope.launch { auth.updateProfile(displayName, avatarUrl) } }, enabled = !auth.busy.value) { Text("Save profile") }
            }
            auth.notice.value?.let { Text(it, color = Color(0xFFF1D79C)) }
            Column(Modifier.fillMaxWidth().background(Color(0xFF22202C), RoundedCornerShape(20.dp)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Every skin. No ads.", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Monthly subscription · US$1 per month. Google Play displays your final local price before payment.")
                Text("Unlock all built-in skins and your gallery photo/video skins. Without Premium, gallery skins need two completed ads for 24 hours.")
                if (billing.active.value) {
                    Text("Premium active", color = Color(0xFFAEEDC5), fontWeight = FontWeight.Bold)
                    Button({ billing.manageSubscription(activity) }) { Text("Manage subscription") }
                } else {
                    Button({ billing.subscribe(activity) }, enabled = auth.session.value != null && billing.verificationReady.value && !billing.busy.value,
                        modifier = Modifier.fillMaxWidth()) { Text("Subscribe · ${billing.price.value}") }
                }
                if (!billing.verificationReady.value) Text("Checkout is unavailable until Play verification and the monthly product are configured.", fontSize = 12.sp)
                Text("Renews monthly until cancelled in Google Play. Cancellation keeps access until the paid period ends.", fontSize = 12.sp)
                TextButton({ billing.restorePurchases() }, enabled = auth.session.value != null && !billing.busy.value) { Text("Restore purchases") }
                billing.notice.value?.let { Text(it, color = Color(0xFFF1D79C)) }
            }
            if (auth.session.value != null) TextButton({ scope.launch { auth.signOut() } }) { Text("Sign out") }
            TextButton(onClose) { Text("Continue without an account") }
        }
    }
    }
}
