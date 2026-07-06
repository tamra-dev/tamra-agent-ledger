package dev.tamra.store.postgres;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;

/**
 * Applies the ledger schema (Flyway migrations under {@code classpath:db/migration}).
 * No Spring — plain Flyway on a {@link DataSource}.
 */
public final class LedgerMigrations {

    private static final String LOCATION = "classpath:db/migration";

    private LedgerMigrations() {}

    /** Creates or upgrades the ledger schema on {@code dataSource}. Idempotent. */
    public static void migrate(DataSource dataSource) {
        Flyway.configure().dataSource(dataSource).locations(LOCATION).load().migrate();
    }

    /**
     * Drops the ledger schema. Intended for tests and the seeded quickstart only — it
     * bypasses the append-only guarantee by DROPping objects, so it must never run against
     * a real ledger.
     */
    public static void clean(DataSource dataSource) {
        Flyway.configure().dataSource(dataSource).locations(LOCATION).cleanDisabled(false).load().clean();
    }
}
