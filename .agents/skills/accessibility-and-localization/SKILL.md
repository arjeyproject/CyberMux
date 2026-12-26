---
name: accessibility-and-localization
description: Bilingual English (default, LTR) and Persian/Farsi (RTL) localization, per-app language switching, WCAG AA contrast, and TalkBack accessibility standards for CyberMux.
---
# Accessibility and Localization (CyberMux)

## Purpose
Ensure every screen, dialog, notification, and error message in CyberMux works seamlessly in both **English (default, LTR)** and **Persian / فارسی (RTL)** while meeting WCAG 2.1 AA accessibility standards.

## Relevant Documentation
- Per-App Language Preferences (Android 13+ & AndroidX AppCompat): https://developer.android.com/guide/topics/resources/app-languages
- Compose Accessibility: https://developer.android.com/develop/ui/compose/accessibility
- Supporting RTL Layouts: https://developer.android.com/training/basics/supporting-devices/languages

## Engineering Rules
1. Default language is **English (`en`)**; full secondary language is **Persian (`fa`)** with natural, clear Persian terminology (never broken machine-translated strings).
2. Store all user-facing strings in `res/values/strings.xml` and `res/values-fa/strings.xml` (and/or synchronized Compose `CyberStrings` provider) with 100% key parity checked by automated tests.
3. Explicitly provide `CompositionLocalProvider(LocalLayoutDirection provides if (isPersian) LayoutDirection.Rtl else LayoutDirection.Ltr)` AND sync `AppCompatDelegate.setApplicationLocales(...)` so both Compose layouts and system dialogs/notifications reflect the chosen language immediately without restarting the app.
4. Keep IP addresses, ports, CIDRs, URLs, latency numbers (`42 ms`), and technical error codes (`1101`, `AS13335`) explicitly LTR (`BidiFormatter` / directional isolate) inside Persian RTL sentences so numbers and IP octets never reverse!
5. Ensure minimum touch targets of `48.dp × 48.dp`, `contentDescription` on every interactive icon/orb, `semantics { stateDescription = ... }` on the Connect button, and contrast ratio `>= 4.5:1` for body text in both Dark and Light themes.

## Implementation Procedures
1. Declare `android:supportsRtl="true"` in `AndroidManifest.xml` and `locales_config.xml` with `en` and `fa`.
2. Use directional modifiers (`padding(start = ..., end = ...)`, `Icons.AutoMirrored.Filled.ArrowBack`) everywhere.
3. Format connection duration (`00:12:45`), speeds (`12.4 Mbps`), and IP endpoints using explicit LTR directional marks when displayed in Persian.

## Testing Requirements
- Automated parity test asserting every English string key exists in Persian (`values-fa/strings.xml`) with non-empty localized text.
- Automated RTL layout direction assertion when language switches between `EN` and `FA`.

## Common Errors & Troubleshooting
- **Reversed IP addresses in RTL (`1.1.1.1:2408` rendering awkwardly)**: Wrap IP:port strings with Unicode LRI/PDI (`\u2066...\u2069`) or render inside `LayoutDirection.Ltr` `CompositionLocalProvider`.

## Security Considerations
- Ensure localized error messages remain clear and never leak raw English stack traces or token fragments to users.
