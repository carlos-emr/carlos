// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.carlos_emr.carlos.lab;

import com.sun.management.ThreadMXBean;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.*;
import java.util.*;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Lab-only servlet filter and JDBC driver for an isolated synthetic deployment.
 * Only work performed on the synchronous request thread contributes to an open.
 * The trace contains salted statement fingerprints and counters.
 *
 * @since 2027-01-02
 */
public final class Probe implements Filter, Driver {
    private static final ThreadLocal<Probe> active = new ThreadLocal<>();
    private static final ThreadMXBean threads = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
    private static final Pattern table = Pattern.compile("(?i)\\bfrom\\s+`?(\\w+)");
    private static final String salt = UUID.randomUUID().toString();
    private static final PrintStream log = open();
    private final StringBuilder selects = new StringBuilder();
    private int commits;
    private static PrintStream open() {
        try {
            return new PrintStream(new FileOutputStream(System.getProperty("lab.trace"), true));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Traces tagged chart requests, excluding heartbeat traffic. Removes the thread's
     * accumulator before writing the trace, including when the chain throws.
     *
     * @param req HTTP request carrying the numeric open identifier
     * @param res response sent by the application
     * @param chain remaining servlet filters and target
     * @throws IOException if the chain fails to read or write
     * @throws ServletException if the target or another filter fails
     */
    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        String id = ((HttpServletRequest) req).getHeader("X-Open");
        String dest = ((HttpServletRequest) req).getHeader("Sec-Fetch-Dest");
        if ("/status/SessionHeartbeat".equals(((HttpServletRequest) req).getServletPath())) {
            chain.doFilter(req, res);
            return;
        }
        if (id == null || !id.matches("[0-9]+") || !("document".equals(dest)
                || "iframe".equals(dest) || "empty".equals(dest))) {
            chain.doFilter(req, res);
            return;
        }
        Probe p = new Probe();
        long bytes = threads.getCurrentThreadAllocatedBytes();
        long cpu = threads.getCurrentThreadCpuTime();
        active.set(p);
        try {
            chain.doFilter(req, res);
        } finally {
            active.remove();
            log.println(id + " " + (threads.getCurrentThreadAllocatedBytes() - bytes)
                    + " " + (threads.getCurrentThreadCpuTime() - cpu) + " " + p.commits + p.selects);
        }
    }

    private void record(String sql, String identity) throws NoSuchAlgorithmException {
        if (!sql.stripLeading().regionMatches(true, 0, "select", 0, 6)) return;
        var match = table.matcher(sql);
        String family = match.find() ? match.group(1).toLowerCase(Locale.ROOT) : "other";
        byte[] digest = MessageDigest.getInstance("SHA-256").digest((salt + identity).getBytes(StandardCharsets.UTF_8));
        selects.append(' ').append(family).append('/').append(HexFormat.of().formatHex(digest, 0, 16));
    }

    private static Object wrap(Object delegate, Class<?> type, String template) {
        return Proxy.newProxyInstance(Probe.class.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            try {
                String name = method.getName();
                Probe p = active.get();
                if (p != null && name.startsWith("execute")) {
                    if (args != null && args[0] instanceof String sql) p.record(sql, sql);
                    else if (template != null) p.record(template, delegate.toString());
                }
                Object result = method.invoke(delegate, args);
                if (p != null && name.equals("commit")) p.commits++;
                if (result instanceof Statement && type == Connection.class) {
                    return wrap(result, method.getReturnType(), name.startsWith("prepare") ? (String) args[0] : null);
                }
                return result;
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        });
    }

    private final Driver driver = new org.mariadb.jdbc.Driver();

    /**
     * Opens a MariaDB connection instrumented for SQL and commit counts.
     *
     * @param url JDBC URL passed to the MariaDB driver
     * @param info connection properties supplied by the pool
     * @return instrumented connection or null if MariaDB does not accept the URL
     * @throws SQLException if the driver cannot open the connection
     */
    @Override
    public Connection connect(String url, Properties info) throws SQLException {
        Connection c = driver.connect(url, info);
        return c == null ? null : (Connection) wrap(c, Connection.class, null);
    }

    /** {@inheritDoc} */
    @Override
    public boolean acceptsURL(String url) throws SQLException { return driver.acceptsURL(url); }

    /** {@inheritDoc} */
    @Override
    public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) throws SQLException {
        return driver.getPropertyInfo(url, info);
    }

    /** {@inheritDoc} */
    @Override
    public int getMajorVersion() { return driver.getMajorVersion(); }

    /** {@inheritDoc} */
    @Override
    public int getMinorVersion() { return driver.getMinorVersion(); }

    /** {@inheritDoc} */
    @Override
    public boolean jdbcCompliant() { return driver.jdbcCompliant(); }

    /** {@inheritDoc} */
    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException { return driver.getParentLogger(); }
}
