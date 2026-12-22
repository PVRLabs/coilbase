/**
 * SQL repositories and explicit transactions over Jdbi.
 *
 * <p>Start with {@link pvrlabs.coilbase.RepositoryContext#create(javax.sql.DataSource)}
 * or wrap an existing Jdbi instance. Pass the same context to services and
 * repositories that participate in a business operation. The application owns
 * the datasource and its shutdown.
 *
 * <p>Use {@link pvrlabs.coilbase.RepositoryContext#transactional(Runnable)}
 * in the service to group repository calls. Nested calls on the same context
 * and thread join the transaction. Consume query results inside their callbacks.
 *
 * <p>Repositories can extend {@link pvrlabs.coilbase.Repository} for convenient
 * access to the context. Use {@link pvrlabs.coilbase.SqlStatement} when a query
 * needs different SQL for a particular database dialect.
 */
package pvrlabs.coilbase;
