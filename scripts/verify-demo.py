#!/usr/bin/env python3
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
EXPECTED_FILES = (
    ".github/workflows/verify.yml",
    ".gitignore",
    "Jenkinsfile",
    "LICENSE",
    "README.md",
    "docker-compose.yml",
    "mock-api/server.py",
    "mock-api/test_server.py",
    "vars/collectModuleVersions.groovy",
    "vars/dynamicModuleParameters.groovy",
    "vars/triggerGitLabPipeline.groovy",
    "vars/validateModuleSelection.groovy",
)
FORBIDDEN_TERMS = (
    "cp" + "innov",
    "cp" + "-sdk",
    "cp" + "sdk",
    "get" + "sdk",
)


def read(relative_path):
    return (ROOT / relative_path).read_text(encoding="utf-8")


def verify_files_exist():
    missing = [path for path in EXPECTED_FILES if not (ROOT / path).is_file()]
    if missing:
        raise AssertionError(f"missing required files: {', '.join(missing)}")


def verify_sanitized():
    violations = []
    for path in ROOT.rglob("*"):
        if not path.is_file() or ".git" in path.parts or "__pycache__" in path.parts:
            continue
        text = path.read_text(encoding="utf-8", errors="ignore").lower()
        for term in FORBIDDEN_TERMS:
            if term in text:
                violations.append(f"{path.relative_to(ROOT)} contains {term}")
    if violations:
        raise AssertionError("; ".join(violations))


def verify_jenkins_contract():
    jenkinsfile = read("Jenkinsfile")
    if "defaultValue: true" not in jenkinsfile or "name: 'DRY_RUN'" not in jenkinsfile:
        raise AssertionError("DRY_RUN must default to true")
    for forbidden_parameter in ("GITLAB_PROJECT_ID", "GITLAB_CREDENTIAL_ID", "GITLAB_URL"):
        if f"name: '{forbidden_parameter}'" in jenkinsfile:
            raise AssertionError(f"{forbidden_parameter} must remain trusted configuration")

    parameters = read("vars/dynamicModuleParameters.groovy")
    for required in (
        "connectTimeout = 3000",
        "readTimeout = 3000",
        "take(100)",
        "ERROR: VERSION_API_UNAVAILABLE",
        "connection.disconnect()",
        "moduleNames.add(moduleName)",
        "parameterIdentifiers.add(identifier)",
    ):
        if required not in parameters:
            raise AssertionError(f"dynamic parameters missing safeguard: {required}")

    trigger = read("vars/triggerGitLabPipeline.groovy")
    for required in (
        "maskValue: true",
        "consoleLogResponseBody: false",
        "timeout(time: timeoutMinutes, unit: 'MINUTES')",
        "allowedVariableName",
        "terminalStatuses",
        "/pipelines/${pipeline.id}",
    ):
        if required not in trigger:
            raise AssertionError(f"GitLab trigger missing safeguard: {required}")
    if "echo token" in trigger.lower():
        raise AssertionError("token must never be logged")


def verify_documentation():
    readme = read("README.md")
    for heading in (
        "## Architecture",
        "## Quick start",
        "## Trust boundaries",
        "## Failure behavior",
        "## Verification",
    ):
        if heading not in readme:
            raise AssertionError(f"README missing section: {heading}")
    if "Run the job once to install the parameters, then open Build with Parameters" not in readme:
        raise AssertionError("README must document the first-build parameter refresh")


def main():
    verify_files_exist()
    verify_sanitized()
    verify_jenkins_contract()
    verify_documentation()
    print("Demo verification passed")


if __name__ == "__main__":
    main()
