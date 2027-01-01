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
package io.github.carlos_emr.carlos.provider.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the provider-preferences signature-stamp preview against rendering a
 * broken image when the backing consult signature file is missing.
 */
@DisplayName("Provider preference signature stamp regressions")
@Tag("unit")
@Tag("provider")
class ProviderPreferenceSignatureStampRegressionTest {

    private static final Path PROVIDER_PREFERENCE_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "provider", "providerpreference.jsp");
    private static final Path PROVIDER_PREFERENCE_ASSEMBLER = Path.of(
            "src", "main", "java", "io", "github", "carlos_emr", "carlos", "provider", "web",
            "ProviderPreferenceViewModelAssembler.java");

    @Test
    @DisplayName("should base signature preview visibility on backing file existence")
    void shouldBaseSignaturePreviewVisibility_onBackingFileExistence() throws IOException {
        String jsp = Files.readString(PROVIDER_PREFERENCE_JSP, StandardCharsets.UTF_8);
        String assembler = Files.readString(PROVIDER_PREFERENCE_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(assembler)
                .contains("consultSigFile.isFile()")
                .contains("if (providerNo == null || providerNo.trim().isEmpty())")
                .doesNotContain("consultSigValue");
        assertThat(jsp)
                .contains("page.access.hasConsultSignature")
                .contains("id=\"sigPlaceholder\"")
                .doesNotContain("consultSigValue");
    }
}
