package dev.botta.trantor.config

import dev.botta.json.values.JsonValue

interface Config {
    operator fun get(path: String): String?
    fun has(path: String): Boolean

    /**
     * The value at [path], for one the application cannot work without.
     *
     * A blank value, empty or only whitespace, counts as missing: an environment variable left empty in a deployment
     * is a setting nobody filled in, and failing here says so before something else fails further from the cause.
     * The value is given as it is, not trimmed. To accept an empty value, read it with [get].
     *
     * @throws RequiredConfigError when there is no value at [path], or it is blank.
     */
    fun required(path: String): String {
        val value = get(path) ?: throw RequiredConfigError(path)
        if (value.isBlank()) throw RequiredConfigError(path, isBlank = true)
        return value
    }

    fun hasSection(path: String): Boolean
    fun getSection(path: String): ConfigSection
    fun getChildren(): List<ConfigSection>
    fun toJson(): JsonValue
}
