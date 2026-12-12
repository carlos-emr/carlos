/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import io.github.carlos_emr.carlos.utility.MariaDbCompatibilityDriver;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.Locale;
import java.util.Properties;

/** Standalone maintenance command for disposable restores. No server invokes it on startup. */
public final class TemporalConversionCli {
    private TemporalConversionCli() {}

    public static void main(String[] args) {
        var out = System.out;
        var err = System.err;
        try (var silent = new java.io.PrintStream(java.io.OutputStream.nullOutputStream())) {
            System.setOut(silent);
            System.setErr(silent);
            if (args.length != 1) throw new IllegalArgumentException();
            var mode = TemporalConversionService.Mode.valueOf(args[0].toUpperCase(Locale.ROOT));
            var config = TemporalRehearsal.configured();
            var properties = new Properties();
            try (var input = Files.newInputStream(Path.of(System.getenv("CARLOS_TEMPORAL_PROPERTIES")))) {
                properties.load(input);
            }
            Properties login = new Properties();
            login.putAll(java.util.Map.of("user", System.getenv("FLYWAY_USER"),
                    "password", System.getenv("FLYWAY_PASSWORD")));
            try (var db = new MariaDbCompatibilityDriver().connect(System.getenv("FLYWAY_URL"), login)) {
                config.requireDatabase(db);
                if (mode == TemporalConversionService.Mode.INITIALIZE || mode == TemporalConversionService.Mode.PROFILE) {
                    config.verify(db, properties, true);
                } else {
                    config.verify(db, properties, false);
                }
                db.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
                if (mode == TemporalConversionService.Mode.PROFILE || mode == TemporalConversionService.Mode.RECHECK) {
                    db.setReadOnly(true);
                }
                db.setAutoCommit(false);
                var totals = new TemporalConversionService(db, config).execute(mode);
                out.println("EPSILON rehearsal " + mode + " " + totals);
            }
        } catch (Exception | LinkageError failure) {
            err.println("Temporal rehearsal stopped. Check the run, original evidence, site and database settings.");
            System.exit(1);
        }
    }
}
