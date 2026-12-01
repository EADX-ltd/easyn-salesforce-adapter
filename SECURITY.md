# Security policy

## Reporting a vulnerability

Please report vulnerabilities **privately** through GitHub: open the repository's **Security** tab and choose
**Report a vulnerability**. Do not open a public issue or pull request for it.

Include what you found, how to reproduce it, and which version or commit you tested. We will acknowledge the report,
keep you informed while we work on a fix, and credit you in the release notes unless you prefer otherwise.

## Supported versions

Security fixes go into the latest release on `main`.

## Deployment notes

- The HTTP endpoints use basic auth, which sends the password with every request: run the app behind TLS.
- Keep Salesforce keys and keystores outside the image and the repository; the app reads credentials from
  environment variables.
- Cross-origin browser access is off unless `CORS_ALLOWED_ORIGINS` lists the allowed origins.
