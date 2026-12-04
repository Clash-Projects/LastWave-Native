package com.lastwave.app.ui.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.ui.common.adaptiveContentWidth

@Composable
fun LoginScreen(
    onLoginWithYouTube: () -> Unit,
    onDiscordLogin: () -> Unit,
    onEmailLogin: (String, String) -> Unit,
    onEmailRegister: (String, String) -> Unit,
    onEmailVerify: (String, String) -> Unit,
    accountState: ArtifyAccountUiState = ArtifyAccountUiState(),
    onDismissAccountMessage: () -> Unit = {},
    onDismissError: (() -> Unit)? = null,
    errorMessage: String? = null,
    isBusy: Boolean = false,
    onOpenDownloads: (() -> Unit)? = null,
) {
    var showEmailDialog by remember { mutableStateOf(false) }
    var isSignup by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var verificationCode by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.fillMaxSize().adaptiveContentWidth(maxWidth = 480.dp)
                    .windowInsetsPadding(WindowInsets.safeDrawing).padding(padding)
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Surface(shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.primaryContainer, tonalElevation = 5.dp) {
                    Image(painter = painterResource(R.drawable.ic_launcher_logo), contentDescription = "Artify", modifier = Modifier.padding(16.dp).size(64.dp))
                }
                Spacer(Modifier.height(22.dp))
                Text("Welcome to Artify", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("Your music. Your mood. Your world.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Spacer(Modifier.height(28.dp))
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Start listening", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text("Sign in to your Artify account or connect YouTube Music.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(20.dp))
                        Button(onClick = onLoginWithYouTube, enabled = !isBusy && !accountState.busy, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(54.dp)) {
                            Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.padding(end = 9.dp))
                            Text("Connect YouTube Music")
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = onDiscordLogin, enabled = !isBusy && !accountState.busy, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(54.dp)) {
                            Text("Continue with Discord")
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { showEmailDialog = true; localError = null }, enabled = !isBusy && !accountState.busy, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(54.dp)) {
                            Text("Continue with Email")
                        }
                        if (accountState.busy) {
                            Spacer(Modifier.height(12.dp))
                            androidx.compose.material3.CircularProgressIndicator()
                        }
                        accountState.message?.let {
                            Spacer(Modifier.height(10.dp))
                            Text(it, color = if (accountState.signedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                            TextButton(onClick = onDismissAccountMessage) { Text("Dismiss") }
                        }
                    }
                }
                if (onOpenDownloads != null) {
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = onOpenDownloads) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                        Text("Download Artify")
                    }
                }
                (errorMessage ?: localError)?.let {
                    Spacer(Modifier.height(14.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                    if (onDismissError != null) TextButton(onClick = onDismissError) { Text("Dismiss") }
                }
            }
        }
    }

    if (showEmailDialog) {
        AlertDialog(
            onDismissRequest = { if (!accountState.busy) showEmailDialog = false },
            title = { Text(if (accountState.needsVerification) "Verify your email" else if (isSignup) "Create Artify account" else "Sign in with email") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email address") }, singleLine = true, enabled = !accountState.needsVerification)
                    if (accountState.needsVerification) {
                        OutlinedTextField(value = verificationCode, onValueChange = { verificationCode = it.filter(Char::isDigit).take(6) }, label = { Text("6-digit verification code") }, singleLine = true)
                    } else {
                        OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password (10+ characters)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                        if (isSignup) OutlinedTextField(value = confirmPassword, onValueChange = { confirmPassword = it }, label = { Text("Confirm password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    }
                    localError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    accountState.message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(enabled = !accountState.busy, onClick = {
                    localError = null
                    when {
                        accountState.needsVerification -> {
                            if (verificationCode.length != 6) localError = "Enter the 6-digit code."
                            else onEmailVerify(email, verificationCode)
                        }
                        email.isBlank() || password.isBlank() -> localError = "Enter your email and password."
                        isSignup && password.length < 10 -> localError = "Password must be at least 10 characters."
                        isSignup && password != confirmPassword -> localError = "Passwords do not match."
                        isSignup -> onEmailRegister(email, password)
                        else -> onEmailLogin(email, password)
                    }
                }) { Text(if (accountState.needsVerification) "Verify" else if (isSignup) "Send code" else "Sign in") }
            },
            dismissButton = {
                TextButton(onClick = {
                    if (accountState.needsVerification) {
                        showEmailDialog = false
                    } else {
                        isSignup = !isSignup
                        localError = null
                    }
                }) { Text(if (accountState.needsVerification) "Close" else if (isSignup) "Have an account? Sign in" else "Create account") }
            },
        )
    }
}
