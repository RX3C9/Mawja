# Security Policy

## Supported versions

Security fixes land on the latest release line only. Older versions do not
receive backported patches.

| Version | Supported |
| ------- | --------- |
| 3.0.x   | ✅ |
| < 3.0.0 | ❌ |

Always update to the newest release before reporting a security issue.

## Reporting a vulnerability

**Do not report security vulnerabilities through public GitHub issues.**

Report privately through
[GitHub Security Advisories](https://github.com/RX3C9/Mawja/security/advisories/new).
If you cannot use that form, open a
[GitHub issue](https://github.com/RX3C9/Mawja/issues/new) that only asks for a
private channel, without any details of the vulnerability.

Please include:

- Type of issue (for example: credential exposure, path traversal, injection).
- Full paths of the source files involved.
- The affected tag, branch, or commit.
- Any configuration required to reproduce the issue.
- Step-by-step reproduction instructions.
- Proof-of-concept or exploit code, if available.
- Impact, including how an attacker might exploit it.

You will receive an acknowledgement within 48 hours and a timeline for a fix.
Please do not disclose the issue publicly until a fix has shipped.

## Verifying release APKs

Official Mawja builds are signed with a single release key. Its certificate
fingerprint is published with each release on the GitHub Releases page; any
APK that does not match it is not an official build, regardless of where it
was downloaded.

Verify a downloaded APK with the Android SDK build tools:

```bash
apksigner verify --print-certs mawja.apk
```

The reported `Signer #1 certificate SHA-256 digest` must equal the published
fingerprint (lower case, without colons).

The official distribution channel is the
[GitHub Releases page](https://github.com/RX3C9/Mawja/releases). Builds
obtained anywhere else are unverified.
