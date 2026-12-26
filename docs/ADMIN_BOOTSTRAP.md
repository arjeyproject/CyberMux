# Owner Admin Bootstrap & Release Signing Setup

## 1. Configuring Owner Admin Secrets on Cloudflare Workers

Never store your owner access code in Git or the Android APK. Configure secrets directly in Cloudflare Workers:

```bash
cd backend/cloudflare-workers

# 1. Pick a random salt and strong owner access code (keep locally in your password manager)
SALT="$(openssl rand -hex 16)"
OWNER_CODE="your-strong-owner-access-code"
HASH="$(printf '%s:%s' "$SALT" "$OWNER_CODE" | sha256sum | awk '{print $1}')"
JWT_SECRET="$(openssl rand -hex 32)"

# 2. Upload secrets to Cloudflare Workers (encrypted at rest by Cloudflare)
printf '%s' "$SALT" | npx wrangler secret put ADMIN_BOOTSTRAP_SALT
printf '%s' "$HASH" | npx wrangler secret put ADMIN_BOOTSTRAP_HASH
printf '%s' "$JWT_SECRET" | npx wrangler secret put ADMIN_JWT_SECRET
printf '%s' "CyberMux Owner" | npx wrangler secret put ADMIN_OWNER_LABEL
```

### Opening the Hidden Admin Console in CyberMux
1. Open **Settings** -> **About CyberMux**.
2. Tap the **About CyberMux / Version** card **7 times**.
3. Enter your Admin Worker URL (e.g. `https://cybermux-admin.<subdomain>.workers.dev`) and your Owner Access Code.

> **Important Note on Cloudflare Account `workers.dev` Status:**
> If your Cloudflare account returns Error 1101 on all `*.workers.dev` scripts (including minimal hello-world Workers), verify your Cloudflare Dashboard -> Workers & Pages status or attach a custom domain / clean Cloudflare account and update the Admin Worker URL in the Admin sign-in screen.

---

## 2. Configuring Signed Android Releases in GitHub Actions

Add these repository secrets under **GitHub Repository -> Settings -> Secrets and variables -> Actions**:

| Secret Name | Purpose |
| :--- | :--- |
| `CYBERMUX_KEYSTORE_BASE64` | Base64-encoded PKCS12/JKS release keystore (`base64 -w0 release.jks`) |
| `CYBERMUX_KEYSTORE_PASSWORD` | Keystore password |
| `CYBERMUX_KEY_ALIAS` | Signing key alias |
| `CYBERMUX_KEY_PASSWORD` | Key password |
| `CLOUDFLARE_API_TOKEN` | Optional scoped token (`Workers Scripts:Edit`, `Workers KV Storage:Edit`) for `cloudflare-worker-deploy.yml` |
| `CLOUDFLARE_ACCOUNT_ID` | Cloudflare Account ID for automated Worker deployment |

When signing secrets are absent, `.github/workflows/android-release.yml` produces unsigned release APKs + a sideload-ready universal debug APK and clearly documents the signing status in the GitHub Release notes.
