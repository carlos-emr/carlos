/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

/**
 * The download of a printed laboratory report: what it is called, and that it is sent whole or not at all.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("lab")
class LabPrintoutComposerUnitTest {

    private static final int REPORT = 77;

    private final LabPrintoutComposer printouts = new LabPrintoutComposer(
            org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class));
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MessageHandler message = mock(MessageHandler.class);
    private final List<File> temporary = new ArrayList<>();
    private MockedStatic<Factory> parsers;

    @BeforeEach
    void storeReport() {
        parsers = mockStatic(Factory.class);
        parsers.when(() -> Factory.getHandler("77")).thenReturn(message);
        when(message.getPatientName()).thenReturn("FAKE Patient");
        kind("LAB");
    }

    @AfterEach
    void forgetReport() {
        parsers.close();
    }

    @Test
    void shouldSendThePagesAndTheDocumentsInTheReport_asOnePdf() throws Exception {
        try (MockedConstruction<LabPDFCreator> printer = printer("%PDF-1.5 pages", " documents %%EOF")) {
            printouts.write(REPORT, response);
        }

        assertThat(response.getContentAsString()).isEqualTo("%PDF-1.5 pages documents %%EOF");
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"FAKE_Patient_LabReport.pdf\"");
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(temporary).hasSize(1).noneMatch(File::exists);
    }

    @Test
    void shouldStayRtf_forAReportThatCameAsRtf() throws Exception {
        kind("CELLPATHR");
        try (MockedConstruction<LabPDFCreator> printer = mockConstruction(LabPDFCreator.class, (creator, context) ->
                doAnswer(call -> write(context.arguments().getFirst(), "{\\rtf1 FAKE}")).when(creator).printRtf())) {
            printouts.write(REPORT, response);
        }

        assertThat(response.getContentAsString()).isEqualTo("{\\rtf1 FAKE}");
        assertThat(response.getContentType()).startsWith("text/rtf");
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"FAKE_Patient_LabReport.rtf\"");
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
    }

    /** A page about the failure can only follow while the answer is not a file yet. */
    @Test
    void shouldLeaveTheAnswerUntouched_whenADocumentInTheReportCannotBeAdded() {
        try (MockedConstruction<LabPDFCreator> printer = mockConstruction(LabPDFCreator.class, (creator, context) -> {
            doAnswer(call -> write(context.arguments().getFirst(), "%PDF-1.5 pages")).when(creator).printPdf();
            doAnswer(call -> {
                temporary.add(call.getArgument(0));
                write(call.getArgument(1), "%PDF-1.5 pa");
                throw new IOException("FAKE failure");
            }).when(creator).addEmbeddedDocuments(any(), any());
        })) {
            assertThatThrownBy(() -> printouts.write(REPORT, response)).isInstanceOf(IOException.class);
        }

        assertUntouched();
        assertThat(temporary).hasSize(1).noneMatch(File::exists);
    }

    @Test
    void shouldLeaveTheAnswerUntouched_whenTheRtfCannotBeMade() {
        kind("CELLPATHR");
        try (MockedConstruction<LabPDFCreator> printer = mockConstruction(LabPDFCreator.class, (creator, context) ->
                doThrow(new IOException("FAKE failure")).when(creator).printRtf())) {
            assertThatThrownBy(() -> printouts.write(REPORT, response)).isInstanceOf(IOException.class);
        }

        assertUntouched();
    }

    @Test
    void shouldAnswer404_whenThereIsNoReportThatCanBeRead() {
        parsers.when(() -> Factory.getHandler("77")).thenReturn(null);

        assertThatThrownBy(() -> printouts.write(REPORT, response)).isInstanceOfSatisfying(
                ResponseStatusException.class, refusal -> assertThat(refusal.getStatusCode().value()).isEqualTo(404));

        assertUntouched();
    }

    /** The laboratory chooses the name, and it goes into a header. */
    @ParameterizedTest
    @ValueSource(strings = {"FAKE Pat\r\nient", "FAKE \"Patient\"", "FAKE \\Patient"})
    void shouldKeepTheHeaderWhole_forAnyNameOfThePatient(String name) throws Exception {
        when(message.getPatientName()).thenReturn(name);

        try (MockedConstruction<LabPDFCreator> printer = printer("%PDF-1.5", " %%EOF")) {
            printouts.write(REPORT, response);
        }

        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"FAKE_Patient_LabReport.pdf\"");
    }

    private void kind(String firstHeader) {
        when(message.getHeaders()).thenReturn(new ArrayList<>(List.of(firstHeader)));
    }

    private MockedConstruction<LabPDFCreator> printer(String pages, String documents) {
        return mockConstruction(LabPDFCreator.class, (creator, context) -> {
            assertThat(context.arguments().get(1)).isEqualTo("77");
            doAnswer(call -> write(context.arguments().getFirst(), pages)).when(creator).printPdf();
            doAnswer(call -> {
                File printed = call.getArgument(0);
                temporary.add(printed);
                Files.copy(printed.toPath(), call.<OutputStream>getArgument(1));
                return write(call.getArgument(1), documents);
            }).when(creator).addEmbeddedDocuments(any(), any());
        });
    }

    private static Object write(Object output, String text) throws IOException {
        ((OutputStream) output).write(text.getBytes(StandardCharsets.UTF_8));
        return null;
    }

    private void assertUntouched() {
        assertThat(response.getContentType()).isNull();
        assertThat(response.getHeaderNames()).isEmpty();
        assertThat(response.isCommitted()).isFalse();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }
}
