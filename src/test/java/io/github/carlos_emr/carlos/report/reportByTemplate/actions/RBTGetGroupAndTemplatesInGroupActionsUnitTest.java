/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import io.github.carlos_emr.carlos.commn.model.RBTGroup;
import io.github.carlos_emr.carlos.managers.RBTGroupManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportObjectGeneric;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Report by Template group pages: the group list ({@link RBTGetGroup2Action}, route
 * {@code oscarReport/reportByTemplate/rbtGroup}) and the templates of one group
 * ({@link RBTGetTemplatesInGroup2Action}, route {@code oscarReport/reportByTemplate/actions/tempInGroup}).
 *
 * <p>The existing {@code RbtGroupActionsMethodGuardUnitTest} covers the four group <em>mutators</em>. These two
 * read-only actions have no test of their own: nothing else pins the privilege they ask for, the request
 * attributes the templateGroups page reads, or how the "not in this group" list is worked out. Both actions build
 * their {@link ReportManager} and read the request while they are constructed, so every case opens the
 * construction mock and the static servlet context first.</p>
 *
 * <p>All names and ids below are made up.</p>
 */
@Tag("unit")
@Tag("report")
class RBTGetGroupAndTemplatesInGroupActionsUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private RBTGroupManager rbtGroupManager;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockedStatic<ServletActionContext> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedConstruction<ReportManager> reportManagers;
    private final List<ReportObjectGeneric> allTemplates = new ArrayList<>();

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        rbtGroupManager = createAndRegisterMock(RBTGroupManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("GET", "/carlos/oscarReport/reportByTemplate/rbtGroup");
        request.setContextPath("/carlos");

        servletContextMock = mockStatic(ServletActionContext.class);
        servletContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        reportManagers = mockConstruction(ReportManager.class,
                (manager, context) -> when(manager.getReportTemplatesNoParam())
                        .thenReturn(new ArrayList<>(allTemplates)));
    }

    @AfterEach
    void tearDown() {
        if (reportManagers != null) {
            reportManagers.close();
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletContextMock != null) {
            servletContextMock.close();
        }
    }

    private void grantReportRead() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)).thenReturn(true);
    }

    private void template(int id, String title) {
        allTemplates.add(new ReportObjectGeneric(String.valueOf(id), title, "FAKE description " + id));
    }

    private static RBTGroup inGroup(int templateId, String groupName) {
        RBTGroup row = new RBTGroup();
        row.setTemplateId(templateId);
        row.setGroupName(groupName);
        return row;
    }

    @SuppressWarnings("unchecked")
    private Collection<ReportObjectGeneric> notInGroup() {
        return (Collection<ReportObjectGeneric>) request.getAttribute("templatesNotInGroup");
    }

    @SuppressWarnings("unchecked")
    private Map<Integer, ReportObjectGeneric> templatesById() {
        return (Map<Integer, ReportObjectGeneric>) request.getAttribute("templates");
    }

    // ---- RBTGetGroup2Action -------------------------------------------------------------------------------

    @Test
    void shouldRefuseTheGroupList_withoutReportRead() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)).thenReturn(false);
        RBTGetGroup2Action action = new RBTGetGroup2Action();

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_report)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_report", "r", null);
        verifyNoInteractions(rbtGroupManager);
        assertThat(request.getAttribute("rbtGroups")).isNull();
    }

    @Test
    void shouldPublishTheGroupNames_asTheRbtGroupsAttribute() {
        grantReportRead();
        List<String> names = List.of("FAKE group one", "FAKE group two");
        when(rbtGroupManager.getTemplateGroups(loggedInInfo)).thenReturn(names);

        assertThat(new RBTGetGroup2Action().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute("rbtGroups")).isSameAs(names);
        verify(rbtGroupManager).getTemplateGroups(loggedInInfo);
    }

    @Test
    void shouldPublishAnEmptyList_whenThereAreNoGroups() {
        grantReportRead();
        when(rbtGroupManager.getTemplateGroups(loggedInInfo)).thenReturn(List.of());

        assertThat(new RBTGetGroup2Action().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat((List<?>) request.getAttribute("rbtGroups")).isEmpty();
    }

    // ---- RBTGetTemplatesInGroup2Action --------------------------------------------------------------------

    @Test
    void shouldRefuseTheGroupPage_withoutReportReadAndReadNothing() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)).thenReturn(false);
        request.setParameter("groupName", "FAKE group one");
        template(11, "FAKE template eleven");
        RBTGetTemplatesInGroup2Action action = new RBTGetTemplatesInGroup2Action();

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_report)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_report", "r", null);
        verifyNoInteractions(rbtGroupManager);
        verifyNoInteractions(reportManagers.constructed().getFirst());
        assertThat(request.getAttribute("templatesNotInGroup")).isNull();
        assertThat(request.getAttribute("templates")).isNull();
        assertThat(request.getAttribute("templatesInGroup")).isNull();
    }

    @Test
    void shouldOfferTemplatesNotInTheGroup_andKeepTheRowsOfTheGroup() {
        grantReportRead();
        template(11, "FAKE template eleven");
        template(12, "FAKE template twelve");
        template(13, "FAKE template thirteen");
        request.setParameter("groupName", "FAKE group one");
        List<RBTGroup> members = List.of(inGroup(12, "FAKE group one"));
        when(rbtGroupManager.getGroup(loggedInInfo, "FAKE group one")).thenReturn(members);

        assertThat(new RBTGetTemplatesInGroup2Action().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(notInGroup()).extracting(ReportObjectGeneric::getTemplateId)
                .containsExactlyInAnyOrder("11", "13");
        assertThat(request.getAttribute("templatesInGroup")).isSameAs(members);
        verify(rbtGroupManager).getGroup(loggedInInfo, "FAKE group one");
    }

    @Test
    void shouldKeyEveryTemplateByItsIntegerId_underTemplates() {
        grantReportRead();
        template(11, "FAKE template eleven");
        template(12, "FAKE template twelve");
        request.setParameter("groupName", "FAKE group one");
        when(rbtGroupManager.getGroup(loggedInInfo, "FAKE group one")).thenReturn(List.of(inGroup(12, "FAKE group one")));

        new RBTGetTemplatesInGroup2Action().execute();

        // The whole library stays under "templates", the member too: the page looks a member's title up there by id.
        assertThat(templatesById()).containsOnlyKeys(11, 12);
        assertThat(templatesById().get(12).getTemplateId()).isEqualTo("12");
        assertThat(templatesById().get(11).getTemplateId()).isEqualTo("11");
    }

    @Test
    void shouldOfferEveryTemplate_whenTheGroupHasNoRows() {
        grantReportRead();
        template(11, "FAKE template eleven");
        template(12, "FAKE template twelve");
        request.setParameter("groupName", "FAKE empty group");
        when(rbtGroupManager.getGroup(loggedInInfo, "FAKE empty group")).thenReturn(List.of());

        assertThat(new RBTGetTemplatesInGroup2Action().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(notInGroup()).extracting(ReportObjectGeneric::getTemplateId)
                .containsExactlyInAnyOrder("11", "12");
        assertThat((List<?>) request.getAttribute("templatesInGroup")).isEmpty();
    }

    @Test
    void shouldOfferNothing_whenEveryTemplateIsInTheGroup() {
        grantReportRead();
        template(11, "FAKE template eleven");
        template(12, "FAKE template twelve");
        request.setParameter("groupName", "FAKE group one");
        when(rbtGroupManager.getGroup(loggedInInfo, "FAKE group one"))
                .thenReturn(List.of(inGroup(11, "FAKE group one"), inGroup(12, "FAKE group one")));

        new RBTGetTemplatesInGroup2Action().execute();

        assertThat(notInGroup()).isEmpty();
        assertThat(templatesById()).containsOnlyKeys(11, 12);
    }

    @Test
    void shouldIgnoreAGroupRowWhoseTemplateIsGone_andStillOfferTheRest() {
        grantReportRead();
        template(11, "FAKE template eleven");
        template(12, "FAKE template twelve");
        request.setParameter("groupName", "FAKE group one");
        when(rbtGroupManager.getGroup(loggedInInfo, "FAKE group one"))
                .thenReturn(List.of(inGroup(99, "FAKE group one")));

        assertThat(new RBTGetTemplatesInGroup2Action().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(notInGroup()).extracting(ReportObjectGeneric::getTemplateId)
                .containsExactlyInAnyOrder("11", "12");
        assertThat(templatesById()).containsOnlyKeys(11, 12);
    }

    @Test
    void shouldAskForTheGroupNamedInTheRequest_andPassNullWhenNoneIsSent() {
        grantReportRead();
        template(11, "FAKE template eleven");

        assertThat(new RBTGetTemplatesInGroup2Action().execute()).isEqualTo(ActionSupport.SUCCESS);

        // Current behaviour pinned: a request without groupName is not refused, the manager is asked for group null.
        verify(rbtGroupManager).getGroup(loggedInInfo, null);
        assertThat(notInGroup()).extracting(ReportObjectGeneric::getTemplateId).containsExactly("11");
    }

    @Test
    void shouldFailWithNumberFormatException_whenATemplateIdIsNotANumber() {
        grantReportRead();
        allTemplates.add(new ReportObjectGeneric("FAKE-not-a-number", "FAKE broken template", "FAKE description"));
        request.setParameter("groupName", "FAKE group one");
        RBTGetTemplatesInGroup2Action action = new RBTGetTemplatesInGroup2Action();

        assertThatThrownBy(action::execute).isInstanceOf(NumberFormatException.class);

        assertThat(request.getAttribute("templatesNotInGroup")).isNull();
        assertThat(request.getAttribute("templates")).isNull();
        assertThat(request.getAttribute("templatesInGroup")).isNull();
    }
}
