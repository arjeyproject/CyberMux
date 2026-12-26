---
name: cloudflare-workers
description: Building resilient, free-tier Cloudflare Workers with strict error handling, timeouts, D1/KV bindings, least-privilege API usage, and diagnostics for errors 1101, 1102, 1027, 1016, and 52x.
---
# Cloudflare Workers Engineering (CyberMux)

## Purpose
Design and operate CyberMux's personal Worker deployment templates and free-tier Admin/Diagnostics Worker backend on Cloudflare Workers with production reliability, structured error handling, and transparent platform limitations.

## Relevant Documentation
- Cloudflare Workers Docs: https://developers.cloudflare.com/workers/
- Workers Runtime Limits (Free vs Paid): https://developers.cloudflare.com/workers/platform/limits/
- Cloudflare 1xxx & 52x Error Codes: https://developers.cloudflare.com/support/troubleshooting/http-status-codes/

## Engineering Rules
1. Use ES Module (`export default { async fetch(request, env, ctx) }`) syntax with explicit `compatibility_date` and `nodejs_compat` only if strictly needed.
2. Wrap top-level `fetch` handlers in `try/catch` and return structured JSON errors with correlation `requestId` to prevent unhandled Error 1101 crashes.
3. Enforce explicit `AbortSignal.timeout(ms)` on every outbound `fetch()` call to prevent hanging promises and CPU/wall-clock exhaustion (Error 1102).
4. Stay well within Free Plan limits (10ms CPU time per request, 100,000 requests/day, KV 1,000 writes/day); avoid heavy synchronous crypto loops or large in-memory buffers.
5. Never advertise a standard Cloudflare HTTP Worker as a raw UDP VPN server or general IP tunnel; clearly document supported HTTP/HTTPS/WebSocket capabilities and limits.

## Implementation Procedures
1. Every CyberMux Worker template must expose:
   - `GET /health` -> `{ status: "ok", version, colo, timestamp, checks }`
   - `GET /diagnostics` -> returns Worker ray ID, edge colo (`request.cf.colo`), client ASN/country metadata (no secret leakage)
   - Strict CORS, security headers (`X-Content-Type-Options: nosniff`, `Cache-Control: no-store`), and bearer/HMAC authentication for privileged routes.
2. Implement client-side diagnostic classification for Cloudflare errors:
   - **1101**: Uncaught JS exception, unresolved promise, missing `return new Response(...)`, or broken import/binding.
   - **1102**: Worker exceeded CPU time or memory limit -> optimize payload size / move heavy work off-Worker.
   - **1027**: Free tier daily request quota exceeded -> wait for daily UTC reset or upgrade plan.
   - **1016**: Origin DNS error -> CNAME/A record points to unresolvable host.
   - **520–526**: Origin connectivity/timeout/TLS failure -> inspect origin firewall, SSL/TLS mode, and reachability.

## Testing Requirements
- Run Vitest / Node unit tests against Worker route handlers, auth middleware, rate limiting, and error classification.
- Verify `/health` and error paths locally and against deployed Worker preview/production URLs.

## Common Errors & Troubleshooting
- **Error 1101 after deployment**: Verify all bound KV/D1/Secret names exist in `env` before dereferencing (`if (!env.ADMIN_KV)`).
- **Promise hanging after response**: Pass background tasks to `ctx.waitUntil(...)` instead of floating promises.

## Security Considerations
- Store all secrets (`ADMIN_BOOTSTRAP_HASH`, `JWT_SIGNING_KEY`) via Cloudflare Worker Secrets (`wrangler secret put`), never in `wrangler.jsonc` or source code.
- Enforce constant-time HMAC/SHA-256 comparison (`crypto.subtle.timingSafeEqual`) for admin tokens and bootstrap codes.
