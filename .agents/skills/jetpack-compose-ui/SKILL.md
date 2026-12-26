---
name: jetpack-compose-ui
description: Jetpack Compose Material 3 architecture, adaptive navigation (bottom bar + rail), animations, state hoisting, and recomposition performance for CyberMux.
---
# Jetpack Compose UI (CyberMux)

## Purpose
Build CyberMux's responsive, fluid, low-jank Jetpack Compose Material 3 user interface supporting phones, foldables, and tablets in both LTR (English) and RTL (Persian).

## Relevant Documentation
- Jetpack Compose Architecture: https://developer.android.com/develop/ui/compose/architecture
- Adaptive Layouts (`NavigationSuiteScaffold` / WindowSizeClass): https://developer.android.com/develop/ui/compose/layouts/adaptive
- Compose Performance Best Practices: https://developer.android.com/develop/ui/compose/performance

## Engineering Rules
1. Follow Unidirectional Data Flow (UDF): composables accept immutable `UiState` and event callbacks; ViewModels hold `StateFlow`.
2. Use adaptive navigation: compact width uses CyberMux's floating water-drop glassmorphism bottom bar; medium/expanded widths use an adaptive `NavigationRail`.
3. Enable `enableEdgeToEdge()` and respect `WindowInsets` (`statusBars`, `navigationBars`, `ime`) so no control is obscured by system bars.
4. Annotate immutable UI models with `@Immutable` / `@Stable` and provide stable `key = { it.id }` in every `LazyColumn` / `LazyRow`.
5. Keep animation loops GPU-friendly: use `graphicsLayer {}` and `drawBehind {}` instead of triggering layout passes on every animation frame.
6. Every screen must provide clear Loading, Empty, Error (with actionable retry), and Success states.

## Implementation Procedures
1. Define tokens in `:core:designsystem` (`CyberMuxTheme`, `CyberColors`, `CyberTypography`, `CyberShapes`, `GlassCard`, `WaterDropNavBar`, `AnimatedConnectOrb`).
2. Read high-frequency metrics (speed, duration, pulse alpha) inside deferred lambda modifiers (`drawWithCache`, `graphicsLayer`) to keep recomposition counts near zero.
3. Provide `@Preview` annotations for both Light/Dark and EN/FA (RTL) configurations.

## Testing Requirements
- Verify navigation across all 6 main destinations (Home, Clean IP, Cloudflare, Aether, Tor, Settings) plus AI Diagnostics and Admin screens.
- Verify dark/light theme toggling and dynamic color fallback without crashes.
- Run Compose UI/unit state tests for all screen ViewModels.

## Common Errors & Troubleshooting
- **Infinite recomposition with `LazyColumn` metrics**: Pass immutable snapshots throttled to 1 Hz for throughput/duration counters.
- **RTL mirroring bugs**: Use `Arrangement.Start` / `Alignment.Start` / `padding(start = ..., end = ...)` instead of `Left`/`Right`.

## Security Considerations
- Apply `WindowManager.LayoutParams.FLAG_SECURE` when displaying sensitive Cloudflare API tokens, private keys, or Admin session credentials.
- Mask secret fields with `PasswordVisualTransformation()` and never auto-copy private keys to clipboard without explicit user tap.
