package app.nova

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nova.core.design.LocalNovaTokens

/** Shown until access is really granted; it never pretends otherwise. */
@Composable
fun PermissionScreen(asked: Boolean, onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(LocalNovaTokens.current.background).safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.logo), null, Modifier.size(140.dp).clip(RoundedCornerShape(32.dp)))
        Spacer(Modifier.height(32.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.perm_text), textAlign = TextAlign.Center)
        if (asked) {
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.perm_denied), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(32.dp))
        Button(onClick = onRequest, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text(stringResource(R.string.perm_button))
        }
    }
}

/** Logo entrance with moving light; stays up while the media index loads. */
@Composable
fun SplashScreen(progress: Float) {
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 90f)) }
    val loop = rememberInfiniteTransition(label = "light")
    val glow by loop.animateFloat(
        0.12f,
        0.28f,
        infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "glow",
    )
    val shown by animateFloatAsState(progress, tween(600), label = "progress")
    Column(
        Modifier.fillMaxSize().background(Color.Black),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(300.dp).background(
                    Brush.radialGradient(listOf(Color(0xFF6A3CFF).copy(alpha = glow), Color.Transparent)),
                ),
            )
            Image(
                painterResource(R.drawable.logo),
                null,
                Modifier
                    .size(200.dp)
                    .graphicsLayer {
                        val value = entrance.value
                        scaleX = 0.5f + 0.5f * value
                        scaleY = 0.5f + 0.5f * value
                        rotationY = (1f - value) * 90f
                        cameraDistance = 12f * density
                    }
                    .clip(RoundedCornerShape(44.dp)),
            )
        }
        Text(stringResource(R.string.app_name), color = Color.White, style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(32.dp))
        LinearProgressIndicator(progress = { shown }, modifier = Modifier.width(200.dp).clip(CircleShape))
    }
}
