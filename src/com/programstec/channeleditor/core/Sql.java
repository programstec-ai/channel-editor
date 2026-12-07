package com.programstec.channeleditor.core;

import java.io.IOException;
import java.util.List;

/** The few SQL calls the box editors need, on Android and on the JVM. */
public interface Sql {
    /** Every row as text columns; a NULL stays null. */
    List<String[]> query(String sql, String... args) throws IOException;

    int update(String sql, String... args) throws IOException;

    void close();
}
