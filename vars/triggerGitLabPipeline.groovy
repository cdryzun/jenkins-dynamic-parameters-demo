#!/usr/bin/env groovy

import groovy.json.JsonOutput
import groovy.json.JsonSlurperClassic
import java.net.URLEncoder


def call(Map config = [:]) {
    String gitlabUrl = config.gitlabUrl?.toString()?.trim()?.replaceAll('/+$', '')
    String projectId = config.projectId?.toString()?.trim()
    String branch = (config.branch ?: 'main').toString()?.trim()
    String credentialId = config.credentialId?.toString()?.trim()
    Map variables = config.variables ?: [:]
    int timeoutMinutes = (config.timeoutMinutes ?: 30) as int
    int pollIntervalSeconds = (config.pollIntervalSeconds ?: 10) as int

    if (!(gitlabUrl ==~ /^https:\/\/[A-Za-z0-9.-]+(?::[0-9]+)?$/)) {
        error('gitlabUrl must be a trusted HTTPS origin')
    }
    if (!(projectId ==~ /^[0-9]+$/)) {
        error('projectId must be numeric')
    }
    if (!(branch ==~ /^[A-Za-z0-9][A-Za-z0-9._\/-]{0,127}$/) || branch.contains('..')) {
        error('branch is invalid')
    }
    if (!credentialId) {
        error('credentialId is required')
    }
    if (!(1..120).contains(timeoutMinutes)) {
        error('timeoutMinutes must be between 1 and 120')
    }
    if (!(5..60).contains(pollIntervalSeconds)) {
        error('pollIntervalSeconds must be between 5 and 60')
    }

    def allowedVariableName = ~/^[A-Z][A-Z0-9_]{0,63}$/
    variables.each { key, value ->
        String text = value?.toString()
        if (!(key.toString() ==~ allowedVariableName)) {
            error("GitLab variable name is invalid: ${key}")
        }
        if (text == null || text.length() > 256 || text.contains('\n') || text.contains('\r')) {
            error("GitLab variable value is invalid: ${key}")
        }
    }

    String encodedProject = URLEncoder.encode(projectId, 'UTF-8')
    String projectEndpoint = "${gitlabUrl}/api/v4/projects/${encodedProject}"
    String createEndpoint = "${projectEndpoint}/pipeline"
    Map payload = [
        ref: branch,
        variables: variables.collect { key, value ->
            [key: key.toString(), value: value.toString()]
        }
    ]
    Set terminalStatuses = ['success', 'failed', 'canceled', 'skipped', 'manual'] as Set
    Map pipeline

    withCredentials([string(credentialsId: credentialId, variable: 'GITLAB_API_TOKEN')]) {
        def createResponse = httpRequest(
            url: createEndpoint,
            httpMode: 'POST',
            contentType: 'APPLICATION_JSON',
            acceptType: 'APPLICATION_JSON',
            requestBody: JsonOutput.toJson(payload),
            customHeaders: [[name: 'PRIVATE-TOKEN', value: env.GITLAB_API_TOKEN, maskValue: true]],
            validResponseCodes: '201',
            consoleLogResponseBody: false,
            quiet: true
        )
        pipeline = new JsonSlurperClassic().parseText(createResponse.content) as Map
        if (!pipeline.id || !pipeline.web_url || !pipeline.status) {
            error('GitLab create-pipeline response is missing required fields')
        }

        timeout(time: timeoutMinutes, unit: 'MINUTES') {
            while (!terminalStatuses.contains(pipeline.status?.toString())) {
                sleep(time: pollIntervalSeconds, unit: 'SECONDS')
                def statusResponse = httpRequest(
                    url: "${projectEndpoint}/pipelines/${pipeline.id}",
                    httpMode: 'GET',
                    acceptType: 'APPLICATION_JSON',
                    customHeaders: [[name: 'PRIVATE-TOKEN', value: env.GITLAB_API_TOKEN, maskValue: true]],
                    validResponseCodes: '200',
                    consoleLogResponseBody: false,
                    quiet: true
                )
                pipeline = new JsonSlurperClassic().parseText(statusResponse.content) as Map
                echo "GitLab pipeline ${pipeline.id}: ${pipeline.status}"
            }
        }
    }

    return [
        pipelineId: pipeline.id.toString(),
        status: pipeline.status.toString(),
        webUrl: pipeline.web_url.toString()
    ]
}
