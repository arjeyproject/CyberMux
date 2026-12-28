#!/usr/bin/env bash
set -euo pipefail

# Reproducible, SHA-256-verified native engine fetcher for CyberMux.
# Downloads official unmodified releases of:
#   1. heiher/hev-socks5-tunnel v2.21.0 (MIT)        -> vpn/engines/libs/hev-socks5-tunnel.aar
#   2. CluvexStudio/Aether v2.5.0 (AGPL-3.0)         -> vpn/engines/src/main/jniLibs/<abi>/libaether.so
#   3. SagerNet/sing-box v1.14.11 (GPL-3.0)          -> vpn/engines/src/main/jniLibs/<abi>/libsingbox.so
#   4. Tor Project tor-0.4.9.5 GeoIP (CC BY-SA 4.0)  -> vpn/engines/src/main/assets/tor/geoip
#   5. Psiphon-Labs psiphon-tunnel-core v2.0.44 (GPL-3.0) -> vpn/engines/libs/psiphontunnel.aar

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CACHE_DIR="${CYBERMUX_NATIVE_CACHE:-$ROOT_DIR/.gradle/native-engines-cache}"
LIBS_DIR="$ROOT_DIR/vpn/engines/libs"
JNI_DIR="$ROOT_DIR/vpn/engines/src/main/jniLibs"

mkdir -p "$CACHE_DIR" "$LIBS_DIR" \
  "$JNI_DIR/arm64-v8a" \
  "$JNI_DIR/armeabi-v7a" \
  "$JNI_DIR/x86_64"

download_and_verify() {
  local url="$1"
  local filename="$2"
  local expected_sha256="$3"
  local dest="$CACHE_DIR/$filename"

  if [ -f "$dest" ]; then
    local existing_sha
    existing_sha="$(sha256sum "$dest" | awk '{print $1}')"
    if [ "$existing_sha" = "$expected_sha256" ]; then
      echo "[OK] Cache hit & verified: $filename"
      return 0
    fi
    rm -f "$dest"
  fi

  echo "[DL] Fetching $filename..."
  curl -fsSL --retry 3 --retry-delay 2 -o "$dest" "$url"
  local actual_sha
  actual_sha="$(sha256sum "$dest" | awk '{print $1}')"
  if [ "$actual_sha" != "$expected_sha256" ]; then
    echo "[ERROR] SHA-256 mismatch for $filename!" >&2
    echo "  Expected: $expected_sha256" >&2
    echo "  Actual:   $actual_sha" >&2
    rm -f "$dest"
    exit 1
  fi
  echo "[OK] Verified SHA-256: $filename"
}

# 1. hev-socks5-tunnel v2.21.0 (MIT)
download_and_verify \
  "https://github.com/heiher/hev-socks5-tunnel/releases/download/2.21.0/hev-socks5-tunnel.aar" \
  "hev-socks5-tunnel.aar" \
  "1bbdf035cf1185bcff63a3c8396b4949cff8cf385023d3f4d16dff786902ad34"
cp "$CACHE_DIR/hev-socks5-tunnel.aar" "$LIBS_DIR/hev-socks5-tunnel.aar"

# 2. CluvexStudio/Aether v2.5.0 (AGPL-3.0)
download_and_verify \
  "https://github.com/CluvexStudio/Aether/releases/download/v2.5.0/aether-android-arm64.tar.gz" \
  "aether-android-arm64.tar.gz" \
  "24e5ada7cab528da4c876c6686c3b67f3500a70e4a146139f18a620800c12c5f"
download_and_verify \
  "https://github.com/CluvexStudio/Aether/releases/download/v2.5.0/aether-android-armv7.tar.gz" \
  "aether-android-armv7.tar.gz" \
  "15b30531c8357da2181f693cd4d5cc99f17db03b1b8c0f1f3493b41e73ea4581"
download_and_verify \
  "https://github.com/CluvexStudio/Aether/releases/download/v2.5.0/aether-android-x86_64.tar.gz" \
  "aether-android-x86_64.tar.gz" \
  "5e821701ff77fb083f36101e3a7ed8417a38c407e204e5ff4b270c08221652df"

extract_aether() {
  local archive="$1"
  local abi="$2"
  local tmpdir
  tmpdir="$(mktemp -d)"
  tar -xzf "$CACHE_DIR/$archive" -C "$tmpdir" aether
  install -m 0755 "$tmpdir/aether" "$JNI_DIR/$abi/libaether.so"
  rm -rf "$tmpdir"
}

extract_aether "aether-android-arm64.tar.gz" "arm64-v8a"
extract_aether "aether-android-armv7.tar.gz" "armeabi-v7a"
extract_aether "aether-android-x86_64.tar.gz" "x86_64"

# 3. SagerNet/sing-box v1.14.11 (GPL-3.0)
download_and_verify \
  "https://github.com/SagerNet/sing-box/releases/download/v1.14.11/sing-box-1.14.11-android-arm64.tar.gz" \
  "sing-box-1.14.11-android-arm64.tar.gz" \
  "04aa5868820357d39117ae30ac895651338947fa8d4b1c200206ece192258406"
download_and_verify \
  "https://github.com/SagerNet/sing-box/releases/download/v1.14.11/sing-box-1.14.11-android-arm.tar.gz" \
  "sing-box-1.14.11-android-arm.tar.gz" \
  "ab58bbc2946eca4568e846bb1d03d0198c3d895970c8a8f9ef33e46ccbac4720"
download_and_verify \
  "https://github.com/SagerNet/sing-box/releases/download/v1.14.11/sing-box-1.14.11-android-amd64.tar.gz" \
  "sing-box-1.14.11-android-amd64.tar.gz" \
  "7b19a2b181be2aca66cb909ec45516b61f7057b08554487fab1d0328a0fd56da"

extract_singbox() {
  local archive="$1"
  local folder="$2"
  local abi="$3"
  local tmpdir
  tmpdir="$(mktemp -d)"
  tar -xzf "$CACHE_DIR/$archive" -C "$tmpdir" "$folder/sing-box"
  install -m 0755 "$tmpdir/$folder/sing-box" "$JNI_DIR/$abi/libsingbox.so"
  rm -rf "$tmpdir"
}

extract_singbox "sing-box-1.14.11-android-arm64.tar.gz" "sing-box-1.14.11-android-arm64" "arm64-v8a"
extract_singbox "sing-box-1.14.11-android-arm.tar.gz" "sing-box-1.14.11-android-arm" "armeabi-v7a"
extract_singbox "sing-box-1.14.11-android-amd64.tar.gz" "sing-box-1.14.11-android-amd64" "x86_64"

# 4. Tor Project tor-0.4.9.5 IPv4 GeoIP Database (IPFire Location, CC BY-SA 4.0)
# APK packaging automatically deflate-compresses plain text assets (~72% compression -> ~2.45 MiB).
ASSETS_TOR_DIR="$ROOT_DIR/vpn/engines/src/main/assets/tor"
mkdir -p "$ASSETS_TOR_DIR"
rm -f "$ASSETS_TOR_DIR/geoip.gz"
download_and_verify \
  "https://gitlab.torproject.org/tpo/core/tor/-/raw/tor-0.4.9.5/src/config/geoip" \
  "tor-0.4.9.5-geoip" \
  "9436215a73fd055ebc4d10aa211ae1a901bb58b04be2e73143d03ef1fac090dc"
cp "$CACHE_DIR/tor-0.4.9.5-geoip" "$ASSETS_TOR_DIR/geoip"

# 5. Psiphon-Labs psiphon-tunnel-core Android library v2.0.44 (GPL-3.0)
# Maven-layout artifact published at the official Psiphon-Labs repository.
download_and_verify \
  "https://raw.githubusercontent.com/Psiphon-Labs/psiphon-tunnel-core-Android-library/master/ca/psiphon/psiphontunnel/2.0.44/psiphontunnel-2.0.44.aar" \
  "psiphontunnel-2.0.44.aar" \
  "aad970e07edde422d1fd0f1ecfc2922438270941145ad0c7d8ccd9c493471e93"
cp "$CACHE_DIR/psiphontunnel-2.0.44.aar" "$LIBS_DIR/psiphontunnel.aar"

echo "=== Native engines, Tor GeoIP & Psiphon library ready ==="
ls -lh "$LIBS_DIR/hev-socks5-tunnel.aar" "$LIBS_DIR/psiphontunnel.aar" "$JNI_DIR"/*/*.so "$ASSETS_TOR_DIR/geoip"
