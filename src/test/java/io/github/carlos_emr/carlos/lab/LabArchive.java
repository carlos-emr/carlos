/*
 * SPDX-FileCopyrightText: 2027 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.Named;

/** Read each lab report once per provider, preserving entry order and on-wire line endings. */
public enum LabArchive {
    IHAPOI("IHAPOI_test_data.zip", 12),
    MEDITECH("MEDITECH_test_data.zip", 27),
    PATHL7("excelleris_test_lab_data.zip", 6);

    private final String resource;
    private final int expectedReports;

    LabArchive(String resource, int expectedReports) {
        this.resource = resource;
        this.expectedReports = expectedReports;
    }

    public Map<String, String> messages() {
        return read(LabArchive.class.getResourceAsStream("/" + resource));
    }

    Map<String, String> read(InputStream input) {
        if (input == null) {
            throw new AssertionError("Missing lab archive " + resource);
        }
        Map<String, String> reports = new LinkedHashMap<>();
        Set<String> distinct = new HashSet<>();
        try (ZipInputStream zip = new ZipInputStream(input)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String id = caseId(reports.size() + 1);
                if (!entry.getName().endsWith(".txt")) {
                    throw new AssertionError(id + ": unexpected non-report entry");
                }
                String body = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(zip.readAllBytes())).toString();
                if (!body.startsWith("MSH|")) {
                    throw new AssertionError(id + ": missing HL7 message header");
                }
                if (reports.putIfAbsent(entry.getName(), body) != null) {
                    throw new AssertionError(id + ": duplicate entry name");
                }
                if (!distinct.add(body.strip())) {
                    throw new AssertionError(id + ": duplicate report");
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read lab archive " + resource, e);
        }
        if (reports.size() != expectedReports) {
            throw new AssertionError(resource + ": expected " + expectedReports + " reports, found " + reports.size());
        }
        return Collections.unmodifiableMap(reports);
    }

    public String caseId(int oneBasedIndex) {
        return String.format(Locale.ROOT, "%s-%02d", name(), oneBasedIndex);
    }

    /** Give JUnit a case identifier so reports never use a raw HL7 message as the argument label. */
    public Stream<Named<String>> arguments() {
        List<String> bodies = List.copyOf(messages().values());
        return IntStream.range(0, bodies.size()).mapToObj(i -> Named.of(caseId(i + 1), bodies.get(i)));
    }
}
