package com.kite.mnewapi.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kite.mnewapi.R
import com.kite.mnewapi.ui.component.InkLogo
import com.kite.mnewapi.ui.theme.Ink
import com.kite.mnewapi.ui.theme.Paper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun OpeningSplash(
    autoAdvance: Boolean = true,
    onAdvance: () -> Unit = {},
) {
    val title = stringResource(R.string.app_name)
    val letters = remember(title) { title.map { it.toString() } }
    val progresses = remember(title, autoAdvance) {
        List(letters.size) { Animatable(if (autoAdvance) 0f else 1f) }
    }
    val density = LocalDensity.current
    val risePx = with(density) { 18.dp.toPx() }
    LaunchedEffect(title) {
        if (!autoAdvance) return@LaunchedEffect
        progresses.forEachIndexed { index, animatable ->
            launch {
                delay(80L * index)
                animatable.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                )
            }
        }
        val lastStart = 80L * (letters.size - 1).coerceAtLeast(0)
        delay(lastStart + 420L + 360L)
        onAdvance()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper),
    ) {
        InkLogo(modifier = Modifier.align(Alignment.Center))
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(1.5.dp),
        ) {
            letters.forEachIndexed { index, letter ->
                val progress = progresses[index].value
                Text(
                    text = letter,
                    color = Ink,
                    style = TextStyle(
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.5.sp,
                    ),
                    modifier = Modifier.graphicsLayer {
                        alpha = progress
                        translationY = (1f - progress) * risePx
                    },
                )
            }
        }
    }
}
