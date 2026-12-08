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
import com.nearmeet.ui.theme.BauhausBlack
import com.nearmeet.ui.theme.BauhausMuted
import kotlinx.coroutines.delay

@Composable
fun IntroSplash(onFinished: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val start = colorResource(R.color.nearmeet_splash)
    val end = colorResource(R.color.nearmeet_splash_end)
    val progress = remember { Animatable(0f) }
    val textProgress = remember { Animatable(0f) }
    val view = androidx.compose.ui.platform.LocalView.current

    // Keep dark system bar icons on the warm Bauhaus light paper splash and app.
    DisposableEffect(Unit) {
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = true
        controller?.isAppearanceLightNavigationBars = true
        onDispose {
            controller?.isAppearanceLightStatusBars = true
            controller?.isAppearanceLightNavigationBars = true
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
    val markShift = with(density) { 56.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(start),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = p }
                .background(Brush.linearGradient(listOf(start, end)))
        )

        Image(
            painter = painterResource(R.drawable.nearmeet_logo),
            contentDescription = "NearMeet Logo",
            modifier = Modifier
                .size(210.dp)
                .graphicsLayer {
                    val scale = 1f - 0.16f * p
                    scaleX = scale
                    scaleY = scale
                    translationY = -markShift * p
                }
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(top = 160.dp)
                .graphicsLayer {
                    alpha = t
                    translationY = (1f - t) * with(density) { 16.dp.toPx() }
                }
        ) {
            Text(
                text = "NearMeet",
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 42.sp),
                fontWeight = FontWeight.Black,
                letterSpacing = (-1).sp,
                color = BauhausBlack
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "MEET PEOPLE. JOIN EVENTS. NEARBY.",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                color = BauhausMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}
