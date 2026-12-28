package com.ruoyi.wuye.dao;

import com.ruoyi.wuye.config.AppConfig;
import com.ruoyi.wuye.util.RecordValues;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;

import java.io.IOException;
import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import com.ruoyi.system.mapper.SysDirectoryMapper;
import com.ruoyi.system.mapper.ProcurementEventMapper;
import com.ruoyi.system.mapper.SearchQueueMapper;
import com.ruoyi.wuye.service.SearchDocument;
import com.ruoyi.system.mapper.WuyeRecordMapper;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.managed.ManagedTransactionFactory;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** MySQL-backed transactional repository. Indexed columns support relational queries; JSON preserves module-specific fields. */
public final class BusinessRecordDao implements AutoCloseable {
    @FunctionalInterface
    public interface SqlWork {
        void execute(Connection connection) throws Exception;
    }

    @FunctionalInterface
    private interface Transaction<T> {
        T execute(Connection connection) throws Exception;
    }

    private static final TypeReference<LinkedHashMap<String, Object>> MAP_TYPE = new TypeReference<>() {};
    private final SqlSessionFactory sessions;
    private final TransactionTemplate transaction;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HikariDataSource dataSource;
    private Map<String, Map<String, Map<String, Object>>> committed = new LinkedHashMap<>();

    public BusinessRecordDao(AppConfig config) throws IOException {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            ensureDatabase(config);
            HikariConfig hikari = new HikariConfig();
            hikari.setJdbcUrl(config.get("db.url"));
            hikari.setUsername(config.get("db.username"));
            hikari.setPassword(config.get("db.password"));
            hikari.setMaximumPoolSize(config.getInt("db.pool.maximumSize"));
            hikari.setMinimumIdle(config.getInt("db.pool.minimumIdle"));
            hikari.setConnectionTimeout(config.getInt("db.pool.connectionTimeout"));
            hikari.setPoolName("wuye-mysql-pool");
            hikari.setAutoCommit(true);
            hikari.addDataSourceProperty("cachePrepStmts", "true");
            hikari.addDataSourceProperty("prepStmtCacheSize", "250");
            hikari.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
            hikari.addDataSourceProperty("rewriteBatchedStatements", "true");
            dataSource = new HikariDataSource(hikari);
            transaction = new TransactionTemplate(new JdbcTransactionManager(dataSource));
            // Workflow SQL and MyBatis must join the same physical transaction.
            var transactions = new ManagedTransactionFactory();
            var options = new java.util.Properties();
            options.setProperty("closeConnection", "false");
            transactions.setProperties(options);
            var configuration = new Configuration(new Environment("wuye", transactions, dataSource));
            configuration.addMapper(SysDirectoryMapper.class);
            configuration.addMapper(WuyeRecordMapper.class);
            configuration.addMapper(ProcurementEventMapper.class);
            configuration.addMapper(SearchQueueMapper.class);
            sessions = new SqlSessionFactoryBuilder().build(configuration);
            try {
                Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                        .validateMigrationNaming(true).load().migrate();
            } catch (RuntimeException e) {
                dataSource.close();
                throw e;
            }
        } catch (ClassNotFoundException | SQLException e) {
            throw new IOException("MySQL 初始化失败，请检查服务、账号密码及 config/application.properties：" + e.getMessage(), e);
        } catch (RuntimeException e) {
            throw new IOException("数据库迁移或连接池初始化失败：" + e.getMessage(), e);
        }
    }

    private void ensureDatabase(AppConfig config) throws SQLException {
        String url = config.get("db.url");
        try (Connection ignored = DriverManager.getConnection(url, config.get("db.username"), config.get("db.password"))) {
            return;
        } catch (SQLException e) {
            if (e.getErrorCode() != 1049) throw e;
        }
        URI uri = URI.create(url.substring("jdbc:".length()));
        String database = uri.getPath() == null ? "" : uri.getPath().replace("/", "");
        if (!database.matches("[A-Za-z0-9_]+")) throw new SQLException("数据库名称只能包含字母、数字和下划线");
        String serverUrl = "jdbc:mysql://" + uri.getHost() + ":" + (uri.getPort() < 0 ? 3306 : uri.getPort()) + "/";
        if (uri.getRawQuery() != null) serverUrl += "?" + uri.getRawQuery();
        try (Connection connection = DriverManager.getConnection(serverUrl, config.get("db.username"), config.get("db.password"));
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE IF NOT EXISTS `" + database
                    + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        }
    }

    public synchronized Map<String, List<Map<String, Object>>> load() throws IOException {
        Map<String, List<Map<String, Object>>> tables = inTransaction("读取业务及若依目录失败", connection -> {
            Map<String, List<Map<String, Object>>> result = new LinkedHashMap<>();
            try (var session = sessions.openSession(connection)) {
                var records = session.getMapper(WuyeRecordMapper.class);
                for (var entry : records.load()) {
                    var row = readMap(entry.payload());
                    row.remove("_module");
                    row.put("id", entry.id());
                    if (entry.created() != null) addTimestamp(row, "createdAt", entry.created().toLocalDateTime());
                    if (entry.updated() != null) addTimestamp(row, "updatedAt", entry.updated().toLocalDateTime());
                    result.computeIfAbsent(entry.module(), k -> new ArrayList<>()).add(row);
                }
                var directory = new RuoYiDirectory(session, mapper);
                directory.migrate(result, records);
                RuoYiDirectory.MODULES.forEach(result::remove);
                for (var entry : directory.entries()) {
                    var row = readMap(entry.payload());
                    row.put("id", entry.id());
                    result.computeIfAbsent(entry.module(), k -> new ArrayList<>()).add(row);
                }
                directory.applyGrants(result.getOrDefault("roles", List.of()));
                return result;
            }
        });
        committed = copyIndex(index(tables));
        return tables;
    }

    public javax.sql.DataSource dataSource() { return dataSource; }

    Connection connection() throws SQLException {
        return dataSource.getConnection();
    }

    public synchronized void persist(Map<String, List<Map<String, Object>>> tables) throws IOException {
        persist(tables, null);
    }

    public synchronized void persist(Map<String, List<Map<String, Object>>> tables, SqlWork additionalWork) throws IOException {
        if (additionalWork == null && index(tables).equals(committed)) {
            return;
        }
        committed = inTransaction("保存 MySQL 业务数据失败", connection -> {
            // Workflow transitions can set the current approver on the approval record.
            if (additionalWork != null) {
                additionalWork.execute(connection);
            }
            Map<String, Map<String, Map<String, Object>>> desired = index(tables);
            Set<String> modules = new LinkedHashSet<>(committed.keySet());
            modules.addAll(desired.keySet());
            try (var session = sessions.openSession(connection)) {
                var directory = new RuoYiDirectory(session, mapper);
                var records = session.getMapper(WuyeRecordMapper.class);
                boolean changed = false;
                for (String module : modules) {
                    var before = committed.getOrDefault(module, Map.of());
                    var after = desired.getOrDefault(module, Map.of());
                    boolean system = RuoYiDirectory.MODULES.contains(module);
                    for (var entry : after.entrySet()) {
                        if (entry.getValue().equals(before.get(entry.getKey()))) continue;
                        if (system) {
                            directory.save(module, entry.getValue());
                            changed = true;
                        } else {
                            upsert(records, module, entry.getValue());
                            if (SearchDocument.modules().contains(module)) {
                                session.getMapper(SearchQueueMapper.class).enqueue(module, entry.getKey());
                            }
                            if ("logs".equals(module) && !before.containsKey(entry.getKey())) {
                                enqueueTransition(session.getMapper(ProcurementEventMapper.class), entry.getValue(), desired);
                            }
                        }
                    }
                    for (String id : before.keySet()) {
                        if (after.containsKey(id)) continue;
                        if (system) {
                            directory.delete(module, id);
                            changed = true;
                        } else {
                            records.delete(module, id);
                            if (SearchDocument.modules().contains(module)) session.getMapper(SearchQueueMapper.class).enqueue(module, id);
                        }
                    }
                }
                if (changed) directory.bind();
            }
            return copyIndex(desired);
        });
    }

    private void enqueueTransition(ProcurementEventMapper events, Map<String,Object> log,
                                   Map<String,Map<String,Map<String,Object>>> tables) {
        String module = RecordValues.str(log.get("module"));
        String action = RecordValues.str(log.get("action"));
        if (!Set.of("提交","审批通过","审批驳回","收货","登记收款").contains(action)
                && !(Set.of("workOrders","inspections").contains(module) && Set.of("新增","修改").contains(action))) return;
        String id = RecordValues.str(log.get("recordId"));
        Map<String,Object> row = tables.get(module).get(id);
        if (row == null) return;
        String status = "审批通过".equals(action) && "待审批".equals(row.get("status")) ? "节点通过" : action;
        if (Set.of("workOrders", "inspections").contains(module)) status = RecordValues.str(row.get("status"));
        events.enqueue(RecordValues.str(log.get("id")), module, id, RecordValues.str(row.get("projectId")),
                module.equals("propertyFees") ? RecordValues.str(row.get("month")) + " " + RecordValues.str(row.get("category"))
                        : RecordValues.str(row.get("billNo")), status);
    }

    void inTransaction(SqlWork work) throws IOException {
        inTransaction("保存审批数据失败", connection -> {
            work.execute(connection);
            return null;
        });
    }

    private <T> T inTransaction(String message, Transaction<T> work) throws IOException {
        try {
            return transaction.execute(status -> {
                // The same Spring-managed connection participates in mapper writes, workflow transitions and outbox inserts.
                Connection connection = DataSourceUtils.getConnection(dataSource);
                try {
                    return work.execute(connection);
                } catch (Exception e) {
                    throw new TransactionFailure(e);
                } finally {
                    DataSourceUtils.releaseConnection(connection, dataSource);
                }
            });
        } catch (TransactionFailure e) {
            if (e.getCause() instanceof IOException io) throw io;
            if (e.getCause() instanceof SQLException failure) throw sql(message, failure);
            throw new IOException(message, e.getCause());
        } catch (RuntimeException e) {
            throw new IOException(message, e);
        }
    }

    private static final class TransactionFailure extends RuntimeException {
        TransactionFailure(Exception cause) { super(cause); }
    }

    private void upsert(WuyeRecordMapper records, String module, Map<String, Object> row) throws IOException {
        String id = RecordValues.str(row.get("id"));
        if (id.isEmpty()) throw new IOException("模块 " + module + " 存在缺少 ID 的记录");
        var stored = new LinkedHashMap<>(row);
        stored.put("_module", module);
        records.save(module, id, nullable(row.get("projectId")), nullable(row.get("status")),
                nullable(row.getOrDefault("billNo", row.get("orderNo"))), nullable(RecordValues.month(row)),
                timestamp(row.get("createdAt")), timestamp(row.get("updatedAt")), mapper.writeValueAsString(stored));
    }

    public boolean hasInitializationMarker() throws IOException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT id FROM wuye_initialization WHERE id = 1");
             ResultSet result = statement.executeQuery()) {
            return result.next();
        } catch (SQLException e) {
            throw sql("检查数据初始化状态失败", e);
        }
    }

    public void recordInitialization(Connection connection, String source, int count, String remark) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO wuye_initialization (id) VALUES (1)")) {
            statement.executeUpdate();
        }
        if (source != null) {
            recordMigration(connection, source, count, remark);
        }
    }

    private void recordMigration(Connection connection, String source, int count, String remark) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO wuye_migration_log(source_file, record_count, remark) VALUES (?, ?, ?)")) {
            statement.setString(1, source);
            statement.setInt(2, count);
            statement.setString(3, remark);
            statement.executeUpdate();
        }
    }

    public Map<String, Object> health() throws IOException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT 1")) {
            if (!result.next()) throw new SQLException("数据库无响应");
            return Map.of("database", "MySQL");
        } catch (SQLException e) {
            throw sql("MySQL 健康检查失败", e);
        }
    }

    private Map<String, Map<String, Map<String, Object>>> index(Map<String, List<Map<String, Object>>> tables) {
        Map<String, Map<String, Map<String, Object>>> result = new LinkedHashMap<>();
        tables.forEach((module, rows) -> {
            Map<String, Map<String, Object>> indexed = new LinkedHashMap<>();
            rows.forEach(row -> indexed.put(RecordValues.str(row.get("id")), row));
            result.put(module, indexed);
        });
        return result;
    }

    /** Reuse unchanged snapshots. JSON round-trips would turn BigDecimal into Double, forcing false updates. */
    private Map<String, Map<String, Map<String, Object>>> copyIndex(Map<String, Map<String, Map<String, Object>>> source) {
        Map<String, Map<String, Map<String, Object>>> snapshot = new LinkedHashMap<>();
        source.forEach((module, rows) -> {
            var previous = committed.getOrDefault(module, Map.of());
            Map<String, Map<String, Object>> copy = new LinkedHashMap<>();
            for (var entry : rows.entrySet()) {
                var old = previous.get(entry.getKey());
                if (entry.getValue().equals(old)) copy.put(entry.getKey(), old);
                else {
                    Map<String, Object> item = new LinkedHashMap<>();
                    entry.getValue().forEach((key, value) -> item.put(key, copyValue(value)));
                    copy.put(entry.getKey(), item);
                }
            }
            snapshot.put(module, copy);
        });
        return snapshot;
    }

    private static Object copyValue(Object value) {
        if (value instanceof List<?> list) return list.stream().map(BusinessRecordDao::copyValue).toList();
        if (value instanceof Map<?,?> map) {
            Map<Object,Object> copy = new LinkedHashMap<>();
            map.forEach((key, item) -> copy.put(key, copyValue(item)));
            return copy;
        }
        return value;
    }

    private Map<String, Object> readMap(String json) throws IOException {
        try {
            return mapper.readValue(json, MAP_TYPE);
        } catch (JsonProcessingException e) {
            throw new IOException("MySQL JSON 业务数据解析失败", e);
        }
    }

    private static String nullable(Object value) {
        String text = RecordValues.str(value);
        return text.isEmpty() ? null : text;
    }

    private static void addTimestamp(Map<String, Object> row, String key, LocalDateTime value) {
        if (value != null && RecordValues.str(row.get(key)).isBlank()) {
            row.put(key, RecordValues.formatTimestamp(value));
        }
    }

    private static Timestamp timestamp(Object value) {
        String text = RecordValues.str(value).trim().replace('T', ' ');
        if (text.isEmpty()) return null;
        try {
            return Timestamp.valueOf(text.length() == 16 ? text + ":00" : text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static IOException sql(String message, SQLException e) {
        return new IOException(message + " [SQLState=" + e.getSQLState() + ", error=" + e.getErrorCode() + "]：" + e.getMessage(), e);
    }

    @Override
    public void close() {
        dataSource.close();
    }
}
