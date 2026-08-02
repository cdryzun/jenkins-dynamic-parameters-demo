#!/usr/bin/env groovy

@Library('jenkins-dynamic-parameters-demo@main') _

// Trusted configuration. Keep endpoints, project IDs, refs, and credential IDs out of build parameters.
def modules = [
    [name: 'core', displayName: 'Core module'],
    [name: 'media', displayName: 'Media module'],
    [name: 'utils', displayName: 'Utilities module']
]
def projectMap = [
    'demo-java': '1001',
    'demo-rust': '1002'
]
def trusted = [
    versionApiUrl: 'http://127.0.0.1:8000/versions',
    gitlabUrl: 'https://gitlab.example.com',
    gitlabBranch: 'main',
    gitlabCredentialId: 'gitlab-api-token',
    timeoutMinutes: 30,
    pollIntervalSeconds: 10
]
def paramPrefix = 'DEMO_'
def selections = []

properties([
    parameters([
        choice(
            name: 'TARGET_PROJECT',
            choices: projectMap.keySet().sort(),
            description: 'Downstream project'
        ),
        booleanParam(
            name: 'DRY_RUN',
            defaultValue: true,
            description: 'Validate and print the downstream variables without triggering GitLab'
        )
    ] + dynamicModuleParameters(
        modules: modules,
        versionApiUrl: trusted.versionApiUrl,
        paramPrefix: paramPrefix
    ))
])

pipeline {
    agent any

    options {
        buildDiscarder(logRotator(numToKeepStr: '20'))
        timeout(time: 45, unit: 'MINUTES')
        disableConcurrentBuilds()
    }

    stages {
        stage('Validate selection') {
            steps {
                script {
                    if (params.DRY_RUN == null) {
                        error('Run the job again with Build with Parameters; this build installed the parameters')
                    }
                    if (!projectMap.containsKey(params.TARGET_PROJECT)) {
                        error('TARGET_PROJECT is not in the trusted project map')
                    }
                    selections = validateModuleSelection(
                        modules: modules,
                        values: params,
                        paramPrefix: paramPrefix
                    )
                }
            }
        }

        stage('Review variables') {
            steps {
                script {
                    def variables = collectModuleVersions(
                        selections: selections,
                        variablePrefix: paramPrefix
                    )
                    echo "Target project: ${params.TARGET_PROJECT}"
                    selections.each { selection ->
                        echo "${selection.displayName}: ${selection.version} (${selection.versionType})"
                    }
                    echo "Downstream variable names: ${variables.keySet().sort().join(', ')}"
                }
            }
        }

        stage('Trigger GitLab pipeline') {
            when {
                expression { params.DRY_RUN == false }
            }
            steps {
                script {
                    def variables = collectModuleVersions(
                        selections: selections,
                        variablePrefix: paramPrefix
                    )
                    variables['JENKINS_BUILD_NUMBER'] = env.BUILD_NUMBER
                    variables['JENKINS_JOB_NAME'] = env.JOB_NAME

                    def result = triggerGitLabPipeline(
                        gitlabUrl: trusted.gitlabUrl,
                        projectId: projectMap[params.TARGET_PROJECT],
                        branch: trusted.gitlabBranch,
                        credentialId: trusted.gitlabCredentialId,
                        variables: variables,
                        timeoutMinutes: trusted.timeoutMinutes,
                        pollIntervalSeconds: trusted.pollIntervalSeconds
                    )
                    currentBuild.description = "${params.TARGET_PROJECT} | ${result.status} | pipeline ${result.pipelineId}"
                    echo "GitLab pipeline: ${result.webUrl}"
                    if (result.status != 'success') {
                        error("GitLab pipeline finished with status: ${result.status}")
                    }
                }
            }
        }
    }

    post {
        success {
            echo 'Jenkins pipeline completed successfully'
        }
        failure {
            echo 'Jenkins pipeline failed; inspect the validation or downstream status above'
        }
    }
}
