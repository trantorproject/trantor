package dev.botta.trantor.data.jdbc.transactions

import dev.botta.trantor.core.tx.Transaction
import dev.botta.trantor.primitives.logging.getLogger
import java.sql.*
import java.util.*

/**
 * A transaction on one JDBC connection. One begun while another is in course is a savepoint of it, and only the
 * outermost one commits.
 *
 * **What waits for the end runs once the transaction is over**, closed and with its connection given back: a job
 * dispatched there leaves right away, an event published there is handled right away, and what it writes goes in a
 * transaction of its own. Every action runs even when one before it throws; the first failure is thrown once all
 * of them ran, with the others as suppressed. An `Error` of the JVM stops them.
 */
class JdbcTransaction(val connection: Connection, private val onClose: () -> Unit): Transaction {
    private val logger = getLogger()
    private val afterCommitActions = mutableListOf<() -> Unit>()
    private val afterRollbackActions = mutableListOf<() -> Unit>()
    private var savepoints = ArrayDeque<Savepoint>()
    override var isClosed = false
        private set

    init {
        connection.autoCommit = false
    }

    fun beginNested() {
        val savepoint = connection.setSavepoint()
        savepoints.push(savepoint)
    }

    override fun commit() {
        if (isClosed) return

        if (hasNested()) {
            commitNested()
            return
        }

        try {
            connection.commit()
        } finally {
            giveBack()
        }
        runAll(afterCommitActions)
    }

    private fun commitNested() {
        val savepoint = savepoints.pop()
        connection.releaseSavepoint(savepoint)
    }

    private fun hasNested() = savepoints.isNotEmpty()

    override fun rollback() {
        if (isClosed) return

        if (hasNested()) {
            rollbackNested()
            return
        }
        try {
            connection.rollback()
        } finally {
            giveBack()
        }
        runAll(afterRollbackActions)
    }

    override fun afterComplete(action: () -> Unit) {
        afterCommit(action)
        afterRollback(action)
    }

    override fun afterCommit(action: () -> Unit) {
        if (isClosed) error("Cannot add callback to a closed transaction")
        afterCommitActions.add(action)
    }

    override fun afterRollback(action: () -> Unit) {
        if (isClosed) error("Cannot add callback to a closed transaction")
        afterRollbackActions.add(action)
    }

    private fun rollbackNested() {
        val savepoint = savepoints.pop()
        connection.rollback(savepoint)
    }

    // A connection that cannot go back to auto commit is broken: it is given back all the same, or the manager would
    // keep this transaction as the one in course of its thread, and the next request there would nest in it
    private fun giveBack() {
        try {
            connection.autoCommit = true
        } catch (e: SQLException) {
            logger.warn("Could not put the connection back on auto commit", e)
        } finally {
            setClosed()
        }
    }

    private fun setClosed() {
        isClosed = true
        onClose()
    }

    private fun runAll(actions: List<() -> Unit>) {
        var failure: Exception? = null
        for (action in actions) {
            try {
                action()
            } catch (e: Exception) {
                if (failure == null) failure = e else failure.addSuppressed(e)
            }
        }
        if (failure != null) throw failure
    }

    override fun close() {
        if (isClosed) return
        rollback()
    }
}
