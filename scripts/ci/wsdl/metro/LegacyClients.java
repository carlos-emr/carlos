/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.Queue;
import java.util.concurrent.TimeUnit;

/** Keep both the generated classes and their JAX-WS provider outside the server JVM. */
final class LegacyClients {
    static void verify(String authority, Queue<String> calls) throws Exception {
        String location = System.getProperty("metro.clients");
        if (location == null || location.isBlank()) throw new IllegalStateException("Missing -Dmetro.clients");
        Path work = Path.of(location);
        String cp = work.resolve("classes") + File.pathSeparator + Files.readString(work.resolve("runtime.cp")).strip();
        var java = Path.of(System.getProperty("java.home"), "bin", "java");
        var fixtures = new Properties();
        try (var in = LegacyClients.class.getResourceAsStream("/wsdl/requests.properties")) {
            fixtures.load(in);
        }
        var expected = new java.util.ArrayList<>(fixtures.stringPropertyNames().stream().sorted().toList());
        expected.addAll(List.of("LoginService.login", "LoginService.login2"));
        if (expected.size() != 78) throw new IllegalStateException("Incomplete client fixtures");
        // A fresh JVM per pass rules out reusing client metadata cached during the first run.
        for (String mode : List.of("frozen", "live")) {
            var child = new ProcessBuilder(java.toString(), "-Xmx512m", "-cp", cp, "ClientProbe", authority, mode)
                    .inheritIO().start();
            try {
                if (!child.waitFor(3, TimeUnit.MINUTES) || child.exitValue() != 0) {
                    throw new IllegalStateException("Generated SOAP client checks failed or timed out for " + mode);
                }
            } finally {
                if (child.isAlive()) child.destroyForcibly();
            }
            if (!expected.equals(List.copyOf(calls))) {
                throw new IllegalStateException("Unexpected dispatch for " + mode + " clients: " + calls);
            }
            calls.clear();
            System.out.println("Generated clients: " + mode + " WSDLs, 13 services, 76 operations and 2 typed login faults verified");
        }
    }
}
