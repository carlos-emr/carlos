/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 * <p>
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.encounter.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * The chart's Hospital Reports section and the patient's report list open a report with the ids of
 * its earlier versions, so the viewer can list the report's history.
 *
 * <p>Both lists already collapse a report's versions into one row ({@link HRMUtil} gives the row the
 * earlier ids as {@code duplicateLabIds}), but neither link passed them on, so a report opened from
 * the chart showed no earlier versions; OSCAR 19 passed them from both, and the Inbox still does.
 * All rows are synthetic.
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("Hospital Reports chart section")
class EctDisplayHRM2ActionUnitTest {

    private static final Path REPORT_LIST =
            Path.of("src/main/webapp/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp");

    @Test
    @DisplayName("should open a report with the ids of its earlier versions, and only well-formed ones")
    void shouldPassEarlierVersionIds_toReportViewer() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        OscarLogDao readLog = mock(OscarLogDao.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(security.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute("user", "999998");
        request.setContextPath("/carlos");
        EctSessionBean chart = new EctSessionBean();
        chart.providerNo = "999998";
        chart.demographicNo = "1";

        ArrayList<HashMap<String, ? extends Object>> reports = new ArrayList<>();
        reports.add(report(31, "FAKE-REPORT-REVISED", "2026-01-01", "12,15"));
        reports.add(report(32, "FAKE-REPORT-SINGLE", "2026-01-02", ""));
        reports.add(report(33, "FAKE-REPORT-ODD", "2026-01-03", "12,x"));
        reports.add(report(34, "FAKE-REPORT-UNLISTED", "2026-01-04", null));

        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class);
             MockedStatic<io.github.carlos_emr.carlos.utility.SpringUtils> springUtils =
                     mockStatic(io.github.carlos_emr.carlos.utility.SpringUtils.class);
             MockedStatic<HRMUtil> hrm = mockStatic(HRMUtil.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            springUtils.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(SecurityInfoManager.class))
                    .thenReturn(security);
            springUtils.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(OscarLogDao.class))
                    .thenReturn(readLog);
            hrm.when(() -> HRMUtil.listHRMDocumentsWithUnreadable(loggedInInfo, "report_date", false, "1")).thenReturn(reports);
            EctDisplayHRM2Action action = spy(new EctDisplayHRM2Action());
            // The module was authorized before the session expired.
            doReturn(loggedInInfo).when(action).getLoggedInInfo(request);
            doReturn("Hospital Reports").when(action).getText(anyString());
            NavBarDisplayDAO section = new NavBarDisplayDAO();

            assertThat(action.getInfo(chart, request, section)).isTrue();

            Map<String, String> urls = new LinkedHashMap<>();
            for (int i = 0; i < section.numItems(); i++) {
                urls.put(section.getItem(i).getTitle(), section.getItem(i).getURL());
            }
            assertThat(urls).hasSize(4);
            assertThat(urls.get("FAKE-REPORT-REVISED"))
                    .contains("/hospitalReportManager/Display?id=31&segmentID=31&demographicNo=1&duplicateLabIds=12,15");
            assertThat(urls.get("FAKE-REPORT-SINGLE")).contains("&demographicNo=1").doesNotContain("duplicateLabIds");
            assertThat(urls.get("FAKE-REPORT-ODD")).contains("&demographicNo=1").doesNotContain("duplicateLabIds");
            assertThat(urls.get("FAKE-REPORT-UNLISTED")).contains("&demographicNo=1").doesNotContain("duplicateLabIds");
        }
    }

    @Test
    @DisplayName("should give the page a heading link that it can write as one popup call")
    void shouldOpenThePatientsReportList_fromTheHeading() {
        NavBarDisplayDAO section = section(List.of());

        // LeftNavBarDisplay.jsp encodes a ready-made statement as if it were text inside a string,
        // which no browser can run; only the structured popup makes a heading that opens.
        assertThat(section.getLeftURL()).isEmpty();
        assertThat(section.getLeftPopup()).isNotNull();
        assertThat(section.getLeftPopup().url()).isEqualTo("/carlos/hospitalReportManager/ViewDocList?demographic_no=1");
        assertThat(section.getLeftPopup().windowName()).endsWith("1");
    }

    @Test
    @DisplayName("should mark a report that the reader has not opened with the star that unread labs carry")
    void shouldMarkUnreadReports_withATextStar() {
        String longName = "FAKE report with a name that is longer than one chart row";
        NavBarDisplayDAO section = section(List.of(
                report(41, "FAKE unread", "2026-01-04", ""),
                report(42, "FAKE read", "2026-01-03", ""),
                report(43, longName, "2026-01-02", "")), "42");

        List<String> titles = new ArrayList<>();
        for (int i = 0; i < section.numItems(); i++) {
            titles.add(section.getItem(i).getTitle());
        }
        assertThat(titles).containsExactly("*FAKE unread*", "FAKE read", "*" + longName.substring(0, 45) + "...*");
        assertThat(section.getItem(0).getLinkTitle()).isEqualTo("FAKE unread");
    }

    @Test
    @DisplayName("should offer every report in the quick-open box under a name with its date")
    void shouldOfferEveryReportInQuickOpen_underItsOwnDatedName() {
        NavBarDisplayDAO section = section(List.of(
                report(56, "Medical Records Report", "2026-11-08 09:30:00", ""),
                report(55, "Medical Records Report", "2026-11-07 09:30:00", ""),
                report(54, "Discharge Summary", "2026-11-06 16:00:00", ""),
                report(53, "Discharge Instructions", "2026-11-06 08:00:00", ""),
                report(52, "FAKE short", "", "")));

        // The page keeps one action per name and the last one wins, so a repeated name loses a report.
        Map<String, String> quickOpen = new LinkedHashMap<>();
        section.getAutoCompleteItems().forEach(entry -> quickOpen.put(entry.key(), entry.jsExpression()));
        assertThat(quickOpen.keySet()).containsExactly(
                "Medical R...(2026-11-08)", "Medical R...(2026-11-07)",
                "Discharge...(2026-11-06) #54", "Discharge...(2026-11-06) #53", "FAKE short");
        assertThat(quickOpen.get("Medical R...(2026-11-08)")).contains("Display?id=56&");
        assertThat(quickOpen.get("Medical R...(2026-11-07)")).contains("Display?id=55&");
        assertThat(quickOpen.get("Discharge...(2026-11-06) #54")).contains("Display?id=54&");
        assertThat(quickOpen.get("Discharge...(2026-11-06) #53")).contains("Display?id=53&");
        assertThat(quickOpen.get("FAKE short")).contains("Display?id=52&");
    }

    @Test
    @DisplayName("should open a report from the patient's report list with the ids of its earlier versions")
    void shouldCarryEarlierVersionIds_inReportListLink() throws IOException {
        String jsp = Files.readString(REPORT_LIST, StandardCharsets.UTF_8);

        assertThat(jsp).contains("&duplicateLabIds=${carlos:forUriComponent(doc.duplicateLabIds)}");
    }

    @Test
    @DisplayName("should pass on only a comma-separated list of numeric ids, however long")
    void shouldPassOnlyNumericIdLists_toTheViewerLink() {
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("12,15")).isEqualTo("&duplicateLabIds=12,15");
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("7")).isEqualTo("&duplicateLabIds=7");
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter(null)).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter(12)).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("")).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("12,")).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter(",12")).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("12,,15")).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("12,15&x=1")).isEmpty();
        // A very long list is matched without backtracking (no stack overflow), and a bad tail still fails.
        String longList = String.join(",", java.util.Collections.nCopies(50_000, "123456"));
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter(longList)).isEqualTo("&duplicateLabIds=" + longList);
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter(longList + ",x")).isEmpty();
    }

    @Test
    @DisplayName("should batch only displayed report ids and refresh read status for each provider")
    void shouldBatchReadStatus_forEachRender() {
        List<HashMap<String, Object>> reports = new ArrayList<>();
        for (int id = 1; id <= 18; id++) {
            reports.add(report(id, "FAKE " + id, java.time.LocalDate.of(2026, 1, id).toString(), "91,92"));
        }
        Set<String> ids = reports.stream().map(row -> row.get("id").toString()).collect(Collectors.toSet());
        OscarLogDao log = mock(OscarLogDao.class);
        when(log.findReadContentIds("999998", "hrm", ids)).thenReturn(Set.of("17")).thenReturn(Set.of("17", "18"));
        when(log.findReadContentIds("099999", "hrm", ids)).thenReturn(Set.of("18"));

        NavBarDisplayDAO first = render(reports, "999998", log);
        assertThat(first.numItems()).isEqualTo(18);
        assertThat(first.getItem(0).getTitle()).isEqualTo("*FAKE 18*");
        assertThat(first.getItem(0).getBgColour()).isEqualTo("#FF6600");
        assertThat(first.getItem(0).getURL()).contains("Display?id=18&segmentID=18&demographicNo=1&duplicateLabIds=91,92");
        assertThat(first.getItem(1).getTitle()).isEqualTo("FAKE 17");
        assertThat(first.getAutoCompleteItems().get(16).bgColour()).isEqualTo("#FFFFFF");
        assertThat(first.getAutoCompleteItems().get(17).bgColour()).isEqualTo("#FF6600");
        verify(log).findReadContentIds("999998", "hrm", ids);
        verifyNoMoreInteractions(log);

        NavBarDisplayDAO second = render(reports, "099999", log);
        assertThat(second.getItem(0).getTitle()).isEqualTo("FAKE 18");
        assertThat(second.getItem(1).getTitle()).isEqualTo("*FAKE 17*");
        assertThat(render(reports, "999998", log).getItem(0).getTitle()).isEqualTo("FAKE 18");
        verify(log).findReadContentIds("099999", "hrm", ids);
        verify(log, times(2)).findReadContentIds("999998", "hrm", ids);
        verifyNoMoreInteractions(log);
    }

    @Test
    @DisplayName("should skip invalid rows and deduplicate the lookup without collapsing displayed rows")
    void shouldQueryDistinctValidIds_forMixedRows() {
        OscarLogDao log = mock(OscarLogDao.class);
        List<HashMap<String, Object>> reports = new ArrayList<>();
        reports.add(null);
        reports.add(new HashMap<>());
        reports.add(report(0, "FAKE zero", "", null));
        reports.add(report(-1, "FAKE invalid", "", null));
        assertThat(render(reports, "999998", log).numItems()).isZero();
        assertThat(render(List.of(), "999998", log).numItems()).isZero();
        verifyNoInteractions(log);

        reports.add(report(7, "FAKE first", "2026-01-01", null));
        HashMap<String, Object> duplicate = report(7, "FAKE second", "2026-01-02", null);
        duplicate.put("id", " 7 ");
        reports.add(duplicate);
        NavBarDisplayDAO panel = render(reports, "999998", log);
        assertThat(panel.numItems()).isEqualTo(2);
        assertThat(panel.getItem(0).getTitle()).isEqualTo("*FAKE second*");
        assertThat(panel.getItem(1).getTitle()).isEqualTo("*FAKE first*");
        verify(log).findReadContentIds("999998", "hrm", Set.of("7"));
        verifyNoMoreInteractions(log);
    }

    @Test
    @DisplayName("should keep unavailable reports visible and neutral when read status cannot be resolved")
    void shouldKeepNeutralDisplay_whenReadStatusIsUnavailable() {
        var reports = List.of(report(7, "FAKE unavailable", "Unknown date", null));
        OscarLogDao log = mock(OscarLogDao.class);
        assertNeutral(render(reports, null, log));
        assertNeutral(render(reports, " ", log));
        verifyNoInteractions(log);
        assertNeutral(render(reports, "999998", null));
        when(log.findReadContentIds("999998", "hrm", Set.of("7"))).thenThrow(new IllegalStateException());
        assertNeutral(render(reports, "999998", log));
        verify(log).findReadContentIds("999998", "hrm", Set.of("7"));
        verifyNoMoreInteractions(log);
    }

    @Test
    @DisplayName("should distinguish unavailable read status from a successful lookup with no reads")
    void shouldMarkUnreadOnlyAfterSuccessfulLookup_whenNoReadIdsAreReturned() {
        var reports = List.of(report(7, "FAKE unavailable", "Unknown date", null));
        OscarLogDao log = mock(OscarLogDao.class);
        when(log.findReadContentIds("999998", "hrm", Set.of("7"))).thenReturn(null).thenReturn(Set.of());

        assertNeutral(render(reports, "999998", log));
        NavBarDisplayDAO panel = render(reports, "999998", log);
        assertThat(panel.getItem(0).getTitle()).isEqualTo("*FAKE unavailable*");
        assertThat(panel.getItem(0).getBgColour()).isEqualTo("#FF6600");
        assertThat(panel.getAutoCompleteItems().getFirst().bgColour()).isEqualTo("#FF6600");
        verify(log, times(2)).findReadContentIds("999998", "hrm", Set.of("7"));
        verifyNoMoreInteractions(log);
    }

    @Test
    @DisplayName("should keep fallback report titles neutral when the read log is unavailable")
    void shouldKeepFallbackTitlesNeutral_whenReadLogIsUnavailable() {
        var typeOnly = report(7, "  ", "2026-01-02", null);
        var untitled = report(8, null, "2026-01-01", null);
        untitled.remove("report_type");

        NavBarDisplayDAO panel = render(List.of(typeOnly, untitled), "999998", null);
        assertThat(panel.getItem(0).getTitle()).isEqualTo("FAKE-TYPE");
        assertThat(panel.getItem(1).getTitle()).isEqualTo("HRM");
        assertThat(panel.getAutoCompleteItems()).allSatisfy(item -> assertThat(item.bgColour()).isEqualTo("#FFFFFF"));
    }

    private static void assertNeutral(NavBarDisplayDAO panel) {
        assertThat(panel.getItem(0).getTitle()).isEqualTo("FAKE unavailable");
        assertThat(panel.getItem(0).getBgColour()).isEqualTo("#FFFFFF");
        assertThat(panel.getAutoCompleteItems().getFirst().bgColour()).isEqualTo("#FFFFFF");
    }

    /** The section of FAKE patient 1 as provider 999998 sees it; {@code readIds} are the reports that provider has opened. */
    private static NavBarDisplayDAO section(List<HashMap<String, Object>> reports, String... readIds) {
        OscarLogDao readLog = mock(OscarLogDao.class);
        when(readLog.findReadContentIds(eq("999998"), eq("hrm"), anySet())).thenReturn(Set.of(readIds));
        return render(reports, "999998", readLog);
    }

    private static NavBarDisplayDAO render(List<HashMap<String, Object>> reports, String providerNo, OscarLogDao readLog) {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(providerNo);
        when(security.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
        request.setContextPath("/carlos");
        EctSessionBean chart = new EctSessionBean();
        chart.providerNo = "999998";
        chart.demographicNo = "1";
        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class);
             MockedStatic<io.github.carlos_emr.carlos.utility.SpringUtils> springUtils =
                     mockStatic(io.github.carlos_emr.carlos.utility.SpringUtils.class);
             MockedStatic<HRMUtil> hrm = mockStatic(HRMUtil.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            springUtils.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(SecurityInfoManager.class))
                    .thenReturn(security);
            springUtils.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(OscarLogDao.class))
                    .thenReturn(readLog);
            hrm.when(() -> HRMUtil.listHRMDocumentsWithUnreadable(loggedInInfo, "report_date", false, "1"))
                    .thenReturn(new ArrayList<>(reports));
            EctDisplayHRM2Action action = spy(new EctDisplayHRM2Action());
            doReturn("Hospital Reports").when(action).getText(anyString());
            NavBarDisplayDAO section = new NavBarDisplayDAO();
            assertThat(action.getInfo(chart, request, section)).isTrue();
            return section;
        }
    }

    @Test
    @DisplayName("should show the date the hospital gave and sort by the stored one")
    void shouldSortByTheStoredDate_whenTheHospitalGaveNoFullDate() {
        NavBarDisplayDAO section = section(List.of(
                dated(31, "FAKE-YEAR", "2018", "2018-01-01 00:00:00"),
                dated(32, "FAKE-UNDATED", "Unknown date", "2026-12-23 20:46:18"),
                dated(33, "FAKE-OLDEST", "2016-05-05 00:00:00", "2016-05-05 00:00:00"),
                dated(34, "FAKE-NEWEST", "2026-12-24 00:00:00", "2026-12-24 00:00:00")));

        List<String> shown = new ArrayList<>();
        for (int i = 0; i < section.numItems(); i++) {
            NavBarDisplayDAO.Item item = section.getItem(i);
            shown.add(item.getLinkTitle() + " " + new java.sql.Date(item.getDate().getTime()) + " " + item.getDateText());
        }
        assertThat(shown).containsExactly("FAKE-NEWEST 2026-12-24 null", "FAKE-UNDATED 2026-12-23 Unknown date",
                "FAKE-YEAR 2018-01-01 2018", "FAKE-OLDEST 2016-05-05 null");
    }

    private static HashMap<String, Object> dated(int id, String name, String shownDate, String storedDate) {
        HashMap<String, Object> row = report(id, name, shownDate, null);
        row.put("report_date_order", storedDate);
        return row;
    }

    private static HashMap<String, Object> report(int id, String name, String reportDate, String earlierVersions) {
        HashMap<String, Object> row = new HashMap<>();
        row.put("id", id);
        row.put("name", name);
        row.put("report_date", reportDate);
        row.put("report_type", "FAKE-TYPE");
        if (earlierVersions != null) {
            row.put("duplicateLabIds", earlierVersions);
        }
        return row;
    }
}
