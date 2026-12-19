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
package io.github.carlos_emr.carlos.documentManager.inbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxPageRowViewModel.ItemKind;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.lang.reflect.Constructor;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Clean-room unit and JSP render tests for {@link InboxViewModelAssembler},
 * {@link InboxIndexViewModel}, {@link InboxPageViewModel}, and {@code Page.jsp}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("Inbox ViewModel assembly and Page.jsp list rendering")
class DmsInboxManageViewModelCleanRoomUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldExposePublicNoArgConstructorWithoutAutowiredMultiArgCtor() {
        Constructor<?>[] ctors = InboxViewModelAssembler.class.getDeclaredConstructors();
        assertThat(Arrays.stream(ctors).anyMatch(c -> c.getParameterCount() == 0)).isTrue();
        assertThat(Arrays.stream(ctors))
                .filteredOn(c -> c.getParameterCount() > 0)
                .noneMatch(c -> c.isAnnotationPresent(Autowired.class));
    }

    @Test
    void shouldRemainNullSafeAndSkipSecurityChecks_whenOptionalDaosAndLoggedInInfoAreAbsent() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, security);
        // Deliberately do NOT register OscarLogDao or SystemPreferencesDao.

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setContextPath("/carlos");
        req.setParameter("selectedCategory", "not-a-number");

        CategoryData failingLazy = mock(CategoryData.class);
        when(failingLazy.getTotalNumDocs()).thenReturn(9);
        when(failingLazy.getTotalDocs()).thenReturn(5);
        when(failingLazy.getTotalLabs()).thenReturn(4);
        when(failingLazy.getUnmatchedDocs()).thenReturn(2);
        when(failingLazy.getUnmatchedLabs()).thenReturn(1);
        when(failingLazy.getUnmatchedHRMCount()).thenReturn(1);
        when(failingLazy.getNormalCount()).thenThrow(new IllegalStateException("lazy failure"));
        when(failingLazy.getAbnormalCount()).thenThrow(new IllegalStateException("lazy failure"));
        when(failingLazy.getCategoryHash()).thenReturn(12345L);
        when(failingLazy.getPatientList()).thenReturn(List.of(new PatientInfo(10, "FAKE-Ada", "FAKE-Adams")));

        InboxViewModelAssembler assembler = new InboxViewModelAssembler();
        InboxIndexViewModel indexVm = assembler.assembleIndexViewModel(
                req, "999998", "999998", "N", "all", "", "", "", "", "", failingLazy);

        assertThat(indexVm.selectedCategory()).isEqualTo(1);
        assertThat(indexVm.normalCount()).isZero();
        assertThat(indexVm.abnormalCount()).isZero();
        assertThat(indexVm.unmatchedDocs()).isEqualTo(2);
        assertThat(indexVm.unmatchedTotal()).isEqualTo(4);
        assertThat(indexVm.isListViewParam()).isNull();

        InboxPageViewModel pageVm = assembler.assemblePageViewModel(
                req, null, 0, 20, "999998", "999998", "N", false, false, List.of());

        assertThat(pageVm.inboxDateSearchType()).isEqualTo("serviceObservation");
        assertThat(pageVm.showNoMoreItems()).isTrue();
        assertThat(pageVm.noMoreItemsFirstPage()).isTrue();
        verifyNoInteractions(security);
    }

    @Test
    void shouldForceSelectedCategoryForNormalAndAbnormalFilters() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("selectedCategory", "2");
        req.setParameter("isListView", "false");
        InboxViewModelAssembler assembler = new InboxViewModelAssembler();

        InboxIndexViewModel normalVm = assembler.assembleIndexViewModel(
                req, "999998", "999998", "N", "normalOnly", "", "", "", "", "", null);
        InboxIndexViewModel abnormalVm = assembler.assembleIndexViewModel(
                req, "999998", "999998", "N", "abnormalOnly", "", "", "", "", "", null);

        assertThat(normalVm.selectedCategory()).isEqualTo(4);
        assertThat(normalVm.isListViewParam()).isFalse();
        assertThat(abnormalVm.selectedCategory()).isEqualTo(5);
    }

    @Test
    void shouldRenderListTableWithLocalizedAckHeaderZeroBgcolorAndCssSpinner(@TempDir Path tempDir)
            throws Exception {
        OscarLogDao oscarLogDao = mock(OscarLogDao.class);
        SystemPreferencesDao prefsDao = mock(SystemPreferencesDao.class);
        registerMock(OscarLogDao.class, oscarLogDao);
        registerMock(SystemPreferencesDao.class, prefsDao);
        when(oscarLogDao.hasRead("999998", "document", "101")).thenReturn(false);
        when(oscarLogDao.hasRead("999998", "lab", "202")).thenReturn(true);

        SystemPreferences datePref = new SystemPreferences();
        datePref.setValue("receivedCreated");
        when(prefsDao.findPreferenceByName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType))
                .thenReturn(datePref);

        LabResultData docRow = new LabResultData(LabResultData.DOCUMENT);
        docRow.setSegmentID("101");
        docRow.labType = LabResultData.DOCUMENT;
        docRow.patientName = "FAKE-Doc, FAKE-Pat";
        docRow.sex = "F";
        docRow.dateTime = "2026-06-01";
        docRow.lastUpdateDate = "2026-06-02";
        docRow.discipline = "null";
        docRow.acknowledgedStatus = "A";
        docRow.isMatchedToPatient = Boolean.TRUE;
        docRow.setAckCount(1);
        docRow.setMultipleAckCount(-1);

        LabResultData labRow = new LabResultData(LabResultData.HL7TEXT);
        labRow.setSegmentID("202");
        labRow.patientName = "FAKE-Lab, FAKE-Pat";
        labRow.sex = "M";
        labRow.abn = true;
        labRow.dateTime = "2026-06-03 14:30:00";
        labRow.discipline = "CHEM";
        labRow.acknowledgedStatus = "N";
        labRow.isMatchedToPatient = Boolean.FALSE;
        labRow.setAckCount(2);
        labRow.setMultipleAckCount(3);

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("isListView", "true");

        InboxViewModelAssembler assembler = new InboxViewModelAssembler(oscarLogDao, prefsDao);
        InboxPageViewModel pageVm = assembler.assemblePageViewModel(
                req, null, 0, 20, "999998", "999998", "N", false, false, List.of(docRow, labRow));

        assertThat(pageVm.rows()).hasSize(2);
        assertThat(pageVm.rows().get(0).itemKind()).isEqualTo(ItemKind.DOCUMENT);
        assertThat(pageVm.rows().get(0).disciplineDisplay()).isEmpty();
        assertThat(pageVm.rows().get(0).unreadMarker()).isEqualTo("*");
        assertThat(pageVm.rows().get(0).dateDisplay()).isEqualTo("2026-06-01 / 2026-06-02");
        assertThat(pageVm.rows().get(1).itemKind()).isEqualTo(ItemKind.HL7_TEXT);
        assertThat(pageVm.rows().get(1).unreadMarker()).isEmpty();

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp("/WEB-INF/jsp/oscarMDS/Page.jsp")
                .grantRole("doctor", "x")
                .start()) {
            Document html = server.request("/WEB-INF/jsp/oscarMDS/Page.jsp")
                    .parameter("isListView", "true")
                    .render(tomcatReq -> {
                        tomcatReq.getSession().setAttribute("userrole", "doctor");
                        tomcatReq.getSession().setAttribute("user", "999998");
                        tomcatReq.setAttribute("inboxPageViewModel", pageVm);
                    }).assertOk().document();

            assertThat(html.select("#summaryView thead th")).hasSize(10);
            assertThat(html.select("#summaryView thead th").get(5).text()).contains("Date Received");
            assertThat(html.select("#summaryView thead th").get(9).text()).contains("Ack #");
            assertThat(html.select("[bgcolor]")).isEmpty();
            assertThat(html.html()).doesNotContain("DMSLoader.gif").doesNotContain("loader.gif");
            assertThat(html.select("#loader .spinner-border")).hasSize(1);
            assertThat(html.select("input#totalNumberRow")).hasSize(1);

            Element renderedDoc = html.selectFirst("tr#labdoc_101");
            assertThat(renderedDoc).isNotNull();
            assertThat(renderedDoc.attr("data-lab-type")).isEqualTo("DOC");
            assertThat(renderedDoc.attr("data-segment-id")).isEqualTo("101");
            assertThat(renderedDoc.attr("name")).isEqualTo("scannedDoc");
            assertThat(renderedDoc.selectFirst("a").text()).startsWith("*");

            Element renderedLab = html.selectFirst("tr#labdoc_202");
            assertThat(renderedLab).isNotNull();
            assertThat(renderedLab.attr("data-lab-type")).isEqualTo("HL7");
            assertThat(renderedLab.hasClass("AbnormalRes")).isTrue();
            assertThat(renderedLab.hasClass("UnassignedRes")).isTrue();
            assertThat(renderedLab.select("td").get(9).text()).contains("2 (3)");
        }
    }
}
