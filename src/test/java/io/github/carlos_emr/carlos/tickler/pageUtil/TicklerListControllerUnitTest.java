/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */

package io.github.carlos_emr.carlos.tickler.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.tickler.service.TicklerListLoader;
import io.github.carlos_emr.carlos.tickler.service.TicklerListQuery;
import io.github.carlos_emr.carlos.tickler.service.TicklerListViewModel;

/**
 * What the table of the tickler page asks for. The record of patient 7 is locked, that of patient 123 is open.
 *
 * @since 2026-12-31
 */
@DisplayName("Questions for the list of ticklers")
@Tag("unit")
@Tag("tickler")
@Tag("security")
class TicklerListControllerUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final TicklerListLoader ticklers = mock(TicklerListLoader.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, TicklerListController.class,
            () -> new TicklerListController(rights, ticklers));
    private MockHttpServletRequest request;

    @BeforeEach
    void allow() {
        when(rights.hasPrivilege(any(), eq("_tickler"), eq("r"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_tickler"), eq("r"), anyString())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(true);
        when(ticklers.load(any(), any(), any())).thenReturn(new TicklerListViewModel(1, 0, 0, List.of(), Map.of()));
        request = pages.signedIn("GET", "/tickler/ListTicklers");
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private void ask(String... namesAndValues) {
        for (int i = 0; i < namesAndValues.length; i += 2) {
            request.setParameter(namesAndValues[i], namesAndValues[i + 1]);
        }
    }

    private TicklerListQuery query() throws Exception {
        MockHttpServletResponse response = pages.send(request);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");

        ArgumentCaptor<TicklerListQuery> query = ArgumentCaptor.captor();
        verify(ticklers).load(any(), query.capture(), any());
        return query.getValue();
    }

    private void assertRefused(int status) throws Exception {
        assertThat(pages.send(request).getStatus()).isEqualTo(status);
        verifyNoInteractions(ticklers);
    }

    // The page of the list

    @Test
    void shouldAskForTheFirstActiveTicklers_whenNothingElseIsSaid() throws Exception {
        TicklerListQuery query = query();

        assertThat(query).extracting(TicklerListQuery::draw, TicklerListQuery::start, TicklerListQuery::length)
                .containsExactly(1, 0, 25);
        CustomFilter filter = query.filter();
        assertThat(filter.getStatus()).isEqualTo("A");
        assertThat(filter.getSortColumn()).isEqualTo("serviceDate");
        assertThat(filter.getSort_order()).isEqualTo("desc");
        assertThat(filter.getSearchTerm()).isNull();
        assertThat(filter.getEndDate()).as("the list of everybody ends today").isNotNull();
    }

    @Test
    void shouldAskForThePage_thatTheTableShows() throws Exception {
        ask("draw", "4", "start", "50", "length", "100");

        assertThat(query()).extracting(TicklerListQuery::draw, TicklerListQuery::start, TicklerListQuery::length)
                .containsExactly(4, 50, 100);
    }

    /** For the table, a length of -1 means all. */
    @Test
    void shouldStartAtTheBeginning_whenTheStartIsNegative() throws Exception {
        ask("start", "-5", "length", "-1");

        assertThat(query()).extracting(TicklerListQuery::start, TicklerListQuery::length).containsExactly(0, -1);
    }

    @ParameterizedTest
    @CsvSource({"6, asc, priority, asc", "6, desc, priority, desc", "4, asc, serviceDate, asc", "1, asc, serviceDate, asc",
            "4, sideways, serviceDate, desc"})
    void shouldOrderTheList_byTheColumnOfTheTable(String column, String direction, String property, String order)
            throws Exception {
        ask("order[0][column]", column, "order[0][dir]", direction);

        assertThat(query().filter()).extracting(CustomFilter::getSortColumn, CustomFilter::getSort_order)
                .containsExactly(property, order);
    }

    @Test
    void shouldTakeTheFilter_fromTheFormOfThePage() throws Exception {
        ask("status", " C ", "provider", "999998 ", "assignee", "999997", "mrp", "999996", "programId", "10034",
                "client", " FAKE ", "priority", "High", "search[value]", " call ");

        CustomFilter filter = query().filter();

        assertThat(filter.getStatus()).isEqualTo("C");
        assertThat(filter.getProvider()).isEqualTo("999998");
        assertThat(filter.getAssignee()).isEqualTo("999997");
        assertThat(filter.getMrp()).isEqualTo("999996");
        assertThat(filter.getProgramId()).isEqualTo("10034");
        assertThat(filter.getClient()).isEqualTo("FAKE");
        assertThat(filter.getPriority()).isEqualTo("High");
        assertThat(filter.getSearchTerm()).isEqualTo("call");
    }

    // Days

    /** The chart of a patient has no field for a day and shows what is due later as well. */
    @Test
    void shouldShowFutureTicklers_inTheListOfOnePatient() throws Exception {
        ask("demographicNo", "123");

        CustomFilter filter = query().filter();

        assertThat(filter.getDemographicNo()).isEqualTo("123");
        assertThat(filter.getEndDate()).isNull();
    }

    @Test
    void shouldKeepToTheDays_thatAreAskedFor() throws Exception {
        ask("demographicNo", "123", "startDate", "2026-08-01", "endDate", "2026-09-01");

        CustomFilter filter = query().filter();

        assertThat(filter.getStartDateWeb()).isEqualTo("2026-08-01");
        assertThat(filter.getEndDateWeb()).isEqualTo("2026-09-01");
    }

    @ParameterizedTest
    @ValueSource(strings = {"startDate", "endDate", "start", "length", "draw"})
    void shouldAnswerBadRequest_whenAValueCannotBeRead(String field) throws Exception {
        ask(field, "tomorrow");

        assertRefused(400);
    }

    // Patients

    @Test
    void shouldAskForThePatientOfEitherName_byTheNumberAlone() throws Exception {
        ask("demographic_no", "000123");

        assertThat(query().filter().getDemographicNo()).isEqualTo("123");
        verify(rights).isAllowedAccessToPatientRecord(any(), eq(123));
    }

    @Test
    void shouldListEverybody_whenAllClientsAreChosen() throws Exception {
        ask("demographicNo", "All Clients");

        query();

        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2147483648", "-1", "bad"})
    void shouldAnswerBadRequest_whenThePatientCannotBeRead(String patient) throws Exception {
        ask("demographicNo", patient);

        assertRefused(400);
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @Test
    void shouldAnswerBadRequest_whenTwoPatientsAreNamed() throws Exception {
        ask("demographicNo", "123", "demographic_no", "7");

        assertRefused(400);
    }

    @Test
    void shouldReadNothing_whenTheRecordIsLocked() throws Exception {
        ask("demographicNo", "7");

        assertRefused(403);
    }

    @Test
    void shouldReadNothing_whenTheUserMayNotReadTicklers() throws Exception {
        when(rights.hasPrivilege(any(), eq("_tickler"), eq("r"), isNull())).thenReturn(false);

        assertRefused(403);
    }

    @Test
    void shouldReadNothing_withoutASession() throws Exception {
        request = pages.request("GET", "/tickler/ListTicklers");

        assertRefused(403);
    }

    @Test
    void shouldRefusePost_becauseTheListIsOnlyRead() throws Exception {
        request = pages.signedIn("POST", "/tickler/ListTicklers");

        assertRefused(405);
    }

    /** The names of the states are texts of the page, so they come in its language. */
    @Test
    void shouldNameTheStates_inTheLanguageOfThePage() throws Exception {
        pages.send(request);

        verify(ticklers).load(any(), any(), any(Locale.class));
    }
}
