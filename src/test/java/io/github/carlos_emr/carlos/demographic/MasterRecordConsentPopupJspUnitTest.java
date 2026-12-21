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
package io.github.carlos_emr.carlos.demographic;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.utility.SafeEncode;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Master Record read view (demographic/edit-view.jsp) lists a patient's consents, and pointing at a consent's name
 * opens a popup with the consent type's description (#4984). The popup's call carries the description as a quoted,
 * encoded string. Unit tests have no EL implementation, so this reads the page.
 *
 * @since 2026-10-18
 */
@DisplayName("Master Record consent popup")
@Tag("unit")
@Tag("demographic")
class MasterRecordConsentPopupJspUnitTest {

    private static final Path PAGE = Path.of("src/main/webapp/WEB-INF/jsp/demographic/edit-view.jsp");

    @Test
    void shouldPassTheConsentDescriptionAsAnEncodedString_toThePopup() throws IOException {
        assertThat(Files.readString(PAGE, StandardCharsets.UTF_8))
                .contains("data-description=\"${carlos:forHtmlAttribute(carlos:forHtml(patientConsent.consentType.description))}\"")
                .contains("data-record-mouseover=\"consent-help\"")
                .doesNotContain("nhpup.popup(");
    }

    @Test
    void shouldReadTheEncodedValue_fromTheControl() throws IOException {
        String actions = Files.readString(Path.of("src/main/webapp/js/demographic/record-actions.js"));
        assertThat(actions).contains("nhpup.popup(this.dataset.description, { width: 350 })");
    }

    @Test
    void shouldKeepMarkupAsText_forProseWithQuotes() {
        String description = "This patient's consent (email, text) covers \"all\" <b>contact</b> & more";
        String encoded = SafeEncode.forHtmlAttribute(SafeEncode.forHtml(description));
        assertThat(encoded).doesNotContain("'", "\"", "<", ">").contains("&amp;lt;b&amp;gt;");
    }
}
