/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.tracing;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.xml.XmlConfiguration;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.SimpleMessage;
import org.apache.logging.log4j.util.SortedArrayStringMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the {@code log4j2.xml} that CARLOS ships writes for one event, and which of its files it keeps. The tests run
 * with a configuration of their own.
 */
@Tag("unit")
@DisplayName("Lines of the application log")
class LogLineUnitTest {

    private static final String NUMBER = UUID.randomUUID().toString();
    private static final String MARK = " [request " + NUMBER + "]";
    private static LoggerContext context;
    private static Configuration shipped;

    @BeforeAll
    static void startTheShippedConfiguration(@TempDir Path server) throws IOException {
        context = start(server, UnaryOperator.identity());
        shipped = context.getConfiguration();
    }

    @AfterAll
    static void close() {
        context.close();
    }

    /** Starts the shipped configuration, changed by {@code change}, for a Tomcat in the folder {@code server}. */
    private static LoggerContext start(Path server, UnaryOperator<String> change) throws IOException {
        String file = change.apply(Files.readString(Path.of("src/main/resources/log4j2.xml")))
                .replace("${sys:catalina.base:-${sys:java.io.tmpdir}}", server.toString());
        LoggerContext started = new LoggerContext("log-line-test");
        started.start(new XmlConfiguration(started,
                new ConfigurationSource(new ByteArrayInputStream(file.getBytes(StandardCharsets.UTF_8)))));
        return started;
    }

    private static String written(String appender, String message, UnaryOperator<Log4jLogEvent.Builder> more) {
        SortedArrayStringMap values = new SortedArrayStringMap();
        values.putValue(RequestNumber.KEY, NUMBER);
        Log4jLogEvent.Builder event = Log4jLogEvent.newBuilder().setLevel(Level.ERROR).setLoggerFqcn("lab.Example")
                .setMessage(new SimpleMessage(message)).setContextData(values)
                .setSource(new StackTraceElement("lab.Example", "handle", "Example.java", 7));
        return shipped.getAppender(appender).getLayout().toSerializable(more.apply(event).build()).toString();
    }

    private static String written(String message) {
        return written("Console", message, event -> event);
    }

    @Test
    @DisplayName("should end with the number of the request and otherwise stay as they were")
    void shouldEndWithTheNumber_duringARequest() {
        assertThat(written("synthetic")).matches("\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d,\\d{3} ERROR lab\\.Example "
                + "\\(Example\\.java:7\\) - synthetic \\[request " + NUMBER + "]\\R");
    }

    @Test
    @DisplayName("should have no mark at all outside a request")
    void shouldStayAsTheyWere_outsideARequest() {
        assertThat(written("Console", "synthetic\nsecond", event -> event.setContextData(new SortedArrayStringMap())))
                .endsWith("(Example.java:7) - synthetic\nsecond" + System.lineSeparator());
    }

    @Test
    @DisplayName("should name the request at the end of the first line of several")
    void shouldMarkTheFirstLine_ofSeveral() {
        assertThat(written("Unhandled a.B [incident x] provider=999998\na.B\n  at a.C.d:12\r\nCaused by: a.E\n  at a.F.g:-2"))
                .endsWith("(Example.java:7) - Unhandled a.B [incident x] provider=999998" + MARK
                        + "\na.B\n  at a.C.d:12\r\nCaused by: a.E\n  at a.F.g:-2" + System.lineSeparator());
        assertThat(written("first\r\nsecond")).contains(" - first" + MARK + "\r\nsecond");
        assertThat(written("\nsecond")).contains(" - " + MARK + "\nsecond");
    }

    @ParameterizedTest
    @ValueSource(strings = {"costs $1 or $3 \\ more", "a [request 1] b\nc [request 2]", "trailing \n"})
    @DisplayName("should keep a message letter for letter")
    void shouldKeepTheMessage_whateverItContains(String message) {
        assertThat(written(message).replace(MARK, "")).endsWith("(Example.java:7) - " + message + System.lineSeparator());
        assertThat(written(message)).containsOnlyOnce(MARK);
    }

    @Test
    @DisplayName("should put the trace of an exception below the line")
    void shouldMarkTheLineAboveATrace_forAnException() {
        assertThat(written("Console", "failed", event -> event.setThrown(new IllegalStateException("FAKE"))))
                .contains("(Example.java:7) - failed" + MARK + System.lineSeparator() + "java.lang.IllegalStateException: FAKE")
                .containsOnlyOnce(NUMBER);
    }

    @Test
    @DisplayName("should keep the reference of a lab upload in its place")
    void shouldKeepTheUploadReference_beforeTheMessage() {
        SortedArrayStringMap both = new SortedArrayStringMap();
        both.putValue("labUploadReference", "FAKE-reference");
        both.putValue(RequestNumber.KEY, NUMBER);

        assertThat(written("Console", "synthetic", event -> event.setContextData(both)))
                .contains("(Example.java:7) - [lab-upload FAKE-reference] synthetic" + MARK);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CsrfFile", "WafFile"})
    @DisplayName("should end with the number in the files of the guards as well")
    void shouldEndWithTheNumber_inTheFilesOfTheGuards(String appender) {
        assertThat(written(appender, "refused\nagain", event -> event)).endsWith(" ERROR refused_again" + MARK + System.lineSeparator());
        assertThat(written(appender, "refused", event -> event.setContextData(new SortedArrayStringMap())))
                .endsWith(" ERROR refused" + System.lineSeparator());
    }

    @Test
    @DisplayName("should keep the times of the pages in a file of their own")
    void shouldWriteTheTimes_toTheirOwnFile() {
        LoggerConfig logger = shipped.getLoggerConfig(RequestTimings.class.getName());

        assertThat(logger.getName()).isEqualTo(RequestTimings.class.getName());
        assertThat(logger.getLevel()).isEqualTo(Level.INFO);
        assertThat(logger.isAdditive()).isFalse();
        assertThat(logger.getAppenders()).containsOnlyKeys("RequestsFile");
        assertThat(written("RequestsFile", "GET / 2xx", event -> event))
                .matches("\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d GET / 2xx\\R");
    }

    @Test
    @DisplayName("should keep the newest seven files of the times and every file of the guards")
    void shouldKeepSevenFilesOfTheTimes_behindTheLinkOfAnInstalledServer(@TempDir Path server) throws Exception {
        Path files = Files.createDirectory(server.resolve("var-log"));
        Files.createSymbolicLink(server.resolve("logs"), files);
        Files.writeString(files.resolve("csrf-2026-01-01-1.log.gz"), "FAKE csrf");
        Files.writeString(files.resolve("waf-2026-01-01-1.log.gz"), "FAKE waf");
        long now = System.currentTimeMillis();

        for (int start = 0; start < 2; start++) {
            LoggerContext running = start(server, file -> file.replaceFirst(
                    "(?s)(?<before>name=\"RequestsFile\".*?<SizeBasedTriggeringPolicy size=\")[^\"]+", "${before}1 KB"));
            Appender times = running.getConfiguration().getAppender("RequestsFile");
            for (int hour = start * 150; hour < (start + 1) * 150; hour++) {
                times.append(Log4jLogEvent.newBuilder().setTimeMillis(now + Duration.ofHours(hour).toMillis())
                        .setMessage(new SimpleMessage("GET /example/Examples 2xx count=" + hour)).build());
            }
            running.stop(1, TimeUnit.MINUTES);
        }

        try (Stream<Path> left = Files.list(files)) {
            assertThat(left.map(file -> file.getFileName().toString())).containsExactlyInAnyOrder(
                    "csrf.log", "csrf-2026-01-01-1.log.gz", "waf.log", "waf-2026-01-01-1.log.gz", "requests.log",
                    "requests-1.log.gz", "requests-2.log.gz", "requests-3.log.gz", "requests-4.log.gz",
                    "requests-5.log.gz", "requests-6.log.gz", "requests-7.log.gz");
        }
        assertThat(files.resolve("csrf-2026-01-01-1.log.gz")).hasContent("FAKE csrf");
        assertThat(files.resolve("waf-2026-01-01-1.log.gz")).hasContent("FAKE waf");
        List<String> kept = new ArrayList<>();
        for (int file = 1; file <= 7; file++) {
            try (InputStream rolled = new GZIPInputStream(Files.newInputStream(files.resolve("requests-" + file + ".log.gz")))) {
                kept.addAll(new String(rolled.readAllBytes(), StandardCharsets.UTF_8).lines().toList());
            }
        }
        kept.addAll(Files.readAllLines(files.resolve("requests.log")));
        assertThat(kept).hasSizeGreaterThan(100).extracting(line -> line.substring(line.lastIndexOf('=') + 1))
                .containsExactlyElementsOf(IntStream.range(300 - kept.size(), 300).mapToObj(String::valueOf).toList());
    }
}
