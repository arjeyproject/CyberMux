import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const apiClientPath = path.resolve(
  __dirname,
  "../../../core/network/src/main/kotlin/com/cybermux/core/network/CloudflareApiClient.kt"
);

function extractRenderedPersonalWorkerSource(uuid, wsPath = "/ws") {
  const kt = fs.readFileSync(apiClientPath, "utf8");
  const marker = "// CyberMux Personal Edge Tunnel Worker (ES Module — Clean-Room Implementation)";
  const start = kt.indexOf(marker);
  assert.ok(start > 0, "Personal Worker template marker not found in CloudflareApiClient.kt");
  const end = kt.indexOf('""".trimIndent()', start);
  assert.ok(end > start, "Personal Worker template closing triple-quote not found");
  return kt
    .slice(start, end)
    .replace("$scriptName", "cybermux-test-edge")
    .replace("$cleanUuid", uuid)
    .replace("$cleanPath", wsPath)
    .replace("$cleanProxyIp", "")
    .replace("$cleanDoh", "https://cloudflare-dns.com/dns-query");
}

function loadWorkerModuleInNode(source) {
  // Replace cloudflare:sockets import with an injectable mock hook so Node.js can execute & test the exact script.
  const stripped = source
    .replace("import { connect } from 'cloudflare:sockets';", "const connect = globalThis.__mockCfConnect;")
    .replace("export default {", "return { parseVlessHeader, timingSafeUuidEqual, decodeBase64Url, handler: {")
    .replace(/};\s*$/, "}};");
  const factory = new Function(stripped);
  return factory();
}

function buildVlessFrame({ version = 0, uuidHex, cmd = 1, port = 443, addrType = 2, domain = "example.com", payload = "GET / HTTP/1.1\r\n\r\n" }) {
  const uuidBytes = new Uint8Array(16);
  for (let i = 0; i < 16; i++) uuidBytes[i] = parseInt(uuidHex.slice(i * 2, i * 2 + 2), 16);
  const enc = new TextEncoder();
  const payloadBytes = enc.encode(payload);

  let addrBytes;
  if (addrType === 1) {
    addrBytes = new Uint8Array([93, 184, 216, 34]);
  } else if (addrType === 2) {
    const domBytes = enc.encode(domain);
    addrBytes = new Uint8Array(1 + domBytes.length);
    addrBytes[0] = domBytes.length;
    addrBytes.set(domBytes, 1);
  } else {
    addrBytes = new Uint8Array([0x26, 0x06, 0x28, 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1]);
  }

  const total = 1 + 16 + 1 + 1 + 2 + 1 + addrBytes.length + payloadBytes.length;
  const frame = new Uint8Array(total);
  let i = 0;
  frame[i++] = version;
  frame.set(uuidBytes, i); i += 16;
  frame[i++] = 0; // optLen = 0
  frame[i++] = cmd;
  frame[i++] = (port >> 8) & 0xff;
  frame[i++] = port & 0xff;
  frame[i++] = addrType;
  frame.set(addrBytes, i); i += addrBytes.length;
  frame.set(payloadBytes, i);
  return frame;
}

const TEST_UUID = "11111111-2222-4333-8444-555555555555";
const TEST_UUID_HEX = TEST_UUID.replace(/-/g, "");

test("Personal VLESS-over-WS Worker compiles cleanly and serves /health & /diagnostics without leaking UUID", async () => {
  const source = extractRenderedPersonalWorkerSource(TEST_UUID, "/ws");
  const mod = loadWorkerModuleInNode(source);

  const healthResp = await mod.handler.fetch(new Request("https://cybermux-test-edge.user.workers.dev/health"), {}, {});
  assert.equal(healthResp.status, 200);
  const healthText = await healthResp.text();
  assert.ok(!healthText.includes(TEST_UUID), "UUID must never leak in /health response");
  const health = JSON.parse(healthText);
  assert.equal(health.ok, true);
  assert.equal(health.template, "PERSONAL_VLESS_WS_TUNNEL");
  assert.equal(health.supportsTcpVlessWs, true);
  assert.equal(health.supportsUdpDnsDoh, true);
  assert.equal(health.supportsArbitraryUdp, false);
  assert.equal(health.wsPath, "/ws");

  const diagResp = await mod.handler.fetch(new Request("https://cybermux-test-edge.user.workers.dev/diagnostics"), {}, {});
  assert.equal(diagResp.status, 200);
  const diagText = await diagResp.text();
  assert.ok(!diagText.includes(TEST_UUID), "UUID must never leak in /diagnostics response");

  const notFound = await mod.handler.fetch(new Request("https://cybermux-test-edge.user.workers.dev/nope"), {}, {});
  assert.equal(notFound.status, 404);
});

test("Personal Worker VLESS v0 binary header parser verifies UUID, Domain, IPv4, IPv6, and UDP-53", () => {
  const source = extractRenderedPersonalWorkerSource(TEST_UUID, "/ws");
  const mod = loadWorkerModuleInNode(source);

  const domFrame = buildVlessFrame({ uuidHex: TEST_UUID_HEX, cmd: 1, port: 443, addrType: 2, domain: "gemini.google.com" });
  const domParsed = mod.parseVlessHeader(domFrame);
  assert.equal(domParsed.error, null);
  assert.equal(domParsed.isUdp, false);
  assert.equal(domParsed.hostname, "gemini.google.com");
  assert.equal(domParsed.port, 443);
  assert.ok(new TextDecoder().decode(domParsed.initialData).startsWith("GET / HTTP/1.1"));

  const ipv4Frame = buildVlessFrame({ uuidHex: TEST_UUID_HEX, cmd: 1, port: 80, addrType: 1 });
  const ipv4Parsed = mod.parseVlessHeader(ipv4Frame);
  assert.equal(ipv4Parsed.error, null);
  assert.equal(ipv4Parsed.hostname, "93.184.216.34");
  assert.equal(ipv4Parsed.port, 80);

  const ipv6Frame = buildVlessFrame({ uuidHex: TEST_UUID_HEX, cmd: 2, port: 53, addrType: 3 });
  const ipv6Parsed = mod.parseVlessHeader(ipv6Frame);
  assert.equal(ipv6Parsed.error, null);
  assert.equal(ipv6Parsed.isUdp, true);
  assert.equal(ipv6Parsed.port, 53);
  assert.ok(ipv6Parsed.hostname.startsWith("[2606:2800:"));

  // Bad UUID must be rejected cleanly
  const badFrame = buildVlessFrame({ uuidHex: "ffffffffffffffffffffffffffffffff", cmd: 1, port: 443, addrType: 2 });
  const badParsed = mod.parseVlessHeader(badFrame);
  assert.equal(badParsed.error, "unauthorized_uuid");

  // Truncated frame must not throw
  assert.equal(mod.parseVlessHeader(new Uint8Array([0, 1, 2])).error, "frame_too_short");
});
