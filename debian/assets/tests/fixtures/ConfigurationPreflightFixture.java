/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors */
package io.github.carlos_emr.carlos.config;

import java.nio.file.Path;

/** Unprivileged fixture; this class is never included in the installed helper. */
public final class ConfigurationPreflightFixture {
    /**
     * Runs one mode against the fixture's temporary properties files.
     *
     * @param args String[] mode followed by the managed path and, for verify, the home path
     * @throws Exception if reading or reconciling the fixture fails
     * @since 2026.08
     */
    public static void main(String[] args) throws Exception {
        if (args[0].equals("reconcile")) {
            PackagedConfigurationPreflight.reconcile(Path.of(args[1]), false);
        } else if (args[0].equals("interrupt-locked")) {
            Path path = Path.of(args[1]);
            try (var file = java.nio.channels.FileChannel.open(path, java.nio.file.StandardOpenOption.WRITE);
                 var held = file.lock()) {
                Thread.currentThread().interrupt();
                try {
                    PackagedConfigurationPreflight.reconcile(path, false);
                    throw new AssertionError("Reconciliation ignored an existing writer");
                } catch (java.io.IOException expected) {
                    if (!(expected.getCause() instanceof InterruptedException) || !Thread.interrupted()) {
                        throw expected;
                    }
                }
            }
        } else if (args[0].equals("status")) {
            java.util.Properties properties = new java.util.Properties();
            try (var input = java.nio.file.Files.newInputStream(Path.of(args[1]))) { properties.load(input); }
            System.out.println(Boolean.parseBoolean(properties.getProperty("AbandonOldChart")) ? "ready" : "absent");
        } else if (args[0].equals("legacy-pool")) {
            java.util.Properties properties = new java.util.Properties();
            for (int index = 1; index < args.length; index++) {
                try (var input = java.nio.file.Files.newInputStream(Path.of(args[index]))) {
                    properties.load(input);
                }
            }
            for (String name : new String[]{"db_max_active", "db_max_wait", "db_validationQuery",
                    "db_remove_abandoned_timeout", "AbandonOldChart"}) {
                System.out.println(properties.getProperty(name));
            }
        } else if (args[0].equals("verify")) {
            PackagedConfigurationPreflight.verify(Path.of(args[1]), Path.of(args[2]));
        } else if (args[0].equals("verify-loaded-key")) {
            java.util.Properties properties = new java.util.Properties();
            try (var input = java.nio.file.Files.newInputStream(Path.of(args[1]))) {
                properties.load(input);
            }
            PackagedConfigurationPreflight.requireVerifiedKey(properties.getProperty("encryption.util.secret.key"));
        } else {
            throw new IllegalArgumentException("unknown fixture mode");
        }
    }
}
