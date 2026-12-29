/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The legacy export writes each patient's XML into its own random directory under TMP_DIR before
 * the archive exists. When a reader fails part way through (the prevention readers now fail
 * visibly), that directory and every file in it must be removed (review F8).
 *
 * @since 2026-11-13
 */
@Tag("unit")
@Tag("demographic")
@DisplayName("DemographicExportController temporary export directory")
class DemographicExportControllerTemporaryDirectoryUnitTest
        extends DemographicExportActionUnitTestBase {

    @TempDir Path root;

    @Test
    @DisplayName("should remove every written file without following a link out of the directory")
    void shouldRemoveTheExportDirectory_withoutFollowingLinks() throws Exception {
        Path outside = Files.writeString(root.resolve("outside.txt"), "kept", StandardCharsets.UTF_8);
        Path export = Files.createDirectory(root.resolve("AbCdEfGh"));
        Files.writeString(export.resolve("FAKE_patient_1.xml"), "<x/>", StandardCharsets.UTF_8);
        Files.createDirectories(export.resolve("nested"));
        Files.writeString(export.resolve("nested/FAKE_patient_2.xml"), "<x/>", StandardCharsets.UTF_8);
        Files.createSymbolicLink(export.resolve("link"), outside);

        DemographicExportController.discardExportDirectory(export.toString());

        assertThat(export).doesNotExist();
        assertThat(outside).hasContent("kept");
    }

    @Test
    @DisplayName("should carry an oversized document as a file named from numeric ids only")
    void shouldCopyTheDocumentBesideThePatientXml_forAReportFilePath() throws Exception {
        Path documents = Files.createDirectory(root.resolve("documents"));
        Path export = Files.createDirectory(root.resolve("AbCdEfGh"));
        Path document = Files.writeString(documents.resolve("FAKE Patient scan.PDF"), "%PDF-1.7 synthetic",
                StandardCharsets.UTF_8);

        var carried = DemographicExportController.carryOversizedDocument(
                document.toFile(), "42", "7", export.toFile());

        assertThat(carried.toPath()).isEqualTo(export.resolve("document_42_7.PDF"));
        assertThat(carried.toPath()).hasSameBinaryContentAs(document);
        assertThat(document).exists();
        // A document listed twice for the chart is carried once, not refused as a duplicate.
        assertThat(DemographicExportController.carryOversizedDocument(
                document.toFile(), "42", "7", export.toFile())).isEqualTo(carried);
    }

    @Test
    @DisplayName("should refuse to carry a document whose identifiers are not numeric")
    void shouldRefuseTheCopy_whenAnIdentifierIsNotNumeric() throws Exception {
        Path export = Files.createDirectory(root.resolve("AbCdEfGh"));
        Path document = Files.writeString(root.resolve("scan.pdf"), "%PDF-1.7", StandardCharsets.UTF_8);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> DemographicExportController
                        .carryOversizedDocument(document.toFile(), "../42", "7", export.toFile()))
                .isInstanceOf(java.io.IOException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> DemographicExportController
                        .carryOversizedDocument(document.toFile(), "42", null, export.toFile()))
                .isInstanceOf(java.io.IOException.class);
        assertThat(export).isEmptyDirectory();
    }

    @Test
    @DisplayName("should leave neither the ReadMe nor the log open when writing them fails")
    void shouldCloseTheReportFiles_whenWritingThemFails() throws Exception {
        File openFiles = new File("/proc/self/fd");
        assumeTrue(openFiles.isDirectory(), "the open files of this process are listed below /proc");
        registerMock(ClinicDAO.class, mock(ClinicDAO.class));
        Path export = Files.createDirectory(root.resolve("AbCdEfGh")).toRealPath();
        var patients = new ArrayList<>(List.of(export.resolve("FAKE_patient_1.xml").toFile()));

        // The list of errors exists only while an export runs, so both reports fail half way here.
        assertThatThrownBy(() -> action.makeReadMe(new ArrayList<>(List.of("")), patients))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> action.makeExportLog(export.toFile())).isInstanceOf(NullPointerException.class);

        assertThat(export.resolve("ReadMe.txt")).exists();
        assertThat(export.resolve("ExportEvent.log")).exists();
        assertThat(openFiles.listFiles()).extracting(File::getCanonicalPath)
                .noneMatch(path -> path.startsWith(export.toString()));
    }

    @Test
    @DisplayName("should do nothing when the export directory was never created")
    void shouldIgnoreAMissingDirectory_forAnExportThatFailedBeforeWriting() {
        DemographicExportController.discardExportDirectory(root.resolve("missing").toString());

        assertThat(root.resolve("missing")).doesNotExist();
    }
}
