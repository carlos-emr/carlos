/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Unit tests for the eConsult tile on the encounter's left navigation bar,
 * {@link EctDisplayEconsultController#getInfo(EctSessionBean, jakarta.servlet.http.HttpServletRequest, NavBarDisplayDAO)}.
 * Every patient, document and description is a synthetic {@code FAKE} fixture.
 */
@Tag("unit")
@Tag("encounter")
@DisplayName("eConsult encounter tile")
class EctDisplayEconsultControllerUnitTest extends CarlosUnitTestBase {

    private static final String HEADING_KEY = "encounter.LeftNavBar.eConsult";

    private SecurityInfoManager security;
    private ConsultationManager consultations;
    private ContextualLaunchService launch;
    private LoggedInInfo user;
    private MockHttpServletRequest request;
    private EctSessionBean bean;
    private MockedStatic<CurrentRequest> servletContext;

    @BeforeEach
    void setUpChart() {
        security = mock(SecurityInfoManager.class);
        consultations = mock(ConsultationManager.class);
        user = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        // EctDisplayController reads the current request when it is constructed.
        servletContext = mockStatic(CurrentRequest.class);
        servletContext.when(CurrentRequest::getRequest).thenReturn(request);
        bean = new EctSessionBean();
        bean.demographicNo = "1001";
        when(security.hasPrivilege(user, "_con", SecurityInfoManager.READ, "1001")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 1001)).thenReturn(true);
        for (String object : List.of("_con", "_edoc", "_newCasemgmt.documents")) {
            when(security.hasPrivilege(user, object, SecurityInfoManager.READ, null)).thenReturn(true);
        }
        launch = createAndRegisterMock(ContextualLaunchService.class);
        when(launch.isEnabled()).thenReturn(true);
    }

    @AfterEach
    void closeServletContext() {
        servletContext.close();
    }

    private EctDisplayEconsultController tile(SecurityInfoManager securityManager, ConsultationManager manager) {
        EctDisplayEconsultController action = spy(new EctDisplayEconsultController(securityManager, manager));
        doReturn("FAKE eConsult heading").when(action).getText(anyString());
        return action;
    }

    private static Document document(Integer documentNo, String description, Date observed, Date updated) {
        Document doc = new Document();
        doc.setDocumentNo(documentNo);
        doc.setDocdesc(description);
        doc.setObservationdate(observed);
        doc.setUpdatedatetime(updated);
        return doc;
    }

    @Test
    void shouldListEachEconsultDocument_withEncodedTitleDateAndDocumentLink() {
        Date observed = Date.from(Instant.parse("2026-12-20T12:00:00Z"));
        when(consultations.getEconsultDocuments(user, 1001))
                .thenReturn(List.of(document(77, "  FAKE <b>specialist</b> reply  ", observed, null)));
        NavBarDisplayDAO panel = new NavBarDisplayDAO();

        assertThat(tile(security, consultations).getInfo(bean, request, panel)).isTrue();

        assertThat(panel.getLeftHeading()).isEqualTo("FAKE eConsult heading");
        assertThat(panel.getRightHeadingID()).isEqualTo("eConsult");
        assertThat(panel.getLeftPopup().url()).isEqualTo("/carlos/econsult?demographicNo=1001");
        assertThat(panel.getLeftPopup().windowName()).isEqualTo("eConsult1001");
        assertThat(panel.getRightPopup().url()).isEqualTo("/carlos/econsult?demographicNo=1001");
        assertThat(panel.getRightPopup().windowName()).isEqualTo("newEconsult1001");
        assertThat(panel.numItems()).isEqualTo(1);
        NavBarDisplayDAO.Item item = panel.getItem(0);
        assertThat(item.getTitle()).isEqualTo("FAKE &lt;b&gt;specialist&lt;/b&gt; reply");
        assertThat(item.getLinkTitle()).isEqualTo("FAKE <b>specialist</b> reply ("
                + DateUtils.formatDate(observed, request.getLocale()) + ")");
        assertThat(item.getDate()).isEqualTo(observed);
        assertThat(item.getURL()).isEqualTo("popupPage(700, 960, 'eConsultDoc77', "
                + "'/carlos/documentManager/ManageDocument?method=display&doc_no=77'); return false;");
    }

    @Test
    void shouldFallBackToGenericTitleAndUpdateDate_whenDescriptionOrObservationDateIsMissing() {
        Date updated = Date.from(Instant.parse("2026-12-18T09:30:00Z"));
        when(consultations.getEconsultDocuments(user, 1001)).thenReturn(List.of(
                document(81, null, null, updated),
                document(82, "   ", null, null)));
        NavBarDisplayDAO panel = new NavBarDisplayDAO();

        assertThat(tile(security, consultations).getInfo(bean, request, panel)).isTrue();

        assertThat(panel.numItems()).isEqualTo(2);
        assertThat(panel.getItem(0).getTitle()).isEqualTo("eConsult");
        assertThat(panel.getItem(0).getDate()).isEqualTo(updated);
        assertThat(panel.getItem(0).getLinkTitle())
                .isEqualTo("eConsult (" + DateUtils.formatDate(updated, request.getLocale()) + ")");
        assertThat(panel.getItem(1).getTitle()).isEqualTo("eConsult");
        assertThat(panel.getItem(1).getDate()).isNull();
        assertThat(panel.getItem(1).getLinkTitle()).isEqualTo("eConsult");
    }

    @Test
    void shouldListTheNewestReportFirst_withUndatedReportsLast() {
        when(consultations.getEconsultDocuments(user, 1001)).thenReturn(List.of(
                document(70, "FAKE undated", null, null),
                document(71, "FAKE oldest", Date.from(Instant.parse("2026-01-05T12:00:00Z")), null),
                document(72, "FAKE newest", Date.from(Instant.parse("2026-12-05T12:00:00Z")), null),
                document(73, "FAKE updated in June", null, Date.from(Instant.parse("2026-06-05T12:00:00Z")))));
        NavBarDisplayDAO panel = new NavBarDisplayDAO();

        assertThat(tile(security, consultations).getInfo(bean, request, panel)).isTrue();

        assertThat(java.util.stream.IntStream.range(0, panel.numItems())
                .mapToObj(index -> panel.getItem(index).getTitle()))
                .containsExactly("FAKE newest", "FAKE updated in June", "FAKE oldest", "FAKE undated");
    }

    @Test
    void shouldListReportsWithoutLaunchLinks_whenTheEconsultLaunchIsNotConfigured() {
        when(launch.isEnabled()).thenReturn(false);
        when(consultations.getEconsultDocuments(user, 1001))
                .thenReturn(List.of(document(77, "FAKE reply", new Date(0), null)));

        assertReportWithoutLaunchLinks();

        // A launch service that cannot be asked offers no link either, and never costs the reports.
        when(launch.isEnabled()).thenThrow(new IllegalStateException("FAKE unavailable"));
        assertReportWithoutLaunchLinks();
        springUtilsMock.when(() -> SpringUtils.getBean(ContextualLaunchService.class)).thenReturn(null);
        assertReportWithoutLaunchLinks();
    }

    private void assertReportWithoutLaunchLinks() {
        NavBarDisplayDAO panel = new NavBarDisplayDAO();
        assertThat(tile(security, consultations).getInfo(bean, request, panel)).isTrue();
        assertThat(panel.getLeftHeading()).isEqualTo("FAKE eConsult heading");
        assertThat(panel.getLeftPopup()).isNull();
        assertThat(panel.getRightPopup()).isNull();
        assertThat(panel.getRightHeadingID()).isEmpty();
        assertThat(panel.numItems()).isEqualTo(1);
    }

    @Test
    void shouldOfferTheLaunchWithoutReports_whenADocumentRightIsMissing() {
        for (String object : List.of("_con", "_edoc", "_newCasemgmt.documents")) {
            when(security.hasPrivilege(user, object, SecurityInfoManager.READ, null)).thenReturn(false);
            NavBarDisplayDAO panel = new NavBarDisplayDAO();

            assertThat(tile(security, consultations).getInfo(bean, request, panel)).as(object).isTrue();

            assertThat(panel.getLeftPopup()).as(object).isNotNull();
            assertThat(panel.numItems()).as(object).isZero();
            when(security.hasPrivilege(user, object, SecurityInfoManager.READ, null)).thenReturn(true);
        }
        verify(consultations, never()).getEconsultDocuments(any(), anyInt());
    }

    @Test
    void shouldSkipDocuments_withoutADocumentNumber() {
        when(consultations.getEconsultDocuments(user, 1001)).thenReturn(Arrays.asList(
                null,
                document(null, "FAKE unnumbered reply", new Date(0), null),
                document(90, "FAKE numbered reply", new Date(0), null)));
        NavBarDisplayDAO panel = new NavBarDisplayDAO();

        assertThat(tile(security, consultations).getInfo(bean, request, panel)).isTrue();

        assertThat(panel.numItems()).isEqualTo(1);
        assertThat(panel.getItem(0).getTitle()).isEqualTo("FAKE numbered reply");
    }

    @Test
    void shouldShowTheTileWithoutItems_whenTheManagerReturnsNoDocumentList() {
        when(consultations.getEconsultDocuments(user, 1001)).thenReturn(null);
        NavBarDisplayDAO panel = new NavBarDisplayDAO();

        assertThat(tile(security, consultations).getInfo(bean, request, panel)).isTrue();

        assertThat(panel.getLeftPopup().url()).isEqualTo("/carlos/econsult?demographicNo=1001");
        assertThat(panel.numItems()).isZero();
    }

    @Test
    void shouldShowTheTileWithoutItems_whenNoConsultationManagerCanBeFound() {
        springUtilsMock.when(() -> SpringUtils.getBean(ConsultationManager.class)).thenReturn(null);
        NavBarDisplayDAO panel = new NavBarDisplayDAO();

        assertThat(tile(security, null).getInfo(bean, request, panel)).isTrue();

        assertThat(panel.getLeftHeading()).isEqualTo("FAKE eConsult heading");
        assertThat(panel.numItems()).isZero();
    }

    @Test
    void shouldLookUpTheConsultationManager_whenNoneWasGiven() {
        springUtilsMock.when(() -> SpringUtils.getBean(ConsultationManager.class)).thenReturn(consultations);
        when(consultations.getEconsultDocuments(user, 1001))
                .thenReturn(List.of(document(91, "FAKE looked-up reply", new Date(0), null)));
        NavBarDisplayDAO panel = new NavBarDisplayDAO();

        assertThat(tile(security, null).getInfo(bean, request, panel)).isTrue();

        assertThat(panel.numItems()).isEqualTo(1);
    }

    @Test
    void shouldRefuseTheTile_withoutALoginASessionBeanOrASecurityManager() {
        MockHttpServletRequest anonymous = new MockHttpServletRequest();

        assertThat(tile(security, consultations).getInfo(bean, anonymous, new NavBarDisplayDAO())).isFalse();
        assertThat(tile(security, consultations).getInfo(null, request, new NavBarDisplayDAO())).isFalse();
        assertThat(tile(null, consultations).getInfo(bean, request, new NavBarDisplayDAO())).isFalse();

        verify(consultations, never()).getEconsultDocuments(any(), anyInt());
    }

    @Test
    void shouldRefuseTheTile_forAMissingOrInvalidDemographicNumber() {
        for (String demographicNo : Arrays.asList(null, "   ", "FAKE", "-5", "0", "1234567890")) {
            bean.demographicNo = demographicNo;
            assertThat(tile(security, consultations).getInfo(bean, request, new NavBarDisplayDAO()))
                    .as("demographic number %s", demographicNo)
                    .isFalse();
        }

        verify(security, never()).hasPrivilege(any(), anyString(), anyString(), anyString());
        verify(consultations, never()).getEconsultDocuments(any(), anyInt());
    }

    @Test
    void shouldRefuseTheTile_whenConsultationPrivilegeOrRecordAccessIsDenied() {
        when(security.hasPrivilege(user, "_con", SecurityInfoManager.READ, "1001")).thenReturn(false);
        assertThat(tile(security, consultations).getInfo(bean, request, new NavBarDisplayDAO())).isFalse();

        when(security.hasPrivilege(user, "_con", SecurityInfoManager.READ, "1001")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 1001)).thenReturn(false);
        assertThat(tile(security, consultations).getInfo(bean, request, new NavBarDisplayDAO())).isFalse();

        verify(consultations, never()).getEconsultDocuments(any(), anyInt());
    }

    @Test
    void shouldBuildContextFreeLinks_whenTheRequestHasNoContextPath() {
        request.setContextPath(null);
        when(consultations.getEconsultDocuments(user, 1001))
                .thenReturn(List.of(document(92, "FAKE reply", new Date(0), null)));
        NavBarDisplayDAO panel = new NavBarDisplayDAO();

        assertThat(tile(security, consultations).getInfo(bean, request, panel)).isTrue();

        assertThat(panel.getLeftPopup().url()).isEqualTo("/econsult?demographicNo=1001");
        assertThat(panel.getItem(0).getURL()).contains("'/documentManager/ManageDocument?method=display&doc_no=92'");
    }

    @Test
    void shouldUseTheDefaultHeading_whenTheBundleHasNoUsableText() {
        when(consultations.getEconsultDocuments(eq(user), anyInt())).thenReturn(List.of());
        for (String text : Arrays.asList(null, "  ", HEADING_KEY)) {
            EctDisplayEconsultController action = spy(new EctDisplayEconsultController(security, consultations));
            doReturn(text).when(action).getText(HEADING_KEY);
            NavBarDisplayDAO panel = new NavBarDisplayDAO();

            assertThat(action.getInfo(bean, request, panel)).isTrue();

            assertThat(panel.getLeftHeading()).as("bundle text %s", text).isEqualTo("eConsult");
        }

        EctDisplayEconsultController failing = spy(new EctDisplayEconsultController(security, consultations));
        doThrow(new IllegalStateException("FAKE missing text provider")).when(failing).getText(HEADING_KEY);
        NavBarDisplayDAO panel = new NavBarDisplayDAO();

        assertThat(failing.getInfo(bean, request, panel)).isTrue();

        assertThat(panel.getLeftHeading()).isEqualTo("eConsult");
    }
}
