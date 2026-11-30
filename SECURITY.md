# Security Policy

## Supported Versions

| Version | Supported |
|---------|-----------|
| Current `main` | ✅ |
| Older releases | ❌ |

## Reporting a Vulnerability

Please do not open public issues for security vulnerabilities. Open a private advisory via GitHub Security Advisories on this repository instead, and include:

- A description of the issue and affected component(s)
- Steps to reproduce
- Suggested fix or mitigation, if you have one

## Configuration Security

- BioShot is a privacy-first, local-first app. All health data is stored locally in Room Database; nothing is uploaded to any server.
- No network calls are made for biometric or health data.
- No accounts, no server, no telemetry.
- Back up your database regularly; there is no cloud sync or recovery.
