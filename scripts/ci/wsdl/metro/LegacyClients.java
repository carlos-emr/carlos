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
        var endpoint = java.net.URI.create(authority);
        int port = endpoint.getPort();
        if (port < 1 || port > 65535 || !authority.equals("http://127.0.0.1:" + port)) {
            throw new IllegalArgumentException("Expected loopback server address");
        }
        String location = System.getProperty("metro.clients");
        if (location == null || location.isBlank()) throw new IllegalStateException("Missing -Dmetro.clients");
        Path work = Path.of(location).toRealPath();
        String cp = work.resolve("classes") + File.pathSeparator + Files.readString(work.resolve("runtime.cp")).strip();
        var executable = Path.of(System.getProperty("java.home"), "bin", "java").toRealPath();
        var fixtures = new Properties();
        try (var in = LegacyClients.class.getResourceAsStream("/wsdl/requests.properties")) {
            fixtures.load(in);
        }
        var expected = new java.util.ArrayList<>(fixtures.stringPropertyNames().stream().sorted().toList());
        expected.addAll(List.of("LoginService.login", "LoginService.login2"));
        if (expected.size() != 78) throw new IllegalStateException("Incomplete client fixtures");
        // A fresh JVM per pass rules out reusing client metadata cached during the first run.
        for (String mode : List.of("frozen", "live")) {
            var launcher = new ProcessBuilder(List.of(executable.toString(), "-Xmx512m", "ClientProbe", authority, mode));
            launcher.environment().put("CLASSPATH", cp);
            var child = launcher.inheritIO().start();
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
