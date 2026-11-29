package com.nearmeet.ui.screens

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nearmeet.R
import com.nearmeet.ui.components.Wordmark
import kotlinx.coroutines.delay

/**
 * Animated brand intro that continues Android's system splash without a visible jump.
 *
 * Its first frame is identical to the system splash (same solid colour, same 288dp icon in the
 * centre), so when the system splash is removed the user just sees the logo start to move:
 * it shrinks and rises, the background blends into the brand gradient, and the wordmark and
 * tagline fade in. The app's first screen is already composed (and loading) underneath.
 */
@Composable
fun IntroSplash(onFinished: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val start = colorResource(R.color.nearmeet_splash)
    val end = colorResource(R.color.nearmeet_splash_end)
    val progress = remember { Animatable(0f) }
    val textProgress = remember { Animatable(0f) }
    val view = androidx.compose.ui.platform.LocalView.current
    val darkTheme = androidx.compose.foundation.isSystemInDarkTheme()

    // White status/navigation bar icons while on the indigo splash; restore the theme's afterwards.
    DisposableEffect(Unit) {
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            controller?.isAppearanceLightStatusBars = !darkTheme
            controller?.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    LaunchedEffect(Unit) {
        val animationsOff = Settings.Global.getFloat(
            context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) == 0f
        if (animationsOff) {
            onFinished()
            return@LaunchedEffect
        }
        delay(120)
        progress.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        textProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        delay(550)
        onFinished()
    }

    val p = progress.value
    val t = textProgress.value
    val markShift = with(density) { 64.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(start),
        contentAlignment = Alignment.Center
    ) {
        // Gradient fades in over the solid splash colour.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = p }
                .background(Brush.linearGradient(listOf(start, end)))
        )

        // Same drawable and size as the system splash icon (288dp for icons without a background).
        Image(
            painter = painterResource(R.drawable.nearmeet_logo),
            contentDescription = "NearMeet Logo",
            modifier = Modifier
                .size(240.dp)
                .graphicsLayer {
                    val scale = 1f - 0.38f * p
                    scaleX = scale
                    scaleY = scale
                    translationY = -markShift * p
                }
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(top = 110.dp)
                .graphicsLayer {
                    alpha = t
                    translationY = (1f - t) * with(density) { 16.dp.toPx() }
                }
        ) {
            Wordmark(
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 40.sp),
                nearColor = Color.White,
                meetColor = Color(0xFFDDD6FE)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Meet people. Join events. Nearby.",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.85f),
                textAlign = TextAlign.Center
            )
        }
    }
}
