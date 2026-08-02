# Jenkins Dynamic Parameters Demo

This repository is a small Jenkins Shared Library example for jobs that choose several module versions and optionally trigger a downstream GitLab pipeline. The default path is a dry run: Jenkins validates the form and prints the variable names without calling GitLab.

The example uses generic modules, placeholder project IDs, and a local version API. Replace the trusted configuration in `Jenkinsfile` before using it outside a test Jenkins instance.

## Architecture

```mermaid
flowchart LR
    User[Build with Parameters] --> Choices[Active Choices parameters]
    Choices -->|3 s timeout| VersionAPI[Version API]
    Choices --> Validate[Pipeline validation]
    Validate --> Variables[Allowlisted variables]
    Variables --> DryRun{DRY_RUN}
    DryRun -->|true| Report[Console summary]
    DryRun -->|false| GitLab[GitLab pipeline API]
    GitLab --> Poll[Bounded status polling]
    Poll --> Result[Jenkins result]
```

The form is a convenience layer. `validateModuleSelection.groovy` checks every value again after the build starts, before any credential is bound or downstream request is made.

## Repository layout

```text
.
├── Jenkinsfile
├── vars/
│   ├── dynamicModuleParameters.groovy
│   ├── validateModuleSelection.groovy
│   ├── collectModuleVersions.groovy
│   └── triggerGitLabPipeline.groovy
├── mock-api/
│   ├── server.py
│   └── test_server.py
├── scripts/verify-demo.py
└── docker-compose.yml
```

## Requirements

Use a test Jenkins controller with these plugins:

- Pipeline
- Active Choices
- HTTP Request
- Credentials Binding

The Active Choices scripts run on the Jenkins controller. The controller must be able to reach the version API, and the endpoint should answer quickly. The demo sets 3-second connect and read timeouts so a slow catalog does not leave the parameter page waiting indefinitely.

## Quick start

### 1. Start the version API

With Docker Compose:

```bash
docker compose up -d version-api
curl -fsS 'http://127.0.0.1:8000/versions?module=core'
```

Without Docker:

```bash
python3 mock-api/server.py
```

If Jenkins runs in a container, change `trusted.versionApiUrl` in `Jenkinsfile` to an address reachable from that container, such as `http://host.docker.internal:8000/versions` on supported Docker installations.

### 2. Configure the Shared Library

In **Manage Jenkins > System > Global Trusted Pipeline Libraries**, add:

| Setting | Value |
|---|---|
| Name | `jenkins-dynamic-parameters-demo` |
| Default version | `main` |
| Retrieval method | Modern SCM |
| Project repository | This Git repository |

For production jobs, review the library and pin a release tag instead of following `main`.

### 3. Create the Pipeline job

Create a Pipeline job that loads the repository `Jenkinsfile`, or paste the file into a test job. Check the trusted block near the top:

```groovy
def trusted = [
    versionApiUrl: 'http://127.0.0.1:8000/versions',
    gitlabUrl: 'https://gitlab.example.com',
    gitlabBranch: 'main',
    gitlabCredentialId: 'gitlab-api-token',
    timeoutMinutes: 30,
    pollIntervalSeconds: 10
]
```

API origins, project IDs, refs, and credential IDs stay in reviewed Pipeline code. They are deliberately not editable build parameters.

### 4. Install and use the parameters

Run the job once to install the parameters, then open Build with Parameters. Keep `DRY_RUN` selected for the first test. Choose a version type and version for each module, then build again.

The first parameterized run should print the selected versions and these variable names:

```text
DEMO_CORE_VERSION
DEMO_CORE_VERSION_TYPE
DEMO_MEDIA_VERSION
DEMO_MEDIA_VERSION_TYPE
DEMO_UTILS_VERSION
DEMO_UTILS_VERSION_TYPE
```

## Parameter contract

| Parameter | Source | Accepted values |
|---|---|---|
| `TARGET_PROJECT` | Trusted `projectMap` keys | A configured project name |
| `DRY_RUN` | Static Jenkins parameter | `true` by default |
| `DEMO_<MODULE>_VERSION_TYPE` | Active Choices | `release` or `commit` |
| `DEMO_<MODULE>_VERSION` | Version API | One validated catalog value |

`ERROR:` entries are display-only sentinels. The validation stage rejects them, so an API outage cannot turn a fallback string into a downstream version.

## Version API contract

The parameter script sends one request per module:

```http
GET /versions?module=core
Accept: application/json
```

A successful response has this shape:

```json
{
  "module": "core",
  "versions": [
    {"version": "v2.3.1", "type": "release"},
    {"version": "8f2c4a1", "type": "commit"}
  ]
}
```

The script accepts at most 100 unique values per module. Version strings are limited to 128 characters and a conservative character set before they reach the Pipeline.

## Optional GitLab trigger

Leave `DRY_RUN=true` until the form and validation stages behave as expected. To enable the downstream call:

1. Add a Jenkins **Secret text** credential containing a GitLab token with the minimum API scope needed for the target project.
2. Set `trusted.gitlabUrl`, `trusted.gitlabCredentialId`, `trusted.gitlabBranch`, and `projectMap` in reviewed code.
3. Clear `DRY_RUN` for one test build.

`triggerGitLabPipeline.groovy` sends only the map returned by `collectModuleVersions.groovy` plus two Jenkins metadata values. It masks the token header, suppresses response bodies in the console, validates variable names and values, and stops polling after the configured timeout.

## Trust boundaries

- Module names, API origin, GitLab origin, project IDs, branch, and credential ID are trusted code configuration.
- Build users choose only a project alias, version source, version, and dry-run mode.
- UI values are validated again inside the Pipeline.
- The GitLab token exists only inside `withCredentials`; the job never prints it.
- The mock API binds to `127.0.0.1` in Docker Compose and runs read-only with all Linux capabilities dropped.

Do not turn the API URL or credential ID into free-form build parameters. That would move network and credential selection outside code review.

## Failure behavior

| Failure | Parameter page | Pipeline result |
|---|---|---|
| Version API timeout | Shows `ERROR: VERSION_API_UNAVAILABLE` | Validation fails before credentials are bound |
| Non-200 API response | Shows an `ERROR:` status | Validation fails |
| Unexpected API schema | Shows `ERROR: VERSION_API_SCHEMA` | Validation fails |
| Unknown target project | No valid trusted mapping | Validation fails |
| GitLab create request fails | Parameters remain valid | HTTP Request step fails |
| GitLab reaches `failed`, `canceled`, `skipped`, or `manual` | Not applicable | Jenkins marks the build failed |
| GitLab never reaches a terminal state | Not applicable | Jenkins timeout aborts polling |

## Verification

The repository uses only the Python standard library for local checks:

```bash
python3 -m unittest discover -s mock-api -p 'test_*.py'
python3 scripts/verify-demo.py
python3 -m compileall -q mock-api scripts
```

The verifier checks required files, internal-name sanitization, dry-run defaults, timeout guards, error sentinels, variable allowlisting, credential masking, and the documented first-build behavior.

A Jenkins smoke test still matters because Active Choices and Pipeline steps run inside Jenkins rather than a local Groovy process:

1. Run once and confirm the parameters appear.
2. Stop the version API and confirm each selector shows an `ERROR:` sentinel within a few seconds.
3. Start the API, run with `DRY_RUN=true`, and confirm no GitLab request occurs.
4. Use a test GitLab project, clear `DRY_RUN`, and confirm the Jenkins result follows the downstream terminal status.

## License

MIT
