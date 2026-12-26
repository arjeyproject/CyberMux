---
name: premium-mobile-ui-design
description: CyberMux visual brand identity, dark cybersecurity aesthetic, subtle glassmorphism, water-drop adaptive navigation, animated connection orb, and vector iconography.
---
# Premium Mobile UI Design (CyberMux)

## Purpose
Define and enforce CyberMux's original, recognizable cybersecurity brand aesthetic—dark obsidian surfaces, luminous cyan-emerald & electric-violet accents, subtle frosted glassmorphism, fluid water-drop navigation, and crisp vector iconography—without copying any existing VPN brand.

## Relevant Documentation
- Material Design 3 Guidelines: https://m3.material.io/
- Adaptive Android Launcher Icons: https://developer.android.com/develop/ui/views/launch/icon_design_adaptive

## Engineering Rules
1. **Original CyberMux Brand Identity**:
   - **Logo**: Custom vector geometric hexagonal cyber-shield with intersecting multiplexed signal arcs forming an abstract "CM" / quantum node glyph (`ic_cybermux_logo.xml`, `ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`).
   - **Color System (Dark Default)**:
     - Deep Obsidian Canvas: `#070B14`
     - Elevated Surface: `#0E1525`
     - Glass Surface: `#141F35` (alpha `0.72` with `1.dp` luminous border `Color.White.copy(alpha = 0.08f)`)
     - Primary Electric Cyan: `#00E5FF`
     - Connected Cyber Emerald: `#00E676`
     - Connecting / Scanning Amber: `#FFB300`
     - Accent Quantum Indigo: `#6C63FF`
     - Error / Alert Coral: `#FF5252`
   - **Light Theme**: Crisp alabaster/ice-slate canvas (`#F4F7FC`), elevated white cards (`#FFFFFF`), deep sapphire-teal primary (`#007799`), preserving WCAG AA contrast.
2. **Signature Components**:
   - **Animated Connect Orb**: Multi-ring breathing halo, orbital sweep arc during Connecting, emerald pulse wave when Connected, tactile scale spring press feedback.
   - **Water-Drop Floating Navigation**: Translucent pill dock with an animated liquid droplet indicator (`animateDpAsState` + organic curved highlight) that glides smoothly between tabs on compact screens, transitioning cleanly to an adaptive glass `NavigationRail` on medium/expanded screens.
   - **Prominent YouTube Channel Card**: Tasteful glassmorphic card featuring CyberMux channel branding (`@CyberMux`), Subscribe & Open Channel actions, and transparent first-launch welcome card without deceptive verification.
3. **Zero clutter**: Keep Home screen scannable in 2 seconds—hero Connect orb + truthful status, live IP/ISP/Endpoint/Latency/Speed strip, quick engine switcher chips, and clean YouTube community card.

## Implementation Procedures
1. Implement all colors, gradients, typography scales, shapes, and reusable surfaces inside `:core:designsystem`.
2. Build adaptive launcher icons (`mipmap-anydpi-v26/ic_launcher.xml` and `ic_launcher_round.xml`) with vector foreground, gradient background, and Material You monochrome layer.
3. Respect `Settings.Global.ANIMATOR_DURATION_SCALE` / reduced motion preferences by softening pulse animations when needed.

## Testing Requirements
- Verify theme switching (`Dark`, `Light`, `System`, `Dynamic Color`) preserves legibility across every screen.
- Verify responsive switching between compact bottom bar (`< 600dp`) and adaptive navigation rail (`>= 600dp`).

## Common Errors & Troubleshooting
- **Over-blurred glass causing frame drops on budget Android phones**: Use layered translucent gradients + hairline specular top borders (`Brush.verticalGradient`) instead of expensive real-time RenderEffect blur on scrolling lists.

## Security Considerations
- Visual connection indicators must strictly reflect `TunnelState`: never animate a green "Protected / Connected" orb before real tunnel verification succeeds.
