/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohReportViewModel;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link OnMohReportViewModelAssembler}, {@link OnMohFilenameValidator},
 * and {@link OnMohReportViewModel}.
 *
 * @since 2026-12-18
 */
@DisplayName("OnMohReportViewModelAssembler Unit Tests")
@Tag("unit")
@Tag("billing")
class OnMohReportViewModelAssemblerUnitTest {

    private final OnMohReportViewModelAssembler assembler = new OnMohReportViewModelAssembler();

    @AfterEach
    void clearProperties() {
        CarlosProperties props = CarlosProperties.getInstance();
        props.remove("ONEDT_INBOX");
        props.remove("ONEDT_ARCHIVE");
    }

    @Test
    void shouldSelectOuAndEsStylesheets_forMatchingReportFilenames() {
        assertThat(OnMohFilenameValidator.selectXslStylesheet("L1OU1234.XML")).isEqualTo("OU");
        assertThat(OnMohFilenameValidator.selectXslStylesheet("L1ES1234.XML")).isEqualTo("ES");
        assertThat(OnMohFilenameValidator.selectXslStylesheet("L1")).isEqualTo("ES");
        assertThat(OnMohFilenameValidator.selectXslStylesheet("")).isEqualTo("ES");
    }

    @Test
    void shouldRedactFileContentsFromToString_forPhiSafety() {
        OnMohReportViewModel model = new OnMohReportViewModel(
                "L1ES0001.XML", "ES", "<REPORT><PATIENT>SENSITIVE-NAME-9999999999</PATIENT></REPORT>");
        assertThat(model.toString())
                .contains("L1ES0001.XML")
                .contains("ES")
                .contains("contentLength=")
                .doesNotContain("SENSITIVE-NAME");
    }

    @ParameterizedTest
    @ValueSource(strings = {"../secret.xml", "sub/file.xml", "sub\\file.xml", ".hidden.xml", "run.sh", "RUN.SH", "a\0b.xml"})
    void shouldRejectUnsafeFilenames_whenAssemblingReport(String badFilename) {
        OnMohReportLoadResult result = assembler.assemble(badFilename, "inbox");
        assertThat(result.valid()).isFalse();
        assertThat(result.viewModel()).isNull();
        assertThat(result.readError()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"outbox", "SENT", "unknownFolder"})
    void shouldRejectDisallowedOrUnknownNonBlankFolders_whenAssemblingReport(String badFolder) {
        OnMohReportLoadResult result = assembler.assemble("L1ES0001.XML", badFolder);
        assertThat(result.valid()).isFalse();
    }

    @Test
    void shouldReadUtf8AndIso88591FallbackFiles_whenRegularFileExists(@TempDir Path tempDir) throws Exception {
        CarlosProperties.getInstance().setProperty("ONEDT_INBOX", tempDir.toString());
        Path utf8File = tempDir.resolve("L1OU0001.XML");
        Files.writeString(utf8File, "<REPORT>Équipe</REPORT>", StandardCharsets.UTF_8);

        OnMohReportLoadResult utf8Result = assembler.assemble("L1OU0001.XML", null);
        assertThat(utf8Result.valid()).isTrue();
        assertThat(utf8Result.readError()).isNull();
        assertThat(utf8Result.viewModel().getXslName()).isEqualTo("OU");
        assertThat(utf8Result.viewModel().getFileContents()).isEqualTo("<REPORT>Équipe</REPORT>");

        Path latin1File = tempDir.resolve("L1ES0002.XML");
        Files.write(latin1File, "<REPORT>Montr\u00e9al</REPORT>".getBytes(StandardCharsets.ISO_8859_1));

        OnMohReportLoadResult latin1Result = assembler.assemble("L1ES0002.XML", "INBOX");
        assertThat(latin1Result.valid()).isTrue();
        assertThat(latin1Result.readError()).isNull();
        assertThat(latin1Result.viewModel().getXslName()).isEqualTo("ES");
        assertThat(latin1Result.viewModel().getFileContents()).isEqualTo("<REPORT>Montr\u00e9al</REPORT>");
    }

    @Test
    void shouldReturnEmptyContentsWithoutReadError_whenRootUnconfiguredOrFileMissing(@TempDir Path tempDir) {
        OnMohReportLoadResult unconfigured = assembler.assemble("L1ES0001.XML", "inbox");
        assertThat(unconfigured.valid()).isTrue();
        assertThat(unconfigured.readError()).isNull();
        assertThat(unconfigured.viewModel().getFileContents()).isEmpty();

        CarlosProperties.getInstance().setProperty("ONEDT_ARCHIVE", tempDir.toString());
        OnMohReportLoadResult missing = assembler.assemble("L1ES9999.XML", "archive");
        assertThat(missing.valid()).isTrue();
        assertThat(missing.readError()).isNull();
        assertThat(missing.viewModel().getFileContents()).isEmpty();
    }

    @Test
    void shouldReturnReadError_whenTargetIsDirectoryOrSymlink(@TempDir Path tempDir) throws Exception {
        CarlosProperties.getInstance().setProperty("ONEDT_INBOX", tempDir.toString());
        Files.createDirectory(tempDir.resolve("L1ES9999.XML"));

        OnMohReportLoadResult dirResult = assembler.assemble("L1ES9999.XML", "inbox");
        assertThat(dirResult.valid()).isTrue();
        assertThat(dirResult.readError()).isEqualTo(OnMohReportViewModelAssembler.READ_ERROR_MESSAGE);
        assertThat(dirResult.viewModel().getFileContents()).isEmpty();

        Path target = tempDir.resolve("real.xml");
        Files.writeString(target, "<REPORT/>");
        Files.createSymbolicLink(tempDir.resolve("L1ES8888.XML"), target);

        OnMohReportLoadResult linkResult = assembler.assemble("L1ES8888.XML", "inbox");
        assertThat(linkResult.valid()).isTrue();
        assertThat(linkResult.readError()).isEqualTo(OnMohReportViewModelAssembler.READ_ERROR_MESSAGE);
        assertThat(linkResult.viewModel().getFileContents()).isEmpty();
    }
}
