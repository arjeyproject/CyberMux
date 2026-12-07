# CyberMux

> **CyberMux 2.0.0** — the Aether engine with the CyberMux kit: proxy chains by country, censorship
> diagnostics, config radar, clean-IP scanner and a bilingual (English / فارسی RTL) UI.

<p align="center">
  <a href="https://www.youtube.com/@CyberMux">YouTube · CyberMux</a>
</p>

<p align="center">
  <img alt="version" src="https://img.shields.io/badge/version-2.0.0-8B5CF6?style=flat-square">
  <img alt="engine core" src="https://img.shields.io/badge/engine%20core-2.4.0-22D3EE?style=flat-square">
  <img alt="min Android" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square">
  <img alt="license" src="https://img.shields.io/badge/license-AGPL--3.0-F59E0B?style=flat-square">
</p>

---

## What CyberMux adds on top of Aether

CyberMux is a fork of [QW-AI-Code/Aether](https://github.com/QW-AI-Code/Aether) (itself credited to
CluvexStudio/Aether). Everything Aether ships stays: the engine (WARP / WireGuard / MASQUE / Gool),
Tor with bridges, Psiphon, Xray custom configs, split tunneling, kill switch, VPN sharing, the
Gemini assistant. The CyberMux kit adds:

* **Splash on every launch** with the CyberMux channel card, an English/فارسی language switch.
* **Tools hub** (in-app, bilingual):
  1. **Proxy chain by country** — loads free proxies for a chosen country (proxifly lists), TCP-tests
     them, verifies a proxy really relays (exit-IP check) and pins it; a local SOCKS5 relay
     `127.0.0.1:1090` chains Aether/Tor → proxy 1 → proxy 2. Fixed-IP mode switches only when the
     pinned proxy dies.
  2. **Censorship diagnostics** — DNS poisoning, TCP blocking and SNI filtering detection with
     setting recommendations.
  3. **Exit IP and leak check** — direct vs chain, country, IPv6 exposure.
  4. **Config radar** — VLESS/VMess/Trojan/SS links or a subscription URL, parsed and ranked by latency.
  5. **Clean IP scanner** — samples Cloudflare ranges with a real TLS handshake.
  6. **Panic wipe** — erases all app data on demand.
* **App identity**: name `CyberMux`, package `com.cybermux.app`, an "M" monogram launcher icon.

## Build

    bash scripts/build-natives.sh       # tunnel core, engine (Rust), Psiphon, Xray
    bash scripts/generate-keystore.sh    # or let CI persist its keystore
    ./gradlew :app:assembleRelease

Or push to your own GitHub fork and let Actions build signed APKs (this repository's workflow does
it on every push to `main` / tag `v*`).

## License

AGPL-3.0 (inherited from Aether). Keep `LICENSE` and `THIRD_PARTY_NOTICES.md` intact and publish
your source. Credit QW-AI-Code/Aether and CluvexStudio/Aether.
