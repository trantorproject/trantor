package dev.botta.trantor.core.tx

/**
 * A unit of work of a [TransactionManager]. Its hooks are where the cache, the job dispatcher and the event
 * dispatcher wait for it to end.
 *
 * An action hung off a hook runs once the transaction is over, closed and no longer the one in course: what it
 * dispatches leaves right away, and what it writes goes in a transaction of its own. Hanging one off a closed
 * transaction throws.
 */
interface Transaction: AutoCloseable {
    val isClosed: Boolean
    fun commit()
    fun rollback()

    /** Runs [action] once the transaction is over, committed or rolled back. */
    fun afterComplete(action: () -> Unit)

    /** Runs [action] once the transaction is committed; never if it is rolled back. */
    fun afterCommit(action: () -> Unit)

    /** Runs [action] once the transaction is rolled back; never if it is committed. */
    fun afterRollback(action: () -> Unit)
}
