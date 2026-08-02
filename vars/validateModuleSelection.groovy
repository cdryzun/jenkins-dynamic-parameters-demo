#!/usr/bin/env groovy


def call(Map config = [:]) {
    List modules = config.modules as List
    Map values = config.values as Map
    String paramPrefix = (config.paramPrefix ?: 'DEMO_').toString()

    if (!modules) {
        error('modules must contain at least one module')
    }
    if (values == null) {
        error('values must be provided')
    }

    List errors = []
    List selections = modules.collect { module ->
        String moduleName = module.name?.toString()
        String identifier = moduleName?.toUpperCase()?.replace('-', '_')
        String typeParameter = "${paramPrefix}${identifier}_VERSION_TYPE"
        String versionParameter = "${paramPrefix}${identifier}_VERSION"
        String versionType = values[typeParameter]?.toString()?.trim()
        String version = values[versionParameter]?.toString()?.trim()

        if (!(versionType in ['release', 'commit'])) {
            errors << "${module.displayName ?: moduleName}: invalid version type"
        }
        if (!version || version.startsWith('ERROR:')) {
            errors << "${module.displayName ?: moduleName}: select a valid version"
        } else if (!(version ==~ /^[A-Za-z0-9][A-Za-z0-9._+\/@:-]{0,127}$/)) {
            errors << "${module.displayName ?: moduleName}: invalid version value"
        }

        return [
            name: moduleName,
            displayName: module.displayName ?: moduleName,
            versionType: versionType,
            version: version
        ]
    }

    if (errors) {
        error("Parameter validation failed:\n- ${errors.join('\n- ')}")
    }
    return selections
}
