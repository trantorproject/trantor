package dev.botta.trantor.core.tx

/** Opens transactions, and knows the one in course, which is what the hooks of [Transaction] are hung off. */
interface TransactionManager {
    val activeTransaction: Transaction?
    fun beginTransaction(): Transaction
}

/**
 * Runs [runnable] in a transaction: commits it when the block returns and rolls it back if it throws. Inside another
 * transaction it is a nested one, which only the outermost commits. When the rollback fails too, what the block
 * threw is thrown, with the failure of the rollback as suppressed.
 */
inline fun <R> TransactionManager.transactional(runnable: (Transaction) -> R): R {
    val transaction = beginTransaction()
    // Rollback only on failure: when nested, the same transaction is still open after committing the savepoint,
    // and rolling it back would undo the outer transaction too
    val result = try {
        runnable(transaction)
    } catch (e: Throwable) {
        if (!transaction.isClosed) {
            try {
                transaction.rollback()
            } catch (rollbackFailure: Throwable) {
                e.addSuppressed(rollbackFailure)
            }
        }
        throw e
    }
    if (!transaction.isClosed) transaction.commit()
    return result
}
