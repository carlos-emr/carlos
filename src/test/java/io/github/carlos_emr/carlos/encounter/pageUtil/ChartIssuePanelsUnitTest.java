/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The two issue boxes of the chart, built by Spring as in the application. Their service used to be filled in
 * through a setter that no code called, so a test that builds a box by hand does not show that it has one.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("encounter")
@DisplayName("Chart issue boxes")
class ChartIssuePanelsUnitTest extends CarlosUnitTestBase {

    private final CaseManagementManager issues = mock(CaseManagementManager.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);

    @BeforeEach
    void openAChartWithAnOpenAndAResolvedIssue() {
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        createAndRegisterMock(SecObjPrivilegeDao.class);
        List<CaseManagementIssue> all = List.of(issue(1, "FAKE open problem", false), issue(2, "FAKE old problem", true));
        when(issues.getIssues(101)).thenReturn(all);
        when(issues.filterIssues(any(), eq("999998"), anyList(), any())).thenReturn(all);
    }

    @ParameterizedTest
    @CsvSource({"/encounter/displayIssues, FAKE open problem", "/encounter/displayResolvedIssues, FAKE old problem"})
    void shouldListTheIssuesOfTheService_whenSpringBuildsTheBox(String address, String listed) throws Exception {
        try (GenericApplicationContext root = new GenericApplicationContext()) {
            root.registerBean("caseManagementManager", CaseManagementManager.class, () -> issues);
            root.registerBean(SecurityInfoManager.class, () -> security);
            root.registerBean(OscarAppointmentDao.class, () -> mock(OscarAppointmentDao.class));
            root.refresh();
            try (PageServletFixture pages = new PageServletFixture(root, EctDisplayIssuesController.class,
                    EctDisplayResolvedIssuesController.class)) {
                MockHttpServletRequest request = pages.signedIn("GET", address);
                request.setParameter("demographicNo", "101");

                MockHttpServletResponse response = pages.send(request);

                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp");
                NavBarDisplayDAO box = (NavBarDisplayDAO) request.getAttribute("DAO");
                assertThat(box.numItems()).isEqualTo(1);
                assertThat(box.getItem(0).getTitle()).isEqualTo(listed);
            }
        }
    }

    private static CaseManagementIssue issue(long id, String description, boolean resolved) {
        Issue issue = new Issue();
        issue.setId(id);
        issue.setCode("FAKE-" + id);
        issue.setDescription(description);
        CaseManagementIssue inChart = new CaseManagementIssue();
        inChart.setId(id);
        inChart.setIssue(issue);
        inChart.setIssue_id(id);
        inChart.setResolved(resolved);
        return inChart;
    }
}
