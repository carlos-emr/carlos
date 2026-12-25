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
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Unit tests for {@link ChartViewRoute}, the links between the legacy eChart and ChartSpace.
 *
 * @since 2026-11-30
 */
@Tag("unit")
@DisplayName("ChartViewRoute")
class ChartViewRouteUnitTest {

    @Test
    @DisplayName("should carry the encounter context to ChartSpace, encoded")
    void shouldCarryEncounterContext_toChartSpace() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/encounter/IncomingEncounter");
        request.setParameter("demographicNo", "7");
        request.setParameter("appointmentNo", "12");
        request.setParameter("reason", "FAKE a&b=c");
        request.setParameter("encType", "telephone");

        assertThat(ChartViewRoute.chartSpaceUrl("/carlos", 7, request))
                .isEqualTo("/carlos/encounter/chartspace?demographicNo=7&appointmentNo=12"
                        + "&reason=FAKE+a%26b%3Dc&encType=telephone");
    }

    @Test
    @DisplayName("should carry the chart's program, so the legacy chart and the notes frame open under it")
    void shouldCarryProgramContext_toChartSpaceAndBack() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/encounter/IncomingEncounter");
        request.setParameter("programId", "10016");
        request.setParameter("case_program_id", "10016");
        request.setParameter("chartContext", "AbC_1-2." + "x".repeat(43));

        String carried = "&programId=10016&case_program_id=10016&chartContext=AbC_1-2." + "x".repeat(43);
        assertThat(ChartViewRoute.chartSpaceUrl("/carlos", 7, request))
                .isEqualTo("/carlos/encounter/chartspace?demographicNo=7" + carried);
        assertThat(ChartViewRoute.legacyUrl("", 7, request, null))
                .isEqualTo("/encounter/IncomingEncounter?demographicNo=7&chartView=legacy" + carried);
        assertThat(ChartViewRoute.notesUrl("", 7, request, null))
                .isEqualTo("/encounter/IncomingEncounter?demographicNo=7&chartView=legacy" + carried + "&chartspaceNotes=true");
    }

    @Test
    @DisplayName("should carry the ChartSpace window's own chart context in place of the request's")
    void shouldCarryIssuedChartContext_inPlaceOfTheRequests() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/encounter/chartspace");
        request.setParameter("appointmentNo", "9001");
        String issued = "Issued_1." + "y".repeat(43);

        assertThat(ChartViewRoute.notesUrl("", 7, request, issued)).isEqualTo(
                "/encounter/IncomingEncounter?demographicNo=7&chartView=legacy&appointmentNo=9001&chartContext=" + issued
                        + "&chartspaceNotes=true");
        request.setParameter("chartContext", "Older_1." + "x".repeat(43));
        assertThat(ChartViewRoute.legacyUrl("", 7, request, issued))
                .endsWith("&chartContext=" + issued).doesNotContain("Older_1.");
    }

    @Test
    @DisplayName("should carry the note, program and queue context the legacy entry links send")
    void shouldCarryNoteAndProgramContext_toChartSpace() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/encounter/IncomingEncounter");
        request.setParameter("noteId", "55");
        request.setParameter("selectId", "7");
        request.setParameter("programId", "10016");
        request.setParameter("casetoEncounter", "true");
        request.setParameter("updateParent", "false");
        request.setParameter("userName", "FAKE-First FAKE-Last");

        assertThat(ChartViewRoute.chartSpaceUrl("/carlos", 7, request))
                .isEqualTo("/carlos/encounter/chartspace?demographicNo=7&noteId=55&selectId=7&userName=FAKE-First+FAKE-Last"
                        + "&programId=10016&casetoEncounter=true&updateParent=false");
    }

    @Test
    @DisplayName("should mark the legacy link so the legacy entry point does not redirect it")
    void shouldMarkLegacyLink_withChartViewLegacy() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        assertThat(ChartViewRoute.legacyUrl("", 7, request, null))
                .isEqualTo("/encounter/IncomingEncounter?demographicNo=7&chartView=legacy");
    }

    @Test
    @DisplayName("should ask the legacy chart for its notes only, with the encounter context, for the notes frame")
    void shouldAskForNotesOnly_inTheNotesFrameUrl() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("appointmentNo", "12");

        assertThat(ChartViewRoute.notesUrl("/carlos", 7, request, null)).isEqualTo(
                "/carlos/encounter/IncomingEncounter?demographicNo=7&chartView=legacy&appointmentNo=12&chartspaceNotes=true");
    }

    @Test
    @DisplayName("should recognise only chartspaceNotes=true as a notes-only request")
    void shouldRecogniseNotesOnly_onlyForTheExactValue() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertThat(ChartViewRoute.notesOnlyRequested(request)).isFalse();
        request.setParameter("chartspaceNotes", "TRUE");
        assertThat(ChartViewRoute.notesOnlyRequested(request)).isFalse();
        request.setParameter("chartspaceNotes", "true");
        assertThat(ChartViewRoute.notesOnlyRequested(request)).isTrue();
    }

    @Test
    @DisplayName("should drop parameters outside the encounter context, empty values and values over 255 characters")
    void shouldDropUnknownEmptyAndOversizedParameters_fromTheContext() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("demographicNo", "99");
        request.setParameter("msgId", "5");
        request.setParameter("reason", "");
        request.setParameter("encType", "x".repeat(256));
        request.setParameter("status", "T");

        assertThat(ChartViewRoute.chartSpaceUrl("", 7, request))
                .isEqualTo("/encounter/chartspace?demographicNo=7&status=T");
    }

    @Test
    @DisplayName("should recognise only chartView=legacy as a legacy request")
    void shouldRecogniseLegacyRequest_onlyForTheExactValue() {
        MockHttpServletRequest legacy = new MockHttpServletRequest();
        legacy.setParameter("chartView", "legacy");
        MockHttpServletRequest other = new MockHttpServletRequest();
        other.setParameter("chartView", "LEGACY");

        assertThat(ChartViewRoute.legacyRequested(legacy)).isTrue();
        assertThat(ChartViewRoute.legacyRequested(other)).isFalse();
        assertThat(ChartViewRoute.legacyRequested(new MockHttpServletRequest())).isFalse();
    }
}
