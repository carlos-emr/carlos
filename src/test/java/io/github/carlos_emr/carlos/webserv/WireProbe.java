/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Adapted from PublishedSoapWireIntegrationTest.java.
 */
package io.github.carlos_emr.carlos.webserv;

import org.apache.wss4j.common.WSS4JConstants;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.Queue;
import java.util.Set;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Synthetic HTTP traffic with expected dispatch for every published operation. */
final class WireProbe implements AutoCloseable {
    private static final String NS = "http://ws.oscarehr.org/";
    private static final String PROFILE = "X-Carlos-XML-Profile";
    private static final String UNKNOWN_PROFILE_FAULT =
            "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body><soap:Fault>"
            + "<faultcode>soap:Client</faultcode><faultstring>Unsupported XML compatibility profile</faultstring>"
            + "</soap:Fault></soap:Body></soap:Envelope>";
    private static final String VALID = "fixture-only";
    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private final String authority;
    private final Queue<String> calls;
    private final Path output;
    private final Properties expected = fixture("responses");
    private final Set<String> seen = new HashSet<>();
    private final StringBuilder report = new StringBuilder("key\tgroup\texpected\tstatus\texact\tdispatch\tprofile\tvary\tcontentType\n");

    WireProbe(String authority, Queue<String> calls, Path output) throws Exception {
        this.authority = authority;
        this.calls = calls;
        this.output = Files.createDirectories(output);
    }

    void run(long started, Set<String> operations, CompatibilityProbe samples) throws Exception {
        long ready = System.nanoTime();
        var requests = fixture("requests");
        if (operations.size() != 76 || !operations.equals(requests.stringPropertyNames())) {
            throw new IllegalStateException("Published operation set differs from the 76 fixtures");
        }
        for (String path : List.of("rs/status/checkIfAuthed", "services/status/checkIfAuthed", "oauth/authorize")) {
            exchange("rest", path, path, null, 401, null);
        }
        var services = operations.stream().map(s -> s.substring(0, s.indexOf('.'))).distinct().sorted().toList();
        if (services.size() != 13) throw new IllegalStateException("Expected 13 published WSDLs");
        for (String service : services) exchange("wsdl", service, service + "?wsdl", null, 200, null);
        long callsStarted = System.nanoTime();
        for (String key : operations.stream().sorted().toList()) {
            String[] pair = key.split("\\.");
            String password = Set.of("LoginService", "SystemInfoService").contains(pair[0]) ? null : VALID;
            exchange("call", key, pair[0], envelope(operation(pair[1], requests.getProperty(key)), password), 200, key);
        }
        long callsEnded = System.nanoTime();
        String appointment = operation("getAppointment", "");
        reject("missingToken", appointment, null, 400);
        reject("wrongPassword", appointment, "wrong", 401);
        reject("badNumber", operation("getAppointment", "<arg0>two</arg0>"), VALID, 500);
        reject("wrongNamespace", appointment.replace(NS, "urn:wrong"), VALID, 500);
        reject("unknownOperation", operation("unknown", ""), VALID, 500);
        reject("malformed", "<unterminated>", VALID, 500);
        for (String method : List.of("login", "login2")) {
            exchange("fault", method + ".fault", "LoginService",
                    envelope(operation(method, "<arg0>declared-fault</arg0>"), null), 500, "LoginService." + method);
        }
        if (!seen.equals(expected.stringPropertyNames())) throw new IllegalStateException("Incomplete fixture coverage");
        for (var profile : io.github.carlos_emr.carlos.utility.xml.XmlWireProfile.values()) {
            exchange("profile", profile.wireName(), "SystemInfoService", envelope(operation("isAlive", ""), null),
                    200, "SystemInfoService.isAlive");
        }
        exchange("profile", "unknown", "SystemInfoService", envelope(operation("isAlive", ""), null), 400, null);
        Files.writeString(output.resolve("cases.tsv"), report);
        // Single-run diagnostics only. Includes Spring, Tomcat and the synthetic harness.
        var heap = java.lang.management.ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        System.out.printf("Observed startup %d ms, 76 sequential calls %d ms, used heap after replay %d MiB%n",
                (ready - started) / 1_000_000, (callsEnded - callsStarted) / 1_000_000, heap.getUsed() / 1_048_576);
        samples.run(authority, client, calls, output);
        samples.dateArguments(requests);

    }

    private void reject(String key, String body, String password, int status) throws Exception {
        exchange("fault", key, "ScheduleService", envelope(body, password), status, null);
    }

    private void exchange(String group, String key, String path, String xml, int status, String invocation) throws Exception {
        if (!seen.add(key)) throw new IllegalStateException("Repeated " + key);
        var request = HttpRequest.newBuilder(URI.create(authority + "/carlos/ws/" + path)).timeout(Duration.ofSeconds(30));
        if (group.equals("profile")) request.header(PROFILE, key);
        if (xml != null) {
            Files.writeString(output.resolve(key.replace('/', '_') + ".request"), xml, UTF_8);
            request.header("Content-Type", "text/xml; charset=UTF-8").header("SOAPAction", "\"\"")
                    .POST(HttpRequest.BodyPublishers.ofString(xml));
        } else if ("oauth/authorize".equals(path)) {
            request.header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.noBody());
        }
        var response = client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
        byte[] bytes = response.body();
        String body = new String(bytes, UTF_8);
        boolean exact;
        if (group.equals("wsdl")) {
            if (!body.contains(authority + "/carlos/ws/" + key)) throw new IllegalStateException("Bad address for " + key);
            bytes = body.replace(authority, "http://localhost").getBytes(UTF_8);
            String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            exact = digest.equals(expected.getProperty(key));
        } else {
            String fixture = group.equals("profile") ? "SystemInfoService.isAlive" : key;
            exact = key.equals("unknown") ? body.equals(UNKNOWN_PROFILE_FAULT)
                    : java.util.Arrays.equals(bytes, expected.getProperty(fixture).getBytes(UTF_8));
        }
        if (response.statusCode() != status || (group.equals("rest") && !exact)) {
            throw new AssertionError(key + " returned " + response.statusCode() + " " + body);
        }
        boolean dispatched = java.util.Objects.equals(calls.poll(), invocation) && calls.isEmpty();
        if (!dispatched) throw new AssertionError("Unexpected dispatch for " + key);
        Files.write(output.resolve(key.replace('/', '_') + ".body"), bytes);
        report.append(String.join("\t", key, group, String.valueOf(status), String.valueOf(response.statusCode()),
                String.valueOf(exact), String.valueOf(dispatched), header(response, PROFILE),
                String.join(",", response.headers().allValues("Vary")),
                header(response, "Content-Type"))).append('\n');
    }

    private static String header(HttpResponse<?> response, String name) {
        var values = response.headers().allValues(name);
        return values.isEmpty() ? "-" : String.join(",", values);
    }

    static String operation(String method, String args) {
        return "<c:" + method + " xmlns:c=\"" + NS + "\">" + args + "</c:" + method + ">";
    }

    static String envelope(String body, String password) {
        String header = password == null ? "" : "<s:Header><w:Security xmlns:w=\"" + WSS4JConstants.WSSE_NS + "\">"
                + "<w:UsernameToken><w:Username>42</w:Username><w:Password Type=\"" + WSS4JConstants.PASSWORD_TEXT + "\">"
                + password + "</w:Password></w:UsernameToken></w:Security></s:Header>";
        return "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\">" + header
                + "<s:Body>" + body + "</s:Body></s:Envelope>";
    }

    private static Properties fixture(String name) throws Exception {
        var properties = new Properties();
        try (var in = WireProbe.class.getResourceAsStream("/wsdl/" + name + ".properties")) {
            properties.load(in);
        }
        return properties;
    }

    @Override public void close() { client.close(); }
}
