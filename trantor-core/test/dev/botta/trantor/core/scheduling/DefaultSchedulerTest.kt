@file:Suppress("ClassName")

package dev.botta.trantor.core.scheduling

import dev.botta.trantor.serialization.gson.GsonSerializer
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.sql.SQLException
import java.time.Duration
import javax.sql.DataSource

class DefaultSchedulerTest {
    @Nested
    inner class `stopping` {
        @Test
        fun `leaves no thread of its own running`() {
            val scheduler = DefaultScheduler(database, GsonSerializer())
            scheduler.start()
            val threads = schedulerThreads()

            scheduler.stop()

            assertThat(threads).isNotEmpty().allMatch { it.join(Duration.ofSeconds(1)) }
        }
    }

    private fun schedulerThreads() =
        Thread.getAllStackTraces().keys.filter { it.isAlive && it.name.startsWith("db-scheduler") }

    private val database = mockk<DataSource> { every { connection } throws SQLException("There is no database") }
}
