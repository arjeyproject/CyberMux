package com.cybermux.core.network

import org.bouncycastle.crypto.digests.SHA224Digest

/**
 * Options for the BPB-architecture-inspired Personal Edge Worker template.
 * `proxyIps` / `cleanEdgeIps` are comma-separated lists; empty entries are ignored.
 */
data class BpbWorkerDeployOptions(
    val uuid: String,
    val wsPath: String = "/ws",
    val proxyIps: List<String> = emptyList(),
    val cleanEdgeIps: List<String> = emptyList(),
    val dohUpstream: String = "https://cloudflare-dns.com/dns-query",
    val nat64Prefix: String = "",
    val blockAdsRouting: Boolean = false,
    val enableTrojan: Boolean = true
)

/**
 * SHA-224 (FIPS 180-4) lowercase hex digest, used for the Trojan protocol password hash.
 * Trojan clients send the first 56 ASCII hex characters of SHA-224(password); the worker
 * embeds this pre-computed constant so the runtime performs a constant-time string compare
 * with no hashing cost on the Free-tier 10 ms CPU budget.
 */
fun sha224Hex(input: String): String {
    val digest = SHA224Digest()
    val data = input.toByteArray(Charsets.UTF_8)
    digest.update(data, 0, data.size)
    val out = ByteArray(digest.digestSize)
    digest.doFinal(out, 0)
    return out.joinToString("") { "%02x".format(it) }
}

/**
 * CyberMux Personal Edge Worker — BPB-Architecture-Inspired Edition (v2.2.0).
 *
 * Architecture study reference: BPB-Worker-Panel by bia-pain-bache
 * (https://github.com/bia-pain-bache/BPB-Worker-Panel, GPL-3.0).
 * This is a CLEAN-ROOM implementation: no BPB source code was copied; only the
 * publicly documented protocol wire formats and architectural patterns (multi
 * proxyIP fallback, NAT64 prefix mode, WebSocket early data, subscription endpoint)
 * were studied and re-implemented. See docs/WORKER_LICENSE_COMPLIANCE.md.
 *
 * Capabilities (honest scope):
 *  - VLESS v0 over WebSocket (TCP via cloudflare:sockets, DNS port-53 via DoH).
 *  - Trojan over WebSocket (SHA-224 password auth, TCP CONNECT only — matching the
 *    Trojan wire format used by sing-box / trojan-go).
 *  - Multi proxyIP fallback with random selection + optional NAT64 (IPv6 prefix) mode.
 *  - `/sub/<uuid>` subscription endpoint returning a base64 client-config list.
 *  - `/health`, `/diagnostics` JSON endpoints, lightweight status landing page (/info).
 *  - Optional ad-domain blocklist routing rule.
 *  - NOT supported (platform limitation, disclosed honestly): arbitrary raw UDP
 *    datagrams other than the DNS-over-HTTPS port-53 relay.
 */
object BpbWorkerTemplates {

    fun render(scriptName: String, options: BpbWorkerDeployOptions): String {
        val cleanUuid = options.uuid.trim().lowercase()
        val cleanPath = options.wsPath.trim().let { if (it.startsWith("/")) it else "/$it" }.removeSuffix("/")
        val cleanDoh = options.dohUpstream.trim().ifBlank { "https://cloudflare-dns.com/dns-query" }
        val proxyIpsJs = jsStringArray(options.proxyIps.map { it.trim() }.filter { it.isNotEmpty() })
        val cleanEdgeJs = jsStringArray(options.cleanEdgeIps.map { it.trim() }.filter { it.isNotEmpty() })
        val nat64Prefix = options.nat64Prefix.trim()
        val trojanHash = sha224Hex(cleanUuid)

        return """
// CyberMux Personal Edge Worker — BPB-Architecture-Inspired Edition (ES Module)
// Architecture informed by BPB-Worker-Panel (bia-pain-bache, GPL-3.0) — clean-room
// CyberMux implementation, no BPB source copied. See docs/WORKER_LICENSE_COMPLIANCE.md.
// Protocols: VLESS v0 over WS + Trojan over WS (SHA-224 auth) | TCP via cloudflare:sockets
// | DNS port-53 via DoH | Multi proxyIP fallback + NAT64 prefix mode | /sub subscription.
import { connect } from 'cloudflare:sockets';

const SERVICE_NAME = "$scriptName";
const USER_UUID = "$cleanUuid";
const WS_PATH = "$cleanPath";
const TROJAN_WS_PATH = "$cleanPath/trojan";
const SUB_PATH = "/sub";
const TROJAN_HASH_HEX = "$trojanHash";
const PROXY_IPS = $proxyIpsJs;
const CLEAN_EDGE_IPS = $cleanEdgeJs;
const NAT64_PREFIX = "$nat64Prefix";
const DOH_UPSTREAM = "$cleanDoh";
const BLOCK_ADS = ${options.blockAdsRouting};
const ADS_BLOCKLIST = [
  "doubleclick.net", "googlesyndication.com", "googleadservices.com",
  "adnxs.com", "taboola.com", "criteo.com", "outbrain.com", "popads.net"
];

// ------------------------------------------------------------------ helpers

function uuidToBytes(uuid) {
  const hex = uuid.replace(/-/g, "");
  const out = new Uint8Array(16);
  for (let i = 0; i < 16; i++) out[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  return out;
}

const EXPECTED_UUID_BYTES = uuidToBytes(USER_UUID);

function timingSafeUuidEqual(buf, offset) {
  if (buf.byteLength < offset + 16) return false;
  let diff = 0;
  for (let i = 0; i < 16; i++) diff |= (buf[offset + i] ^ EXPECTED_UUID_BYTES[i]);
  return diff === 0;
}

/** Constant-time lowercase-hex comparison for the Trojan password hash. */
function timingSafeHexEqual(expectedHex, actualHex) {
  if (typeof actualHex !== "string" || actualHex.length !== expectedHex.length) return false;
  let diff = 0;
  for (let i = 0; i < expectedHex.length; i++) {
    diff |= expectedHex.charCodeAt(i) ^ (actualHex.charCodeAt(i) | 0x20);
  }
  return diff === 0;
}

function decodeBase64Url(input) {
  if (!input) return null;
  try {
    const std = input.replace(/-/g, "+").replace(/_/g, "/");
    const padded = std + "=".repeat((4 - (std.length % 4)) % 4);
    const bin = atob(padded);
    const arr = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
    return arr;
  } catch (_) {
    return null;
  }
}

function encodeBase64(bytes) {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin);
}

function safeCloseWs(ws) {
  try {
    if (ws.readyState === 1 || ws.readyState === 0) ws.close(1000, "closed");
  } catch (_) {}
}

function isAsciiHexByte(b) {
  return (b >= 0x30 && b <= 0x39) || (b >= 0x61 && b <= 0x66) || (b >= 0x41 && b <= 0x46);
}

function isBlockedHost(hostname) {
  if (!BLOCK_ADS || !hostname) return false;
  const host = hostname.toLowerCase().replace(/^\[|\]$/g, "");
  return ADS_BLOCKLIST.some((d) => host === d || host.endsWith("." + d));
}

function parseFallbackHostPort(spec, defaultPort) {
  const clean = (spec || "").trim();
  if (!clean) return null;
  if (clean.startsWith("[")) {
    const close = clean.indexOf("]");
    if (close > 0) {
      const rest = clean.slice(close + 1);
      if (rest.startsWith(":")) {
        const p = parseInt(rest.slice(1), 10);
        if (p > 0 && p <= 65535) return { hostname: clean.slice(0, close + 1), port: p };
      }
      return { hostname: clean, port: defaultPort };
    }
  }
  const lastColon = clean.lastIndexOf(":");
  if (lastColon > 0) {
    const p = parseInt(clean.slice(lastColon + 1), 10);
    if (p > 0 && p <= 65535) return { hostname: clean.slice(0, lastColon), port: p };
  }
  return { hostname: clean, port: defaultPort };
}

function pickRandom(list) {
  return list.length ? list[Math.floor(Math.random() * list.length)] : null;
}

/** Resolves the first IPv4 A record for a hostname via the configured DoH JSON API. */
async function resolveFirstIPv4(hostname) {
  try {
    const resp = await fetch(DOH_UPSTREAM + "?name=" + encodeURIComponent(hostname) + "&type=A", {
      headers: { accept: "application/dns-json" },
      signal: AbortSignal.timeout(4000)
    });
    if (!resp.ok) return null;
    const data = await resp.json();
    const answers = (data && data.Answer) || [];
    for (const a of answers) {
      if (a && a.type === 1 && typeof a.data === "string") return a.data;
    }
  } catch (_) {}
  return null;
}

function ipv4ToNat64(ipv4, prefix) {
  const parts = ipv4.split(".").map((p) => parseInt(p, 10));
  if (parts.length !== 4 || parts.some((p) => isNaN(p) || p < 0 || p > 255)) return null;
  const cleanPrefix = prefix.replace(/\/\d+$/, "").replace(/:+$/, "") + "::";
  return "[" + cleanPrefix + hex2(parts[0]) + hex2(parts[1]) + ":" + hex2(parts[2]) + hex2(parts[3]) + "]";
}

function hex2(n) { return n.toString(16).padStart(2, "0"); }

// ------------------------------------------------------------------ VLESS parser

function parseVlessHeader(chunk) {
  if (!chunk || chunk.byteLength < 24) return { error: "frame_too_short" };
  const version = chunk[0];
  if (!timingSafeUuidEqual(chunk, 1)) return { error: "unauthorized_uuid" };
  const optLen = chunk[17];
  const cmdIdx = 18 + optLen;
  if (chunk.byteLength < cmdIdx + 4) return { error: "truncated_command" };
  const command = chunk[cmdIdx];
  const isUdp = command === 2;
  if (command !== 1 && command !== 2) return { error: "unsupported_command" };
  const view = new DataView(chunk.buffer, chunk.byteOffset, chunk.byteLength);
  const port = view.getUint16(cmdIdx + 1, false);
  const addrType = chunk[cmdIdx + 3];
  let idx = cmdIdx + 4;
  let hostname = "";
  if (addrType === 1) {
    if (chunk.byteLength < idx + 4) return { error: "truncated_ipv4" };
    hostname = chunk[idx] + "." + chunk[idx + 1] + "." + chunk[idx + 2] + "." + chunk[idx + 3];
    idx += 4;
  } else if (addrType === 2) {
    if (chunk.byteLength < idx + 1) return { error: "truncated_domain_len" };
    const dLen = chunk[idx]; idx += 1;
    if (chunk.byteLength < idx + dLen) return { error: "truncated_domain" };
    hostname = new TextDecoder().decode(chunk.subarray(idx, idx + dLen));
    idx += dLen;
  } else if (addrType === 3) {
    if (chunk.byteLength < idx + 16) return { error: "truncated_ipv6" };
    const groups = [];
    for (let i = 0; i < 8; i++) groups.push(view.getUint16(idx + i * 2, false).toString(16));
    hostname = "[" + groups.join(":") + "]";
    idx += 16;
  } else {
    return { error: "unsupported_addr_type" };
  }
  return { error: null, version, isUdp, hostname, port, initialData: chunk.subarray(idx) };
}

// ------------------------------------------------------------------ Trojan parser
// Wire format (sing-box / trojan-go compatible):
//   [56 x ASCII sha224(password) hex] CRLF CMD ATYP ADDR PORT CRLF [payload]
// CMD: 0x01 CONNECT (TCP only; UDP ASSOCIATE is not supported on Workers).

function parseTrojanHeader(chunk) {
  const minLen = 56 + 2 + 1 + 1 + 1 + 1 + 2 + 2;
  if (!chunk || chunk.byteLength < minLen) return { error: "frame_too_short" };
  let incoming = "";
  for (let i = 0; i < 56; i++) {
    if (!isAsciiHexByte(chunk[i])) return { error: "invalid_password_encoding" };
    incoming += String.fromCharCode(chunk[i]);
  }
  if (!timingSafeHexEqual(TROJAN_HASH_HEX, incoming)) return { error: "unauthorized_password" };
  if (chunk[56] !== 0x0d || chunk[57] !== 0x0a) return { error: "missing_crlf" };
  const cmd = chunk[58];
  if (cmd !== 1) return { error: "unsupported_command_tcp_only" };
  const atyp = chunk[59];
  let idx = 60;
  let hostname = "";
  const view = new DataView(chunk.buffer, chunk.byteOffset, chunk.byteLength);
  if (atyp === 1) {
    if (chunk.byteLength < idx + 4) return { error: "truncated_ipv4" };
    hostname = chunk[idx] + "." + chunk[idx + 1] + "." + chunk[idx + 2] + "." + chunk[idx + 3];
    idx += 4;
  } else if (atyp === 3) {
    if (chunk.byteLength < idx + 1) return { error: "truncated_domain_len" };
    const dLen = chunk[idx]; idx += 1;
    if (chunk.byteLength < idx + dLen) return { error: "truncated_domain" };
    hostname = new TextDecoder().decode(chunk.subarray(idx, idx + dLen));
    idx += dLen;
  } else if (atyp === 4) {
    if (chunk.byteLength < idx + 16) return { error: "truncated_ipv6" };
    const groups = [];
    for (let i = 0; i < 8; i++) groups.push(view.getUint16(idx + i * 2, false).toString(16));
    hostname = "[" + groups.join(":") + "]";
    idx += 16;
  } else {
    return { error: "unsupported_addr_type" };
  }
  if (chunk.byteLength < idx + 4) return { error: "truncated_port" };
  const port = view.getUint16(idx, false);
  idx += 2;
  if (chunk[idx] !== 0x0d || chunk[idx + 1] !== 0x0a) return { error: "missing_tail_crlf" };
  return { error: null, hostname, port, initialData: chunk.subarray(idx + 2) };
}

// ------------------------------------------------------------------ DoH relay (UDP 53)

async function handleDnsOverHttps(ws, version, initialPayload) {
  let headerSent = false;
  async function relayChunk(buf) {
    let pos = 0;
    while (pos + 2 <= buf.byteLength) {
      const len = (buf[pos] << 8) | buf[pos + 1];
      pos += 2;
      if (len <= 0 || pos + len > buf.byteLength) break;
      const dnsQuery = buf.subarray(pos, pos + len);
      const resp = await fetch(DOH_UPSTREAM, {
        method: "POST",
        headers: { "content-type": "application/dns-message", "accept": "application/dns-message" },
        body: dnsQuery,
        signal: AbortSignal.timeout(5000)
      });
      if (!resp.ok) continue;
      const dnsAnswer = new Uint8Array(await resp.arrayBuffer());
      const prefixLen = headerSent ? 2 : 4;
      const frame = new Uint8Array(prefixLen + dnsAnswer.byteLength);
      let outOff = 0;
      if (!headerSent) {
        frame[0] = version; frame[1] = 0;
        outOff = 2; headerSent = true;
      }
      frame[outOff] = (dnsAnswer.byteLength >> 8) & 0xff;
      frame[outOff + 1] = dnsAnswer.byteLength & 0xff;
      frame.set(dnsAnswer, outOff + 2);
      if (ws.readyState === 1) ws.send(frame);
    }
  }
  if (initialPayload && initialPayload.byteLength > 0) await relayChunk(initialPayload);
  return relayChunk;
}

// ------------------------------------------------------------------ session

function createSession() {
  return { socket: null, writer: null };
}

function closeSession(session) {
  try { if (session.writer) session.writer.close(); } catch (_) {}
  try { if (session.socket) session.socket.close(); } catch (_) {}
}

// ------------------------------------------------------------------ TCP dial + proxyIP fallback

function pipeRemoteToWs(ws, sock, respHeader, onDead, log) {
  let headerPending = respHeader !== null;
  let receivedAny = false;
  sock.readable.pipeTo(new WritableStream({
    write(chunk) {
      if (chunk && chunk.byteLength > 0) receivedAny = true;
      if (ws.readyState !== 1) return;
      if (headerPending && respHeader) {
        const merged = new Uint8Array(respHeader.byteLength + chunk.byteLength);
        merged.set(respHeader, 0);
        merged.set(chunk, respHeader.byteLength);
        ws.send(merged);
        headerPending = false;
      } else {
        ws.send(chunk);
      }
    }
  })).catch(() => {}).finally(() => {
    log("remote ended, receivedAny=" + receivedAny);
    if (!receivedAny && onDead) onDead(); else safeCloseWs(ws);
  });
}

async function dialAndPipe(ws, session, parsed, respHeader, log, allowFallback) {
  const chain = buildFallbackChain(parsed.hostname, parsed.port, allowFallback);
  let step = 0;

  async function attempt(entry) {
    let dialHost = entry.hostname;
    if (entry.nat64Target) {
      const ipv4 = await resolveFirstIPv4(entry.nat64Target);
      dialHost = ipv4 ? ipv4ToNat64(ipv4, NAT64_PREFIX) : null;
      if (!dialHost) {
        log("NAT64 resolution failed for " + entry.nat64Target);
        safeCloseWs(ws);
        return;
      }
      log("NAT64 dial " + dialHost + ":" + entry.port);
    } else {
      log("dial " + dialHost + ":" + entry.port);
    }
    const sock = connect({ hostname: dialHost, port: entry.port });
    session.socket = sock;
    const writer = sock.writable.getWriter();
    session.writer = writer;
    if (parsed.initialData && parsed.initialData.byteLength > 0) {
      await writer.write(parsed.initialData);
    }
    pipeRemoteToWs(ws, sock, respHeader, step < chain.length - 1 ? () => retryChain() : null, log);
  }

  async function retryChain() {
    step++;
    closeSession(session);
    const next = chain[step];
    if (!next) {
      log("fallback chain exhausted");
      safeCloseWs(ws);
      return;
    }
    try {
      await attempt(next);
    } catch (_) {
      safeCloseWs(ws);
    }
  }

  try {
    await attempt(chain[0]);
  } catch (err) {
    log("dial failed: " + (err && err.message));
    closeSession(session);
    safeCloseWs(ws);
  }
}

/**
 * Fallback chain (BPB-style): [direct] → [random proxyIP] → … → [NAT64 of destination].
 * proxyIP works because the TLS ClientHello (with the true SNI) flows untouched through
 * the relayed TCP stream, so the Cloudflare edge routes by SNI regardless of dial IP.
 */
function buildFallbackChain(hostname, port, allowFallback) {
  const chain = [{ hostname, port }];
  if (!allowFallback) return chain;
  for (let i = 0; i < Math.min(2, PROXY_IPS.length); i++) {
    const spec = pickRandom(PROXY_IPS);
    const parsed = spec ? parseFallbackHostPort(spec, port) : null;
    if (parsed && !chain.some((c) => c.hostname === parsed.hostname && c.port === parsed.port)) {
      chain.push(parsed);
    }
  }
  if (NAT64_PREFIX && !hostname.startsWith("[")) {
    chain.push({ hostname: "__nat64__", port, nat64Target: hostname });
  }
  return chain;
}

// ------------------------------------------------------------------ WS session handling

function handleTunnelWs(request, protocol) {
  const pair = new WebSocketPair();
  const clientWs = pair[0];
  const serverWs = pair[1];
  serverWs.accept();

  const earlyHeader = request.headers.get("sec-websocket-protocol") || "";
  const earlyBytes = decodeBase64Url(earlyHeader);
  const log = (msg) => console.log("[" + protocol + "] " + msg);
  const session = createSession();

  let initialized = false;
  let dnsRelayFn = null;

  async function processIncoming(chunk) {
    if (dnsRelayFn) { await dnsRelayFn(chunk); return; }
    if (initialized && session.writer) { await session.writer.write(chunk); return; }
    if (initialized) return;
    initialized = true;

    const parsed = protocol === "trojan" ? parseTrojanHeader(chunk) : parseVlessHeader(chunk);
    if (parsed.error) {
      log("header rejected: " + parsed.error);
      safeCloseWs(serverWs);
      return;
    }
    const respHeader = protocol === "vless" ? new Uint8Array([parsed.version, 0]) : null;

    if (protocol === "vless" && parsed.isUdp) {
      if (parsed.port !== 53) { safeCloseWs(serverWs); return; }
      dnsRelayFn = await handleDnsOverHttps(serverWs, parsed.version, parsed.initialData);
      return;
    }

    if (isBlockedHost(parsed.hostname)) {
      log("blocked by routing rules: " + parsed.hostname);
      safeCloseWs(serverWs);
      return;
    }

    try {
      await dialAndPipe(serverWs, session, parsed, respHeader, log, true);
    } catch (_) {
      closeSession(session);
      safeCloseWs(serverWs);
    }
  }

  let queue = Promise.resolve();
  serverWs.addEventListener("message", (ev) => {
    const raw = ev.data;
    const bytes = raw instanceof ArrayBuffer ? new Uint8Array(raw)
      : (ArrayBuffer.isView(raw) ? new Uint8Array(raw.buffer, raw.byteOffset, raw.byteLength) : null);
    if (!bytes) return;
    queue = queue.then(() => processIncoming(bytes)).catch(() => safeCloseWs(serverWs));
  });

  serverWs.addEventListener("close", () => closeSession(session));

  if (earlyBytes && earlyBytes.byteLength > 0) {
    queue = queue.then(() => processIncoming(earlyBytes)).catch(() => safeCloseWs(serverWs));
  }

  return new Response(null, { status: 101, webSocket: clientWs });
}

// ------------------------------------------------------------------ subscription

function buildSubscriptionLines(workerHost) {
  const host = workerHost || "";
  const tlsParams = "encryption=none&security=tls&sni=" + encodeURIComponent(host) +
    "&fp=chrome&alpn=http/1.1&type=ws&host=" + encodeURIComponent(host) +
    "&path=" + encodeURIComponent(WS_PATH) + "#CyberMux-WS";
  const trojanParams = "security=tls&sni=" + encodeURIComponent(host) +
    "&fp=chrome&alpn=http/1.1&type=ws&host=" + encodeURIComponent(host) +
    "&path=" + encodeURIComponent(TROJAN_WS_PATH) + "#CyberMux-WS-Tr";
  const lines = [];
  if (host) {
    lines.push("vless://" + USER_UUID + "@" + host + ":443?" + tlsParams);
    lines.push("trojan://" + USER_UUID + "@" + host + ":443?" + trojanParams);
    for (const edge of CLEAN_EDGE_IPS) {
      const dial = edge.includes(":") ? "[" + edge + "]" : edge;
      lines.push("vless://" + USER_UUID + "@" + dial + ":443?" +
        tlsParams.replace("#CyberMux-WS", "#CyberMux-WS-" + edge));
      lines.push("trojan://" + USER_UUID + "@" + dial + ":443?" +
        trojanParams.replace("#CyberMux-WS-Tr", "#CyberMux-WS-Tr-" + edge));
    }
  }
  return lines;
}

function handleSubscription(request) {
  const url = new URL(request.url);
  const path = url.pathname;
  if (!path.startsWith(SUB_PATH + "/")) {
    return new Response(JSON.stringify({ ok: false, error: "not_found" }), {
      status: 404, headers: { "content-type": "application/json; charset=utf-8" }
    });
  }
  const token = path.slice((SUB_PATH + "/").length).split("/")[0].trim();
  if (!timingSafeHexEqual(TROJAN_HASH_HEX, sha224HexJs(new TextEncoder().encode(token)))) {
    return new Response(JSON.stringify({ ok: false, error: "unauthorized" }), {
      status: 401, headers: { "content-type": "application/json; charset=utf-8" }
    });
  }
  const hostHeader = request.headers.get("host") || url.hostname;
  const lines = buildSubscriptionLines(hostHeader);
  const body = encodeBase64(new TextEncoder().encode(lines.join("\n")));
  return new Response(body, {
    status: 200,
    headers: {
      "content-type": "text/plain; charset=utf-8",
      "content-disposition": "attachment; filename=cybermux-sub.txt",
      "cache-control": "no-store",
      "profile-update-interval": "12"
    }
  });
}

// Minimal, dependency-free SHA-224 (FIPS 180-4: SHA-256 core with the SHA-224 IV,
// truncated to 28 bytes). Used only to authorize /sub tokens in constant memory;
// correctness is pinned by automated Node.js tests against Node's crypto module.
function sha224HexJs(data) {
  const K = [
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
  ];
  let H = [0xc1059ed8, 0x367cd507, 0x3070dd17, 0xf70e5939, 0xffc00b31, 0x68581511, 0x64f98fa7, 0xbefa4fa4];
  const bitLen = data.length * 8;
  const padded = new Uint8Array((((data.length + 8) >> 6) + 1) << 6);
  padded.set(data);
  padded[data.length] = 0x80;
  const dv = new DataView(padded.buffer);
  dv.setUint32(padded.length - 4, bitLen >>> 0, false);
  dv.setUint32(padded.length - 8, Math.floor(bitLen / 4294967296), false);
  const w = new Int32Array(64);
  const rotr = (x, n) => (x >>> n) | (x << (32 - n));
  for (let off = 0; off < padded.length; off += 64) {
    for (let i = 0; i < 16; i++) w[i] = dv.getUint32(off + i * 4, false);
    for (let i = 16; i < 64; i++) {
      const s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >>> 3);
      const s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >>> 10);
      w[i] = (w[i - 16] + s0 + w[i - 7] + s1) | 0;
    }
    let a = H[0], b = H[1], c = H[2], d = H[3], e = H[4], f = H[5], g = H[6], h = H[7];
    for (let i = 0; i < 64; i++) {
      const S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
      const ch = (e & f) ^ (~e & g);
      const t1 = (h + S1 + ch + K[i] + w[i]) | 0;
      const S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
      const maj = (a & b) ^ (a & c) ^ (b & c);
      const t2 = (S0 + maj) | 0;
      h = g; g = f; f = e; e = (d + t1) | 0;
      d = c; c = b; b = a; a = (t1 + t2) | 0;
    }
    const fin = [a, b, c, d, e, f, g, h];
    H = H.map((x, i) => (x + fin[i]) | 0);
  }
  const out = new Uint8Array(28);
  const odv = new DataView(out.buffer);
  for (let i = 0; i < 7; i++) odv.setUint32(i * 4, H[i], false);
  let hexOut = "";
  for (let i = 0; i < 28; i++) hexOut += out[i].toString(16).padStart(2, "0");
  return hexOut;
}

// ------------------------------------------------------------------ landing page

function handleLanding(request) {
  const cf = request.cf || {};
  const colo = cf.colo || "unknown";
  const country = cf.country || "unknown";
  const html = "<!doctype html><html><head><meta charset=\"utf-8\">" +
    "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
    "<title>CyberMux Personal Edge Worker</title>" +
    "<style>body{font-family:system-ui,sans-serif;background:#0b0e13;color:#e8eaf0;display:flex;min-height:100vh;align-items:center;justify-content:center;margin:0}" +
    ".card{background:#141922;border:1px solid #26303f;border-radius:16px;padding:28px;max-width:420px;width:92%}" +
    "h1{font-size:1.15rem;margin:0 0 6px}.muted{color:#8fa1b8;font-size:.85rem}" +
    ".row{display:flex;justify-content:space-between;padding:7px 0;border-bottom:1px solid #1d2632;font-size:.9rem}" +
    ".ok{color:#39d98a}.links a{color:#5ab8ff;text-decoration:none;font-size:.85rem}</style></head>" +
    "<body><div class=\"card\"><h1>CyberMux Personal Edge Worker</h1>" +
    "<p class=\"muted\">BPB-architecture-inspired tunnel worker &middot; VLESS + Trojan over WebSocket</p>" +
    "<div class=\"row\"><span>Status</span><span class=\"ok\">healthy</span></div>" +
    "<div class=\"row\"><span>Edge colo</span><span>" + colo + "</span></div>" +
    "<div class=\"row\"><span>Country</span><span>" + country + "</span></div>" +
    "<div class=\"row\"><span>VLESS WS</span><span>enabled</span></div>" +
    "<div class=\"row\"><span>Trojan WS</span><span>enabled</span></div>" +
    "<div class=\"row\"><span>DNS (port 53)</span><span>DoH relay</span></div>" +
    "<div class=\"row\"><span>Raw UDP</span><span>not supported (platform)</span></div>" +
    "<p class=\"links\">Endpoints: <a href=\"/health\">/health</a> &middot; <a href=\"/diagnostics\">/diagnostics</a></p>" +
    "<p class=\"muted\">Subscription: /sub/&lt;your-uuid&gt; — keep the UUID secret.</p></div></body></html>";
  return new Response(html, {
    status: 200,
    headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" }
  });
}

// ------------------------------------------------------------------ default handler

export default {
  async fetch(request, env, ctx) {
    const requestId = crypto.randomUUID();
    const jsonHeaders = {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "x-content-type-options": "nosniff",
      "x-cybermux-request-id": requestId
    };
    try {
      const url = new URL(request.url);
      const upgrade = (request.headers.get("upgrade") || "").toLowerCase();
      const path = url.pathname.replace(/\/+$/, "") || "/";
      if (upgrade === "websocket") {
        if (path === WS_PATH) return handleTunnelWs(request, "vless");
        if (path === TROJAN_WS_PATH) return handleTunnelWs(request, "trojan");
      }
      if (path === SUB_PATH || path.startsWith(SUB_PATH + "/")) {
        return handleSubscription(request);
      }
      const cf = request.cf || {};
      if (path === "/" || path === "/health") {
        return new Response(JSON.stringify({
          ok: true,
          service: SERVICE_NAME,
          template: "PERSONAL_BPB_FULL",
          protocols: { vlessWs: true, trojanWs: true },
          supportsTcp: true,
          supportsUdpDnsDoh: true,
          supportsArbitraryUdp: false,
          blockAdsRouting: BLOCK_ADS,
          cleanEdgeIps: CLEAN_EDGE_IPS.length,
          proxyIpsConfigured: PROXY_IPS.length,
          nat64PrefixConfigured: Boolean(NAT64_PREFIX),
          wsPath: WS_PATH,
          colo: cf.colo || "unknown",
          country: cf.country || "unknown",
          timestamp: new Date().toISOString(),
          requestId
        }), { status: 200, headers: jsonHeaders });
      }
      if (path === "/diagnostics") {
        return new Response(JSON.stringify({
          ok: true,
          service: SERVICE_NAME,
          template: "PERSONAL_BPB_FULL",
          colo: cf.colo || "unknown",
          asn: cf.asn || null,
          asOrganization: cf.asOrganization || "unknown",
          country: cf.country || "unknown",
          tlsVersion: cf.tlsVersion || "unknown",
          httpProtocol: cf.httpProtocol || "unknown",
          clientIp: request.headers.get("cf-connecting-ip") || "unknown",
          proxyIpsConfigured: PROXY_IPS.length,
          nat64PrefixConfigured: Boolean(NAT64_PREFIX),
          requestId
        }), { status: 200, headers: jsonHeaders });
      }
      if (request.method === "GET" && path === "/info") {
        return handleLanding(request);
      }
      return new Response(JSON.stringify({ ok: false, error: "not_found", requestId }), {
        status: 404, headers: jsonHeaders
      });
    } catch (err) {
      return new Response(JSON.stringify({
        ok: false,
        error: "worker_exception_caught",
        detail: err && err.message ? String(err.message).slice(0, 160) : "unknown",
        requestId
      }), { status: 500, headers: jsonHeaders });
    }
  }
};
""".trimIndent()
    }

    /** Renders a Kotlin-side string array literal for embedding into the worker script. */
    private fun jsStringArray(items: List<String>): String =
        items.joinToString(", ", "[", "]") { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" }
}
