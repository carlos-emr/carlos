/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.inbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Counts;
import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.daos.security.SecObjectNameDao;
import io.github.carlos_emr.carlos.documentManager.actions.DocumentInboxController;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

/**
 * Clean-room unit tests for {@link InboxViewModelAssembler}, {@link InboxIndexViewModel},
 * {@link InboxPageViewModel}, and {@link DocumentInboxController} MVC publication.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Inbox ViewModels and DocumentInboxController MVC unit tests")
class DmsInboxManageViewModelCleanRoomUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private InboxResultsDao inboxResultsDao;
    private InboxCategoryDao inboxCategoryDao;
    private HrmVersionService hrmVersionService;
    private OlisFeatureAvailability olisFeatureAvailability;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() throws Exception {
        olisFeatureAvailability = new OlisFeatureAvailability();
        registerMock(OlisFeatureAvailability.class, olisFeatureAvailability);
        securityInfoManager = mock(SecurityInfoManager.class);
        inboxResultsDao = mock(InboxResultsDao.class);
        inboxCategoryDao = mock(InboxCategoryDao.class);
        SystemPreferencesDao systemPreferencesDao = mock(SystemPreferencesDao.class);

        when(inboxCategoryDao.count(any(), any(), nullable(String.class)))
                .thenReturn(new Counts(0, List.of()));
        when(inboxCategoryDao.count(any(), any(), nullable(String.class), any()))
                .thenReturn(new Counts(0, List.of()));

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ProviderInboxRoutingDao.class, mock(ProviderInboxRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        registerMock(SecObjectNameDao.class, mock(SecObjectNameDao.class));
        registerMock(QueueDao.class, mock(QueueDao.class));
        registerMock(InboxResultsDao.class, inboxResultsDao);
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(InboxDateSearchTypeResolver.class, new InboxDateSearchTypeResolver(systemPreferencesDao));
        registerMock(InboxCategoryDao.class, inboxCategoryDao);
        registerMock(DocumentDao.class, mock(DocumentDao.class));
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(SystemPreferencesDao.class, systemPreferencesDao);
        hrmVersionService = new HrmVersionService(
                mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao.class),
                mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class),
                securityInfoManager);
        registerMock(HrmVersionService.class, hrmVersionService);

        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();
    }

    @SuppressWarnings("unchecked")
    private DocumentInboxController documentInboxController() {
        return new DocumentInboxController(new DocumentInboxLoader(
                securityInfoManager,
                hrmVersionService,
                inboxResultsDao,
                new InboxViewModelAssembler(),
                olisFeatureAvailability,
                mock(ObjectProvider.class),
                mock(io.github.carlos_emr.carlos.managers.DemographicManager.class),
                mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.class),
                mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class),
                mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao.class),
                mock(io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver.class)));
    }

    private static LoggedInInfo signedInUser(String providerNo) {
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(new Provider(providerNo));
        return user;
    }

    @Test
    void shouldAssembleIndexViewModelWithNullSafeDefaultsAndDefensiveCopy_whenNoArgAssemblerUsed() {
        InboxViewModelAssembler assembler = new InboxViewModelAssembler();
        CategoryData categoryData = mock(CategoryData.class);
        PatientInfo patient = new PatientInfo(12, "FAKE-Alice", "FAKE-Smith");
        patient.addDocCount(2);
        patient.addLabCount(3);
        when(categoryData.getTotalNumDocs()).thenReturn(9);
        when(categoryData.getTotalDocs()).thenReturn(4);
        when(categoryData.getTotalLabs()).thenReturn(5);
        when(categoryData.getNormalCount()).thenReturn(7);
        when(categoryData.getAbnormalCount()).thenReturn(2);
        when(categoryData.getUnmatchedDocs()).thenReturn(1);
        when(categoryData.getUnmatchedLabs()).thenReturn(2);
        when(categoryData.getUnmatchedHRMCount()).thenReturn(1);
        when(categoryData.getCategoryHash()).thenReturn(424242L);
        when(categoryData.getPatientList()).thenReturn(new ArrayList<>(List.of(patient)));

        request.setParameter("lname", "FAKE-Smith");
        request.setParameter("isListView", "false");

        InboxIndexViewModel vm = assembler.buildIndexViewModel(
                request, categoryData, "999998", "-1", "N", "abnormalOnly",
                "", "FAKE-Smith", "", "2026-01-01", "2026-01-31");

        assertThat(vm.selectedCategory()).isEqualTo(5);
        assertThat(vm.activeCategoryKind()).isEqualTo("abnormal");
        assertThat(vm.isListViewParam()).isFalse();
        assertThat(vm.categoryDigest()).isEqualTo(424242L);
        assertThat(vm.unmatchedTotal()).isEqualTo(4);
        assertThat(vm.lnameParam()).isEqualTo("FAKE-Smith");
        assertThat(vm.fnameParam()).isNull();
        assertThat(vm.patients()).hasSize(1);
        assertThat(vm.patients().get(0).displayName()).isEqualTo("FAKE-Smith, FAKE-Alice");
        assertThat(vm.patients().get(0).totalCount()).isEqualTo(5);
        assertThatThrownBy(() -> vm.patients().add(new InboxIndexViewModel.PatientSidebarEntry(1, "A", "B", 0, 0, 0)))
                .isInstanceOf(UnsupportedOperationException.class);
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldClassifyRowCssKindsAndEndOfResults_whenBuildingPageViewModel() {
        OscarLogDao logDao = mock(OscarLogDao.class);
        SystemPreferencesDao prefDao = mock(SystemPreferencesDao.class);
        SystemPreferences pref = new SystemPreferences();
        pref.setValue("receivedCreated");
        when(prefDao.findPreferenceByName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType))
                .thenReturn(pref);
        when(logDao.findReadContentIds(eq("999998"), eq("lab"), any())).thenReturn(java.util.Set.of());
        when(logDao.findReadContentIds(eq("999998"), eq("document"), any())).thenReturn(java.util.Set.of("202"));

        InboxViewModelAssembler assembler = new InboxViewModelAssembler(logDao, prefDao);

        LabResultData abnormalUnmatchedHl7 = new LabResultData(LabResultData.HL7TEXT);
        abnormalUnmatchedHl7.setSegmentID("101");
        abnormalUnmatchedHl7.patientName = "FAKE-Unmatched";
        abnormalUnmatchedHl7.resultStatus = "A";
        abnormalUnmatchedHl7.abn = true;
        abnormalUnmatchedHl7.isMatchedToPatient = Boolean.FALSE;
        abnormalUnmatchedHl7.discipline = "CHEM";
        abnormalUnmatchedHl7.setAckCount(1);
        abnormalUnmatchedHl7.setMultipleAckCount(2);

        LabResultData normalAssignedDoc = new LabResultData(LabResultData.DOCUMENT);
        normalAssignedDoc.labType = LabResultData.DOCUMENT;
        normalAssignedDoc.setSegmentID("202");
        normalAssignedDoc.patientName = "FAKE-Pat, FAKE-One";
        normalAssignedDoc.isMatchedToPatient = Boolean.TRUE;
        normalAssignedDoc.setAckCount(0);
        normalAssignedDoc.setMultipleAckCount(-1);

        LabResultData refI12 = new LabResultData(LabResultData.HL7TEXT);
        refI12.setSegmentID("303");
        refI12.discipline = "REF_I12";
        refI12.isMatchedToPatient = Boolean.TRUE;
        refI12.setAckCount(0);
        refI12.setMultipleAckCount(-1);

        InboxPageViewModel populated = assembler.buildPageViewModel(
                request,
                List.of(abnormalUnmatchedHl7, normalAssignedDoc, refI12),
                0, 20, "999998", "999998", "N", false, false);

        assertThat(populated.inboxDateSearchType()).isEqualTo("receivedCreated");
        assertThat(populated.endOfResults()).isFalse();
        assertThat(populated.emptyFirstPage()).isTrue();
        assertThat(populated.rows()).hasSize(3);
        assertThat(populated.rows().get(0).rowCssClass()).isEqualTo("AbnormalRes UnassignedRes");
        assertThat(populated.rows().get(0).unreadMarker()).isEqualTo("*");
        assertThat(populated.rows().get(0).itemKind()).isEqualTo(InboxPageRowViewModel.ItemKind.HL7_TEXT);
        assertThat(populated.rows().get(1).rowCssClass()).isEqualTo("NormalRes");
        assertThat(populated.rows().get(1).unreadMarker()).isEmpty();
        assertThat(populated.rows().get(1).itemKind()).isEqualTo(InboxPageRowViewModel.ItemKind.DOCUMENT);
        assertThat(populated.rows().get(2).itemKind()).isEqualTo(InboxPageRowViewModel.ItemKind.HL7_REF_I12);

        InboxPageViewModel filteredEmpty = assembler.buildPageViewModel(
                request, List.of(), 1, 20, "999998", "999998", "N", true, true);
        assertThat(filteredEmpty.endOfResults()).isFalse();
        assertThat(filteredEmpty.emptyFirstPage()).isFalse();

        InboxPageViewModel trulyEmpty = assembler.buildPageViewModel(
                request, List.of(), 0, 20, "999998", "999998", "N", false, false);
        assertThat(trulyEmpty.endOfResults()).isTrue();
        assertThat(trulyEmpty.emptyFirstPage()).isTrue();
    }

    @Test
    void shouldHonorSearchProviderAllAndAllowlistAbnormalStatus_whenPreparingIndexPage() {
        DocumentInboxSearchForm form = new DocumentInboxSearchForm(
                "111111", "-1", "-1", "bogusValue", null, null, null, null, null);
        ExtendedModelMap model = new ExtendedModelMap();

        String result = documentInboxController().showIndex(form, signedInUser("999998"), request, response, model);

        assertThat(result).isEqualTo("oscarMDS/Index");
        InboxIndexViewModel vm = (InboxIndexViewModel) model.getAttribute("inboxIndexViewModel");
        assertThat(vm).isNotNull();
        assertThat(vm.selectedCategory()).isEqualTo(1);
        assertThat(vm.searchProviderNo()).isEqualTo("-1");
        assertThat(vm.ackStatus()).isEqualTo("");
        assertThat(vm.abnormalStatus()).isEqualTo("all");
    }

    @Test
    void shouldDecrementOneBasedPageAndSkipHrmForAbnormalView_whenPreparingContentPage() {
        when(inboxResultsDao.readDocumentResults(anyString(), nullable(String.class), nullable(String.class),
                nullable(String.class), nullable(String.class), anyString(), eq(true), eq(2), eq(15),
                eq(false), eq(Boolean.TRUE), nullable(Date.class), nullable(Date.class), nullable(Date.class)))
                .thenReturn(new InboxDocumentResults(List.of(), 0));

        ExtendedModelMap model = new ExtendedModelMap();
        try (var labs = mockConstruction(CommonLabResultData.class, (mock, ctx) ->
                when(mock.populateLabResultsData(any(), anyString(), nullable(String.class),
                        nullable(String.class), nullable(String.class), nullable(String.class),
                        anyString(), eq(true), eq(2), eq(15), eq(false), eq(Boolean.TRUE),
                        nullable(Date.class), nullable(Date.class)))
                        .thenReturn(new ArrayList<>()));
             var hrm = mockConstruction(HRMResultsData.class)) {
            String result = documentInboxController().showContent(
                    null, null, null, null, null, null,
                    "3", "15", "abnormal", null, null,
                    signedInUser("999998"), request, response, model);

            assertThat(result).isEqualTo("oscarMDS/Page");
            assertThat(hrm.constructed()).isEmpty();
            InboxPageViewModel vm = (InboxPageViewModel) model.getAttribute("inboxPageViewModel");
            assertThat(vm).isNotNull();
            assertThat(vm.pageNum()).isEqualTo(2);
            assertThat(vm.pageSize()).isEqualTo(15);
            assertThat(vm.endOfResults()).isTrue();
            assertThat(vm.emptyFirstPage()).isFalse();
        }
    }

    @Test
    void shouldResolveLegacyDocumentUploadEnabledProperty() {
        io.github.carlos_emr.CarlosProperties props = io.github.carlos_emr.CarlosProperties.getInstance();
        String previous = props.getProperty("legacy_document_upload_enabled");
        try {
            props.remove("legacy_document_upload_enabled");
            InboxViewModelAssembler assembler = new InboxViewModelAssembler();
            InboxIndexViewModel unsetVm = assembler.buildIndexViewModel(
                    request, null, "999998", "999998", "N", "all", "", "", "", "", "");
            assertThat(unsetVm.legacyDocumentUploadEnabled()).isFalse();

            props.setProperty("legacy_document_upload_enabled", "false");
            InboxIndexViewModel disabledVm = assembler.buildIndexViewModel(
                    request, null, "999998", "999998", "N", "all", "", "", "", "", "");
            assertThat(disabledVm.legacyDocumentUploadEnabled()).isFalse();

            props.setProperty("legacy_document_upload_enabled", "true");
            InboxIndexViewModel enabledVm = assembler.buildIndexViewModel(
                    request, null, "999998", "999998", "N", "all", "", "", "", "", "");
            assertThat(enabledVm.legacyDocumentUploadEnabled()).isTrue();
        } finally {
            if (previous == null) {
                props.remove("legacy_document_upload_enabled");
            } else {
                props.setProperty("legacy_document_upload_enabled", previous);
            }
        }
    }

    @Test
    void shouldRenderIndexUploaderRouteAndPageQueryParamsCorrectly(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir)
            throws Exception {
        String indexJsp = "/WEB-INF/jsp/oscarMDS/Index.jsp";
        String pageJsp = "/WEB-INF/jsp/oscarMDS/Page.jsp";
        String mutationScripts = "/WEB-INF/jsp/documentManager/documentMutationScripts.jspf";

        InboxViewModelAssembler assembler = new InboxViewModelAssembler(mock(OscarLogDao.class), mock(SystemPreferencesDao.class));

        io.github.carlos_emr.CarlosProperties props = io.github.carlos_emr.CarlosProperties.getInstance();
        String previous = props.getProperty("legacy_document_upload_enabled");
        String previousRegion = props.getProperty("billregion");
        try (io.github.carlos_emr.carlos.test.web.JspRenderServer server =
                     io.github.carlos_emr.carlos.test.web.JspRenderServer.builder(tempDir)
                             .jsp(indexJsp)
                             .jsp(pageJsp)
                             .jsp(mutationScripts)
                             .grantRole("doctor", "x")
                             .start()) {
            props.setProperty("billregion", "BC");
            props.setProperty("legacy_document_upload_enabled", "true");
            InboxIndexViewModel legacyTrueVm = assembler.buildIndexViewModel(
                    request, null, "999998", "999998", "N", "all", "", "", "", "", "");
            String htmlTrue = server.render(indexJsp, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("inboxIndexViewModel", legacyTrueVm);
            }).assertOk().body();
            assertThat(htmlTrue).contains("/documentManager/ViewHtml5AddDocuments");
            assertThat(htmlTrue).doesNotContain("/documentManager/ViewDocumentUploader", "/oscarMDS/ViewCreateLab");

            props.setProperty("billregion", "ON");
            props.setProperty("legacy_document_upload_enabled", "false");
            InboxIndexViewModel legacyFalseVm = assembler.buildIndexViewModel(
                    request, null, "999998", "999998", "N", "all", "", "", "", "", "");
            String htmlFalse = server.render(indexJsp, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("inboxIndexViewModel", legacyFalseVm);
            }).assertOk().body();
            assertThat(htmlFalse).contains("/documentManager/ViewDocumentUploader", "/oscarMDS/ViewCreateLab");
            assertThat(htmlFalse).doesNotContain("/documentManager/ViewHtml5AddDocuments");

            LabResultData docRow = new LabResultData(LabResultData.DOCUMENT);
            docRow.labType = LabResultData.DOCUMENT;
            docRow.setSegmentID("202");
            docRow.patientName = "FAKE-Doc, FAKE-One";
            docRow.isMatchedToPatient = Boolean.TRUE;
            docRow.setAckCount(0);
            docRow.setMultipleAckCount(-1);

            LabResultData hrmRow = new LabResultData(LabResultData.HRM);
            hrmRow.labType = LabResultData.HRM;
            hrmRow.setSegmentID("303");
            hrmRow.patientName = "FAKE-Hrm, FAKE-Two";
            hrmRow.isMatchedToPatient = Boolean.TRUE;
            hrmRow.setAckCount(0);
            hrmRow.setMultipleAckCount(-1);
            hrmRow.getDuplicateLabIds().add(301);
            hrmRow.getDuplicateLabIds().add(302);

            LabResultData refRow = new LabResultData(LabResultData.HL7TEXT);
            refRow.setSegmentID("404");
            refRow.discipline = "REF_I12";
            refRow.patientName = "FAKE-Ref, FAKE-Three";
            refRow.isMatchedToPatient = Boolean.TRUE;
            refRow.setAckCount(0);
            refRow.setMultipleAckCount(-1);

            InboxPageViewModel listVm = assembler.buildPageViewModel(
                    request, List.of(docRow, hrmRow, refRow), 0, 20, "999998", "999998", "N", false, false);
            org.jsoup.nodes.Document listHtml = server.render(pageJsp, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("inboxPageViewModel", listVm);
            }).assertOk().document();

            String docHref = listHtml.selectFirst("tr#labdoc_202 a").attr("href");
            assertThat(docHref)
                    .contains("/documentManager/ViewShowDocument")
                    .contains("inWindow=true")
                    .contains("demoName=FAKE-Doc")
                    .doesNotContain("inPreview=true");

            String hrmHref = listHtml.selectFirst("tr#labdoc_303 a").attr("href");
            assertThat(hrmHref)
                    .contains("/hospitalReportManager/Display")
                    .contains("inWindow=true")
                    .containsIgnoringCase("duplicateLabIds=301%2C302");

            String refHref = listHtml.selectFirst("tr#labdoc_404 a").attr("href");
            assertThat(refHref)
                    .contains("/lab/CA/ALL/ViewLabDisplay")
                    .contains("segmentID=404")
                    .doesNotContainIgnoringCase("requestId");

            String pageSource = java.nio.file.Files.readString(
                    java.nio.file.Path.of("src/main/webapp/WEB-INF/jsp/oscarMDS/Page.jsp"));
            assertThat(pageSource)
                    .contains("duplicateLabIds=\"${row.duplicateLabIdsCsv()}\"")
                    .doesNotContain("/encounter/ViewRequest");
        } finally {
            if (previousRegion == null) {
                props.remove("billregion");
            } else {
                props.setProperty("billregion", previousRegion);
            }
            if (previous == null) {
                props.remove("legacy_document_upload_enabled");
            } else {
                props.setProperty("legacy_document_upload_enabled", previous);
            }
        }
    }
}
