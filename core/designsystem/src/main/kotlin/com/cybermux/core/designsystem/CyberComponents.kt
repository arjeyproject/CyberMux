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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AppLanguage
import com.cybermux.core.model.TunnelState

/**
 * Original CyberMux geometric Prism-Mux brand symbol.
 * Two opposing multiplexed signal streams converging around a central nexus core.
 * Zero generic shields or padlocks — crisp legibility from 18dp to 108dp.
 * Adapts to Black + Orange (dark) and White + Bubblegum Green (light).
 */
@Composable
fun CyberMuxLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    forceDarkPalette: Boolean = false
) {
    val cyber = LocalCyberColors.current
    val primary = if (forceDarkPalette) CyberPalette.CyberOrange else cyber.accentPrimary
    val secondary = if (forceDarkPalette) CyberPalette.CyberOrangeGlow else cyber.accentSecondary
    val contrastStream = if (forceDarkPalette || cyber.isDark) Color.White else CyberPalette.TextPrimaryLight

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        // Left multiplexed signal stream (Brand Accent)
        val leftStream = Path().apply {
            moveTo(w * 0.06f, h * 0.17f)
            lineTo(w * 0.25f, h * 0.17f)
            lineTo(w * 0.40f, h * 0.50f)
            lineTo(w * 0.25f, h * 0.83f)
            lineTo(w * 0.06f, h * 0.83f)
            lineTo(w * 0.21f, h * 0.50f)
            close()
        }
        drawPath(path = leftStream, color = primary)

        // Right opposing counter-stream (Crisp Contrast)
        val rightStream = Path().apply {
            moveTo(w * 0.94f, h * 0.17f)
            lineTo(w * 0.75f, h * 0.17f)
            lineTo(w * 0.60f, h * 0.50f)
            lineTo(w * 0.75f, h * 0.83f)
            lineTo(w * 0.94f, h * 0.83f)
            lineTo(w * 0.79f, h * 0.50f)
            close()
        }
        drawPath(path = rightStream, color = contrastStream)

        // Central quantum nexus diamond core
        val nexusCore = Path().apply {
            moveTo(w * 0.50f, h * 0.32f)
            lineTo(w * 0.565f, h * 0.50f)
            lineTo(w * 0.50f, h * 0.68f)
            lineTo(w * 0.435f, h * 0.50f)
            close()
        }
        drawPath(path = nexusCore, color = secondary)
    }
}

/**
 * Matching MuxVpn geometric wordmark (`Mux` + accented `Vpn`).
 */
@Composable
fun CyberMuxWordmark(
    modifier: Modifier = Modifier,
    forceDarkPalette: Boolean = false
) {
    val cyber = LocalCyberColors.current
    val primary = if (forceDarkPalette) CyberPalette.CyberOrange else cyber.accentPrimary
    val mainText = if (forceDarkPalette) Color.White else MaterialTheme.colorScheme.onBackground

    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = mainText, fontWeight = FontWeight.Bold)) {
                append("Mux")
            }
            withStyle(SpanStyle(color = primary, fontWeight = FontWeight.ExtraBold)) {
                append("Vpn")
            }
        },
        style = MaterialTheme.typography.titleLarge,
        letterSpacing = (-0.4).sp,
        modifier = modifier
    )
}

/**
 * Compact top app bar with hamburger drawer button, CyberMux brand mark/title, and optional status pill.
 */
@Composable
fun CyberTopAppBar(
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val strings = LocalCyberStrings.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            IconButton(
                onClick = onOpenDrawer
            ) {
                Icon(
                    imageVector = CyberIcons.Menu,
                    contentDescription = strings.drawerMenuDesc,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(23.dp)
                )
            }
            if (title == null) {
                CyberMuxLogoMark(size = 28.dp)
                CyberMuxWordmark()
            } else {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        trailing?.invoke()
    }
}

@Immutable
data class CyberDrawerItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val badge: String? = null,
    val selected: Boolean = false,
    val onClick: () -> Unit
)

@Immutable
data class CyberDrawerSection(
    val title: String,
    val items: List<CyberDrawerItem>
)

/**
 * Premium categorized hamburger navigation drawer sheet.
 * Smooth rounded container, live status header, subtle dividers, 48dp+ touch targets, full RTL support.
 */
@Composable
fun CyberNavigationDrawerContent(
    tunnelState: TunnelState,
    versionLabel: String,
    sections: List<CyberDrawerSection>,
    modifier: Modifier = Modifier
) {
    val cyber = LocalCyberColors.current
    val strings = LocalCyberStrings.current
    val (statusText, statusColor) = when (tunnelState) {
        is TunnelState.Connected -> strings.statusConnected to cyber.connected
        is TunnelState.Connecting -> strings.statusConnecting to cyber.connecting
        is TunnelState.Reconnecting -> strings.statusReconnecting to cyber.connecting
        TunnelState.Disconnecting -> strings.statusDisconnecting to cyber.connecting
        is TunnelState.Error -> strings.statusError to cyber.error
        TunnelState.Disconnected -> strings.statusDisconnected to MaterialTheme.colorScheme.onSurfaceVariant
    }

    ModalDrawerSheet(
        modifier = modifier
            .width(304.dp)
            .fillMaxHeight(),
        drawerContainerColor = if (cyber.isDark) CyberPalette.PitchBlack else Color.White,
        drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Brand header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cyber.cardSurface,
                        border = BorderStroke(1.dp, cyber.cardBorder),
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CyberMuxLogoMark(size = 30.dp)
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        CyberMuxWordmark()
                        Text(
                            text = versionLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(text = statusText, color = statusColor)
            }

            HorizontalDivider(color = cyber.cardBorder, thickness = 1.dp)

            // Categorized scrollable sections
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                sections.forEachIndexed { sectionIndex, section ->
                    if (sectionIndex > 0) {
                        HorizontalDivider(
                            color = cyber.cardBorder.copy(alpha = 0.7f),
                            thickness = 1.dp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                        )
                    }
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = cyber.accentPrimary,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                    section.items.forEach { item ->
                        val bg = if (item.selected) {
                            cyber.accentPrimary.copy(alpha = if (cyber.isDark) 0.16f else 0.14f)
                        } else {
                            Color.Transparent
                        }
                        val tint = if (item.selected) {
                            cyber.accentPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                        val iconTint = if (item.selected) {
                            cyber.accentPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(bg)
                                .then(
                                    if (item.selected) {
                                        Modifier.border(
                                            1.dp,
                                            cyber.accentPrimary.copy(alpha = 0.35f),
                                            RoundedCornerShape(14.dp)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable(onClick = item.onClick)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = tint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (!item.badge.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = cyber.cardSecondary,
                                    border = BorderStroke(1.dp, cyber.cardBorder)
                                ) {
                                    Text(
                                        text = item.badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cyber.accentPrimary,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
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
 * Large circular Connect button with purposeful motion: subtle glow at rest, orbital ring while
 * connecting, emerald pulse when connected, and clear visual distinction between VPN Mode and
 * Proxy-only Mode. Debounces repeated taps while connecting/disconnecting.
 */
@Composable
fun AnimatedConnectOrb(
    tunnelState: TunnelState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    connectionMode: com.cybermux.core.model.ConnectionMode = com.cybermux.core.model.ConnectionMode.VPN
) {
    val cyber = LocalCyberColors.current
    val strings = LocalCyberStrings.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val isConnected = tunnelState is TunnelState.Connected
    val isDisconnecting = tunnelState is TunnelState.Disconnecting
    val isConnecting = tunnelState is TunnelState.Connecting ||
        tunnelState is TunnelState.Reconnecting ||
        isDisconnecting
    val isError = tunnelState is TunnelState.Error
    val isProxyOnly = if (tunnelState is TunnelState.Connected) {
        !tunnelState.isDeviceWideVpn
    } else {
        connectionMode == com.cybermux.core.model.ConnectionMode.PROXY_ONLY
    }

    val targetColor = when {
        isConnected && isProxyOnly -> cyber.connecting
        isConnected -> cyber.connected
        isConnecting -> cyber.connecting
        isError -> cyber.error
        isProxyOnly -> cyber.accentSecondary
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
        isDisconnecting -> strings.statusDisconnecting
        isConnected -> strings.tapToDisconnect
        isConnecting -> strings.statusConnecting
        else -> strings.tapToConnect
    }
    val modeBadgeText = if (isProxyOnly) "PROXY" else "VPN"
    val stateDesc = when (tunnelState) {
        is TunnelState.Connected -> "${strings.statusConnected} ($modeBadgeText)"
        is TunnelState.Connecting -> strings.statusConnecting
        is TunnelState.Reconnecting -> strings.statusReconnecting
        TunnelState.Disconnecting -> strings.statusDisconnecting
        is TunnelState.Error -> strings.statusError
        TunnelState.Disconnected -> "${strings.statusDisconnected} ($modeBadgeText)"
    }

    Box(
        modifier = modifier
            .size(180.dp)
            .scale(pressScale)
            .semantics {
                role = Role.Button
                contentDescription = actionLabel
                stateDescription = stateDesc
            }
            .clickable(
                enabled = !isDisconnecting,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension * 0.36f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (cyber.isDark) 0.25f else 0.16f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = size.minDimension * 0.50f
                ),
                radius = size.minDimension * 0.50f,
                center = center
            )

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

            // Outer mode ring: continuous for VPN Mode, segmented arcs for Proxy-only Mode
            val ringRadius = baseRadius + 9.dp.toPx()
            if (isProxyOnly) {
                for (deg in 0 until 360 step 30) {
                    drawArc(
                        color = accentColor.copy(alpha = 0.42f),
                        startAngle = deg.toFloat(),
                        sweepAngle = 16f,
                        useCenter = false,
                        topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                        size = Size(ringRadius * 2f, ringRadius * 2f),
                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            } else {
                drawCircle(
                    color = accentColor.copy(alpha = 0.30f),
                    radius = ringRadius,
                    center = center,
                    style = Stroke(width = 1.4.dp.toPx())
                )
            }

            if (isConnecting) {
                drawArc(
                    color = accentColor,
                    startAngle = sweepAngle,
                    sweepAngle = 96f,
                    useCenter = false,
                    topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                    size = Size(ringRadius * 2f, ringRadius * 2f),
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        Surface(
            modifier = Modifier.size(124.dp),
            shape = CircleShape,
            color = if (cyber.isDark) CyberPalette.CharcoalSurface else Color.White,
            border = BorderStroke(2.4.dp, accentColor),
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
                    imageVector = if (isProxyOnly) CyberIcons.Hub else CyberIcons.Power,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                Spacer(modifier = Modifier.height(3.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = accentColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = modeBadgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                    )
                }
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
 * Floating capsule bottom navigation bar for the 3 primary sections (Home, Profiles, Settings).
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
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cyber = LocalCyberColors.current
    val strings = LocalCyberStrings.current
    NavigationRail(
        modifier = modifier,
        containerColor = cyber.cardSurface,
        header = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 10.dp)
            ) {
                IconButton(onClick = onOpenDrawer) {
                    Icon(
                        imageVector = CyberIcons.Menu,
                        contentDescription = strings.drawerMenuDesc,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                CyberMuxLogoMark(size = 32.dp)
            }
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
