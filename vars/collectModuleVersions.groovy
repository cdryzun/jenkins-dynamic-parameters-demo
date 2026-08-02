#!/usr/bin/env groovy


def call(Map config = [:]) {
    List selections = config.selections as List
    String variablePrefix = (config.variablePrefix ?: 'DEMO_').toString()

    if (!selections) {
        error('selections must contain at least one validated module')
    }
    if (!(variablePrefix ==~ /^[A-Z][A-Z0-9_]{0,30}_$/)) {
        error('variablePrefix must be an uppercase identifier ending with an underscore')
    }

    Map variables = [:]
    selections.each { selection ->
        String identifier = selection.name.toString().toUpperCase().replace('-', '_')
        variables["${variablePrefix}${identifier}_VERSION"] = selection.version.toString()
        variables["${variablePrefix}${identifier}_VERSION_TYPE"] = selection.versionType.toString()
    }
    return variables
}
