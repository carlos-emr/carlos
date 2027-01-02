/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License, version 3
 * or any later version. See the accompanying LICENSE file for the full terms.
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.lab.service.LabPatientUnlinkService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The search for the patient of a report: what it says about the assignment, and what it is not opened for. */
@Tag("unit")
@Tag("lab")
class LabPatientSearchUnitTest {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LabAssignmentReviewService review = mock(LabAssignmentReviewService.class);
    private final LabPatientController controller = new LabPatientController(mock(PatientLabRoutingDao.class), review,
            mock(MrpRoutingService.class), mock(LabPatientUnlinkService.class),
            mock(io.github.carlos_emr.carlos.mds.web.PatientSearchViewModelAssembler.class));

    @BeforeEach
    void prepare() {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        when(security.hasPrivilege(actor, "_lab", "r", null)).thenReturn(true);
    }

    private String search() throws Exception {
        return PageRequests.answer(controller, "showSearch", security, request, response);
    }

    @ParameterizedTest
    @CsvSource({",current,false", "current,current,false", "previous,previous,true"})
    void shouldKeepTheOpenedRevision_whenSearchingOrPaging(String opened, String expected, boolean changed)
            throws Exception {
        request.setParameter("labNo", "42");
        request.setParameter("labType", "HL7");
        if (opened != null) request.setParameter("assignmentRevision", opened);
        var selected = new LabAssignmentReviewService.Report(42, List.of(7), List.of(), "current");
        var assignment = new LabAssignmentReviewService.Review(selected, List.of(), List.of(), "current");
        when(review.review(42, "HL7", actor)).thenReturn(assignment);
        assertThat(search()).isEqualTo("oscarMDS/PatientSearch");
        assertThat(request.getAttribute("labAssignment")).isSameAs(assignment);
        assertThat(request.getAttribute("assignmentRevision")).isEqualTo(expected);
        assertThat(request.getAttribute("assignmentChanged")).isEqualTo(changed);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldRenderTheFallbackSearch_withoutASelectedReport(String number) throws Exception {
        if (number != null) request.setParameter("labNo", number);
        assertThat(search()).isEqualTo("oscarMDS/PatientSearch");
        assertThat(request.getAttribute("labAssignment")).isNull();
        verifyNoInteractions(review);
    }

    @Test
    void shouldRefuseTheSearch_whenTheReportNumberIsInvalid() throws Exception {
        assertThat(open("invalid", "HL7")).isEqualTo(400);
        verifyNoInteractions(review);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 42})
    void shouldRefuseTheSearch_whenTheServiceKnowsNoSuchReport(int number) throws Exception {
        when(review.review(number, "FAX", actor)).thenThrow(new IllegalArgumentException("Unsupported lab source"));
        assertThat(open(String.valueOf(number), "FAX")).isEqualTo(400);
    }

    private int open(String number, String type) throws Exception {
        return IntegrationPages.around(controller, security).as(actor)
                .get("/oscarMDS/ViewPatientSearch", "labNo", number, "labType", type).getStatus();
    }

    @Test
    void shouldRequireLabReadAccess_beforeLoadingTheAssignment() {
        when(security.hasPrivilege(actor, "_lab", "r", null)).thenReturn(false);
        request.setParameter("labNo", "42");
        assertThatThrownBy(this::search).isInstanceOf(SecurityException.class);
        verifyNoInteractions(review);
    }
}
