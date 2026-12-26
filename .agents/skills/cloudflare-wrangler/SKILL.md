---
name: cloudflare-wrangler
description: Managing Cloudflare Worker configuration, least-privilege API tokens, Wrangler CLI deployments, REST API script uploads, and CI/CD pipelines for CyberMux.
---
# Cloudflare Wrangler & REST API Management (CyberMux)

## Purpose
Standardize how CyberMux manages user-owned Cloudflare Workers (from inside the Android app via the official Cloudflare REST API) and deploys CyberMux's own backend Worker (via Wrangler / `cf` CLI / GitHub Actions).

## Relevant Documentation
- Cloudflare API v4 Workers Scripts: https://developers.cloudflare.com/api/resources/workers/subresources/scripts/
- API Token Least-Privilege Permissions: https://developers.cloudflare.com/fundamentals/api/get-started/create-token/
- Wrangler Configuration (`wrangler.jsonc`): https://developers.cloudflare.com/workers/wrangler/configuration/

## Engineering Rules
1. **NEVER** request, accept, or store a Cloudflare Global API Key (`X-Auth-Key`). Reject inputs that look like Global API Key + Email flows and require Scoped Bearer API Tokens only.
2. Minimum required token permissions for personal Worker management:
   - `Account -> Workers Scripts -> Edit`
   - `Account -> Account Settings -> Read`
   - Optional: `Account -> Workers KV Storage -> Edit`, `Account -> Workers Tail -> Read`
3. Always validate token scopes via `GET /client/v4/user/tokens/verify` and enumerate authorized accounts via `GET /client/v4/accounts` before enabling deploy/delete actions.
4. Require explicit typed confirmation before calling `DELETE /accounts/{account_id}/workers/scripts/{script_name}`.

## Implementation Procedures
1. Deploy ES Module Workers via multipart `PUT /client/v4/accounts/{account_id}/workers/scripts/{script_name}` with:
   - Part `metadata` (`application/json`): `{ "main_module": "worker.mjs", "compatibility_date": "2026-01-01", "bindings": [...] }`
   - Part `worker.mjs` (`application/javascript+module`): validated template source.
2. Enable `workers.dev` subdomain route via `POST /accounts/{account_id}/workers/scripts/{script_name}/subdomain` with `{ "enabled": true }` and read account subdomain via `GET /accounts/{account_id}/workers/subdomain`.
3. In CI/CD (`cloudflare-worker-deploy.yml`), authenticate strictly via `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID` GitHub Actions Secrets using `cloudflare/wrangler-action@v3`.

## Testing Requirements
- Unit-test Cloudflare API client request construction, multipart module upload formatting, error envelope parsing, and diagnostic code mapping (`1101`, `1102`, `1027`, `1016`, `520-526`).
- Run `wrangler deploy --dry-run` in CI before live deploy.

## Common Errors & Troubleshooting
- **HTTP 403 code 10000 "Authentication error"**: Token lacks `Workers Scripts:Edit` permission on the selected `account_id`.
- **`workers.dev` returns 404 after upload**: Ensure subdomain activation endpoint was invoked and wait 2-5 seconds for edge propagation.

## Security Considerations
- Encrypt user Cloudflare API tokens on-device using Android Keystore (`MasterKey` + `EncryptedSharedPreferences`).
- Never send user Cloudflare API tokens to any CyberMux backend server—all personal Worker API calls go directly from the user's device to `https://api.cloudflare.com/client/v4/`.
