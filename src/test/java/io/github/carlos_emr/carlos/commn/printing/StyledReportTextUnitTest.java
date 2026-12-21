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
package io.github.carlos_emr.carlos.commn.printing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins {@link StyledReportText#escapeKeepingBreaks(String)}, which makes stored text safe for a
 * Jasper {@code markup="styled"} text field while keeping the {@code <br/>} item separators.
 *
 * @since 2026-12-10
 */
@DisplayName("StyledReportText")
@Tag("unit")
@Tag("billing")
class StyledReportTextUnitTest {

    @Test
    void shouldEscapeAmpersandAndKeepBreaks_forItemDescriptions() {
        assertThat(StyledReportText.escapeKeepingBreaks("Forms & letters<br/>A < B > C"))
                .isEqualTo("Forms &amp; letters<br/>A &lt; B &gt; C");
    }

    @Test
    void shouldReturnEmpty_forNullValue() {
        assertThat(StyledReportText.escapeKeepingBreaks(null)).isEmpty();
    }

    @Test
    void shouldEscapeStyleMarkup_forStoredDescription() {
        assertThat(StyledReportText.escapeKeepingBreaks("<style isBold=\"true\" forecolor=\"red\">Paid</style>"))
                .isEqualTo("&lt;style isBold=\"true\" forecolor=\"red\"&gt;Paid&lt;/style&gt;");
    }

    @Test
    void shouldKeepEscapedBreakTextLiteral_whenStoredAsEntities() {
        // A description that already holds the entity text must not become a real break.
        assertThat(StyledReportText.escapeKeepingBreaks("A&lt;br/&gt;B"))
                .isEqualTo("A&amp;lt;br/&amp;gt;B");
    }

    @Test
    void shouldReturnValueUnchanged_forPlainText() {
        assertThat(StyledReportText.escapeKeepingBreaks("A001A<br/>A007A")).isEqualTo("A001A<br/>A007A");
    }
}
