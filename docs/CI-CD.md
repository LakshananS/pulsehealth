# Phase 4: DevSecOps pipeline (GitHub Actions)

```text
push / PR ─▶ 1 build + tests ─▶ 2 SonarQube Cloud ─┐
                              └▶ 3 Dependency-Check ┴─▶ 4 docker build ─▶ 5 Trivy ─▶ 6 push ACR ─▶ 7 blue/green deploy
                                   + SBOM                (4 images)                (main only)   (main, "production")
```

Gates run from cheapest to most expensive: a vulnerable JAR is cheapest to stop as a line in
`pom.xml` and most expensive once it's running. Stage 3 runs **before** any Docker build.

| Workflow | When | What |
| --- | --- | --- |
| `app-ci.yml` | push to `main`, pull requests | the 7 stages above |
| `nightly-scan.yml` | 01:47 Sri Lanka time | re-runs Dependency-Check + Trivy on unchanged code (new CVEs appear daily) |
| `infra.yml` | PRs touching `infra/`, manual | fmt, validate, tflint, Trivy IaC scan, plan as a PR comment; manual apply/destroy |
| `teardown.yml` | nightly if `AUTO_TEARDOWN=true`, manual | destroys stacks so a forgotten demo can't drain the credit |

## One-time setup

1. **Create a GitHub repository** and push the code:
   ```bash
   gh repo create your-org/pulsehealth --private --source=. --push
   ```
2. **NVD API key** (free): request one at nvd.nist.gov/developers/request-an-api-key, then
   `gh secret set NVD_API_KEY`. Without it, the first Dependency-Check update can take hours.
3. **SonarQube Cloud**: sign in at sonarcloud.io with GitHub, import the repo, choose
   "GitHub Actions" analysis, copy the token. Check the free plan's terms for private repos;
   if it doesn't cover yours, making the repo public is fine (it contains no secrets or PHI).
   ```bash
   gh secret set SONAR_TOKEN
   gh variable set SONAR_ORGANIZATION --body "<your-org-key>"
   gh variable set SONAR_PROJECT_KEY  --body "<your-project-key>"
   ```
   Until these are set, the Sonar job is skipped and the rest of the pipeline still runs.
4. **Azure variables** come from `tofu output github_vars` after phase 5:
   `AZURE_CLIENT_ID`, `AZURE_TENANT_ID`, `AZURE_SUBSCRIPTION_ID`, `ACR_NAME`, `RESOURCE_GROUP`, `NAME_PREFIX`.
   Until `ACR_NAME` is set, images are built and scanned but not pushed or deployed.
5. **Protect `main`**: Settings → Branches → require a pull request, 1 review, and the status checks
   `1 · Build and unit test` and `3 · OWASP Dependency-Check + SBOM`.
6. **Environments**: create `production` (deploys) and `infra` (apply/destroy), each with one
   required reviewer from the team. That's the manual approval gate.

## No secrets for Azure: OIDC federation

GitHub Actions gets a short-lived token signed by GitHub and exchanges it for an Azure token.
Azure trusts it because OpenTofu created a federated credential on the `id-…-github` managed
identity for `repo:<owner>/<repo>:ref:refs/heads/main`, `…:environment:production` and
`…:pull_request`. There is no client secret anywhere to leak or rotate.

## The Log4Shell demo (the strongest moment of the viva)

```bash
./scripts/log4shell-demo.sh          # creates branch demo/log4shell with log4j-core 2.14.1
git push -u origin demo/log4shell
gh pr create --fill
```

The PR's pipeline fails at **3 · OWASP Dependency-Check** with CVE-2021-44228 (CVSS 10.0),
and stage 4 (Docker build) never runs. Screenshot the failed run and the code-scanning alert,
then close the PR and delete the branch. Then show a green run on `main`.

## Suppressions are risk decisions

`security/dc-suppressions.xml` requires a reason, a reviewer and an `until=` expiry date for every
entry. After the date, the build fails again. Same rule for `infra/.trivyignore`.

## Deployment strategy (scripts/deploy.sh)

- **alert-service** (HTTP): blue/green. The new revision gets label `green` and 0% traffic, is smoke-tested
  at its own URL, then receives 100%. A failed smoke test deactivates it, so users never see it.
- **consumers** (no HTTP): rolling. The new revision joins the Event Hubs consumer group, partitions
  rebalance onto it, and the old revision is retired. Checkpoints mean no reading is skipped.

Supply-chain note: see [SUPPLY-CHAIN.md](SUPPLY-CHAIN.md). The security scanner's own GitHub Action
was hijacked in March 2026, which is why actions should be pinned to commit SHAs.
