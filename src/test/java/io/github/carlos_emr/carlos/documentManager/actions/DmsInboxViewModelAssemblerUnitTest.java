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
package io.github.carlos_emr.carlos.documentManager.actions;

import java.lang.reflect.Constructor;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Clean-room unit tests for {@link DmsInboxViewModelAssembler}, {@link InboxIndexViewModel},
 * and {@link InboxPageViewModel}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("DmsInboxViewModelAssembler unit tests")
class DmsInboxViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldExposeNoArgConstructorWithoutRequiredAutowiredOnTwoArgCtor_whenInspected() throws Exception {
        Constructor<DmsInboxViewModelAssembler> noArg = DmsInboxViewModelAssembler.class.getConstructor();
        assertThat(noArg).isNotNull();

        Constructor<DmsInboxViewModelAssembler> twoArg = DmsInboxViewModelAssembler.class
                .getConstructor(OscarLogDao.class, SystemPreferencesDao.class);
        assertThat(twoArg.getAnnotation(Autowired.class)).isNull();
    }

    @Test
    void shouldGuardLazyCountsAndPreserveDocumentOnlyUnmatched_whenAssemblingIndexViewModel() {
        CategoryData categoryData = mock(CategoryData.class);
        when(categoryData.getCategoryHash()).thenReturn(12345L);
        when(categoryData.getTotalNumDocs()).thenReturn(10);
        when(categoryData.getTotalDocs()).thenReturn(6);
        when(categoryData.getTotalLabs()).thenReturn(4);
        when(categoryData.getUnmatchedDocs()).thenReturn(2);
        when(categoryData.getUnmatchedLabs()).thenReturn(1);
        when(categoryData.getUnmatchedHRMCount()).thenReturn(3);
        when(categoryData.getNormalCount()).thenThrow(new IllegalStateException("lazy query unavailable"));
        when(categoryData.getAbnormalCount()).thenThrow(new IllegalStateException("lazy query unavailable"));
        PatientInfo patient = new PatientInfo(77, "FAKE-Alice", "FAKE-Smith");
        patient.setDocCount(2);
        patient.setLabCount(1);
        when(categoryData.getPatientList()).thenReturn(List.of(patient));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setScheme("https");
        req.setServerName("clinic.example");
        req.setServerPort(8443);
        req.setContextPath("/carlos");
        req.setParameter("selectedCategory", "not-a-number");
        req.setParameter("lname", "Smith");

        DmsInboxViewModelAssembler assembler = new DmsInboxViewModelAssembler(null, null);
        InboxIndexViewModel vm = assembler.assembleIndexViewModel(
                req, categoryData, "999998", "999998", "N", "abnormalOnly",
                "", "Smith", "", "2026-01-01", "2026-01-31", true);

        assertThat(vm.selectedCategory()).isEqualTo(5);
        assertThat(vm.abnormalStatusCode()).isEqualTo("A");
        assertThat(vm.isListViewParam()).isNull();
        assertThat(vm.inboxDocumentsIncomplete()).isTrue();
        assertThat(vm.normalCount()).isNull();
        assertThat(vm.abnormalCount()).isNull();
        assertThat(vm.unmatchedDocs()).isEqualTo(2);
        assertThat(vm.unmatchedHrmCount()).isEqualTo(3);
        assertThat(vm.totalUnmatched()).isEqualTo(6);
        assertThat(vm.baseHref()).isEqualTo("https://clinic.example:8443/carlos/");
        assertThat(vm.lnameParam()).isEqualTo("Smith");
        assertThat(vm.fnameParam()).isNull();
        assertThat(vm.patients()).hasSize(1);
        assertThat(vm.patients().get(0).displayName()).isEqualTo("FAKE-Smith, FAKE-Alice");
    }

    @Test
    void shouldSuppressNoMoreItems_whenPageFilteredIsTrueOnEmptyPage() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("isListView", "true");
        DmsInboxViewModelAssembler assembler = new DmsInboxViewModelAssembler(null, null);

        InboxPageViewModel filtered = assembler.assemblePageViewModel(
                req, List.of(), 0, 20, "999998", "999998", "N", true, true, null);
        assertThat(filtered.showNoMoreItems()).isFalse();
        assertThat(filtered.pageFiltered()).isTrue();
        assertThat(filtered.inboxDocumentsIncomplete()).isTrue();
        assertThat(filtered.dateSearchType()).isEqualTo("serviceObservation");

        InboxPageViewModel emptyFirst = assembler.assemblePageViewModel(
                req, List.of(), 0, 20, "999998", "999998", "N", false, false, null);
        assertThat(emptyFirst.showNoMoreItems()).isTrue();
        assertThat(emptyFirst.noMoreItemsFirstPage()).isTrue();

        InboxPageViewModel emptyLater = assembler.assemblePageViewModel(
                req, List.of(), 2, 20, "999998", "999998", "N", false, false, null);
        assertThat(emptyLater.showNoMoreItems()).isTrue();
        assertThat(emptyLater.noMoreItemsFirstPage()).isFalse();
    }

    @Test
    void shouldClassifyRowKindsNormalizeDisciplineAndComputeUnreadMarker_whenPopulatingPageRows() {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        SystemPreferencesDao prefDao = mock(SystemPreferencesDao.class);
        SystemPreferences pref = new SystemPreferences();
        pref.setValue("receivedCreated");
        when(prefDao.findPreferenceByName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType))
                .thenReturn(pref);
        when(oscarLogDao.hasRead("999998", "document", "10")).thenReturn(false);
        when(oscarLogDao.hasRead("999998", "lab", "20")).thenReturn(true);
        when(oscarLogDao.hasRead("999998", "hrm", "30")).thenReturn(false);

        LabResultData doc = new LabResultData(LabResultData.DOCUMENT);
        doc.labType = LabResultData.DOCUMENT;
        doc.setSegmentID("10");
        doc.patientName = "FAKE-Doe, Jane";
        doc.discipline = "null";
        doc.dateTime = "2026-05-01";
        doc.setLastUpdateDate("2026-05-02");
        doc.setAcknowledgedStatus("A");
        doc.isMatchedToPatient = Boolean.TRUE;
        doc.setAckCount(1);
        doc.setMultipleAckCount(-1);

        LabResultData refLab = new LabResultData(LabResultData.HL7TEXT);
        refLab.setSegmentID("20");
        refLab.patientName = "FAKE-Roe, John";
        refLab.discipline = "REF_I12";
        refLab.dateTime = "2026-05-03 10:00:00";
        refLab.setAcknowledgedStatus("N");
        refLab.isMatchedToPatient = Boolean.FALSE;
        refLab.abn = true;
        refLab.setAckCount(0);
        refLab.setMultipleAckCount(2);

        LabResultData hrm = new LabResultData(LabResultData.HRM);
        hrm.setSegmentID("30");
        hrm.patientName = "FAKE-Poe, Sam";
        hrm.discipline = "Discharge Summary";
        hrm.dateTime = "2026-05-04";
        hrm.setAcknowledgedStatus("N");
        hrm.isMatchedToPatient = Boolean.TRUE;
        hrm.getDuplicateLabIds().addAll(List.of(31, 32));
        hrm.setAckCount(0);
        hrm.setMultipleAckCount(-1);

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("isListView", "true");
        DmsInboxViewModelAssembler assembler = new DmsInboxViewModelAssembler(oscarLogDao, prefDao);

        InboxPageViewModel vm = assembler.assemblePageViewModel(
                req, List.of(doc, refLab, hrm), 0, 20, "999998", "999998", "N", false, false, null);

        assertThat(vm.dateSearchType()).isEqualTo("receivedCreated");
        assertThat(vm.totalRowCount()).isEqualTo(3);

        InboxPageRowViewModel docRow = vm.rows().get(0);
        assertThat(docRow.itemKind()).isEqualTo(InboxItemKind.DOCUMENT);
        assertThat(docRow.disciplineDisplay()).isEmpty();
        assertThat(docRow.dateDisplay()).isEqualTo("2026-05-01 / 2026-05-02");
        assertThat(docRow.acknowledgedStatus()).isEqualTo("A");
        assertThat(docRow.unreadMarker()).isEqualTo("*");
        assertThat(docRow.rowName()).isEqualTo("scannedDoc");
        assertThat(docRow.rowBgColor()).isEqualTo("#e0e0ff");

        InboxPageRowViewModel refRow = vm.rows().get(1);
        assertThat(refRow.itemKind()).isEqualTo(InboxItemKind.HL7_REF_I12);
        assertThat(refRow.disciplineDisplay()).isEqualTo("REFERRAL");
        assertThat(refRow.unreadMarker()).isEmpty();
        assertThat(refRow.rowBgColor()).isEqualTo("#FFCC00");
        assertThat(refRow.rowCssClass()).isEqualTo("AbnormalRes UnassignedRes");
        assertThat(refRow.multipleAckCount()).isEqualTo(2);

        InboxPageRowViewModel hrmRow = vm.rows().get(2);
        assertThat(hrmRow.itemKind()).isEqualTo(InboxItemKind.HRM);
        assertThat(hrmRow.duplicateLabIdsCsv()).isEqualTo("31,32");
        assertThat(hrmRow.unreadMarker()).isEqualTo("*");
    }
}
