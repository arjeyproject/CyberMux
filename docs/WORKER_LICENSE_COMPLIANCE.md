# Cloudflare Worker Licensing & Compliance Analysis (v2.2.0)

**Scope:** the `PERSONAL_BPB_FULL` Personal Edge Worker template introduced in v2.2.0
(`core/network/src/main/kotlin/com/cybermux/core/network/BpbWorkerTemplates.kt` and its
deploy/integration wiring), in relation to **BPB-Worker-Panel**.

---

## 1. Summary

| Question | Answer |
| --- | --- |
| Was BPB-Worker-Panel source code copied? | **No.** Zero lines of BPB source were copied or translated. |
| What was used from BPB? | **Architecture-level study only**: which features a production worker panel exposes (VLESS + Trojan over WebSocket, multi proxyIP fallback, NAT64 prefix dialing, authenticated subscription endpoint, health/diagnostics endpoints, ad-block routing). |
| Are the implemented wire formats proprietary to BPB? | **No.** VLESS v0 and Trojan are public, openly documented wire protocols implemented independently by XTLS/Xray-core, trojan-gfw/trojan-go, SagerNet/sing-box and others. Wire formats are facts of interoperation, not copyrightable expression. |
| Is the generated Worker code original? | **Yes.** The ES Module in `BpbWorkerTemplates.kt` was written from scratch for CyberMux, including its own SHA-224 (FIPS 180-4) implementation, parsers, fallback chain and endpoints. |
| Under which license is the generated Worker distributed? | Under CyberMux's project license — **GNU Affero General Public License v3.0** — which fully satisfies and exceeds GPL-3.0 copyleft obligations. |

## 2. Reference project facts (verified 2026-12-27)

- **Project:** [bia-pain-bache/BPB-Worker-Panel](https://github.com/bia-pain-bache/BPB-Worker-Panel)
- **License:** GNU General Public License v3.0 (`LICENSE`, verified via the repository's
  LICENSE file — "GNU GENERAL PUBLIC LICENSE / Version 3, 29 June 2007").
- **What was inspected during the study:** repository structure (`src/protocols/vless.ts`,
  `src/protocols/trojan.ts`, `src/protocols/common.ts`) to confirm (a) the Trojan-over-WS
  header layout — 56 ASCII hex chars of SHA-224(password), CRLF, CMD, ATYP, address, port,
  CRLF — and (b) the proxyIP retry pattern (direct dial → random proxyIP → NAT64 prefix).
  Inspection was for **interoperability and architecture understanding only**; the
  implementation below was produced independently.

## 3. License-compatibility analysis

1. **No copying ⇒ no GPL obligations triggered.** Copyright attaches to expression, not to
   ideas, feature lists, or protocol formats. Studying how a GPL project behaves and
   re-implementing the behavior cleanly (a "clean-room" approach) does not create a derivative
   work of that project's code.
2. **Even in the most conservative reading**, CyberMux is licensed as a whole under
   **AGPL-3.0**. The FSF's compatibility rules permit incorporating GPL-3.0-licensed code
   into an AGPL-3.0 work (GPL-3.0 → AGPL-3.0 is the allowed direction). Any hypothetical
   contribution-back concern is therefore satisfied: the Worker template and every other
   part of CyberMux remain available under AGPL-3.0 with complete corresponding source in
   this public repository.
3. **Protocol implementations are independent.** The VLESS v0 parser (version byte +
   UUID + options + command + ATYP + address + port) and the Trojan password-hash header
   follow the public protocol specifications shared across the ecosystem; our parser was
   written from the wire format, with byte-level tests (`backend/cloudflare-workers/test/
   bpb-inspired-worker.test.mjs`) pinning behavior against independently generated frames.

## 4. Obligations we accept

- The generated Worker script ships inside the CyberMux app and is compiled from this
  AGPL-3.0-licensed repository; every deployment from the app uses that same code, so
  users always receive the corresponding source via the project's public repository.
- This document and the updated `THIRD_PARTY_NOTICES.md` record the architecture-study
  reference for transparency.
- No BPB artwork, documentation text, or UI assets were used.

## 5. Honest capability boundaries (unchanged)

The generated Worker relays TCP via `cloudflare:sockets` and DNS port-53 via DoH.
Raw arbitrary UDP datagrams remain unsupported by the Cloudflare Workers platform;
`/health` and the in-app UI disclose this explicitly. Trojan over WS accepts TCP
CONNECT only (`CMD 0x01`), matching what the platform can honor.
