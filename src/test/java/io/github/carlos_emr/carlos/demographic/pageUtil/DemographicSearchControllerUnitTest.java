/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secobjprivilege;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** @since 2026-04-04 */
@DisplayName("Patient search")
@Tag("unit")
@Tag("web")
@Tag("demographic")
class DemographicSearchControllerUnitTest extends CarlosUnitTestBase {

    private static final String SEARCH = "/demographic/DemographicSearch";
    private static final String CHOOSE_PATIENT = "/demographic/DemographicSearchChoosePatient";

    private SecurityInfoManager rights;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        when(rights.getSecurityObjects(any())).thenReturn(List.of());
        mayReadPatients(true);
        createAndRegisterMock(DemographicSearchBarViewModelAssembler.class);
        createAndRegisterMock(DemographicSearchResultsViewModelAssembler.class);
        createAndRegisterMock(DemographicPatientPickerViewModelAssembler.class);
        pages = PageServletFixture.withRegisteredMocks(DemographicSearchController.class);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private void mayReadPatients(boolean allowed) {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), nullable(String.class))).thenReturn(allowed);
    }

    @ParameterizedTest
    @CsvSource({
            SEARCH + ",demographicsearchresults.jsp",
            CHOOSE_PATIENT + ",demographicsearch2apptresults.jsp"})
    void shouldShowItsOwnList_forEachAddress(String address, String page) throws Exception {
        assertThat(pages.send(pages.signedIn("POST", address)).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/" + page);
    }

    @ParameterizedTest
    @CsvSource({
            "GET,/demographic/ViewSearch,_search,demographic/search",
            "GET,/demographic/ViewZdemographicFullTitleSearch,_search,demographic/zdemographicfulltitlesearch",
            // The page that includes the search field can have been posted.
            "POST,/demographic/ViewZdemographicFullTitleSearch,_search,demographic/zdemographicfulltitlesearch",
            "GET,/demographic/ViewDemographicSearch2ReportResults,_search,demographic/demographicsearch2reportresults",
            "POST,/demographic/ViewDemographicSearch2ReportResults,_search,demographic/demographicsearch2reportresults",
            "GET,/demographic/DemographicLinkMsg,_demographic,messenger/msgSearchDemo"})
    void shouldOpenTheWindow_withItsRightOnly(String method, String address, String right, String page) throws Exception {
        mayReadPatients(false);
        when(rights.hasPrivilege(any(), eq(right), eq("r"), isNull())).thenReturn(true);
        assertThat(pages.send(pages.signedIn(method, address)).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + page + ".jsp");

        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq(right), eq("r"), isNull())).thenReturn(false);
        assertThat(pages.send(pages.signedIn(method, address)).getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Search", "FAKE other word"})
    @DisplayName("should show the list of the schedule for a form that still names another display mode")
    void shouldShowTheGeneralList_forAnyOtherDisplaymode(String displaymode) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", SEARCH);
        request.setParameter("displaymode", displaymode);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/demographicsearchresults.jsp");
    }

    @ParameterizedTest
    @ValueSource(strings = {SEARCH, CHOOSE_PATIENT})
    void shouldRefuse_withoutTheRightToReadPatients(String address) throws Exception {
        mayReadPatients(false);

        assertThat(pages.send(pages.signedIn("POST", address)).getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {SEARCH, CHOOSE_PATIENT})
    @DisplayName("should know the patients who are locked for the user before the page is drawn")
    void shouldKnowLockedPatients_beforeThePageIsDrawn(String address) throws Exception {
        when(rights.getSecurityObjects(any()))
                .thenReturn(List.of(new Secobjprivilege("doctor", "_eChart$7", "|o|", 0, "999998")));
        MockHttpServletRequest request = pages.signedIn("POST", address);

        pages.send(request);

        verify(rights).getSecurityObjects(any());
        assertThat(PatientReadAccess.deniedPatientsFromRequest(request, rights,
                LoggedInInfo.getLoggedInInfoFromSession(request), "_demographic", "r")).containsExactly(7);
    }

    @ParameterizedTest
    @ValueSource(strings = {SEARCH, CHOOSE_PATIENT})
    @DisplayName("should refuse the search rather than list locked patients when the locks cannot be read")
    void shouldRefuse_whenTheLocksCannotBeRead(String address) throws Exception {
        when(rights.getSecurityObjects(any())).thenReturn(null);

        assertThat(pages.send(pages.signedIn("POST", address)).getStatus()).isEqualTo(403);
    }

    @ParameterizedTest(name = "keyword [{0}], status [{1}]: {2}")
    @CsvSource(nullValues = "absent", value = {
            "'', active, true",
            "'', absent, true",
            "'', '', false",
            "'', inactive, false",
            "fake, active, false",
            "absent, active, false"})
    @DisplayName("should list the patients seen last")
    void shouldListRecentPatients_forBlankSearchOfActivePatients(String keyword, String status, boolean recent) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", SEARCH);
        if (keyword != null) {
            request.setParameter("keyword", keyword);
        }
        if (status != null) {
            request.setParameter("ptstatus", status);
        }

        pages.send(request);

        assertThat(request.getAttribute("showRecentPatients")).isEqualTo(recent);
    }

    @ParameterizedTest
    @ValueSource(strings = {"demographicsearchresults.jsp", "demographicsearch2apptresults.jsp"})
    void shouldLeaveTheChoiceOfTheList_toTheController(String page) throws Exception {
        String source = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/demographic", page));
        assertThat(source).doesNotContain("request.getParameter(\"keyword\").length() == 0");
        if ("demographicsearch2apptresults.jsp".equals(page)) {
            assertThat(source).contains("${picker.showRecentPatients}");
        } else {
            assertThat(Files.readString(Path.of(
                    "src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/DemographicSearchController.java")))
                    .contains("model.addAttribute(\"showRecentPatients\", showRecent)");
        }
    }
}
