@file:Suppress("ClassName")

package dev.botta.trantor.core.tx

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class TransactionalTest {
    @Nested
    inner class `a block that throws` {
        @Test
        fun `rolls back and throws what the block threw`() {
            assertThatThrownBy { transactions.transactional { error("the order is not placed") } }
                .hasMessage("the order is not placed")
            assertThat(transaction.rolledBack).isTrue()
        }

        @Test
        fun `keeps what the block threw when the rollback fails too, with that failure as suppressed`() {
            transaction.rollbackFailure = IllegalStateException("connection lost")

            assertThatThrownBy { transactions.transactional { error("the order is not placed") } }
                .hasMessage("the order is not placed")
                .satisfies({ assertThat(it.suppressed.map(Throwable::message)).containsExactly("connection lost") })
        }
    }

    @Nested
    inner class `a block that returns` {
        @Test
        fun `commits and returns what the block returned`() {
            val result = transactions.transactional { "placed" }

            assertThat(result).isEqualTo("placed")
            assertThat(transaction.committed).isTrue()
        }
    }

    private class FakeTransaction: Transaction {
        var committed = false
        var rolledBack = false
        var rollbackFailure: Throwable? = null
        override var isClosed = false

        override fun commit() {
            committed = true
            isClosed = true
        }

        override fun rollback() {
            rolledBack = true
            isClosed = true
            rollbackFailure?.let { throw it }
        }

        override fun afterComplete(action: () -> Unit) {}

        override fun afterCommit(action: () -> Unit) {}

        override fun afterRollback(action: () -> Unit) {}

        override fun close() {}
    }

    private val transaction = FakeTransaction()
    private val transactions = object: TransactionManager {
        override val activeTransaction = null
        override fun beginTransaction() = transaction
    }
}
