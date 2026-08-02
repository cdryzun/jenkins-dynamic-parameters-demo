#!/usr/bin/env groovy

import groovy.json.JsonOutput


def call(Map config = [:]) {
    List modules = config.modules as List
    String versionApiUrl = config.versionApiUrl?.toString()?.trim()
    String paramPrefix = (config.paramPrefix ?: 'DEMO_').toString()

    if (!modules) {
        error('modules must contain at least one module')
    }
    if (!(versionApiUrl ==~ /^https?:\/\/[A-Za-z0-9._:-]+(?:\/[^\s?]*)?$/)) {
        error('versionApiUrl must be a trusted HTTP or HTTPS URL without a query string')
    }
    if (!(paramPrefix ==~ /^[A-Z][A-Z0-9_]{0,30}_$/)) {
        error('paramPrefix must be an uppercase identifier ending with an underscore')
    }

    List generated = []
    Set moduleNames = [] as Set
    Set parameterIdentifiers = [] as Set
    modules.eachWithIndex { module, index ->
        String moduleName = module.name?.toString()
        String displayName = module.displayName?.toString()
        String apiModule = (module.apiModule ?: moduleName)?.toString()
        if (!(moduleName ==~ /^[a-z][a-z0-9_-]{0,31}$/)) {
            error("modules[${index}].name is invalid")
        }
        if (!moduleNames.add(moduleName)) {
            error("modules[${index}].name duplicates an earlier module")
        }
        if (!displayName || displayName.length() > 64) {
            error("modules[${index}].displayName is required and must be at most 64 characters")
        }
        if (!(apiModule ==~ /^[a-z][a-z0-9_-]{0,31}$/)) {
            error("modules[${index}].apiModule is invalid")
        }

        String identifier = moduleName.toUpperCase().replace('-', '_')
        if (!parameterIdentifiers.add(identifier)) {
            error("modules[${index}].name collides with another generated parameter identifier")
        }
        String typeParameter = "${paramPrefix}${identifier}_VERSION_TYPE"
        String versionParameter = "${paramPrefix}${identifier}_VERSION"
        String typeParameterLiteral = JsonOutput.toJson(typeParameter)
        String apiUrlLiteral = JsonOutput.toJson(versionApiUrl)
        String apiModuleLiteral = JsonOutput.toJson(apiModule)

        generated << [
            $class: 'ChoiceParameter',
            name: typeParameter,
            description: "${displayName}: version source",
            choiceType: 'PT_RADIO',
            script: [
                $class: 'GroovyScript',
                script: [
                    classpath: [],
                    sandbox: true,
                    script: "return ['release:selected', 'commit']"
                ],
                fallbackScript: [
                    classpath: [],
                    sandbox: true,
                    script: "return ['release:selected']"
                ]
            ]
        ]

        generated << [
            $class: 'CascadeChoiceParameter',
            name: versionParameter,
            description: "${displayName}: version",
            choiceType: 'PT_SINGLE_SELECT',
            filterable: true,
            filterLength: 1,
            referencedParameters: typeParameter,
            script: [
                $class: 'GroovyScript',
                script: [
                    classpath: [],
                    sandbox: true,
                    script: """
                        import groovy.json.JsonSlurper
                        import java.net.URLEncoder

                        def selectedType = binding.variables.get(${typeParameterLiteral})?.toString()
                        if (!(selectedType in ['release', 'commit'])) {
                            return ['ERROR: INVALID_VERSION_TYPE']
                        }

                        def connection
                        try {
                            def moduleName = URLEncoder.encode(${apiModuleLiteral}, 'UTF-8')
                            def endpoint = new URL(${apiUrlLiteral} + '?module=' + moduleName)
                            connection = endpoint.openConnection()
                            connection.connectTimeout = 3000
                            connection.readTimeout = 3000
                            connection.setRequestProperty('Accept', 'application/json')

                            if (connection.responseCode != 200) {
                                return ['ERROR: VERSION_API_HTTP_' + connection.responseCode]
                            }

                            def payload = new JsonSlurper().parse(connection.inputStream)
                            if (!(payload?.versions instanceof List)) {
                                return ['ERROR: VERSION_API_SCHEMA']
                            }

                            def versions = payload.versions.findAll { item ->
                                item instanceof Map && item.type?.toString() == selectedType && item.version
                            }.collect { item ->
                                item.version.toString()
                            }.findAll { version ->
                                version ==~ /^[A-Za-z0-9][A-Za-z0-9._+\/@:-]{0,127}\$/
                            }.unique().take(100)

                            return versions ?: ['ERROR: NO_MATCHING_VERSIONS']
                        } catch (Exception ignored) {
                            return ['ERROR: VERSION_API_UNAVAILABLE']
                        } finally {
                            if (connection != null) {
                                connection.disconnect()
                            }
                        }
                    """
                ],
                fallbackScript: [
                    classpath: [],
                    sandbox: true,
                    script: "return ['ERROR: VERSION_API_UNAVAILABLE']"
                ]
            ]
        ]
    }

    return generated
}
