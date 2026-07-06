package dev.tamra.cli;

import javax.sql.DataSource;
import org.postgresql.ds.PGSimpleDataSource;

/** Builds a plain PostgreSQL {@link DataSource} from CLI connection options. */
final class DataSources {

    private DataSources() {}

    static DataSource postgres(String url, String user, String password) {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(url);
        if (user != null && !user.isBlank()) {
            ds.setUser(user);
        }
        if (password != null) {
            ds.setPassword(password);
        }
        return ds;
    }
}
