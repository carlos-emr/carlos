/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.mds.viewmodel;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Clean-room unit tests for {@link InboxViewModelAssembler}, {@link InboxIndexViewModel},
 * {@link InboxPageViewModel}, and the scriptlet-free {@code oscarMDS/Index.jsp} / {@code Page.jsp}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("InboxViewModelAssembler and oscarMDS JSP unit tests")
class InboxViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private OscarLogDao oscarLogDao;
    private SystemPreferencesDao systemPreferencesDao;
    private MockHttpServletRequest request;

    private String originalLegacyUpload;
    private String originalBillRegion;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        oscarLogDao = mock(OscarLogDao.class);
        systemPreferencesDao = mock(SystemPreferencesDao.class);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(OscarLogDao.class, oscarLogDao);
        registerMock(SystemPreferencesDao.class, systemPreferencesDao);

        request = new MockHttpServletRequest();
        request.setScheme("https");
        request.setServerName("clinic.example");
        request.setServerPort(8443);
        request.setContextPath("/carlos");
        request.getSession().setAttribute("user", "999998");

        CarlosProperties props = CarlosProperties.getInstance();
        originalLegacyUpload = props.getProperty("legacy_document_upload_enabled");
        originalBillRegion = props.getProperty("billregion");
    }

    @AfterEach
    void tearDown() {
        CarlosProperties props = CarlosProperties.getInstance();
        restoreProp(props, "legacy_document_upload_enabled", originalLegacyUpload);
        restoreProp(props, "billregion", originalBillRegion);
    }

    private static void restoreProp(CarlosProperties props, String key, String value) {
        if (value == null) {
            props.remove(key);
        } else {
            props.setProperty(key, value);
        }
    }

    @Test
    void shouldAssembleIndexViewModelNullSafelyWithoutSecurityChecks_whenLoggedInInfoAbsent() {
        CarlosProperties.getInstance().setProperty("legacy_document_upload_enabled", "true");
        CarlosProperties.getInstance().setProperty("billregion", "ON");
        request.setParameter("selectedCategory", "not-an-int");
        request.setParameter("lname", "O'Brien & Co 50%");
        request.setAttribute("inboxDocumentsIncomplete", Boolean.TRUE);

        InboxViewModelAssembler assembler = new InboxViewModelAssembler();
        InboxIndexViewModel vm = assembler.assembleIndexViewModel(
                request, "999998", "999998", "N", "all", "", "O'Brien & Co 50%", "", "", "");

        assertThat(vm.getSelectedCategory()).isEqualTo(1);
        assertThat(vm.getAbnormalStatusCode()).isEqualTo("L");
        assertThat(vm.getIsListViewParam()).isNull();
        assertThat(vm.isInboxDocumentsIncomplete()).isTrue();
        assertThat(vm.isLegacyDocumentUploadEnabled()).isTrue();
        assertThat(vm.isBritishColumbiaBillingRegion()).isFalse();
        assertThat(vm.getBaseHref()).isEqualTo("https://clinic.example:8443/carlos/");
        assertThat(vm.getLnameParam()).isEqualTo("O'Brien & Co 50%");
        assertThat(vm.getFnameParam()).isNull();
        assertThat(vm.getDemographicNo()).isNull();
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldForceSelectedCategoryAndAbnormalStatusCode_whenNormalOrAbnormalFilterActive() {
        CarlosProperties.getInstance().setProperty("billregion", "BC");
        request.setParameter("selectedCategory", "2");
        request.setParameter("isListView", "false");

        InboxViewModelAssembler assembler = new InboxViewModelAssembler();
        InboxIndexViewModel normalVm = assembler.assembleIndexViewModel(
                request, "999998", "-1", "N", "normalOnly", "", "", "", "", "");
        assertThat(normalVm.getSelectedCategory()).isEqualTo(4);
        assertThat(normalVm.getAbnormalStatusCode()).isEqualTo("N");
        assertThat(normalVm.getIsListViewParam()).isFalse();
        assertThat(normalVm.isBritishColumbiaBillingRegion()).isTrue();

        InboxIndexViewModel abnormalVm = assembler.assembleIndexViewModel(
                request, "999998", "-1", "N", "abnormalOnly", "", "", "", "", "");
        assertThat(abnormalVm.getSelectedCategory()).isEqualTo(5);
        assertThat(abnormalVm.getAbnormalStatusCode()).isEqualTo("A");
    }

    @Test
    void shouldSuppressNoMoreItems_whenEmptyPageWasFilteredByLockout() {
        request.setParameter("isListView", "true");
        request.setAttribute("inboxPageFiltered", Boolean.TRUE);
        request.setAttribute("inboxDocumentsIncomplete", Boolean.FALSE);

        InboxViewModelAssembler assembler = new InboxViewModelAssembler(oscarLogDao, systemPreferencesDao);
        InboxPageViewModel vm = assembler.assemblePageViewModel(
                request, List.of(), 0, 20, "999998", "999998", "N");

        assertThat(vm.isPageFiltered()).isTrue();
        assertThat(vm.isShowNoMoreItems()).isFalse();
        assertThat(vm.getDateSearchType()).isEqualTo("serviceObservation");
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldEmitNoMoreItemsAndPreserveFirstPageFlag_whenTrulyEmptyOrLastPage() {
        request.setParameter("isListView", "true");
        SystemPreferences pref = new SystemPreferences();
        pref.setValue("receivedCreated");
        when(systemPreferencesDao.findPreferenceByName(
                SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType))
                .thenReturn(pref);

        InboxViewModelAssembler assembler = new InboxViewModelAssembler(oscarLogDao, systemPreferencesDao);
        InboxPageViewModel emptyPage1 = assembler.assemblePageViewModel(
                request, List.of(), 1, 20, "999998", "999998", "N");
        assertThat(emptyPage1.isShowNoMoreItems()).isTrue();
        assertThat(emptyPage1.isNoMoreItemsFirstPage()).isTrue();
        assertThat(emptyPage1.getDateSearchType()).isEqualTo("receivedCreated");

        request.setAttribute("pageCount", 3);
        LabResultData doc = new LabResultData(LabResultData.DOCUMENT);
        doc.setSegmentID("10");
        doc.isMatchedToPatient = true;
        doc.setAckCount(1);
        doc.setMultipleAckCount(-1);
        InboxPageViewModel finalPage = assembler.assemblePageViewModel(
                request, List.of(doc), 2, 20, "999998", "999998", "N");
        assertThat(finalPage.isShowNoMoreItems()).isTrue();
        assertThat(finalPage.isNoMoreItemsFirstPage()).isFalse();
    }

    @Test
    void shouldPrecomputeRowKindDisciplineNormalizationUnreadMarkerAndDuplicateIds_whenRowsAssembled() {
        request.setParameter("isListView", "true");

        LabResultData docRow = new LabResultData(LabResultData.DOCUMENT);
        docRow.setSegmentID("101");
        docRow.labType = LabResultData.DOCUMENT;
        docRow.patientName = "Doe, Jane";
        docRow.dateTime = "2026-12-01";
        docRow.lastUpdateDate = "2026-12-02";
        docRow.discipline = "null";
        docRow.isMatchedToPatient = false;
        docRow.setAckCount(0);
        docRow.setMultipleAckCount(-1);

        LabResultData refRow = new LabResultData(LabResultData.HL7TEXT);
        refRow.setSegmentID("202");
        refRow.patientName = "Smith, Bob";
        refRow.discipline = "REF_I12";
        refRow.abn = true;
        refRow.isMatchedToPatient = true;
        refRow.setAckCount(1);
        refRow.setMultipleAckCount(3);

        LabResultData hrmRow = new LabResultData(LabResultData.HRM);
        hrmRow.setSegmentID("303");
        hrmRow.patientName = "O'Neill, Pat";
        hrmRow.isMatchedToPatient = true;
        hrmRow.getDuplicateLabIds().add(301);
        hrmRow.getDuplicateLabIds().add(302);
        hrmRow.setAckCount(2);
        hrmRow.setMultipleAckCount(-1);

        when(oscarLogDao.hasRead("999998", "document", "101")).thenReturn(false);
        when(oscarLogDao.hasRead("999998", "lab", "202")).thenReturn(true);
        when(oscarLogDao.hasRead("999998", "hrm", "303")).thenReturn(false);

        InboxViewModelAssembler assembler = new InboxViewModelAssembler(oscarLogDao, systemPreferencesDao);
        InboxPageViewModel vm = assembler.assemblePageViewModel(
                request, List.of(docRow, refRow, hrmRow), 0, 20, "999998", "999998", "N");

        assertThat(vm.getRows()).hasSize(3);

        InboxPageRowViewModel r0 = vm.getRows().get(0);
        assertThat(r0.getItemKind()).isEqualTo(InboxItemKind.DOCUMENT);
        assertThat(r0.getDisciplineDisplay()).isEmpty();
        assertThat(r0.getDateDisplay()).isEqualTo("2026-12-01 / 2026-12-02");
        assertThat(r0.getRowBgColor()).isEqualTo("#FFCC00");
        assertThat(r0.getRowName()).isEqualTo("scannedDoc");
        assertThat(r0.getRowCssClass()).isEqualTo("NormalRes UnassignedRes");
        assertThat(r0.getUnreadMarker()).isEqualTo("*");

        InboxPageRowViewModel r1 = vm.getRows().get(1);
        assertThat(r1.getItemKind()).isEqualTo(InboxItemKind.HL7_REF_I12);
        assertThat(r1.getRowBgColor()).isEqualTo("#ccccff");
        assertThat(r1.getRowName()).isEqualTo("HL7lab");
        assertThat(r1.getRowCssClass()).isEqualTo("AbnormalRes AssignedRes");
        assertThat(r1.getUnreadMarker()).isEmpty();
        assertThat(r1.getMultipleAckCount()).isEqualTo(3);

        InboxPageRowViewModel r2 = vm.getRows().get(2);
        assertThat(r2.getItemKind()).isEqualTo(InboxItemKind.HRM);
        assertThat(r2.getRowBgColor()).isEqualTo("#e0e0ff");
        assertThat(r2.getDuplicateLabIdsCsv()).isEqualTo("301,302");
        assertThat(r2.getUnreadMarker()).isEqualTo("*");
    }

    @Test
    void shouldHaveZeroRawScriptletsAndRequiredContracts_inIndexAndPageJsps() throws Exception {
        String indexJsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/oscarMDS/Index.jsp"));
        String pageJsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/oscarMDS/Page.jsp"));

        for (String jsp : List.of(indexJsp, pageJsp)) {
            assertThat(jsp).doesNotContain("<%=");
            assertThat(jsp).doesNotContain("<% ");
            assertThat(jsp).doesNotContain("<%!");
            assertThat(jsp).doesNotContain("${param.");
        }

        assertThat(indexJsp).contains("id=\"inbox_wrapper\"");
        assertThat(indexJsp).contains("id=\"readerViewTable\"");
        assertThat(indexJsp).contains("id=\"categoryList\"");
        assertThat(indexJsp).contains("id=\"categoryHash\"");
        assertThat(indexJsp).contains("id=\"docViews\"");
        assertThat(indexJsp).contains("function inboxParam(");
        assertThat(indexJsp).contains("encodeURIComponent");
        assertThat(indexJsp).contains("function getQuery()");
        assertThat(indexJsp).contains("window.changePage");
        assertThat(indexJsp).contains("window.removeReport");
        assertThat(indexJsp).contains("function showAllInbox()");
        assertThat(indexJsp).contains("documentMutationScripts.jspf");

        assertThat(pageJsp).contains("id=\"summaryView\"");
        assertThat(pageJsp).contains("id=\"summaryBody\"");
        assertThat(pageJsp).contains("id=\"topFBtn\"");
        assertThat(pageJsp).contains("id=\"topFileBtn\"");
        assertThat(pageJsp).contains("dateOfTest");
        assertThat(pageJsp).contains("data-carlos-cml-count-warning=\"unavailable\"");
        assertThat(pageJsp).contains("flaggedLab_");
        assertThat(pageJsp).contains("/hospitalReportManager/Display");
    }
}
