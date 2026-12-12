/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.conversion;

import io.github.carlos_emr.carlos.utility.MariaDbCompatibilityDriver;
import java.io.PrintStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Installed command. Arguments, JDBC exceptions and connection details are never echoed. */
public final class PhoneNumberConversionCli {
    private PhoneNumberConversionCli() {}

    public static void main(String[] args) {
        System.setProperty("log4j2.level", "OFF");
        System.setProperty("org.slf4j.simpleLogger.defaultLogLevel", "off");
        java.util.logging.LogManager.getLogManager().reset();
        PrintStream output = System.out;
        PrintStream errors = System.err;
        // Standalone process only. Backend diagnostics can contain SQL and bound values.
        try (PrintStream silent = new PrintStream(java.io.OutputStream.nullOutputStream())) {
            System.setOut(silent);
            System.setErr(silent);
            System.exit(execute(args, System.getenv(), output, errors));
        }
    }

    static int execute(String[] args, Map<String, String> env, PrintStream out, PrintStream err) {
        PhoneNumberConversion.Options options;
        Properties login = new Properties();
        String url = env.get("FLYWAY_URL");
        try {
            options = parse(args);
            if (url == null || url.isBlank() || env.getOrDefault("FLYWAY_USER", "").isBlank()
                    || env.getOrDefault("FLYWAY_PASSWORD", "").isEmpty()) {
                throw new IllegalArgumentException();
            }
            login.setProperty("user", env.get("FLYWAY_USER"));
            login.setProperty("password", env.get("FLYWAY_PASSWORD"));
        } catch (IllegalArgumentException failure) {
            err.println("Invalid phone conversion arguments or missing Flyway environment.");
            return 2;
        }

        String completed = null;
        try (Connection db = new MariaDbCompatibilityDriver().connect(url, login)) {
            if (db == null) {
                throw new SQLException("Unsupported database");
            }
            if ("import".equals(options.route()) && options.mode() == PhoneNumberConversion.Mode.CONVERT) {
                // Acquire before the first consistent read. Closing the connection releases it.
                try (var lock = db.prepareStatement("SELECT GET_LOCK(CONCAT('phone:',MD5(DATABASE())),60)");
                     var result = lock.executeQuery()) {
                    if (!result.next() || result.getInt(1) != 1) {
                        throw new SQLException("Phone migration in progress");
                    }
                }
            }
            db.setAutoCommit(false);
            try {
                String report = PhoneNumberConversion.run(db, options).toJson();
                if (options.mode() == PhoneNumberConversion.Mode.CONVERT) {
                    db.commit();
                } else {
                    db.rollback();
                }
                completed = report;
            } catch (SQLException | RuntimeException | Error failure) {
                db.rollback();
                throw failure;
            }
        } catch (SQLException | RuntimeException failure) {
            if (completed == null) {
                err.println("Phone conversion failed. Check database availability and migration state.");
                return 1;
            }
        }
        out.println(completed);
        return 0;
    }

    static PhoneNumberConversion.Options parse(String[] args) {
        if (args.length < 3 || args.length % 2 != 1) {
            throw new IllegalArgumentException();
        }
        var mode = switch (args[0]) {
            case "convert" -> PhoneNumberConversion.Mode.CONVERT;
            case "dry-run" -> PhoneNumberConversion.Mode.DRY_RUN;
            case "check" -> PhoneNumberConversion.Mode.CHECK;
            default -> throw new IllegalArgumentException();
        };
        Map<String, String> argsByName = new HashMap<>();
        for (int i = 1; i < args.length; i += 2) {
            if (!Set.of("--route", "--local-area-code", "--schema", "--stale-archive-tables").contains(args[i])
                    || argsByName.put(args[i], args[i + 1]) != null) {
                throw new IllegalArgumentException();
            }
        }
        String tables = argsByName.get("--stale-archive-tables");
        String route = argsByName.get("--route");
        if (route == null || "migration".equals(route)) {
            throw new IllegalArgumentException();
        }
        return new PhoneNumberConversion.Options(mode, route, argsByName.get("--local-area-code"),
                argsByName.get("--schema"), tables == null ? List.of() : List.of(tables.split(",", -1)));
    }
}
