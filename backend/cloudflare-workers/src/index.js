// CyberMux Admin, Remote Config & Diagnostics Cloudflare Worker (Free Tier)
// Security model:
//  - Zero hardcoded passwords or tokens.
//  - Set secrets via Wrangler:
//      wrangler secret put ADMIN_BOOTSTRAP_HASH   (SHA-256 hex of "<salt>:<owner_code>")
//      wrangler secret put ADMIN_BOOTSTRAP_SALT   (random salt string)
//      wrangler secret put ADMIN_JWT_SECRET       (32+ byte random HMAC-SHA256 signing key)
//  - Enforces per-IP sliding-window rate limiting (<= 5 auth attempts / 15 min),
//    expiring HMAC-SHA256 bearer sessions (30 min TTL), and KV-persisted security audit logs.

const SESSION_TTL_MS = 30 * 60 * 1000;
const RATE_LIMIT_MAX_ATTEMPTS = 5;
const RATE_LIMIT_WINDOW_SEC = 15 * 60;
const DEFAULT_CONFIG = Object.freeze({
  appVersion: "2.0.0",
  latestReleaseTag: "v2.0.0",
  scannerEnabled: true,
  maintenanceMode: false,
  protocolAvailability: {
    WARP_WIREGUARD: true,
    AETHER_MASQUE: true,
    SING_BOX: true,
    TOR: true
  },
  featureFlags: {
    clean_ip_deep_scan: true,
    cloudflare_worker_manager: true,
    ai_connectivity_suite: true,
    tor_vpn_mode: true
  }
});

function baseHeaders(requestId) {
  return {
    "content-type": "application/json; charset=utf-8",
    "cache-control": "no-store",
    "x-content-type-options": "nosniff",
    "x-frame-options": "DENY",
    "referrer-policy": "no-referrer",
    "x-cybermux-request-id": requestId
  };
}

function jsonResponse(payload, status, requestId) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: baseHeaders(requestId)
  });
}

function toHex(bytes) {
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

function base64UrlEncode(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function base64UrlDecode(str) {
  const padded = str.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (str.length % 4)) % 4);
  const binary = atob(padded);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
  return out;
}

async function sha256Hex(text) {
  const data = new TextEncoder().encode(text);
  const digest = await crypto.subtle.digest("SHA-256", data);
  return toHex(new Uint8Array(digest));
}

function constantTimeEqualHex(a, b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  const aBytes = new TextEncoder().encode(a.toLowerCase());
  const bBytes = new TextEncoder().encode(b.toLowerCase());
  if (aBytes.length !== bBytes.length || aBytes.length === 0) return false;
  let diff = 0;
  for (let i = 0; i < aBytes.length; i++) {
    diff |= aBytes[i] ^ bBytes[i];
  }
  return diff === 0;
}

async function signSessionToken(payloadObj, secret) {
  const payloadBytes = new TextEncoder().encode(JSON.stringify(payloadObj));
  const payloadB64 = base64UrlEncode(payloadBytes);
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sig = new Uint8Array(
    await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(payloadB64))
  );
  return `${payloadB64}.${base64UrlEncode(sig)}`;
}

async function verifySessionToken(token, secret, nowMs = Date.now()) {
  if (!token || typeof token !== "string" || !secret) return null;
  const parts = token.split(".");
  if (parts.length !== 2) return null;
  const [payloadB64, sigB64] = parts;
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["verify"]
  );
  let sigBytes;
  try {
    sigBytes = base64UrlDecode(sigB64);
  } catch {
    return null;
  }
  const ok = await crypto.subtle.verify(
    "HMAC",
    key,
    sigBytes,
    new TextEncoder().encode(payloadB64)
  );
  if (!ok) return null;
  try {
    const payload = JSON.parse(new TextDecoder().decode(base64UrlDecode(payloadB64)));
    if (!payload.exp || nowMs >= payload.exp) return null;
    return payload;
  } catch {
    return null;
  }
}

async function readRemoteConfig(env) {
  if (!env.CYBERMUX_KV) return { ...DEFAULT_CONFIG };
  try {
    const raw = await env.CYBERMUX_KV.get("remote_config", "json");
    if (!raw || typeof raw !== "object") return { ...DEFAULT_CONFIG };
    return {
      ...DEFAULT_CONFIG,
      ...raw,
      protocolAvailability: { ...DEFAULT_CONFIG.protocolAvailability, ...(raw.protocolAvailability || {}) },
      featureFlags: { ...DEFAULT_CONFIG.featureFlags, ...(raw.featureFlags || {}) }
    };
  } catch {
    return { ...DEFAULT_CONFIG };
  }
}

async function appendAuditLog(env, entry) {
  if (!env.CYBERMUX_KV) return;
  try {
    const existing = (await env.CYBERMUX_KV.get("audit_logs", "json")) || [];
    const next = [entry, ...(Array.isArray(existing) ? existing : [])].slice(0, 50);
    await env.CYBERMUX_KV.put("audit_logs", JSON.stringify(next));
  } catch {
    // Do not crash request path if KV write limit is reached
  }
}

async function readAuditLogs(env) {
  if (!env.CYBERMUX_KV) return [];
  try {
    const existing = await env.CYBERMUX_KV.get("audit_logs", "json");
    return Array.isArray(existing) ? existing : [];
  } catch {
    return [];
  }
}

async function checkRateLimit(env, ipHash) {
  if (!env.CYBERMUX_KV) return { allowed: true, count: 0 };
  const key = `rl_auth:${ipHash}`;
  const current = parseInt((await env.CYBERMUX_KV.get(key)) || "0", 10);
  if (current >= RATE_LIMIT_MAX_ATTEMPTS) {
    return { allowed: false, count: current };
  }
  return { allowed: true, count: current };
}

async function recordFailedAuth(env, ipHash) {
  if (!env.CYBERMUX_KV) return;
  const key = `rl_auth:${ipHash}`;
  const current = parseInt((await env.CYBERMUX_KV.get(key)) || "0", 10);
  await env.CYBERMUX_KV.put(key, String(current + 1), { expirationTtl: RATE_LIMIT_WINDOW_SEC });
}

export async function handleRequest(request, env, ctx) {
  const requestId = crypto.randomUUID();
  try {
    const url = new URL(request.url);
    const cf = request.cf || {};
    const clientIp = request.headers.get("cf-connecting-ip") || "0.0.0.0";
    const ipHash = (await sha256Hex(`ip:${clientIp}`)).slice(0, 16);

    // Public Health Check
    if ((url.pathname === "/" || url.pathname === "/health") && request.method === "GET") {
      const secretsConfigured = Boolean(env.ADMIN_BOOTSTRAP_HASH && env.ADMIN_JWT_SECRET);
      return jsonResponse({
        ok: true,
        service: "cybermux-admin-worker",
        version: "1.0.0",
        colo: cf.colo || "local",
        country: cf.country || "unknown",
        adminAuthConfigured: secretsConfigured,
        kvBound: Boolean(env.CYBERMUX_KV),
        timestamp: new Date().toISOString(),
        requestId
      }, 200, requestId);
    }

    // Public Edge Diagnostics
    if (url.pathname === "/diagnostics" && request.method === "GET") {
      return jsonResponse({
        ok: true,
        colo: cf.colo || "local",
        asn: cf.asn || null,
        asOrganization: cf.asOrganization || "unknown",
        country: cf.country || "unknown",
        tlsVersion: cf.tlsVersion || "unknown",
        httpProtocol: cf.httpProtocol || "unknown",
        requestId
      }, 200, requestId);
    }

    // Public Read-Only Remote Config (no PII, no secrets)
    if (url.pathname === "/api/public/config" && request.method === "GET") {
      const cfg = await readRemoteConfig(env);
      return jsonResponse({ ok: true, ...cfg, requestId }, 200, requestId);
    }

    // Owner Admin Authentication (Server-Side Secret Verification + Rate Limiting)
    if (url.pathname === "/api/admin/auth" && request.method === "POST") {
      if (!env.ADMIN_BOOTSTRAP_HASH || !env.ADMIN_JWT_SECRET) {
        return jsonResponse({
          ok: false,
          error: "Owner bootstrap secrets (ADMIN_BOOTSTRAP_HASH / ADMIN_JWT_SECRET) are not configured on Cloudflare Workers yet.",
          requestId
        }, 503, requestId);
      }

      const rl = await checkRateLimit(env, ipHash);
      if (!rl.allowed) {
        await appendAuditLog(env, {
          id: requestId,
          timestamp: new Date().toISOString(),
          actor: `ip:${ipHash}`,
          action: "ADMIN_AUTH",
          target: "session",
          outcome: "RATE_LIMITED"
        });
        return jsonResponse({
          ok: false,
          error: "Too many failed attempts. Please wait 15 minutes.",
          requestId
        }, 429, requestId);
      }

      let body;
      try {
        body = await request.json();
      } catch {
        return jsonResponse({ ok: false, error: "Invalid JSON payload.", requestId }, 400, requestId);
      }

      const code = typeof body?.code === "string" ? body.code.trim() : "";
      if (!code || code.length > 256) {
        await recordFailedAuth(env, ipHash);
        return jsonResponse({ ok: false, error: "Invalid owner access code.", requestId }, 401, requestId);
      }

      const salt = env.ADMIN_BOOTSTRAP_SALT || "cybermux-v1";
      const candidateHash = await sha256Hex(`${salt}:${code}`);
      if (!constantTimeEqualHex(candidateHash, env.ADMIN_BOOTSTRAP_HASH)) {
        await recordFailedAuth(env, ipHash);
        await appendAuditLog(env, {
          id: requestId,
          timestamp: new Date().toISOString(),
          actor: `ip:${ipHash}`,
          action: "ADMIN_AUTH",
          target: "session",
          outcome: "DENIED"
        });
        return jsonResponse({ ok: false, error: "Unauthorized: invalid owner access code.", requestId }, 401, requestId);
      }

      const now = Date.now();
      const expiresAt = now + SESSION_TTL_MS;
      const ownerLabel = env.ADMIN_OWNER_LABEL || "CyberMux Owner";
      const sessionToken = await signSessionToken(
        { sub: "owner", ownerLabel, iat: now, exp: expiresAt, jti: requestId },
        env.ADMIN_JWT_SECRET
      );

      await appendAuditLog(env, {
        id: requestId,
        timestamp: new Date().toISOString(),
        actor: ownerLabel,
        action: "ADMIN_AUTH",
        target: "session",
        outcome: "OK"
      });

      return jsonResponse({
        ok: true,
        sessionToken,
        ownerLabel,
        expiresAt,
        requestId
      }, 200, requestId);
    }

    // Protected Admin Endpoints
    if (url.pathname.startsWith("/api/admin/")) {
      const authHeader = request.headers.get("authorization") || "";
      const token = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : "";
      const claims = await verifySessionToken(token, env.ADMIN_JWT_SECRET);
      if (!claims) {
        return jsonResponse({ ok: false, error: "Unauthorized or expired admin session.", requestId }, 401, requestId);
      }

      if (url.pathname === "/api/admin/dashboard" && request.method === "GET") {
        const cfg = await readRemoteConfig(env);
        const auditLogs = await readAuditLogs(env);
        return jsonResponse({
          ok: true,
          ...cfg,
          activeSessionsCount: 1,
          workerDeploymentsCount: 1,
          serviceHealth: "healthy",
          edgeColo: cf.colo || "local",
          recentErrors: [],
          auditLogs,
          requestId
        }, 200, requestId);
      }

      if (url.pathname === "/api/admin/config" && request.method === "PUT") {
        let patch;
        try {
          patch = await request.json();
        } catch {
          return jsonResponse({ ok: false, error: "Invalid JSON body.", requestId }, 400, requestId);
        }
        const prev = await readRemoteConfig(env);
        const next = {
          ...prev,
          maintenanceMode: typeof patch.maintenanceMode === "boolean" ? patch.maintenanceMode : prev.maintenanceMode,
          scannerEnabled: typeof patch.scannerEnabled === "boolean" ? patch.scannerEnabled : prev.scannerEnabled,
          protocolAvailability: patch.protocolAvailability && typeof patch.protocolAvailability === "object"
            ? { ...prev.protocolAvailability, ...patch.protocolAvailability }
            : prev.protocolAvailability,
          featureFlags: patch.featureFlags && typeof patch.featureFlags === "object"
            ? { ...prev.featureFlags, ...patch.featureFlags }
            : prev.featureFlags
        };
        if (env.CYBERMUX_KV) {
          await env.CYBERMUX_KV.put("remote_config", JSON.stringify(next));
        }
        await appendAuditLog(env, {
          id: requestId,
          timestamp: new Date().toISOString(),
          actor: claims.ownerLabel || "owner",
          action: "UPDATE_CONFIG",
          target: `maintenance=${next.maintenanceMode},scanner=${next.scannerEnabled}`,
          outcome: "OK"
        });
        const auditLogs = await readAuditLogs(env);
        return jsonResponse({
          ok: true,
          ...next,
          activeSessionsCount: 1,
          workerDeploymentsCount: 1,
          serviceHealth: "healthy",
          edgeColo: cf.colo || "local",
          recentErrors: [],
          auditLogs,
          requestId
        }, 200, requestId);
      }
    }

    return jsonResponse({ ok: false, error: "not_found", requestId }, 404, requestId);
  } catch (err) {
    console.error(JSON.stringify({ level: "error", requestId, message: String(err?.message || err) }));
    return jsonResponse({
      ok: false,
      error: "internal_worker_error",
      requestId
    }, 500, requestId);
  }
}

export default {
  fetch: handleRequest
};
