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
import java.sql.ResultSet;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Set;
import java.util.StringJoiner;

/**
 * Generate ordinary JDBC forwarding at build time. A reflective proxy would allocate an
 * argument array and box primitive values on every column read. Ownership and lifecycle
 * stay in CarlosDataSource, including the reverse link from the cursor to its statement.
 */
final class GenerateJdbcRows {
    private static final Set<String> OWNED = Set.of("getStatement", "isClosed", "close", "unwrap", "isWrapperFor");

    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[0], "io/github/carlos_emr/carlos/utility/ForwardingResultSet.java");
        Files.createDirectories(output.getParent());
        var source = new StringBuilder("""
                // Generated from java.sql.ResultSet by scripts/build/GenerateJdbcRows.java.
                // SPDX-License-Identifier: AGPL-3.0-or-later
                package io.github.carlos_emr.carlos.utility;

                @SuppressWarnings("deprecation")
                abstract class ForwardingResultSet implements java.sql.ResultSet {
                    abstract java.sql.ResultSet rows() throws java.sql.SQLException;
                """);
        Arrays.stream(ResultSet.class.getMethods())
                .filter(method -> !Modifier.isStatic(method.getModifiers()) && !OWNED.contains(method.getName()))
                .sorted(Comparator.comparing(Method::toGenericString))
                .forEach(method -> forward(source, method));
        String generated = source.append("}\n").toString();
        if (!Files.exists(output) || !generated.equals(Files.readString(output))) {
            Files.writeString(output, generated, StandardCharsets.UTF_8);
        }
    }

    private static void forward(StringBuilder source, Method method) {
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
                .append('(').append(parameters).append(") throws java.sql.SQLException { ");
        if (method.getReturnType() != void.class) source.append("return ");
        source.append("rows().").append(method.getName()).append('(').append(arguments).append("); }\n");
    }
}
