/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.service;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.service.ServerLogLoader.ServerLog;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("The daily log files of the server")
@Tag("unit")
@Tag("admin")
class ServerLogLoaderUnitTest extends CarlosUnitTestBase {

    private static final String DIRECTORY = "LOGGING_PATH";

    private final ServerLogLoader loader = new ServerLogLoader();
    private String before;

    @TempDir
    private Path parent;

    @BeforeEach
    void setUp() throws Exception {
        before = CarlosProperties.getInstance().getProperty(DIRECTORY);
        Path logs = Files.createDirectory(parent.resolve("logs"));
        Files.writeString(logs.resolve("report20260401.html"), "FAKE général <b>");
        Files.writeString(logs.resolve("reportmysql20260401.html"), "FAKE queries");
        Files.writeString(parent.resolve("report20260402.html"), "FAKE elsewhere");
        CarlosProperties.getInstance().setProperty(DIRECTORY, logs.toString());
    }

    @AfterEach
    void tearDown() {
        if (before == null) {
            CarlosProperties.getInstance().remove(DIRECTORY);
        } else {
            CarlosProperties.getInstance().setProperty(DIRECTORY, before);
        }
    }

    @ParameterizedTest
    @CsvSource({"general, FAKE général <b>", "mysql, FAKE queries"})
    void shouldReadTheFile_ofTheTypeAndTheDay(String type, String text) {
        assertThat(loader.load(type, "2026-04-01")).isEqualTo(new ServerLog(text, null));
    }

    @Test
    void shouldAnswerNoText_forADayWithoutALog() {
        assertThat(loader.load("general", "2026-04-02")).isEqualTo(new ServerLog(null, null));
    }

    @Test
    void shouldSayThatTheTypeIsInvalid_forAnUnknownType() {
        assertThat(loader.load("../report", "2026-04-01")).isEqualTo(new ServerLog(null, "Invalid report type."));
    }

    @Test
    void shouldReadNothing_whereALinkLeadsOutOfTheDirectory() throws Exception {
        Files.createSymbolicLink(parent.resolve("logs/report20260402.html"), parent.resolve("report20260402.html"));

        assertThat(loader.load("general", "2026-04-02")).isEqualTo(new ServerLog(null, "Invalid file path."));
    }

    @Test
    void shouldSayThatNoDirectoryIsSet_whereTheClinicHasNone() {
        CarlosProperties.getInstance().setProperty(DIRECTORY, " ");

        assertThat(loader.load("general", "2026-04-01")).isEqualTo(new ServerLog(null, "Logging path is not configured."));
    }
}
