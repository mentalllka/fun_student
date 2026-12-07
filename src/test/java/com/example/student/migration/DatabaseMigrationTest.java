package com.example.student.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class DatabaseMigrationTest {
    private String url() {
        return "jdbc:h2:mem:migration_" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
    }

    private Flyway flyway(String url) {
        return Flyway.configure().dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .schemas("students_schema").defaultSchema("students_schema")
                .baselineOnMigrate(true).baselineVersion("0").cleanDisabled(true).load();
    }

    private long number(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement(); var rs = statement.executeQuery(sql)) {
            rs.next(); return rs.getLong(1);
        }
    }

    @Test
    void emptyDatabaseGetsSchemaTablesSequenceIndexAndHistory() throws Exception {
        String url = url();
        Flyway flyway = flyway(url);
        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(2);
        assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
        try (Connection c = DriverManager.getConnection(url, "sa", "")) {
            assertThat(number(c, "SELECT COUNT(*) FROM students_schema.students")).isZero();
            assertThat(number(c, "SELECT COUNT(*) FROM students_schema.users")).isZero();
            assertThat(number(c, "SELECT COUNT(*) FROM students_schema.user_roles")).isZero();
            assertThat(number(c, "SELECT NEXT VALUE FOR students_schema.students_seq")).isEqualTo(1);
            assertThat(number(c, "SELECT NEXT VALUE FOR students_schema.students_seq")).isEqualTo(51);
            assertThat(number(c, "SELECT COUNT(*) FROM INFORMATION_SCHEMA.INDEXES WHERE UPPER(INDEX_NAME) = 'IDX_USER_ROLES_USER_ID'"))
                    .isEqualTo(1);
            assertThat(number(c, "SELECT COUNT(*) FROM students_schema.\"flyway_schema_history\" WHERE \"version\" IN ('1', '2') AND \"success\" = TRUE"))
                    .isEqualTo(2);
        }
    }

    @Test
    void secondStartupDoesNotRepeatMigrationsOrRemoveRecords() throws Exception {
        String url = url();
        Flyway flyway = flyway(url);
        flyway.migrate();
        try (Connection c = DriverManager.getConnection(url, "sa", "")) {
            c.createStatement().execute("INSERT INTO students_schema.students(id, name) VALUES (10, 'Saved student')");
        }
        assertThat(flyway(url).migrate().migrationsExecuted).isZero();
        try (Connection c = DriverManager.getConnection(url, "sa", "")) {
            assertThat(number(c, "SELECT COUNT(*) FROM students_schema.students WHERE id=10 AND name='Saved student'"))
                    .isEqualTo(1);
        }
    }

    @Test
    void oldSchemaIsAdoptedWithoutResettingRecordsOrSequence() throws Exception {
        String url = url();
        try (Connection c = DriverManager.getConnection(url, "sa", "")) {
            var s = c.createStatement();
            s.execute("CREATE SCHEMA students_schema");
            s.execute("CREATE SEQUENCE students_schema.students_seq START WITH 501 INCREMENT BY 50");
            s.execute("CREATE TABLE students_schema.students(id BIGINT PRIMARY KEY, name VARCHAR(255), surname VARCHAR(255), phone_number VARCHAR(255), email VARCHAR(255))");
            s.execute("INSERT INTO students_schema.students(id,name,email) VALUES (42,'Existing','old@example.com')");
        }
        assertThat(flyway(url).migrate().migrationsExecuted).isEqualTo(2);
        try (Connection c = DriverManager.getConnection(url, "sa", "")) {
            assertThat(number(c, "SELECT COUNT(*) FROM students_schema.students WHERE id=42 AND email='old@example.com'"))
                    .isEqualTo(1);
            assertThat(number(c, "SELECT NEXT VALUE FOR students_schema.students_seq")).isEqualTo(501);
            assertThat(number(c, "SELECT COUNT(*) FROM students_schema.\"flyway_schema_history\" WHERE \"version\"='0' AND \"type\"='BASELINE'"))
                    .isEqualTo(1);
        }
    }

    @Test
    void changedChecksumIsDetected() throws Exception {
        String url = url();
        Flyway flyway = flyway(url);
        flyway.migrate();
        try (Connection c = DriverManager.getConnection(url, "sa", "")) {
            c.createStatement().execute("UPDATE students_schema.\"flyway_schema_history\" SET \"checksum\"=0 WHERE \"version\"='1'");
        }
        assertThat(flyway.validateWithResult().validationSuccessful).isFalse();
    }

    @Test
    void migrationCreatesUniqueEmailAndRoleForeignKey() throws Exception {
        String url = url();
        flyway(url).migrate();
        try (Connection c = DriverManager.getConnection(url, "sa", "")) {
            var s = c.createStatement();
            s.execute("INSERT INTO students_schema.users(email,password) VALUES ('unique@example.com','hash')");
            assertThatThrownBy(() -> s.execute("INSERT INTO students_schema.users(email,password) VALUES ('unique@example.com','other')"))
                    .isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> s.execute("INSERT INTO students_schema.user_roles(user_id,role) VALUES (999,'ADMIN')"))
                    .isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> s.execute("INSERT INTO students_schema.user_roles(user_id,role) VALUES (1,'UNKNOWN')"))
                    .isInstanceOf(SQLException.class);
        }
    }
}
