@file:Suppress("ClassName")

package dev.botta.trantor.data.jdbc.transactions

import dev.botta.trantor.core.cache.InMemoryCache
import dev.botta.trantor.core.events.DefaultEventDispatcher
import dev.botta.trantor.core.events.serialization.DefaultEventSerializer
import dev.botta.trantor.core.jobs.*
import dev.botta.trantor.core.jobs.serialization.DefaultJobSerializer
import dev.botta.trantor.core.queues.*
import dev.botta.trantor.core.tx.transactional
import dev.botta.trantor.data.jdbc.ConnectionStub
import dev.botta.trantor.data.jdbc.SavePoints
import dev.botta.trantor.data.jdbc.transactions.manager.ThreadLocalJdbcTransactionManager
import dev.botta.trantor.primitives.events.*
import dev.botta.trantor.serialization.gson.GsonSerializer
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import javax.sql.DataSource
import kotlin.reflect.KClass

/**
 * What the dispatchers and the cache of trantor-core do with what waits for the commit of a JDBC transaction.
 * The dispatchers ask the transaction manager whether there is a transaction in course, so what they do here
 * depends on what that answers while those actions run.
 */
class JdbcTransactionAfterCommitTest {
    @Nested
    inner class `a handler that runs after the commit` {
        @Test
        fun `dispatches a job, which leaves once`() {
            events.subscribe(Handler(OrderPlaced::class) { jobs.dispatch(SendReceipt()) })

            transactions.transactional { events.publish(OrderPlaced()) }

            assertThat(queue.committedWhenEnqueued).containsExactly(true)
        }

        @Test
        fun `publishes another event, whose handlers run right away`() {
            events.subscribe(Handler(OrderPlaced::class) { events.publish(ReceiptRequested()) })
            events.subscribe(Handler(ReceiptRequested::class) { jobs.dispatch(SendReceipt()) })

            transactions.transactional { events.publish(OrderPlaced()) }

            assertThat(queue.committedWhenEnqueued).containsExactly(true)
        }
    }

    @Nested
    inner class `a queued handler` {
        @Test
        fun `leaves on its queue once, after the commit`() {
            events.subscribe(QueuedHandler())

            transactions.transactional { events.publish(OrderPlaced()) }

            assertThat(queue.committedWhenEnqueued).containsExactly(true)
        }
    }

    @Nested
    inner class `nothing leaves` {
        @Test
        fun `before the commit`() {
            events.subscribe(Handler(OrderPlaced::class) { jobs.dispatch(SendReceipt()) })

            transactions.transactional {
                events.publish(OrderPlaced())
                jobs.dispatch(SendReceipt())

                assertThat(queue.committedWhenEnqueued).isEmpty()
            }
        }

        @Test
        fun `when it rolls back`() {
            events.subscribe(Handler(OrderPlaced::class) { jobs.dispatch(SendReceipt()) })

            assertThatThrownBy {
                transactions.transactional {
                    events.publish(OrderPlaced())
                    jobs.dispatch(SendReceipt())
                    error("the order is not placed")
                }
            }.hasMessage("the order is not placed")

            assertThat(queue.committedWhenEnqueued).isEmpty()
        }
    }

    @Nested
    inner class `the cache` {
        @Test
        fun `is read and written straight in L2 after the commit`() {
            var read: String? = null

            transactions.transactional { transaction ->
                cache.put("order", "placed")
                transaction.afterCommit {
                    cache.put("order", "paid")
                    read = cache.tryGet("order")
                }
            }

            assertThat(read).isEqualTo("paid")
            assertThat(cache.tryGet("order")).isEqualTo("paid")
        }

        @Test
        fun `forgets what the transaction kept in L1 even when something after the commit fails`() {
            assertThatThrownBy {
                transactions.transactional { transaction ->
                    transaction.afterCommit { error("the receipt could not be sent") }
                    cache.put("order", "placed")
                }
            }.hasMessage("the receipt could not be sent")
            cache.invalidate("order")

            val seen = transactions.transactional { cache.tryGet("order") }

            assertThat(seen).isNull()
        }
    }

    private class OrderPlaced: Event()
    private class ReceiptRequested: Event()
    private class SendReceipt: Job()

    private class Handler(eventType: KClass<out Event>, private val action: () -> Unit): EventHandler {
        override val eventTypes = listOf(eventType)

        override fun on(event: Event) = action()
    }

    private class QueuedHandler: QueuedEventHandler("receipts") {
        override val eventTypes = listOf(OrderPlaced::class)

        override fun on(event: Event) {}
    }

    private inner class RecordingQueue: MessageQueue {
        override val name = "receipts"
        override val system = "test_queue"
        val committedWhenEnqueued = mutableListOf<Boolean>()

        override fun enqueue(message: Message, options: EnqueueOptions) {
            committedWhenEnqueued.add(connection.wasCommited)
        }

        override fun poll() = emptyList<ReceivedMessage>()

        override fun clear() = committedWhenEnqueued.clear()

        override fun size() = committedWhenEnqueued.size

        override fun delete(message: ReceivedMessage) {}
    }

    private val connection = ConnectionStub(SavePoints())
    private val dataSource = mockk<DataSource>().also { every { it.connection } returns connection }
    private val transactions = ThreadLocalJdbcTransactionManager(TransactionAwareDataSource(dataSource))
    private val queue = RecordingQueue()
    private val jobs = DefaultJobDispatcher(
        JobQueueRegistry().apply { addQueue("receipts", queue) },
        JobHandlerRegistry(),
        DefaultJobSerializer(GsonSerializer()),
        transactions,
    )
    private val events = DefaultEventDispatcher(transactions, jobs, DefaultEventSerializer(GsonSerializer()))
    private val cache = InMemoryCache<String, String>(transactionManager = transactions)
}
