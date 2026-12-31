/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.service;

import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnFileAccessService;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.util.ConversionUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** The lines of a file for the overnight check of health cards (#4967), and where the file is written. */
@Tag("unit")
@Tag("report")
class ObecFileServiceUnitTest {

    @TempDir
    private Path documents;

    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final BillingOnFileAccessService billingFiles = mock(BillingOnFileAccessService.class);
    private final ObecFileService service = new ObecFileService(appointments, billingFiles);
    private final CarlosProperties settings = CarlosProperties.getInstance();
    private final Map<String, Object> before = new HashMap<>();

    @BeforeEach
    void configure() {
        for (String key : List.of("DOCUMENT_DIR", "ONEDT_OUTBOX", "HOME_DIR")) {
            before.put(key, settings.remove(key));
        }
        settings.setProperty("DOCUMENT_DIR", documents.toString());
    }

    @AfterEach
    void restore() {
        before.forEach((key, value) -> {
            if (value == null) {
                settings.remove(key);
            } else {
                settings.put(key, value);
            }
        });
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldLeaveTheVersionBlank_whenNoneIsStored(String version) throws Exception {
        assertThat(created(booked("9876543210", version))).isEqualTo("OBEC019876543210  \r");
    }

    @Test
    void shouldListEveryPatient_onALineOfItsOwn() throws Exception {
        assertThat(created(booked("9876543210", "AB"), booked("987654", null), booked(null, "C")))
                .isEqualTo("OBEC019876543210AB\r\nOBEC01987654      \r\nOBEC01          C \r");
    }

    @Test
    void shouldAskForThePeriod_fromTheFirstToTheLastDay() {
        when(appointments.findAppointments(ConversionUtils.fromDateString("2070-06-18"), ConversionUtils.fromDateString("2070-06-21")))
                .thenReturn(List.<Object[]>of(booked("9876543210", "AB")));

        assertThat(service.create(LocalDate.of(2070, 6, 18), LocalDate.of(2070, 6, 21))).isNotEmpty();
    }

    @Test
    void shouldWriteNoFile_withoutAPatient() throws Exception {
        assertThat(service.create(LocalDate.of(2070, 6, 18), LocalDate.of(2070, 6, 21))).isEmpty();
        assertThat(documents).isEmptyDirectory();
    }

    @Test
    void shouldWriteTheFile_withoutAnOutbox() throws Exception {
        String name = service.write("FAKE", settings);

        assertThat(name).matches("OBECE\\d{13}\\.TXT");
        assertThat(service.directory()).isEqualTo(documents.toRealPath().resolve("obec").toFile());
        assertThat(service.directory().toPath().resolve(name)).hasContent("FAKE");
        assertThat(documents.resolve(name)).doesNotExist();
    }

    @Test
    void shouldGiveEachFileANameOfItsOwn_whenTwoAreMadeAtOnce() {
        String first = service.write("FAKE first", settings);
        String second = service.write("FAKE second", settings);

        assertThat(second).matches("OBECE\\d{13}\\.TXT").isNotEqualTo(first);
        assertThat(service.directory().toPath().resolve(first)).hasContent("FAKE first");
        assertThat(service.directory().toPath().resolve(second)).hasContent("FAKE second");
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldNameNoFile_whenTheDirectoryIsNotConfigured(String configured) {
        Properties wrong = new Properties();
        if (configured != null) {
            wrong.setProperty("DOCUMENT_DIR", configured);
        }

        try (LogCapture log = LogCapture.forLogger(ObecFileService.class)) {
            assertThat(service.write("FAKE", wrong)).isEmpty();

            assertThat(log.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getThrown()).isNull();
            });
        }
    }

    @Test
    void shouldNameNoFile_whenEveryNameIsTaken() {
        try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            files.when(() -> Files.write(any(Path.class), any(byte[].class), eq(StandardOpenOption.CREATE_NEW), eq(StandardOpenOption.WRITE)))
                    .thenThrow(new FileAlreadyExistsException("FAKE collision"));

            assertThat(service.write("FAKE", settings)).isEmpty();
        }
    }

    @Test
    void shouldCopyTheFile_toTheOutbox() throws Exception {
        Path outbox = Files.createDirectory(documents.resolve("outbox"));
        settings.setProperty("ONEDT_OUTBOX", outbox.toString());

        assertThat(outbox.resolve(service.write("FAKE", settings))).hasContent("FAKE");
    }

    @Test
    void shouldKeepTheFile_whenTheCopyFails() throws Exception {
        settings.setProperty("ONEDT_OUTBOX", Files.createFile(documents.resolve("not-a-directory")).toString());

        String name = service.write("FAKE", settings);

        assertThat(service.directory().toPath().resolve(name)).hasContent("FAKE");
    }

    @Test
    void shouldKnowABillingFile_whenBothModulesUseOneDirectory() throws Exception {
        String name = "OBECE1234567890123.TXT";
        when(billingFiles.filePermissions(List.of(name), Set.of())).thenReturn(Map.of(name, false));
        assertThat(service.isBillingFile(name)).isFalse();

        settings.setProperty("HOME_DIR", documents.toString());
        assertThat(service.isBillingFile(name)).isFalse();

        settings.setProperty("HOME_DIR", documents.resolve("obec").toString());
        assertThat(service.isBillingFile(name)).isTrue();
        assertThat(service.isBillingFile("OBECE1234567890124.TXT")).isFalse();
    }

    private String created(Object[]... booked) throws Exception {
        when(appointments.findAppointments(any(), any())).thenReturn(List.of(booked));
        String name = service.create(LocalDate.of(2070, 6, 18), LocalDate.of(2070, 6, 21));
        return Files.readString(service.directory().toPath().resolve(name), StandardCharsets.ISO_8859_1);
    }

    private static Object[] booked(String number, String version) {
        Demographic patient = new Demographic();
        patient.setHin(number);
        patient.setVer(version);
        return new Object[]{new Appointment(), patient};
    }
}
