// SPDX-License-Identifier: AGPL-3.0-or-later
package lab;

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

/** Disposable fixture only. Trace JDBC calls made on a synchronous servlet thread. */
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
        active.set(p);
        long bytes = threads.getCurrentThreadAllocatedBytes();
        long cpu = threads.getCurrentThreadCpuTime();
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
    public Connection connect(String url, Properties info) throws SQLException {
        Connection c = driver.connect(url, info);
        return c == null ? null : (Connection) wrap(c, Connection.class, null);
    }
    public boolean acceptsURL(String url) throws SQLException { return driver.acceptsURL(url); }
    public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) throws SQLException {
        return driver.getPropertyInfo(url, info);
    }
    public int getMajorVersion() { return driver.getMajorVersion(); }
    public int getMinorVersion() { return driver.getMinorVersion(); }
    public boolean jdbcCompliant() { return driver.jdbcCompliant(); }
    public Logger getParentLogger() throws SQLFeatureNotSupportedException { return driver.getParentLogger(); }
}
