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
package io.github.carlos_emr.carlos.hospitalReportManager;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.BinaryPreviewKind;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmBinaryDownloadController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The page, the download and the print must read a sender's extension in the same way. */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM attachment format")
class HrmAttachmentFormatUnitTest {

    @ParameterizedTest(name = "[{0}]")
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false, nullValues = "NULL", value = {
            ".pdf,PDF,PDF,application/pdf",
            "PDF 1.4,PDF,PDF,application/pdf",
            "PDF/A,PDF,PDF,application/pdf",
            ".tiff,TIFF,DOWNLOAD_ONLY,image/tiff",
            "TIF,TIFF,DOWNLOAD_ONLY,image/tiff",
            "jpg,JPEG,IMAGE,image/jpeg",
            "jpeg 1.0,JPEG,IMAGE,image/jpeg",
            " . GIF ,GIF,IMAGE,image/gif",
            "..png,PNG,IMAGE,image/png",
            ".PNG/1.2,PNG,IMAGE,image/png",
            ".html,HTML,DOWNLOAD_ONLY,text/html",
            ".rtf,RTF,DOWNLOAD_ONLY,text/enriched",
            "pdfx,OTHER,DOWNLOAD_ONLY,application/octet-stream",
            ".,OTHER,DOWNLOAD_ONLY,application/octet-stream",
            "NULL,OTHER,DOWNLOAD_ONLY,application/octet-stream"})
    void shouldReadTheExtensionAlike_forPageDownloadAndPrint(
            String declared, HrmAttachmentFormat format, BinaryPreviewKind preview, String contentType) {
        assertThat(HrmAttachmentFormat.of(declared)).isEqualTo(format);
        assertThat(HrmReportDisplayViewModelAssembler.classifyBinaryPreview(true, declared)).isEqualTo(preview);
        assertThat(HrmBinaryDownloadController.contentTypeForExtension(declared)).isEqualTo(contentType);
    }
}
