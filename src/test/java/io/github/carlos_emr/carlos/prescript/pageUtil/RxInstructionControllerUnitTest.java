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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@DisplayName("RxInstructionController: the directions of earlier prescriptions")
@Tag("unit")
@Tag("prescript")
class RxInstructionControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;
    @Mock
    private UserPropertyDAO mockUserPropertyDAO;
    @Mock
    private PartialDateDao mockPartialDateDao;
    @Mock
    private DemographicManager mockDemographicManager;
    @Mock
    private RxManager mockRxManager;
    @Mock
    private LoggedInInfo mockLoggedInInfo;

    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private RxSessionBean bean;
    private PrescribingPage page;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(UserPropertyDAO.class, mockUserPropertyDAO);
        registerMock(PartialDateDao.class, mockPartialDateDao);
        registerMock(DemographicManager.class, mockDemographicManager);
        registerMock(RxManager.class, mockRxManager);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);
        // The read is also authorised for the patient whose stash it reads (#3908).
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        bean = new RxSessionBean();
        bean.setDemographicNo(123);
        bean.setListMedHistory(new ArrayList<>(List.of(historyEntry("take once daily"))));
        // Every history read explicitly names its patient (#4811).
        request.setParameter("demographicNo", "123");
        RxSessionBeanResolver.register(request.getSession(), bean);

        page = new PrescribingPage();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    @Test
    @DisplayName("should reject GET requests with 405 and Allow POST without mutating session history")
    void shouldRejectNonPostMethod_whenListingPreviousInstructions() throws Exception {
        request.setMethod("GET");
        request.setParameter("randomId", "42");

        String result = page.listPreviousInstructions(request, response);

        assertThat(result).isNull();
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(bean.getListMedHistory()).hasSize(1);
    }

    // @NullSource covers the parameter being absent altogether, which is the shape the
    // unguarded randomId.trim() used to throw on before the session-bean check even ran.
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"12\r\ninvalid", "999999999999999999999", "42"})
    @DisplayName("should clear history without sending an error for an invalid or missing randomId")
    void shouldClearHistory_whenRandomIdIsInvalidOrMissing(String randomId) throws Exception {
        if (randomId != null) {
            request.setParameter("randomId", randomId);
        }

        String result = page.listPreviousInstructions(request, response);

        assertThat(result).isNull();
        assertThat(bean.getListMedHistory()).isEmpty();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should populate previous instructions when randomId has surrounding whitespace")
    void shouldPopulatePreviousInstructions_whenRandomIdHasWhitespace() throws Exception {
        RxPrescriptionData.Prescription prescription = new RxPrescriptionData.Prescription(0, "999998", 123);
        prescription.setRandomId(42);
        bean.getStashList().add(prescription);
        List<HashMap<String, String>> history = new ArrayList<>(List.of(historyEntry("take twice daily")));
        request.setParameter("randomId", " 42 ");

        try (MockedStatic<RxUtil> rxUtilMock = mockStatic(RxUtil.class)) {
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            rxUtilMock.when(() -> RxUtil.getPreviousInstructions(prescription, 123, "999998")).thenReturn(history);

            String result = page.listPreviousInstructions(request, response);

            assertThat(result).isNull();
            assertThat(bean.getListMedHistory()).containsExactlyElementsOf(history);
            assertThat(response.getStatus()).isEqualTo(200);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "42 | DAILY | {\"results\":[\"take once daily\",\"take twice daily\"]}",
            "42 |       | {\"results\":[\"take once daily\",\"take twice daily\",\"apply at night\"]}",
            "42 | knee  | {\"results\":[]}",
            "7  | daily | {\"results\":[]}",
            "x  | daily | {\"results\":[]}"})
    @DisplayName("should suggest the earlier directions of the drug on the card that contain the typed text")
    void shouldSuggestEarlierDirections_whenTextIsTyped(String randomId, String term, String answer) throws Exception {
        suggest(randomId, term);

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo(answer);
    }

    @Test
    void shouldSuggestNothing_whenTheTextIsTooLong() throws Exception {
        suggest("42", "d".repeat(101));

        assertThat(response.getContentAsString()).isEqualTo("{\"results\":[]}");
    }

    private void suggest(String randomId, String term) throws Exception {
        RxPrescriptionData.Prescription prescription = new RxPrescriptionData.Prescription(0, "999998", 123);
        prescription.setRandomId(42);
        bean.getStashList().add(prescription);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        request.setMethod("GET");
        request.setParameter("randomId", randomId);
        if (term != null) {
            request.setParameter("term", term);
        }
        try (MockedStatic<RxUtil> rxUtilMock = mockStatic(RxUtil.class)) {
            rxUtilMock.when(() -> RxUtil.getPreviousInstructions(prescription, 123, "999998")).thenReturn(new ArrayList<>(List.of(
                    historyEntry("take once daily"), historyEntry("null"), historyEntry(" take twice daily "),
                    historyEntry("apply at night"), historyEntry("take once daily"), historyEntry(""))));

            page.suggestInstructions(request, response);
        }
    }

    private HashMap<String, String> historyEntry(String instruction) {
        HashMap<String, String> entry = new HashMap<>();
        entry.put("instruction", instruction);
        return entry;
    }
}
