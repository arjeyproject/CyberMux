package com.cybermux.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.TunnelState

/**
 * Original CyberMux vector brand mark: hexagonal quantum-shield with multiplexed signal arcs.
 */
@Composable
fun CyberMuxLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    val cyber = LocalCyberColors.current
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) * 0.44f

        val hex = Path().apply {
            for (i in 0 until 6) {
                val angle = Math.toRadians((60 * i - 90).toDouble())
                val x = cx + (r * kotlin.math.cos(angle)).toFloat()
                val y = cy + (r * kotlin.math.sin(angle)).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }

        drawPath(
            path = hex,
            brush = Brush.linearGradient(
                colors = listOf(cyber.accentCyan.copy(alpha = 0.22f), cyber.accentIndigo.copy(alpha = 0.30f)),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            )
        )
        drawPath(
            path = hex,
            brush = Brush.linearGradient(
                colors = listOf(cyber.accentCyan, cyber.accentIndigo),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            ),
            style = Stroke(width = w * 0.065f, join = StrokeJoin.Round)
        )

        // Multiplexed signal chevron ("M" / dual-stream nexus) inside the shield
        val mux = Path().apply {
            moveTo(cx - r * 0.46f, cy + r * 0.28f)
            lineTo(cx - r * 0.22f, cy - r * 0.28f)
            lineTo(cx, cy + r * 0.08f)
            lineTo(cx + r * 0.22f, cy - r * 0.28f)
            lineTo(cx + r * 0.46f, cy + r * 0.28f)
        }
        drawPath(
            path = mux,
            brush = Brush.horizontalGradient(listOf(cyber.accentCyan, cyber.connected)),
            style = Stroke(width = w * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Core quantum node dot
        drawCircle(
            color = cyber.connected,
            radius = w * 0.065f,
            center = Offset(cx, cy + r * 0.34f)
        )
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    accentBorder: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val cyber = LocalCyberColors.current
    val shape = RoundedCornerShape(22.dp)
    val borderColor = accentBorder ?: cyber.glassBorder
    val bgBrush = if (cyber.isDark) {
        Brush.verticalGradient(
            listOf(
                cyber.glassSurface.copy(alpha = 0.86f),
                MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.96f),
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.60f)
            )
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgBrush)
            .border(BorderStroke(1.dp, borderColor), shape)
            .padding(contentPadding)
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
fun AnimatedConnectOrb(
    tunnelState: TunnelState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cyber = LocalCyberColors.current
    val strings = LocalCyberStrings.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val isConnected = tunnelState is TunnelState.Connected
    val isConnecting = tunnelState is TunnelState.Connecting || tunnelState is TunnelState.Reconnecting
    val isError = tunnelState is TunnelState.Error

    val targetColor = when {
        isConnected -> cyber.connected
        isConnecting -> cyber.connecting
        isError -> cyber.error
        else -> cyber.disconnected
    }
    val accentColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(420),
        label = "orbColor"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "orbScale"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "orbPulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isConnecting) 1100 else 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulsePhase"
    )
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbitSweep"
    )

    val actionLabel = when {
        isConnected -> strings.tapToDisconnect
        isConnecting -> strings.connectingLabel
        else -> strings.tapToConnect
    }
    val stateDesc = when (tunnelState) {
        is TunnelState.Connected -> strings.statusConnected
        is TunnelState.Connecting -> strings.statusConnecting
        is TunnelState.Reconnecting -> strings.statusReconnecting
        is TunnelState.Error -> strings.statusError
        TunnelState.Disconnected -> strings.statusDisconnected
    }

    Box(
        modifier = modifier
            .size(216.dp)
            .scale(pressScale)
            .semantics {
                role = Role.Button
                contentDescription = actionLabel
                stateDescription = stateDesc
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension * 0.34f

            // Expanding pulse halo
            val haloRadius = baseRadius + (size.minDimension * 0.16f * pulse)
            val haloAlpha = (1f - pulse) * if (isConnected || isConnecting) 0.40f else 0.18f
            drawCircle(
                color = accentColor.copy(alpha = haloAlpha),
                radius = haloRadius,
                center = center,
                style = Stroke(width = 3.dp.toPx())
            )

            // Soft radial glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = 0.28f), Color.Transparent),
                    center = center,
                    radius = size.minDimension * 0.49f
                ),
                radius = size.minDimension * 0.49f,
                center = center
            )

            // Outer ring
            drawCircle(
                color = accentColor.copy(alpha = 0.32f),
                radius = baseRadius + 10.dp.toPx(),
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Orbital sweep arc while connecting
            if (isConnecting) {
                val arcRadius = baseRadius + 10.dp.toPx()
                drawArc(
                    color = accentColor,
                    startAngle = sweepAngle,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
                    size = Size(arcRadius * 2f, arcRadius * 2f),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        // Core tactile orb
        Surface(
            modifier = Modifier.size(144.dp),
            shape = CircleShape,
            color = if (cyber.isDark) Color(0xFF0E1A2F) else Color.White,
            border = BorderStroke(2.5.dp, accentColor),
            shadowElevation = 14.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                accentColor.copy(alpha = 0.20f),
                                Color.Transparent
                            )
                        )
                    ),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(46.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
            }
        }
    }
}

@Immutable
data class NavDestinationItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

/**
 * Water-drop-inspired floating translucent pill navigation bar for compact screens.
 */
@Composable
fun WaterDropNavigationBar(
    items: List<NavDestinationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val cyber = LocalCyberColors.current
    val pillShape = RoundedCornerShape(28.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .clip(pillShape)
                .background(
                    if (cyber.isDark) {
                        Brush.horizontalGradient(
                            listOf(Color(0xEE0D1628), Color(0xEE13203A), Color(0xEE0D1628))
                        )
                    } else {
                        Brush.horizontalGradient(
                            listOf(Color(0xF5FFFFFF), Color(0xF5EFF6FF), Color(0xF5FFFFFF))
                        )
                    }
                )
                .border(BorderStroke(1.dp, cyber.glassBorder), pillShape)
                .padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            val itemCount = items.size.coerceAtLeast(1)
            val slotWidth = maxWidth / itemCount
            val dropletOffset by animateDpAsState(
                targetValue = slotWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "waterDropOffset"
            )

            // Animated liquid water-drop indicator
            Box(
                modifier = Modifier
                    .offset(x = dropletOffset)
                    .width(slotWidth)
                    .height(54.dp)
                    .padding(horizontal = 2.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                cyber.accentCyan.copy(alpha = if (cyber.isDark) 0.28f else 0.20f),
                                cyber.accentIndigo.copy(alpha = if (cyber.isDark) 0.16f else 0.10f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = cyber.accentCyan.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(22.dp)
                    )
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    val tint by animateColorAsState(
                        targetValue = if (selected) cyber.accentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        label = "navTint"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(onClick = { onSelect(index) }),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(if (selected) 22.dp else 20.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CyberNavigationRail(
    items: List<NavDestinationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val cyber = LocalCyberColors.current
    NavigationRail(
        modifier = modifier,
        containerColor = if (cyber.isDark) CyberPalette.DeepNavySurface else Color.White,
        header = {
            CyberMuxLogoMark(size = 38.dp, modifier = Modifier.padding(vertical = 12.dp))
        }
    ) {
        items.forEachIndexed { index, item ->
            NavigationRailItem(
                selected = index == selectedIndex,
                onClick = { onSelect(index) },
                icon = { Icon(item.icon, contentDescription = item.label) },
                label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            )
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color = LocalCyberColors.current.accentCyan
) {
    GlassCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun YouTubeChannelCard(
    onSubscribeClick: () -> Unit,
    onOpenChannelClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        accentBorder = cyber.youtubeAccent.copy(alpha = 0.45f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = cyber.youtubeAccent.copy(alpha = 0.18f),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = cyber.youtubeAccent,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.youtubeTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = strings.youtubeSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onSubscribeClick,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = cyber.youtubeAccent,
                    contentColor = Color.White
                )
            ) {
                Icon(Icons.Rounded.Subscriptions, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.youtubeSubscribeBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = onOpenChannelClick,
                modifier = Modifier.weight(1f)
            ) {
                Text(strings.youtubeOpenChannelBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = strings.youtubeDisclaimer,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
        )
    }
}
