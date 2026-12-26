---
name: kotlin-best-practices
description: Idiomatic Kotlin 2.x, Coroutines, StateFlow, immutable domain models, structured concurrency, and null-safe error handling rules for CyberMux.
---
# Kotlin Best Practices (CyberMux)

## Purpose
Ensure all CyberMux Kotlin code is thread-safe, idiomatic, deterministic, testable, and resilient under unstable mobile network conditions.

## Relevant Documentation
- Kotlin Coding Conventions: https://kotlinlang.org/docs/coding-conventions.html
- Kotlin Coroutines Best Practices: https://developer.android.com/kotlin/coroutines/coroutines-best-practices
- Kotlinx Serialization: https://github.com/Kotlin/kotlinx.serialization

## Engineering Rules
1. Use immutable `data class` and `sealed interface` hierarchies for UI state, VPN connection states, scanner results, and engine errors.
2. Never swallow `CancellationException` in `try/catch`; rethrow it immediately or use `runCatchingCancellable`.
3. Inject `CoroutineDispatcher`s into repositories, scanners, and engines so unit tests can run deterministically with `StandardTestDispatcher`.
4. Prefer `StateFlow` for persistent UI/service state and `SharedFlow(extraBufferCapacity = 64)` for one-off events or diagnostic log lines.
5. Never use `GlobalScope` or non-null assertions (`!!`) on network responses or user-imported configurations.
6. Validate all external inputs (endpoints, ports, CIDR ranges, Base64 keys, URLs) at boundary constructors or parsers.

## Implementation Procedures
1. Model explicit domain states: e.g., `TunnelState.Disconnected`, `TunnelState.Connecting(stage, progress)`, `TunnelState.Connected(metrics)`, `TunnelState.Reconnecting(attempt)`, `TunnelState.Error(code, userMessage, remediation)`.
2. Wrap all network calls with `withTimeout(timeoutMs)` and bounded concurrency (`Semaphore(permits)`).
3. Redact secrets in `toString()` overrides on credential/token/key models so sensitive fields can never be serialized to logcat.

## Testing Requirements
- Every state machine, parser, scorer, and repository must have JUnit 5 / JUnit 4 + `kotlinx-coroutines-test` unit tests covering success, timeout, cancellation, and malformed inputs.
- Enforce zero compiler warnings on new domain code where feasible.

## Common Errors & Troubleshooting
- **Coroutine leak on screen exit**: Collect `StateFlow` in Compose via `collectAsStateWithLifecycle()` rather than raw `collectAsState()`.
- **Swallowed cancellation hangs scanner stop button**: Check `if (e is CancellationException) throw e` before converting exceptions to domain errors.

## Security Considerations
- Zeroize byte arrays containing WireGuard private keys when disposed if stored in memory buffers.
- Avoid `java.io.Serializable`; use `@Serializable` (`kotlinx.serialization.json.Json { ignoreUnknownKeys = true }`) with explicit schemas.
