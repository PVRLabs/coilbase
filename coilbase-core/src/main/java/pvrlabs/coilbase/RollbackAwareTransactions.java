package pvrlabs.coilbase;

import java.sql.SQLException;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import org.jdbi.v3.core.Handle;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.core.transaction.DelegatingTransactionHandler;
import org.jdbi.v3.core.transaction.LocalTransactionHandler;
import org.jdbi.v3.core.transaction.TransactionHandler;

/** Adds only a marker; Jdbi still performs begin, commit, rollback and callback cleanup. */
final class RollbackAwareTransactions extends DelegatingTransactionHandler {
    private static final Object INSTALL_LOCK = new Object();
    private final Set<Handle> marked;

    private RollbackAwareTransactions(TransactionHandler delegate, Set<Handle> marked) {
        super(delegate);
        this.marked = marked;
    }

    static RollbackAwareTransactions install(Jdbi jdbi) {
        if (jdbi.getTransactionHandler() instanceof RollbackAwareTransactions installed) return installed;
        // A custom handle scope can run application code. Keep it outside the shared lock.
        if (jdbi.getHandleScope().get() != null) {
            throw new IllegalStateException("Create RepositoryContext before opening managed handles");
        }
        synchronized (INSTALL_LOCK) {
            var delegate = jdbi.getTransactionHandler();
            if (delegate instanceof RollbackAwareTransactions installed) return installed;
            if (delegate.getClass() != LocalTransactionHandler.class
                    && delegate.getClass() != LocalTransactionHandler.binding().getClass()) {
                throw new IllegalArgumentException("Rollback-only support requires Jdbi's default local transaction handler");
            }
            var handler = new RollbackAwareTransactions(delegate,
                    Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>())));
            jdbi.setTransactionHandler(handler);
            return handler;
        }
    }

    @Override
    public TransactionHandler specialize(Handle handle) throws SQLException {
        return new RollbackAwareTransactions(getDelegate().specialize(handle), marked);
    }

    void mark(Handle handle) {
        if (!handle.isInTransaction()) throw new IllegalStateException("No active transaction");
        marked.add(handle);
    }

    @Override
    public void commit(Handle handle) {
        if (marked.contains(handle)) throw new RollbackOnlyException();
        super.commit(handle);
    }

    @Override
    public void rollback(Handle handle) {
        try {
            super.rollback(handle);
        } finally {
            marked.remove(handle);
        }
    }
}
