/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 */
package io.github.carlos_emr.carlos.oscarLab.ca.all.upload.handlers;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.DefaultHandler;

/**
 * Unit tests for {@link DefaultHandler} path-validation behaviour.
 *
 * <p>Lab filenames can carry patient-identifying text, so a rejected path must not
 * be echoed back in the thrown message where it would reach logs or a response.
 *
 * @since 2026-06-01
 */
@Tag("unit")
@Tag("lab")
@DisplayName("DefaultHandler unit tests")
class DefaultHandlerUnitTest {

    @Test
    @DisplayName("should not expose rejected file path in readTextFile errors")
    void shouldNotExposeRejectedFilePath_inReadTextFileErrors() throws Exception {
        Path documentDir = Files.createTempDirectory("default-handler-document-dir");
        Path uploadFile = Files.createTempFile("default-handler-upload", ".txt");
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");

        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

            DefaultHandler handler = new DefaultHandler();

            assertThatThrownBy(() -> handler.readTextFile(uploadFile.toString()))
                    .isInstanceOf(IOException.class)
                    .hasMessageNotContaining(uploadFile.toString());
        } finally {
            if (previousDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
            }
            Files.deleteIfExists(uploadFile);
            Files.deleteIfExists(documentDir);
        }
    }
}
