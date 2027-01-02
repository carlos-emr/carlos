/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License, version 3
 * or any later version. See the accompanying LICENSE file for the full terms.
 */
package io.github.carlos_emr.carlos.mds.gate;

import java.util.List;

import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("lab")
class ViewPatientSearch2ActionUnitTest extends CarlosUnitTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private SecurityInfoManager security;
    private LabAssignmentReviewService review;

    @BeforeEach
    void prepare() {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        security = createAndRegisterMock(SecurityInfoManager.class);
        review = createAndRegisterMock(LabAssignmentReviewService.class);
        when(security.hasPrivilege(actor, "_lab", "r", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_demographic", "r", null)).thenReturn(true);
    }

    @org.junit.jupiter.api.Test
    void shouldRefusePatientSearch_whenOnlyLabReadIsGranted() {
        when(security.hasPrivilege(actor, "_demographic", "r", null)).thenReturn(false);
        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(review);
    }

    private String execute() {
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            return new ViewPatientSearch2Action().execute();
        }
    }

    @ParameterizedTest
    @CsvSource({",current,false", "current,current,false", "previous,previous,true"})
    void shouldKeepTheOpenedRevisionWhenSearchingOrPaging(String opened, String expected, boolean changed) {
        request.setParameter("labNo", "42");
        request.setParameter("labType", "HL7");
        if (opened != null) request.setParameter("assignmentRevision", opened);
        var selected = new LabAssignmentReviewService.Report(42, List.of(7), List.of(), "current");
        var assignment = new LabAssignmentReviewService.Review(selected, List.of(), List.of(), "current");
        when(review.review(42, "HL7", actor)).thenReturn(assignment);
        assertThat(execute()).isEqualTo("success");
        assertThat(request.getAttribute("labAssignment")).isSameAs(assignment);
        assertThat(request.getAttribute("assignmentRevision")).isEqualTo(expected);
        assertThat(request.getAttribute("assignmentChanged")).isEqualTo(changed);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldRenderTheFallbackSearchWithoutASelectedReport(String number) {
        if (number != null) request.setParameter("labNo", number);
        assertThat(execute()).isEqualTo("success");
        assertThat(request.getAttribute("labAssignment")).isNull();
        verifyNoInteractions(review);
    }

    @Test
    void shouldRefuseAnInvalidReportNumber() {
        request.setParameter("labNo", "invalid");
        assertThat(execute()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(review);
    }

    @Test
    void shouldRequireLabReadAccessBeforeLoadingAssignment() {
        when(security.hasPrivilege(actor, "_lab", "r", null)).thenReturn(false);
        request.setParameter("labNo", "42");
        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(review);
    }
}
