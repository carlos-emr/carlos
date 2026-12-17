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
 */
package io.github.carlos_emr.carlos.demographic;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The popup reads the description from a data attribute and renders it as HTML. */
@DisplayName("demographic edit-view.jsp consent popup encoding")
@Tag("unit")
@Tag("demographic")
class DemographicConsentPopupJspEncodingUnitTest {
    private static final Path EDIT_VIEW_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/demographic/edit-view.jsp");

    @Test
    @DisplayName("the consent description is encoded for both the data attribute and popup HTML")
    void shouldEncodeConsentDescription_forPopupHtmlInsideDataAttribute() throws Exception {
        String jsp = Files.readString(EDIT_VIEW_JSP);
        assertThat(jsp)
                .doesNotContain("nhpup.popup(${ patientConsent.consentType.description }")
                .contains("data-description=\"${carlos:forHtmlAttribute("
                        + "carlos:forHtml(patientConsent.consentType.description))}\"");
    }
}
