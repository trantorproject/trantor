package dev.botta.trantor.config

/**
 * A value the application asked for with [Config.required] is not in the configuration, or [isBlank]: there, but
 * empty or only whitespace, like an environment variable set to nothing.
 */
class RequiredConfigError(val path: String, val isBlank: Boolean = false):
    RuntimeException("Missing required config $path" + if (isBlank) ": it is blank" else "")
