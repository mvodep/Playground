package example.locking;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import example.locking.entity.Appointment;
import example.locking.entity.Calendar;
import example.locking.entity.CalendarInterval;
import example.locking.entity.Person;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.testcontainers.containers.MSSQLServerContainer;

final class TestDatabase implements AutoCloseable {
    private static final String DATABASE_NAME = "LockDemoDb";

    private final MSSQLServerContainer<?> sqlServer = new MSSQLServerContainer<>(
            "mcr.microsoft.com/mssql/server:2019-latest").acceptLicense();

    private StandardServiceRegistry registry;
    private SessionFactory sessionFactory;

    TestDatabase() throws SQLException {
        try {
            sqlServer.start();
            enableReadCommittedSnapshot();
            startHibernate();
        } catch (SQLException | RuntimeException exception) {
            close();
            throw exception;
        }
    }

    SessionFactory sessionFactory() {
        return sessionFactory;
    }

    @Override
    public void close() {
        if (sessionFactory != null) {
            sessionFactory.close();
        }

        if (registry != null) {
            StandardServiceRegistryBuilder.destroy(registry);
        }

        if (sqlServer.isRunning()) {
            sqlServer.stop();
        }
    }

    private void startHibernate() {
        registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.connection.driver_class", "com.microsoft.sqlserver.jdbc.SQLServerDriver")
                .applySetting("hibernate.connection.url", databaseJdbcUrl())
                .applySetting("hibernate.connection.username", sqlServer.getUsername())
                .applySetting("hibernate.connection.password", sqlServer.getPassword())
                .applySetting("hibernate.connection.isolation", "2")
                .applySetting("hibernate.hbm2ddl.auto", "update")
                .applySetting("hibernate.show_sql", "true")
                .applySetting("hibernate.format_sql", "true")
                .build();

        sessionFactory = new MetadataSources(registry)
                .addAnnotatedClass(Person.class)
                .addAnnotatedClass(Calendar.class)
                .addAnnotatedClass(Appointment.class)
                .addAnnotatedClass(CalendarInterval.class)
                .buildMetadata()
                .buildSessionFactory();
    }

    private void enableReadCommittedSnapshot() throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                sqlServer.getJdbcUrl(), sqlServer.getUsername(), sqlServer.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE [" + DATABASE_NAME + "]");
            statement.execute("ALTER DATABASE [" + DATABASE_NAME
                    + "] SET READ_COMMITTED_SNAPSHOT ON WITH ROLLBACK IMMEDIATE");

            try (ResultSet result = statement.executeQuery(
                    "SELECT is_read_committed_snapshot_on FROM sys.databases WHERE name = '"
                            + DATABASE_NAME + "'")) {
                if (!result.next() || !result.getBoolean(1)) {
                    throw new SQLException("READ_COMMITTED_SNAPSHOT was not enabled");
                }
            }
        }
    }

    private String databaseJdbcUrl() {
        return sqlServer.getJdbcUrl() + ";databaseName=" + DATABASE_NAME;
    }
}
