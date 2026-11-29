package com.nearmeet.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.nearmeet.ui.components.BrandMark
import com.nearmeet.ui.components.GoogleSignInSection
import com.nearmeet.ui.theme.*
import com.nearmeet.util.ValidationUtils

@Composable
fun LoginScreen(
    onLoginClick: (String, String) -> Unit,
    onForgotPassword: (String) -> Unit,
    onGoogleClick: () -> Unit,
    onNavigateToSignup: () -> Unit,
    isLoading: Boolean = false
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    val emailError = when {
        !submitted -> null
        email.isBlank() -> "Enter your email"
        !ValidationUtils.isValidEmail(email) -> "That email address doesn't look right"
        else -> null
    }
    val passwordError = if (submitted && password.isEmpty()) "Enter your password" else null

    fun submit() {
        submitted = true
        focusManager.clearFocus()
        if (ValidationUtils.isValidEmail(email) && password.isNotEmpty()) onLoginClick(email, password)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        BrandMark(size = 80.dp, elevated = true)

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "NearMeet",
            style = MaterialTheme.typography.headlineLarge,
            color = ElectricIndigoDark,
            fontWeight = FontWeight.ExtraBold
        )

        Text(
            text = "Discover what's happening around you",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(32.dp))

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("Email Address") },
            leadingIcon = { Icon(Icons.Default.Email, contentDescription = null, tint = OutlineLight) },
            isError = emailError != null,
            supportingText = emailError?.let { { Text(it) } },
            singleLine = true,
            enabled = !isLoading,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = OutlineLight) },
            trailingIcon = {
                IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                    Icon(
                        if (isPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = if (isPasswordVisible) "Hide password" else "Show password"
                    )
                }
            },
            isError = passwordError != null,
            supportingText = passwordError?.let { { Text(it) } },
            singleLine = true,
            enabled = !isLoading,
            visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        TextButton(
            onClick = { showResetDialog = true },
            enabled = !isLoading,
            modifier = Modifier.align(Alignment.End)
        ) {
            Text("Forgot password?", color = ElectricIndigoDark)
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = { submit() },
            enabled = !isLoading,
            colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
            shape = RoundedCornerShape(9999.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            } else {
                Text(
                    text = "Continue →",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        GoogleSignInSection(onClick = onGoogleClick, enabled = !isLoading)

        Spacer(modifier = Modifier.height(12.dp))

        TextButton(onClick = onNavigateToSignup, enabled = !isLoading) {
            Text(
                text = "New to NearMeet? Sign up",
                style = MaterialTheme.typography.bodyMedium,
                color = ElectricIndigoDark,
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    if (showResetDialog) {
        PasswordResetDialog(
            initialEmail = email,
            onDismiss = { showResetDialog = false },
            onSend = {
                showResetDialog = false
                onForgotPassword(it)
            }
        )
    }
}

@Composable
private fun PasswordResetDialog(initialEmail: String, onDismiss: () -> Unit, onSend: (String) -> Unit) {
    var email by remember { mutableStateOf(initialEmail) }
    val valid = ValidationUtils.isValidEmail(email)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reset password") },
        text = {
            Column {
                Text("We'll email you a link to choose a new password.")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email Address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSend(email) }, enabled = valid) { Text("Send link") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
