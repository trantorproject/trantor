package dev.botta.trantor.web.client.testing

import org.apache.logging.log4j.Level
import org.apache.logging.log4j.LogManager
import org.apache.logging.log4j.core.LogEvent
import org.apache.logging.log4j.core.LoggerContext
import org.apache.logging.log4j.core.appender.AbstractAppender
import org.apache.logging.log4j.core.config.LoggerConfig
import org.apache.logging.log4j.core.config.Property
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Keeps what the logger of [type] writes, at every level, until it is closed. What it keeps does not reach the
 * console.
 */
class CapturedLogs(type: Class<*>): AutoCloseable {
    private val loggerName = type.name
    private val events = CopyOnWriteArrayList<LogEvent>()
    private val context = LogManager.getContext(false) as LoggerContext
    private val appender = object: AbstractAppender("captured-$loggerName", null, null, true, Property.EMPTY_ARRAY) {
        override fun append(event: LogEvent) {
            events.add(event.toImmutable())
        }
    }

    init {
        appender.start()
        val logger = LoggerConfig(loggerName, Level.ALL, false)
        logger.addAppender(appender, null, null)
        context.configuration.addLogger(loggerName, logger)
        context.updateLoggers()
    }

    val messages get() = events.map { it.message.formattedMessage }

    fun at(level: Level) = events.filter { it.level == level }.map { it.message.formattedMessage }

    override fun close() {
        context.configuration.removeLogger(loggerName)
        context.updateLoggers()
        appender.stop()
    }
}
