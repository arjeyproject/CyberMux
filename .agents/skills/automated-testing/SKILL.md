---
name: automated-testing
description: Automated testing strategy for CyberMux covering JVM unit tests, coroutine state tests, protocol parsers, scanner scoring, Worker tests, and Android Lint/UI verification.
---
# Automated Testing (CyberMux)

## Purpose
Guarantee that every critical CyberMux subsystem—endpoint scanner, IP scorer, ISP fingerprint detector, WireGuard/sing-box config parsers, VPN state machine, Cloudflare Worker API & error diagnostics, localization, theme switching, navigation, and Admin authorization—is continuously verified by automated tests.

## Relevant Documentation
- Testing Apps on Android: https://developer.android.com/training/testing
- Testing Kotlin Coroutines: https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-test/

## Engineering Rules
1. Never mark an untested subsystem as production-ready.
2. Keep pure domain/crypto/scanner/parser/scorer/state-machine logic in JVM-testable modules so the full suite runs fast (`< 30s`) in CI without needing an emulator.
3. Required automated test suites:
   - `EndpointScorerTest` & `EndpointPoolTest`: stratified sampling, ISP-aware partitioning, score calculation, status honesty (`VERIFIED` vs `UNAVAILABLE`).
   - `IspDetectorTest` & `IpIntelligenceParserTest`: multi-provider fallback parsing, malformed payloads, IP classification.
   - `ConfigParserTest`: WireGuard `.conf`, VLESS/VMess/Trojan/SS/Hysteria2 URIs, injection rejection, malformed config handling.
   - `VpnStateMachineTest`: truthful transitions, failure recovery, automatic reconnect backoff, revoke cleanup.
   - `CloudflareDiagnosticsTest` & `CloudflareWorkerManagerTest`: API token scope check, Global API Key rejection, Error 1101/1102/1027/1016/52x diagnostics.
   - `LocalizationAndThemeTest`: English/Persian string completeness, RTL detection, theme mode persistence.
   - `NavigationAndAdminAuthTest`: all 6 main destinations + AI + Admin guard, session expiry, unauthorized rejection.
   - Cloudflare Worker JS tests (`backend/cloudflare-workers/`): health check, owner bootstrap, HMAC session verification, rate limiting, audit log recording.

## Implementation Procedures
1. Run `./gradlew testDebugUnitTest` across all Android/Kotlin modules.
2. Run `node --test` (or `npm test`) in `backend/cloudflare-workers/`.
3. Run `./gradlew lintDebug` and inspect XML/HTML lint reports for security, localization, and accessibility warnings.

## Testing Requirements
- 100% pass rate on all unit tests, Worker tests, and Android Lint before tagging a release.
- Document test counts and command outputs truthfully in the engineering report.

## Common Errors & Troubleshooting
- **Flaky coroutine timing tests**: Always inject `TestDispatcher` / `TestScope` and advance virtual time with `advanceTimeBy()` rather than `Thread.sleep()`.

## Security Considerations
- Use only synthetic dummy tokens/keys in test fixtures (never real credentials or real user tokens).
