import test from "node:test";
import assert from "node:assert/strict";
import worker from "../src/index.js";

function createMemoryKv() {
  const store = new Map();
  return {
    async get(key, type) {
      const val = store.get(key);
      if (val === undefined) return null;
      return type === "json" ? JSON.parse(val) : val;
    },
    async put(key, value) {
      store.set(key, String(value));
    }
  };
}

async function sha256Hex(text) {
  const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return Array.from(new Uint8Array(buf), (b) => b.toString(16).padStart(2, "0")).join("");
}

test("GET /health returns 200 structured JSON without leaking secrets", async () => {
  const env = { CYBERMUX_KV: createMemoryKv() };
  const res = await worker.fetch(new Request("https://worker.test/health"), env, {});
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.equal(body.ok, true);
  assert.equal(body.service, "cybermux-admin-worker");
  assert.equal(body.adminAuthConfigured, false);
});

test("POST /api/admin/auth rejects unconfigured secrets with 503", async () => {
  const env = { CYBERMUX_KV: createMemoryKv() };
  const res = await worker.fetch(
    new Request("https://worker.test/api/admin/auth", {
      method: "POST",
      body: JSON.stringify({ code: "anything" })
    }),
    env,
    {}
  );
  assert.equal(res.status, 503);
});

test("Owner auth issues HMAC token, allows dashboard/config update, and rate-limits bad attempts", async () => {
  const salt = "test-salt-123";
  const ownerCode = "synthetic-owner-bootstrap-code";
  const env = {
    CYBERMUX_KV: createMemoryKv(),
    ADMIN_BOOTSTRAP_SALT: salt,
    ADMIN_BOOTSTRAP_HASH: await sha256Hex(`${salt}:${ownerCode}`),
    ADMIN_JWT_SECRET: "synthetic-jwt-signing-secret-32-bytes-long",
    ADMIN_OWNER_LABEL: "OwnerTest"
  };

  // Unauthenticated dashboard must be denied (401)
  const unauth = await worker.fetch(new Request("https://worker.test/api/admin/dashboard"), env, {});
  assert.equal(unauth.status, 401);

  // Valid login succeeds
  const authRes = await worker.fetch(
    new Request("https://worker.test/api/admin/auth", {
      method: "POST",
      headers: { "cf-connecting-ip": "203.0.113.10" },
      body: JSON.stringify({ code: ownerCode })
    }),
    env,
    {}
  );
  assert.equal(authRes.status, 200);
  const authBody = await authRes.json();
  assert.ok(authBody.sessionToken);
  assert.equal(authBody.ownerLabel, "OwnerTest");

  // Update remote config & verify audit log recorded
  const putRes = await worker.fetch(
    new Request("https://worker.test/api/admin/config", {
      method: "PUT",
      headers: { Authorization: `Bearer ${authBody.sessionToken}` },
      body: JSON.stringify({ maintenanceMode: true, scannerEnabled: false })
    }),
    env,
    {}
  );
  assert.equal(putRes.status, 200);
  const dash = await putRes.json();
  assert.equal(dash.maintenanceMode, true);
  assert.equal(dash.scannerEnabled, false);
  assert.ok(dash.auditLogs.some((l) => l.action === "UPDATE_CONFIG" && l.outcome === "OK"));

  // Rate-limiting after 5 failed attempts from a new IP
  for (let i = 0; i < 5; i++) {
    const bad = await worker.fetch(
      new Request("https://worker.test/api/admin/auth", {
        method: "POST",
        headers: { "cf-connecting-ip": "198.51.100.42" },
        body: JSON.stringify({ code: "wrong-code" })
      }),
      env,
      {}
    );
    assert.equal(bad.status, 401);
  }
  const blocked = await worker.fetch(
    new Request("https://worker.test/api/admin/auth", {
      method: "POST",
      headers: { "cf-connecting-ip": "198.51.100.42" },
      body: JSON.stringify({ code: ownerCode })
    }),
    env,
    {}
  );
  assert.equal(blocked.status, 429);
});
