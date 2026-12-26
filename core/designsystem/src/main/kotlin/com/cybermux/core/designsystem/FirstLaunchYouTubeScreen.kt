package com.cybermux.core.designsystem

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cybermux.core.localization.LocalCyberStrings

/**
 * Full-screen first-launch YouTube subscription welcome screen for @CyberMux.
 * Uses an honest voluntary confirmation flow after returning from YouTube — never claims fake API verification.
 */
@Composable
fun FirstLaunchYouTubeScreen(
    onOpenYouTubeSubscribe: () -> Unit,
    onCompleteOnboarding: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    var visible by rememberSaveable { mutableStateOf(false) }
    var visitedYouTube by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        visible = true
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF1A0D06),
                        CyberPalette.PitchBlack,
                        Color(0xFF0A0A0D)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(520, easing = FastOutSlowInEasing)) +
                slideInVertically(tween(520, easing = FastOutSlowInEasing)) { it / 12 },
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Brand Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CyberMuxLogoMark(size = 34.dp, forceDarkPalette = true)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = strings.appName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = CyberPalette.TextPrimaryDark
                    )
                }

                // Center Hero Content
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Iconic YouTube badge with subtle orange/red aura
                    Surface(
                        shape = CircleShape,
                        color = CyberPalette.YouTubeRed.copy(alpha = 0.14f),
                        border = BorderStroke(1.5.dp, CyberPalette.YouTubeRed.copy(alpha = 0.50f)),
                        modifier = Modifier.size(96.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = CyberIcons.YouTubePlay,
                                contentDescription = "@CyberMux YouTube",
                                tint = CyberPalette.YouTubeRed,
                                modifier = Modifier.size(50.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = CyberPalette.CyberOrange.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, CyberPalette.CyberOrange.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "@CyberMux",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyberPalette.CyberOrangeGlow,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    AnimatedContent(
                        targetState = visitedYouTube,
                        transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) },
                        label = "onboardingStep"
                    ) { hasVisited ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (hasVisited) strings.onboardingConfirmTitle else strings.onboardingWelcomeTitle,
                                style = MaterialTheme.typography.headlineLarge,
                                color = CyberPalette.TextPrimaryDark,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (hasVisited) strings.onboardingConfirmBody else strings.onboardingWelcomeBody,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CyberPalette.TextSecondaryDark,
                                textAlign = TextAlign.Center,
                                lineHeight = 22.sp,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    }
                }

                // Bottom Action Area
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!visitedYouTube) {
                        Button(
                            onClick = {
                                visitedYouTube = true
                                onOpenYouTubeSubscribe()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyberPalette.CyberOrange,
                                contentColor = Color(0xFF140800)
                            )
                        ) {
                            Icon(
                                imageVector = CyberIcons.YouTubePlay,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = strings.subscribeToUnlockBtn,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        TextButton(onClick = onCompleteOnboarding) {
                            Text(
                                text = strings.onboardingContinueBtn,
                                style = MaterialTheme.typography.labelMedium,
                                color = CyberPalette.TextSecondaryDark
                            )
                        }
                    } else {
                        Button(
                            onClick = onCompleteOnboarding,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyberPalette.DarkConnected,
                                contentColor = Color(0xFF00210E)
                            )
                        ) {
                            Text(
                                text = strings.onboardingContinueBtn,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedButton(
                            onClick = onOpenYouTubeSubscribe,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, CyberPalette.DarkHairline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberPalette.TextPrimaryDark)
                        ) {
                            Icon(
                                imageVector = CyberIcons.OpenExternal,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.onboardingReopenYoutubeBtn)
                        }
                    }

                    Text(
                        text = strings.onboardingVoluntaryNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = CyberPalette.TextSecondaryDark.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
