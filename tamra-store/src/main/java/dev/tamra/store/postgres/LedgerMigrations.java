/*
 * Copyright 2026 The Tamra Authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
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

    /**
     * Creates or upgrades the ledger schema on {@code dataSource}. Idempotent. Used by non-Spring
     * callers (the CLI); in a Spring Boot app these same migrations are applied by Spring Boot's
     * own Flyway from {@code classpath:db/migration}.
     */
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
