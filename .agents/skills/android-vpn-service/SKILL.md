---
name: android-vpn-service
description: Android VpnService lifecycle, TUN interface configuration, socket protection, split tunneling, kill switch, and truthful connection state reporting for CyberMux.
---
# Android VpnService (CyberMux)

## Purpose
Implement a truthful, leak-resistant, battery-conscious Android `VpnService` that powers CyberMux's WireGuard/WARP, Aether Core (MASQUE/Gool), sing-box, and Tor full-device tunnels.

## Relevant Documentation
- Android `VpnService` Reference: https://developer.android.com/reference/android/net/VpnService
- Android VPN Guide & Always-on VPN: https://developer.android.com/develop/connectivity/vpn

## Engineering Rules
1. Always call `VpnService.prepare(context)` before starting the service and launch the system consent `Intent` if non-null.
2. Never emit `TunnelState.Connected` until both the TUN interface (`builder.establish()`) AND the underlying protocol engine have confirmed live readiness (handshake completion, local SOCKS5 port listening + health probe, or Tor 100% bootstrap).
3. Prevent routing loops using `builder.addDisallowedApplication(context.packageName)` for child-process proxy engines (`libaether.so`, `libsingbox.so`, `libtor.so`) and `vpnService.protect(socket)` for direct UDP WireGuard/AmneziaWG sockets.
4. Set conservative MTU (`1280` for IPv6/MASQUE/WARP compatibility) and explicit DNS servers (`1.1.1.1`, `1.0.0.1`, or user-selected DoH/DNS).
5. Support per-app split tunneling (`addDisallowedApplication` or `addAllowedApplication`) and guide users to Android's native Always-On + Block Connections Without VPN for OS-enforced kill switch.
6. Handle `onRevoke()` immediately by tearing down the engine, closing the `ParcelFileDescriptor`, stopping the foreground notification, and publishing `TunnelState.Disconnected`.

## Implementation Procedures
1. Register `CyberMuxVpnService` in `AndroidManifest.xml` with `android:permission="android.permission.BIND_VPN_SERVICE"`, `android:foregroundServiceType="specialUse"`, and the `android.net.VpnService` intent filter.
2. Start foreground notification immediately on `START` action before engine startup.
3. Establish TUN with IPv4 (`172.19.0.1/30` or WARP assigned address) and optional IPv6 (`fd00:cyb:1::1/126`), route `0.0.0.0/0` (and `::/0` when IPv6 enabled).
4. Monitor `ConnectivityManager.NetworkCallback` for physical network switches (Wi-Fi <-> LTE) to trigger clean reconnection when Auto-Reconnect is enabled.

## Testing Requirements
- Unit-test VPN state machine transitions (`Idle -> Preparing -> Connecting -> Connected -> Reconnecting -> Disconnecting -> Disconnected` and error recovery).
- Test `onRevoke()` cleanup and double-start idempotency.

## Common Errors & Troubleshooting
- **`builder.establish()` returns `null`**: Consent was not granted or another Always-On VPN holds lock; surface actionable error to user.
- **Traffic loop / 0 bytes received**: Verify `addDisallowedApplication(packageName)` is applied for subprocess proxies and `protect()` is called before `connect()` on direct UDP sockets.
- **DNS leaks**: Ensure at least one DNS server is added via `builder.addDnsServer()` and Tor mode routes DNS through Tor's `DNSPort`.

## Security Considerations
- Close the TUN `ParcelFileDescriptor` in a `finally` block to avoid zombie interfaces.
- Never log packet payloads, destination domains visited by the user, or DNS queries.
