# Contributing

Thanks for helping. This page covers building, testing and what a pull request needs.

## Build and test

Requirements: Java 17. Docker is optional; without it the Kafka integration test is skipped.

```bash
./mvnw clean verify
```

No Salesforce org is needed: the models are built from the DTOs committed in `sf-models/src/snapshot/java`. To
generate them from your own org, see [Generating the models from your org](README.md#generating-the-models-from-your-org).

CI runs the same command on every pull request (`.github/workflows/build.yml`).

## Coverage: 100% of hand-written code

`verify` fails if any module's hand-written code is below **100% line and branch coverage** (JaCoCo). Generated code
is excluded (see the comment on `jacoco-maven-plugin` in the root `pom.xml`) and is tested through its generators.

- Open `<module>/target/site/jacoco/index.html` to see what is missing.
- Test behaviour, not lines: assert what the code does for its callers.
- If you find a bug you are not fixing in the same PR, pin today's behaviour with a test, name the test after the
  behaviour, and add an entry to [docs/KNOWN_ISSUES.md](docs/KNOWN_ISSUES.md). The fix then changes that test.

## Pull requests

- One topic per pull request; keep refactoring separate from behaviour changes where you can.
- Describe what changed and why, and how you tested it (the template asks for this).
- A change that existing deployments must react to (configuration, defaults, topic or store names, log format,
  public classes) needs an entry in [CHANGELOG.md](CHANGELOG.md) under "Unreleased" and a mention in the README if it
  documents that setting.
- Keep the flow log format (`#HLS# ... #HLE#`) stable; log searches and alerts depend on it.

## What not to commit

- Credentials of any kind: Salesforce keys, keystores, `.env` files, passwords. The build reads them from
  environment variables only.
- Organisation-specific configuration, such as the field exclusions of a particular org
  (`salesforce.query.exclude-fields[...]`). Keep those with your deployment.
- DTOs generated from an org that has private custom fields. Check `git diff sf-models/src/snapshot` after a build
  with credentials.

## Licence

The project is licensed under the [Apache License, Version 2.0](LICENSE) with the Commons Clause License Condition
v1.0. By submitting a contribution you agree that it is licensed under the same terms (section 5 of the Apache
License).

## Reporting security issues

Do not open a public issue; see [SECURITY.md](SECURITY.md).
