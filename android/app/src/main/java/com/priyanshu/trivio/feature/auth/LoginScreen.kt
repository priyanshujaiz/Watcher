package com.priyanshu.trivio.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.PrimaryButton
import com.priyanshu.trivio.core.designsystem.components.TrivioOrb
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.core.designsystem.theme.TrivioTheme

/** Welcome + sign in. Real Google sign-in arrives in Phase 3; for now the button just continues. */
@Composable
fun LoginScreen(onContinue: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = PagePadding, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        TrivioOrb(size = 260.dp)
        Spacer(Modifier.height(20.dp))
        Text("Trivio", style = MaterialTheme.typography.displaySmall, color = TrivioColors.Ink)
        Spacer(Modifier.height(12.dp))
        Text(
            "Mock interviews built from your own resume and code",
            style = MaterialTheme.typography.titleLarge,
            color = TrivioColors.Ink,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Trivio reads your projects, asks what a real interviewer would ask, and shows you exactly what to fix.",
            style = MaterialTheme.typography.bodyMedium,
            color = TrivioColors.Muted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1.2f))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton(
                text = "Continue with Google",
                onClick = onContinue,
                trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
            )
            Text(
                "Your resume and code are only used to prepare your interviews.",
                style = MaterialTheme.typography.bodySmall,
                color = TrivioColors.Faint,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5F5FA)
@Composable
private fun LoginPreview() = TrivioTheme { LoginScreen(onContinue = {}) }
