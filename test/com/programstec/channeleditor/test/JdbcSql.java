package com.programstec.channeleditor.test;

import com.programstec.channeleditor.core.Sql;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

/** The same SQL on the JVM, so the real box files can be edited in tests. */
public class JdbcSql implements Sql {
    private final Connection cn;

    public JdbcSql(String path) throws Exception {
        Class.forName("org.sqlite.JDBC");
        cn = DriverManager.getConnection("jdbc:sqlite:" + path);
    }

    public List<String[]> query(String sql, String... args) {
        List<String[]> out = new ArrayList<String[]>();
        try {
            PreparedStatement ps = cn.prepareStatement(sql);
            try {
                for (int i = 0; i < args.length; i++) ps.setString(i + 1, args[i]);
                ResultSet rs = ps.executeQuery();
                int n = rs.getMetaData().getColumnCount();
                while (rs.next()) {
                    String[] row = new String[n];
                    for (int i = 0; i < n; i++) row[i] = rs.getString(i + 1);
                    out.add(row);
                }
                rs.close();
            } finally {
                ps.close();
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    public int update(String sql, String... args) {
        try {
            PreparedStatement ps = cn.prepareStatement(sql);
            try {
                for (int i = 0; i < args.length; i++) ps.setString(i + 1, args[i]);
                return ps.executeUpdate();
            } finally {
                ps.close();
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public void close() {
        try {
            cn.close();
        } catch (Exception ignored) {
        }
    }
}
