package com.coffeeshop.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
@ConditionalOnProperty(name = "app.migration.mysql-to-supabase.enabled", havingValue = "true")
public class MysqlToSupabaseMigrationRunner implements CommandLineRunner {
    private static final Logger logger = LoggerFactory.getLogger(MysqlToSupabaseMigrationRunner.class);
    private static final int BATCH_SIZE = 500;

    private static final List<String> TABLES_IN_FOREIGN_KEY_ORDER = List.of(
        "roles",
        "users",
        "user_roles",
        "categories",
        "inventory_items",
        "menu_items",
        "menu_ingredients",
        "orders",
        "order_items",
        "payments",
        "inventory_usage"
    );

    private final DataSource targetDataSource;

    public MysqlToSupabaseMigrationRunner(DataSource targetDataSource) {
        this.targetDataSource = targetDataSource;
    }

    @Override
    public void run(String... args) {
        String sourceUrl = requiredEnvironmentVariable("MYSQL_SOURCE_URL");
        String sourceUsername = requiredEnvironmentVariable("MYSQL_SOURCE_USERNAME");
        String sourcePassword = requiredEnvironmentVariable("MYSQL_SOURCE_PASSWORD");

        try (Connection source = DriverManager.getConnection(sourceUrl, sourceUsername, sourcePassword);
             Connection target = targetDataSource.getConnection()) {
            requireDatabaseProducts(source, target);
            requireTables(source, target);
            requireEmptyTarget(target);

            target.setAutoCommit(false);
            try {
                Map<String, Long> migratedRows = new HashMap<>();
                for (String table : TABLES_IN_FOREIGN_KEY_ORDER) {
                    long count = copyTable(source, target, table);
                    migratedRows.put(table, count);
                    logger.info("Copied {} rows from table {}", count, table);
                }

                resetIdentitySequences(target);
                verifyRowCounts(source, target, migratedRows);
                target.commit();
                logger.info("MySQL to Supabase migration completed successfully.");
            } catch (Exception exception) {
                try {
                    target.rollback();
                } catch (SQLException rollbackException) {
                    exception.addSuppressed(rollbackException);
                }
                throw exception;
            }
        } catch (Exception exception) {
            throw new IllegalStateException(
                "MySQL to Supabase migration failed. The target transaction was rolled back where possible.",
                exception
            );
        }
    }

    private static String requiredEnvironmentVariable(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Required environment variable is not set: " + name);
        }
        return value;
    }

    private static void requireDatabaseProducts(Connection source, Connection target) throws SQLException {
        String sourceProduct = source.getMetaData().getDatabaseProductName();
        String targetProduct = target.getMetaData().getDatabaseProductName();
        if (!sourceProduct.toLowerCase(Locale.ROOT).contains("mysql")) {
            throw new IllegalStateException("Source database must be MySQL; found " + sourceProduct);
        }
        if (!targetProduct.toLowerCase(Locale.ROOT).contains("postgresql")) {
            throw new IllegalStateException("Target database must be PostgreSQL; found " + targetProduct);
        }
    }

    private static void requireTables(Connection source, Connection target) throws SQLException {
        for (String table : TABLES_IN_FOREIGN_KEY_ORDER) {
            requireTableExists(source, table);
            requireTableExists(target, table);
        }
    }

    private static void requireTableExists(Connection connection, String table) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                 "SELECT * FROM " + quoteIdentifier(connection, table) + " WHERE 1 = 0"
             )) {
            resultSet.getMetaData();
        }
    }

    private static void requireEmptyTarget(Connection target) throws SQLException {
        for (String table : TABLES_IN_FOREIGN_KEY_ORDER) {
            long rowCount = countRows(target, table);
            if (rowCount != 0) {
                throw new IllegalStateException(
                    "Target table " + table + " is not empty (" + rowCount
                        + " rows). Refusing to overwrite or merge existing data."
                );
            }
        }
    }

    private static long copyTable(Connection source, Connection target, String table) throws SQLException {
        List<String> sourceColumns = getColumnNames(source, table);
        Set<String> targetColumns = new HashSet<>();
        for (String column : getColumnNames(target, table)) {
            targetColumns.add(column.toLowerCase(Locale.ROOT));
        }

        for (String sourceColumn : sourceColumns) {
            if (!targetColumns.contains(sourceColumn.toLowerCase(Locale.ROOT))) {
                throw new IllegalStateException(
                    "Target table " + table + " is missing source column " + sourceColumn
                );
            }
        }

        String quotedTable = quoteIdentifier(target, table);
        List<String> quotedColumns = new ArrayList<>();
        for (String column : sourceColumns) {
            quotedColumns.add(quoteIdentifier(target, column));
        }
        String columnsSql = String.join(", ", quotedColumns);
        String placeholders = String.join(", ", sourceColumns.stream().map(column -> "?").toList());
        String insertSql = "INSERT INTO " + quotedTable + " (" + columnsSql + ") VALUES (" + placeholders + ")";
        String selectSql = "SELECT * FROM " + quoteIdentifier(source, table);

        long insertedRows = 0;
        int pendingRows = 0;
        try (Statement select = source.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
             PreparedStatement insert = target.prepareStatement(insertSql)) {
            select.setFetchSize(BATCH_SIZE);
            try (ResultSet rows = select.executeQuery(selectSql)) {
                ResultSetMetaData metadata = rows.getMetaData();
                while (rows.next()) {
                    for (int index = 1; index <= metadata.getColumnCount(); index++) {
                        insert.setObject(index, rows.getObject(index));
                    }
                    insert.addBatch();
                    pendingRows++;
                    if (pendingRows == BATCH_SIZE) {
                        insert.executeBatch();
                        insertedRows += pendingRows;
                        pendingRows = 0;
                    }
                }
                if (pendingRows > 0) {
                    insert.executeBatch();
                    insertedRows += pendingRows;
                }
            }
        }
        return insertedRows;
    }

    private static List<String> getColumnNames(Connection connection, String table) throws SQLException {
        String sql = "SELECT * FROM " + quoteIdentifier(connection, table) + " WHERE 1 = 0";
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            ResultSetMetaData metadata = resultSet.getMetaData();
            List<String> names = new ArrayList<>();
            for (int index = 1; index <= metadata.getColumnCount(); index++) {
                names.add(metadata.getColumnLabel(index));
            }
            return names;
        }
    }

    private static void resetIdentitySequences(Connection target) throws SQLException {
        String schema = target.getSchema();
        for (String table : TABLES_IN_FOREIGN_KEY_ORDER) {
            if (!getColumnNames(target, table).stream().anyMatch("id"::equalsIgnoreCase)) {
                continue;
            }

            String relation = schema == null || schema.isBlank() ? table : schema + "." + table;
            String quotedTable = quoteIdentifier(target, table);
            String sequenceSql = "SELECT pg_get_serial_sequence(?, 'id')";
            try (PreparedStatement sequence = target.prepareStatement(sequenceSql)) {
                sequence.setString(1, relation);
                try (ResultSet sequenceResult = sequence.executeQuery()) {
                    if (!sequenceResult.next() || sequenceResult.getString(1) == null) {
                        continue;
                    }
                }
            }

            String maximumSql = "SELECT MAX(" + quoteIdentifier(target, "id") + ") FROM " + quotedTable;
            try (Statement maximum = target.createStatement();
                 ResultSet result = maximum.executeQuery(maximumSql)) {
                if (result.next()) {
                    long maximumId = result.getLong(1);
                    if (!result.wasNull()) {
                        try (PreparedStatement setSequence = target.prepareStatement(
                            "SELECT setval(pg_get_serial_sequence(?, 'id'), ?, true)"
                        )) {
                            setSequence.setString(1, relation);
                            setSequence.setLong(2, maximumId);
                            setSequence.executeQuery().close();
                        }
                    }
                }
            }
        }
    }

    private static void verifyRowCounts(
        Connection source,
        Connection target,
        Map<String, Long> migratedRows
    ) throws SQLException {
        for (String table : TABLES_IN_FOREIGN_KEY_ORDER) {
            long sourceCount = countRows(source, table);
            long targetCount = countRows(target, table);
            long copiedCount = migratedRows.get(table);
            if (sourceCount != copiedCount || targetCount != copiedCount) {
                throw new IllegalStateException(
                    "Row-count verification failed for " + table + ": source=" + sourceCount
                        + ", copied=" + copiedCount + ", target=" + targetCount
                );
            }
        }
    }

    private static long countRows(Connection connection, String table) throws SQLException {
        String sql = "SELECT COUNT(*) FROM " + quoteIdentifier(connection, table);
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getLong(1);
        }
    }

    private static String quoteIdentifier(Connection connection, String identifier) throws SQLException {
        String quote = connection.getMetaData().getIdentifierQuoteString().trim();
        return quote + identifier.replace(quote, quote + quote) + quote;
    }
}
