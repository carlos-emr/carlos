/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all.upload.handlers;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.temporal.EpsilonEnvelope;
import io.github.carlos_emr.carlos.temporal.TemporalRehearsal;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class EpsilonUploadHandlerUnitTest {
    private static final String HEADER = "MSH|^~\\&|SYNTHETIC||||20240601120000||ORU^R01|A|P|2.3\r";
    private static final String GROUP = "PID|1||123\rOBR|1|||||20240601120000|20240601113000\r"
            + "OBX|1|ST|T^Demo||No organisms seen||||||F|||20240601115900-0400\r";
    private final LoggedInInfo info = mock(LoggedInInfo.class);

    @Test
    void shouldRouteOneCompleteEnvelope_whenRehearsingMultiplePatients(@TempDir Path dir) throws Exception {
        byte[] input = (HEADER + GROUP + GROUP.replace("123", "789")).getBytes(UTF_8);
        Path file = Files.write(dir.resolve("synthetic.hl7"), input);
        try (var spring = mockStatic(SpringUtils.class);
             var mode = mockStatic(TemporalRehearsal.class);
             var paths = mockStatic(PathValidationUtils.class);
             var router = mockStatic(MessageUploader.class)) {
            mode.when(TemporalRehearsal::enabled).thenReturn(true);
            paths.when(() -> PathValidationUtils.validateExistingDocumentPath("upload")).thenReturn(file.toFile());
            router.when(() -> MessageUploader.routeEpsilon(eq(info), eq("lab"), any(), eq(42)))
                    .thenReturn(new MessageUploader.EpsilonUpload("one\ntwo\n", List.of(1, 2)));

            assertThat(new EpsilonHandler().parse(info, "lab", "upload", 42, null)).isEqualTo("one\ntwo\n");

            var envelope = ArgumentCaptor.forClass(EpsilonEnvelope.class);
            router.verify(() -> MessageUploader.routeEpsilon(eq(info), eq("lab"), envelope.capture(), eq(42)));
            assertThat(envelope.getValue().bytes()).isEqualTo(input);
            assertThat(envelope.getValue().fragments()).hasSize(2);
            router.verifyNoMoreInteractions();
        }
    }

    @Test
    void shouldRejectTheEntireUpload_whenTheFinalSegmentIsIncomplete(@TempDir Path dir) throws Exception {
        Path file = Files.writeString(dir.resolve("incomplete.hl7"), HEADER + GROUP + "PID|2", UTF_8);
        try (var spring = mockStatic(SpringUtils.class);
             var mode = mockStatic(TemporalRehearsal.class);
             var paths = mockStatic(PathValidationUtils.class);
             var router = mockStatic(MessageUploader.class)) {
            mode.when(TemporalRehearsal::enabled).thenReturn(true);
            paths.when(() -> PathValidationUtils.validateExistingDocumentPath("upload")).thenReturn(file.toFile());
            assertThatThrownBy(() -> new EpsilonHandler().parse(info, "lab", "upload", 42, null))
                    .isInstanceOf(IllegalStateException.class).hasMessage("EPSILON rehearsal upload rejected");
            router.verifyNoInteractions();
        }
    }

    @Test
    void shouldPropagateRejectionWithoutPartialAudit_whenRoutingFails(@TempDir Path dir) throws Exception {
        Path file = Files.writeString(dir.resolve("routing.hl7"), HEADER + GROUP, UTF_8);
        try (var spring = mockStatic(SpringUtils.class);
             var mode = mockStatic(TemporalRehearsal.class);
             var paths = mockStatic(PathValidationUtils.class);
             var router = mockStatic(MessageUploader.class)) {
            mode.when(TemporalRehearsal::enabled).thenReturn(true);
            paths.when(() -> PathValidationUtils.validateExistingDocumentPath("upload")).thenReturn(file.toFile());
            router.when(() -> MessageUploader.routeEpsilon(eq(info), eq("lab"), any(), eq(42)))
                    .thenThrow(new IllegalStateException("synthetic private message"));
            assertThatThrownBy(() -> new EpsilonHandler().parse(info, "lab", "upload", 42, null))
                    .isInstanceOf(IllegalStateException.class).hasMessage("EPSILON rehearsal upload rejected")
                    .hasNoCause();
            router.verify(() -> MessageUploader.routeEpsilon(eq(info), eq("lab"), any(), eq(42)));
            router.verifyNoMoreInteractions();
        }
    }

    @Test
    void shouldKeepStandardRouting_whenRehearsalIsDisabled() throws Exception {
        try (var spring = mockStatic(SpringUtils.class);
             var mode = mockStatic(TemporalRehearsal.class);
             var splitter = mockStatic(Utilities.class);
             var router = mockStatic(MessageUploader.class)) {
            mode.when(TemporalRehearsal::enabled).thenReturn(false);
            splitter.when(() -> Utilities.separateMessages("upload")).thenReturn(new ArrayList<>(List.of("body")));
            router.when(() -> MessageUploader.routeReport(info, "lab", "EPSILON", "body", 42)).thenReturn("stored");
            assertThat(new EpsilonHandler().parse(info, "lab", "upload", 42, null)).isEqualTo("stored\n");
            router.verify(() -> MessageUploader.routeReport(info, "lab", "EPSILON", "body", 42));
            router.verifyNoMoreInteractions();
        }
    }
}
