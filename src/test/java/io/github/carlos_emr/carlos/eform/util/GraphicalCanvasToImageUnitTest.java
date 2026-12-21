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
package io.github.carlos_emr.carlos.eform.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Regression test pinning that GraphicalCanvasToImage.convertToImage(String, ...) throws an
 * unchecked SecurityException when the backing image file is missing (via
 * PathValidationUtils.validateConfiguredFile). PdfRecordPrinter relies on catching this
 * (alongside IOException) so a missing eForm diagram skips a single image rather than
 * aborting the whole record PDF.
 */
@DisplayName("GraphicalCanvasToImage missing-file handling")
@Tag("unit")
@Tag("fast")
class GraphicalCanvasToImageUnitTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("should throw SecurityException when the image file is missing")
    void shouldThrowSecurityException_whenImageFileMissing() {
        Path missing = tempDir.resolve("missing-diagram.png");
        GraphicalCanvasToImage converter = new GraphicalCanvasToImage();

        assertThatThrownBy(() ->
                converter.convertToImage(missing.toString(), "", "PNG", new ByteArrayOutputStream()))
                .isInstanceOf(SecurityException.class);
    }
}
