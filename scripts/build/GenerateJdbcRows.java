/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Set;
import java.util.StringJoiner;

/**
 * Generate ordinary JDBC forwarding at build time so connections, statements, metadata, and
 * cursors avoid reflective proxy boxing and argument-array allocations on the hot path.
 * Ownership, retirement, and reset-failure translation stay in CarlosDataSource and
 * CarlosHikariPoolBridge.
 */
final class GenerateJdbcRows {
    private static final String PACKAGE_PATH = "io/github/carlos_emr/carlos/utility";
    private static final Set<String> OWNED_ROWS = Set.of("getStatement", "isClosed", "close", "unwrap", "isWrapperFor");
    private static final Set<String> OWNED_STATEMENT = Set.of("getConnection", "isClosed", "close", "unwrap", "isWrapperFor");
    private static final Set<String> OWNED_METADATA =
            Set.of("getConnection", "unwrap", "isWrapperFor", "getDriverMajorVersion", "getDriverMinorVersion");
    private static final String SQL_SUPPRESS_STATEMENT = """
            @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
                    value = "SQL_INJECTION_JDBC",
                    justification = "Generated JDBC delegator forwards caller SQL verbatim to the underlying statement.")
            """;
    private static final String SQL_SUPPRESS_CONNECTION = """
            @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
                    value = {"SQL_INJECTION_JDBC", "EXTERNAL_CONFIG_CONTROL"},
                    justification = "Generated JDBC delegator forwards caller SQL and catalog values verbatim to the underlying connection.")
            """;

    public static void main(String[] args) throws Exception {
        Path packageDir = Path.of(args[0], PACKAGE_PATH);
        Files.createDirectories(packageDir);

        generate(packageDir, "ForwardingResultSet", ResultSet.class, false, "",
                "abstract java.sql.ResultSet rows() throws java.sql.SQLException;\n",
                "rows()", OWNED_ROWS, false, false, false);

        generate(packageDir, "ForwardingStatement", Statement.class, false, SQL_SUPPRESS_STATEMENT,
                """
                    abstract java.sql.Statement rawStatement();
                    abstract java.sql.Statement statement() throws java.sql.SQLException;
                    abstract boolean isConnectionRetired();
                    abstract CarlosDataSource.TrackingJdbcConnection ownerConnection();
                    java.sql.ResultSet wrapRows(java.sql.ResultSet rows) throws java.sql.SQLException {
                        return ownerConnection().ownedRows(rows, this);
                    }
                    @Override public java.sql.Connection getConnection() { return ownerConnection(); }
                    @Override public boolean isClosed() throws java.sql.SQLException { return isConnectionRetired() || rawStatement().isClosed(); }
                    @Override public void close() throws java.sql.SQLException { ownerConnection().closeStatement(this); }
                    @Override public <T> T unwrap(java.lang.Class<T> type) throws java.sql.SQLException {
                        return type.isInstance(this) ? type.cast(this) : statement().unwrap(type);
                    }
                    @Override public boolean isWrapperFor(java.lang.Class<?> type) throws java.sql.SQLException {
                        return type.isInstance(this) || statement().isWrapperFor(type);
                    }
                    @Override public String toString() {
                        return isConnectionRetired() ? "Retired" + getClass().getSimpleName() : rawStatement().toString();
                    }
                """,
                "statement()", OWNED_STATEMENT, true, false, true);

        generate(packageDir, "ForwardingPreparedStatement", PreparedStatement.class, true, "",
                """
                    abstract java.sql.PreparedStatement preparedStatement() throws java.sql.SQLException;
                    @Override java.sql.Statement statement() throws java.sql.SQLException { return preparedStatement(); }
                """,
                "preparedStatement()", Set.of(), true, false, true, "ForwardingStatement");

        generate(packageDir, "ForwardingCallableStatement", CallableStatement.class, true, "",
                """
                    abstract java.sql.CallableStatement callableStatement() throws java.sql.SQLException;
                    @Override java.sql.PreparedStatement preparedStatement() throws java.sql.SQLException { return callableStatement(); }
                """,
                "callableStatement()", Set.of(), true, false, true, "ForwardingPreparedStatement");

        generate(packageDir, "ForwardingDatabaseMetaData", DatabaseMetaData.class, false, "",
                """
                    abstract java.sql.DatabaseMetaData metaData() throws java.sql.SQLException;
                    abstract java.sql.ResultSet wrapRows(java.sql.ResultSet rows) throws java.sql.SQLException;
                """,
                "metaData()", OWNED_METADATA, true, false, false);

        generate(packageDir, "ForwardingConnection", Connection.class, false, SQL_SUPPRESS_CONNECTION,
                """
                    abstract java.sql.Connection connection();
                    java.sql.SQLException translateUnchecked(Throwable failure) {
                        return null;
                    }
                    @Override public <T> T unwrap(java.lang.Class<T> type) throws java.sql.SQLException {
                        if (type.isInstance(this)) return type.cast(this);
                        try { return connection().unwrap(type); } catch (RuntimeException | Error failure) { java.sql.SQLException translated = translateUnchecked(failure); if (translated != null) throw translated; throw failure; }
                    }
                    @Override public boolean isWrapperFor(java.lang.Class<?> type) throws java.sql.SQLException {
                        if (type.isInstance(this)) return true;
                        try { return connection().isWrapperFor(type); } catch (RuntimeException | Error failure) { java.sql.SQLException translated = translateUnchecked(failure); if (translated != null) throw translated; throw failure; }
                    }
                """,
                "connection()", Set.of("unwrap", "isWrapperFor"), false, true, true);
    }

    private static void generate(
            Path packageDir,
            String className,
            Class<?> api,
            boolean declaredOnly,
            String annotations,
            String preamble,
            String receiver,
            Set<String> skipped,
            boolean wrapResultSets,
            boolean translateUnchecked,
            boolean annotateSqlSinks) throws Exception {
        generate(packageDir, className, api, declaredOnly, annotations, preamble, receiver, skipped,
                wrapResultSets, translateUnchecked, annotateSqlSinks, null);
    }

    private static void generate(
            Path packageDir,
            String className,
            Class<?> api,
            boolean declaredOnly,
            String annotations,
            String preamble,
            String receiver,
            Set<String> skipped,
            boolean wrapResultSets,
            boolean translateUnchecked,
            boolean annotateSqlSinks,
            String superClass) throws Exception {
        Path output = packageDir.resolve(className + ".java");
        var source = new StringBuilder();
        // REUSE-IgnoreStart
        source.append("// Generated from ").append(api.getName())
                .append(" by scripts/build/GenerateJdbcRows.java. Copyright (C) 2026 CARLOS Contributors.\n")
                .append("// SPDX-License-Identifier: AGPL-3.0-or-later\n")
                // REUSE-IgnoreEnd
                .append("package io.github.carlos_emr.carlos.utility;\n\n")
                .append("@SuppressWarnings(\"deprecation\")\n")
                .append(annotations)
                .append("abstract class ").append(className);
        if (superClass != null) {
            source.append(" extends ").append(superClass);
        }
        source.append(" implements ").append(api.getName()).append(" {\n")
                .append(preamble);
        Method[] methods = declaredOnly ? api.getDeclaredMethods() : api.getMethods();
        Arrays.stream(methods)
                .filter(method -> !Modifier.isStatic(method.getModifiers())
                        && !method.isSynthetic()
                        && !method.isBridge()
                        && !skipped.contains(method.getName()))
                .sorted(Comparator.comparing(Method::toGenericString))
                .forEach(method -> forward(source, method, receiver, wrapResultSets, translateUnchecked, annotateSqlSinks));
        String generated = source.append("}\n").toString();
        if (!Files.exists(output) || !generated.equals(Files.readString(output, StandardCharsets.UTF_8))) {
            Files.writeString(output, generated, StandardCharsets.UTF_8);
        }
    }

    private static void forward(
            StringBuilder source,
            Method method,
            String receiver,
            boolean wrapResultSets,
            boolean translateUnchecked,
            boolean annotateSqlSinks) {
        var parameters = new StringJoiner(", ");
        var arguments = new StringJoiner(", ");
        int index = 0;
        for (Type type : method.getGenericParameterTypes()) {
            String variable = "p" + index++;
            parameters.add(type.getTypeName() + " " + variable);
            arguments.add(variable);
        }
        source.append("    @Override public ");
        if (method.getTypeParameters().length != 0) source.append("<T> ");
        source.append(method.getGenericReturnType().getTypeName()).append(' ').append(method.getName())
                .append('(').append(parameters).append(')');
        Class<?>[] exceptions = method.getExceptionTypes();
        if (exceptions.length != 0) {
            var throwsClause = new StringJoiner(", ");
            for (Class<?> ex : exceptions) {
                throwsClause.add(ex.getName());
            }
            source.append(" throws ").append(throwsClause);
        }
        boolean declaresSqlException = Arrays.asList(exceptions).contains(SQLException.class);
        String call = receiver + "." + method.getName() + "(" + arguments + ")";
        if (wrapResultSets && method.getReturnType() == ResultSet.class) {
            call = "wrapRows(" + call + ")";
        }
        String invocation = (method.getReturnType() != void.class ? "return " : "") + call + ";";
        if (translateUnchecked && declaresSqlException) {
            source.append(" { try { ").append(invocation)
                    .append(" } catch (RuntimeException | Error failure) {")
                    .append(" java.sql.SQLException translated = translateUnchecked(failure);")
                    .append(" if (translated != null) throw translated; throw failure; } }");
        } else {
            source.append(" { ").append(invocation).append(" }");
        }
        if (annotateSqlSinks && method.getParameterCount() > 0 && method.getParameterTypes()[0] == String.class) {
            source.append(" // codeql[java/sql-injection]");
        }
        source.append('\n');
    }
}
