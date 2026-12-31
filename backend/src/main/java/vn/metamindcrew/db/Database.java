package vn.metamindcrew.db;

import com.fasterxml.jackson.databind.JsonNode;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.postgresql.util.PGobject;
import vn.metamindcrew.config.AppConfig;
import vn.metamindcrew.http.Json;

import java.sql.*;
import java.time.OffsetDateTime;
import java.util.*;

/**
 * Lớp truy cập dữ liệu dùng JDBC thuần + SQL viết tay.
 * Mỗi dòng kết quả được trả về dạng Map (tên cột camelCase → giá trị).
 */
public final class Database {

    private static HikariDataSource ds;
    private static final ThreadLocal<Connection> TX = new ThreadLocal<>();

    private Database() {}

    public static synchronized void init(AppConfig cfg) {
        if (ds != null) return;
        HikariConfig hc = new HikariConfig();
        hc.setJdbcUrl(cfg.jdbcUrl);
        if (cfg.dbUser != null) hc.setUsername(cfg.dbUser);
        if (cfg.dbPassword != null) hc.setPassword(cfg.dbPassword);
        hc.setMaximumPoolSize(Integer.parseInt(Optional.ofNullable(vn.metamindcrew.config.AppConfig.env("DB_POOL_SIZE")).orElse("5")));
        hc.addDataSourceProperty("ApplicationName", "metamindcrew-backend");
        hc.setMinimumIdle(0);
        hc.setIdleTimeout(60_000);
        hc.setMaxLifetime(300_000);
        hc.setConnectionTimeout(20_000);
        hc.setPoolName("mmc-pool");
        ds = new HikariDataSource(hc);
    }

    public static Connection connection() throws SQLException {
        Connection tx = TX.get();
        return tx != null ? tx : ds.getConnection();
    }

    private static void release(Connection c) {
        if (c != null && TX.get() != c) {
            try { c.close(); } catch (SQLException ignored) {}
        }
    }

    /** Chạy nhiều câu lệnh trong cùng một giao dịch. */
    public static <T> T tx(SqlWork<T> work) {
        if (TX.get() != null) {
            try { return work.run(); } catch (SQLException e) { throw new DbException(e); }
        }
        Connection c = null;
        try {
            c = ds.getConnection();
            c.setAutoCommit(false);
            TX.set(c);
            T result = work.run();
            c.commit();
            return result;
        } catch (SQLException e) {
            rollback(c);
            throw new DbException(e);
        } catch (RuntimeException e) {
            rollback(c);
            throw e;
        } finally {
            TX.remove();
            if (c != null) {
                try { c.setAutoCommit(true); c.close(); } catch (SQLException ignored) {}
            }
        }
    }

    private static void rollback(Connection c) {
        if (c != null) try { c.rollback(); } catch (SQLException ignored) {}
    }

    public static List<Map<String, Object>> query(String sql, Object... args) {
        Connection c = null;
        try {
            c = connection();
            try (PreparedStatement ps = prepare(c, sql, args); ResultSet rs = ps.executeQuery()) {
                return readAll(rs);
            }
        } catch (SQLException e) {
            throw new DbException(e);
        } finally {
            release(c);
        }
    }

    public static Map<String, Object> queryOne(String sql, Object... args) {
        List<Map<String, Object>> rows = query(sql, args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public static long count(String sql, Object... args) {
        Map<String, Object> row = queryOne(sql, args);
        if (row == null || row.isEmpty()) return 0;
        Object v = row.values().iterator().next();
        return v == null ? 0 : ((Number) v).longValue();
    }

    public static int update(String sql, Object... args) {
        Connection c = null;
        try {
            c = connection();
            try (PreparedStatement ps = prepare(c, sql, args)) {
                return ps.executeUpdate();
            }
        } catch (SQLException e) {
            throw new DbException(e);
        } finally {
            release(c);
        }
    }

    /** INSERT ... RETURNING id */
    public static long insert(String sql, Object... args) {
        Map<String, Object> row = queryOne(sql.trim().toUpperCase().contains("RETURNING") ? sql : sql + " RETURNING id", args);
        return ((Number) row.get("id")).longValue();
    }

    /** Chạy một script SQL nhiều câu lệnh (schema/seed). */
    public static void runScript(String script) {
        Connection c = null;
        try {
            c = connection();
            try (Statement st = c.createStatement()) {
                st.execute(script);
            }
        } catch (SQLException e) {
            throw new DbException(e);
        } finally {
            release(c);
        }
    }

    /** Bọc một chuỗi JSON để ghi vào cột JSONB. */
    public static PGobject jsonb(Object value) {
        try {
            PGobject o = new PGobject();
            o.setType("jsonb");
            o.setValue(value instanceof String s ? s : Json.write(value));
            return o;
        } catch (SQLException e) {
            throw new DbException(e);
        }
    }

    private static PreparedStatement prepare(Connection c, String sql, Object... args) throws SQLException {
        PreparedStatement ps = c.prepareStatement(sql);
        for (int i = 0; i < args.length; i++) {
            Object a = args[i];
            if (a instanceof java.time.LocalDate d) ps.setDate(i + 1, java.sql.Date.valueOf(d));
            else if (a instanceof OffsetDateTime t) ps.setObject(i + 1, t);
            else if (a instanceof JsonNode n) ps.setObject(i + 1, jsonb(n.toString()));
            else ps.setObject(i + 1, a);
        }
        return ps;
    }

    private static List<Map<String, Object>> readAll(ResultSet rs) throws SQLException {
        ResultSetMetaData md = rs.getMetaData();
        int n = md.getColumnCount();
        String[] names = new String[n];
        for (int i = 0; i < n; i++) names[i] = camel(md.getColumnLabel(i + 1));
        List<Map<String, Object>> out = new ArrayList<>();
        while (rs.next()) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 0; i < n; i++) row.put(names[i], convert(rs.getObject(i + 1)));
            out.add(row);
        }
        return out;
    }

    private static Object convert(Object v) {
        if (v == null) return null;
        if (v instanceof PGobject pg) {
            String t = pg.getType();
            if ("json".equals(t) || "jsonb".equals(t)) return pg.getValue() == null ? null : Json.parse(pg.getValue());
            return pg.getValue();
        }
        if (v instanceof Timestamp ts) return ts.toInstant().toString();
        if (v instanceof java.sql.Date d) return d.toLocalDate().toString();
        if (v instanceof java.sql.Time t) return t.toString();
        if (v instanceof OffsetDateTime odt) return odt.toInstant().toString();
        if (v instanceof Array arr) {
            try { return Arrays.asList((Object[]) arr.getArray()); } catch (SQLException e) { return null; }
        }
        return v;
    }

    static String camel(String s) {
        StringBuilder sb = new StringBuilder();
        boolean up = false;
        for (char ch : s.toCharArray()) {
            if (ch == '_') { up = true; continue; }
            sb.append(up ? Character.toUpperCase(ch) : ch);
            up = false;
        }
        return sb.toString();
    }

    @FunctionalInterface
    public interface SqlWork<T> {
        T run() throws SQLException;
    }

    public static class DbException extends RuntimeException {
        public final String sqlState;
        public DbException(SQLException e) {
            super(e.getMessage(), e);
            this.sqlState = e.getSQLState();
        }
        public boolean isUniqueViolation() { return "23505".equals(sqlState); }
    }
}
