---
name: github-actions-cicd
description: GitHub Actions CI/CD pipelines for Android Gradle builds, lint, tests, APK signing via Secrets, Cloudflare Worker deployment, security scanning, and GitHub Releases.
---
# GitHub Actions CI/CD (CyberMux)

## Purpose
Automate continuous integration, security auditing, dependency review, Cloudflare Worker deployment, and signed/unsigned Android APK GitHub Releases with zero hardcoded secrets.

## Relevant Documentation
- GitHub Actions Documentation: https://docs.github.com/en/actions
- Gradle Actions (`gradle/actions/setup-gradle`): https://github.com/gradle/actions
- GitHub Release Action (`softprops/action-gh-release`): https://github.com/softprops/action-gh-release

## Engineering Rules
1. Pin major versions of official actions and declare minimal explicit `permissions:` per workflow (`contents: read` by default; `contents: write` only in release jobs).
2. Required workflows under `.github/workflows/`:
   - `android-ci.yml`: JDK 21, Android SDK, Gradle cache, unit tests, Android Lint, debug APK + release APK artifact upload.
   - `android-release.yml`: Triggered on `v*.*.*` tags or manual `workflow_dispatch`; validates SemVer tag vs `versionName`, decodes `KEYSTORE_BASE64` when signing secrets exist (gracefully builds unsigned release APK with explicit warning otherwise), computes SHA-256 checksums, and creates a GitHub Release.
   - `cloudflare-worker-deploy.yml`: Tests and dry-runs/deploys `backend/cloudflare-workers/` when `CLOUDFLARE_API_TOKEN` & `CLOUDFLARE_ACCOUNT_ID` secrets are configured.
   - `security-audit.yml`: Secret scanning (gitleaks / pattern check), Gradle dependency vulnerability check, Android manifest security checks.
   - `dependency-review.yml`: PR dependency license & vulnerability review.
3. Never commit keystores (`.jks`, `.keystore`), `keystore.properties`, API tokens, or `.env` files.

## Implementation Procedures
1. Check signing secret presence safely (`if [ -n "${KEYSTORE_BASE64:-}" ]`) without echoing secret values.
2. Decode keystore to `$RUNNER_TEMP/release.jks`, pass via environment variables into `app/build.gradle.kts`, and delete `$RUNNER_TEMP/release.jks` in an `if: always()` cleanup step.
3. Always generate `SHA256SUMS.txt` alongside APK release assets.

## Testing Requirements
- Validate all workflow YAML syntax locally before pushing.
- Verify workflow runs via `gh run list` and `gh run view --log-failed` after push; never report green CI until GitHub confirms `conclusion: success`.

## Common Errors & Troubleshooting
- **Missing native binaries on clean CI checkout**: Ensure CI either fetches SHA256-verified native binaries via `scripts/fetch-native-engines.sh` or verifies checked-in binaries before `./gradlew assembleRelease`.
- **Private repo `dependency-review-action`**: Guard with `continue-on-error` or check whether GitHub Advanced Security / Dependency Graph is enabled on private repos.

## Security Considerations
- Use `concurrency:` groups with `cancel-in-progress: true` on PR builds (never on release tag deploys).
- Never interpolate untrusted PR titles or branch names directly into `run:` shell commands.
