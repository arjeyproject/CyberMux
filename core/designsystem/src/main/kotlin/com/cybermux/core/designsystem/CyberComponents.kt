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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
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
import androidx.compose.ui.draw.shadow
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
 * Original CyberMux hexagonal quantum-shield vector brand mark.
 * Adapts seamlessly to Black + Orange (dark) and White + Bubblegum Green (light).
 */
@Composable
fun CyberMuxLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    forceDarkPalette: Boolean = false
) {
    val cyber = LocalCyberColors.current
    val primary = if (forceDarkPalette) CyberPalette.CyberOrange else cyber.accentPrimary
    val secondary = if (forceDarkPalette) CyberPalette.CyberOrangeGlow else cyber.accentSecondary
    val innerStroke = if (forceDarkPalette || cyber.isDark) Color.White else CyberPalette.TextPrimaryLight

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
                colors = listOf(primary.copy(alpha = 0.22f), secondary.copy(alpha = 0.12f)),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            )
        )
        drawPath(
            path = hex,
            brush = Brush.linearGradient(
                colors = listOf(secondary, primary),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            ),
            style = Stroke(width = w * 0.068f, join = StrokeJoin.Round)
        )

        val mux = Path().apply {
            moveTo(cx - r * 0.45f, cy + r * 0.27f)
            lineTo(cx - r * 0.21f, cy - r * 0.27f)
            lineTo(cx, cy + r * 0.07f)
            lineTo(cx + r * 0.21f, cy - r * 0.27f)
            lineTo(cx + r * 0.45f, cy + r * 0.27f)
        }
        drawPath(
            path = mux,
            brush = Brush.horizontalGradient(listOf(innerStroke, primary)),
            style = Stroke(width = w * 0.076f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        drawCircle(
            color = primary,
            radius = w * 0.068f,
            center = Offset(cx, cy + r * 0.34f)
        )
    }
}

/**
 * Clean, minimalist elevated card respecting Dark (Charcoal + hairline border) and Light (White + soft shadow) themes.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    accentBorder: Color? = null,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val cyber = LocalCyberColors.current
    val shape = RoundedCornerShape(18.dp)
    val borderColor = accentBorder ?: cyber.cardBorder

    Surface(
        modifier = modifier,
        shape = shape,
        color = cyber.cardSurface,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (cyber.isDark) 0.dp else 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

/**
 * Compact, tactile Connect button with purposeful motion: subtle glow at rest, orbital ring while connecting,
 * emerald pulse when connected.
 */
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
        else -> cyber.accentPrimary
    }
    val accentColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(320),
        label = "orbColor"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "orbScale"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "orbAnim")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isConnecting) 1200 else 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulsePhase"
    )
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbitSweep"
    )

    val actionLabel = when {
        isConnected -> strings.tapToDisconnect
        isConnecting -> strings.statusConnecting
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
            .size(172.dp)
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
            val baseRadius = size.minDimension * 0.36f

            // Subtle ambient glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (cyber.isDark) 0.24f else 0.16f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = size.minDimension * 0.50f
                ),
                radius = size.minDimension * 0.50f,
                center = center
            )

            // Active expanding ring only when connecting or connected
            if (isConnected || isConnecting) {
                val haloRadius = baseRadius + (size.minDimension * 0.13f * pulse)
                val haloAlpha = (1f - pulse) * 0.42f
                drawCircle(
                    color = accentColor.copy(alpha = haloAlpha),
                    radius = haloRadius,
                    center = center,
                    style = Stroke(width = 2.5.dp.toPx())
                )
            }

            // Crisp outer boundary ring
            drawCircle(
                color = accentColor.copy(alpha = 0.28f),
                radius = baseRadius + 8.dp.toPx(),
                center = center,
                style = Stroke(width = 1.25.dp.toPx())
            )

            // Orbital progress sweep while connecting
            if (isConnecting) {
                val arcRadius = baseRadius + 8.dp.toPx()
                drawArc(
                    color = accentColor,
                    startAngle = sweepAngle,
                    sweepAngle = 96f,
                    useCenter = false,
                    topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
                    size = Size(arcRadius * 2f, arcRadius * 2f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        // Tactile center disk
        Surface(
            modifier = Modifier.size(120.dp),
            shape = CircleShape,
            color = if (cyber.isDark) CyberPalette.CharcoalSurface else Color.White,
            border = BorderStroke(2.2.dp, accentColor),
            shadowElevation = if (cyber.isDark) 10.dp else 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                accentColor.copy(alpha = if (isConnected) 0.18f else 0.10f),
                                Color.Transparent
                            )
                        )
                    ),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = CyberIcons.Power,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(38.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp)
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
 * Rebuilt sleek floating capsule bottom navigation bar for 3 primary sections (Home, Settings, About).
 * Smooth animated pill indicator, generous 48dp+ touch targets, zero lag, debounced selection.
 */
@Composable
fun WaterDropNavigationBar(
    items: List<NavDestinationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val cyber = LocalCyberColors.current
    val barShape = RoundedCornerShape(26.dp)
    val barBg = if (cyber.isDark) CyberPalette.CharcoalSurface.copy(alpha = 0.96f) else Color.White.copy(alpha = 0.98f)
    val barBorder = if (cyber.isDark) CyberPalette.DarkHairline else CyberPalette.LightHairline

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .shadow(
                    elevation = if (cyber.isDark) 12.dp else 8.dp,
                    shape = barShape,
                    ambientColor = if (cyber.isDark) Color.Black else cyber.accentPrimary.copy(alpha = 0.22f),
                    spotColor = if (cyber.isDark) Color.Black else cyber.accentPrimary.copy(alpha = 0.18f)
                )
                .clip(barShape)
                .background(barBg)
                .border(BorderStroke(1.dp, barBorder), barShape)
                .padding(6.dp)
        ) {
            val itemCount = items.size.coerceAtLeast(1)
            val safeIndex = selectedIndex.coerceIn(0, itemCount - 1)
            val slotWidth = maxWidth / itemCount
            val indicatorOffset by animateDpAsState(
                targetValue = slotWidth * safeIndex,
                animationSpec = spring(
                    dampingRatio = 0.80f,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "navPillOffset"
            )

            // Smooth sliding active capsule
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(slotWidth)
                    .height(52.dp)
                    .padding(horizontal = 2.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(cyber.accentPrimary.copy(alpha = if (cyber.isDark) 0.18f else 0.16f))
                    .border(
                        width = 1.dp,
                        color = cyber.accentPrimary.copy(alpha = if (cyber.isDark) 0.45f else 0.35f),
                        shape = RoundedCornerShape(20.dp)
                    )
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, item ->
                    val selected = index == safeIndex
                    val tint by animateColorAsState(
                        targetValue = if (selected) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(180),
                        label = "navTint_$index"
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .semantics {
                                role = Role.Tab
                                contentDescription = item.label
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    if (!selected) onSelect(index)
                                }
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelMedium,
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
        containerColor = cyber.cardSurface,
        header = {
            CyberMuxLogoMark(size = 36.dp, modifier = Modifier.padding(vertical = 14.dp))
        }
    ) {
        items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            NavigationRailItem(
                selected = selected,
                onClick = { if (!selected) onSelect(index) },
                icon = { Icon(item.icon, contentDescription = item.label, modifier = Modifier.size(22.dp)) },
                label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = cyber.accentPrimary,
                    selectedTextColor = cyber.accentPrimary,
                    indicatorColor = cyber.accentPrimary.copy(alpha = 0.16f),
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.38f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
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
    accent: Color = LocalCyberColors.current.accentPrimary
) {
    val cyber = LocalCyberColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = cyber.cardSecondary,
        border = BorderStroke(1.dp, cyber.cardBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    iconTint: Color = LocalCyberColors.current.accentPrimary
) {
    val cyber = LocalCyberColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = iconTint.copy(alpha = 0.13f),
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!badge.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = cyber.cardSecondary,
                border = BorderStroke(1.dp, cyber.cardBorder)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = cyber.accentPrimary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Icon(
            imageVector = CyberIcons.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}
