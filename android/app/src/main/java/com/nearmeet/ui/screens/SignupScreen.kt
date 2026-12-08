package com.nearmeet.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nearmeet.ui.components.BrandMark
import com.nearmeet.ui.components.GoogleSignInSection
import com.nearmeet.ui.components.bauhausShadow
import com.nearmeet.ui.theme.*
import com.nearmeet.util.ValidationUtils

private const val MIN_PASSWORD = 6 // Firebase Auth's minimum
private const val MAX_NAME = 60

@Composable
fun SignupScreen(
    onSignupClick: (String, String, String) -> Unit,
    onGoogleClick: () -> Unit,
    onNavigateToLogin: () -> Unit,
    isLoading: Boolean = false
) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val outline = MaterialTheme.colorScheme.outline

    val nameError = when {
        !submitted -> null
        name.isBlank() -> "Enter your name"
        name.trim().length > MAX_NAME -> "Keep it under $MAX_NAME characters"
        else -> null
    }
    val emailError = when {
        !submitted -> null
        email.isBlank() -> "Enter your email"
        !ValidationUtils.isValidEmail(email) -> "That email address doesn't look right"
        else -> null
    }
    val passwordError = if (submitted && password.length < MIN_PASSWORD) "Use at least $MIN_PASSWORD characters" else null

    fun submit() {
        submitted = true
        focusManager.clearFocus()
        val ok = name.isNotBlank() && name.trim().length <= MAX_NAME &&
            ValidationUtils.isValidEmail(email) && password.length >= MIN_PASSWORD
        if (ok) onSignupClick(name, email, password)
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

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = "NEARMEET",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.4.sp
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "CREATE ACCOUNT",
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Black
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "Join local meetups and pulse with your city",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(24.dp))

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("FULL NAME", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) },
            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
            isError = nameError != null,
            supportingText = nameError?.let { { Text(it) } },
            singleLine = true,
            enabled = !isLoading,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            shape = RoundedCornerShape(2.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                focusedBorderColor = outline,
                unfocusedBorderColor = outline
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("EMAIL ADDRESS", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) },
            leadingIcon = { Icon(Icons.Default.Email, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
            isError = emailError != null,
            supportingText = emailError?.let { { Text(it) } },
            singleLine = true,
            enabled = !isLoading,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            shape = RoundedCornerShape(2.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                focusedBorderColor = outline,
                unfocusedBorderColor = outline
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("PASSWORD", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) },
            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
            trailingIcon = {
                IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                    Icon(
                        if (isPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = if (isPasswordVisible) "Hide password" else "Show password"
                    )
                }
            },
            isError = passwordError != null,
            supportingText = { Text(passwordError ?: "At least $MIN_PASSWORD characters") },
            singleLine = true,
            enabled = !isLoading,
            visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            shape = RoundedCornerShape(2.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                focusedBorderColor = outline,
                unfocusedBorderColor = outline
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(20.dp))

        Box(modifier = Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 4.dp)) {
            Button(
                onClick = { submit() },
                enabled = !isLoading,
                colors = ButtonDefaults.buttonColors(containerColor = BauhausYellow, contentColor = BauhausBlack),
                border = BorderStroke(2.dp, outline),
                shape = RoundedCornerShape(2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .bauhausShadow(4.dp, outline, 2.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = BauhausBlack, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                } else {
                    Text(
                        text = "GET STARTED ->",
                        style = MaterialTheme.typography.labelLarge,
                        color = BauhausBlack,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        GoogleSignInSection(onClick = onGoogleClick, enabled = !isLoading)

        Spacer(modifier = Modifier.height(12.dp))

        TextButton(onClick = onNavigateToLogin, enabled = !isLoading) {
            Text(
                text = "ALREADY HAVE AN ACCOUNT? LOG IN",
                style = MaterialTheme.typography.labelMedium,
                color = BauhausBlue,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
