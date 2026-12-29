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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PrescriptionSignatureStampService;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;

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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("RxWriteScriptController listPreviousInstructions")
@Tag("unit")
@Tag("prescript")
class RxWriteScriptControllerListPreviousInstructionsUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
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
    private PrescriptionSignatureStampService mockSignatureStampService;
    @Mock
    private LoggedInInfo mockLoggedInInfo;
    @Mock
    private HttpServletRequest mockRequest;
    @Mock
    private HttpServletResponse mockResponse;
    @Mock
    private HttpSession mockSession;

    private RxSessionBean bean;
    private RxWriteScriptController action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(UserPropertyDAO.class, mockUserPropertyDAO);
        registerMock(PartialDateDao.class, mockPartialDateDao);
        registerMock(DemographicManager.class, mockDemographicManager);
        registerMock(RxManager.class, mockRxManager);

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);
        // The read is also authorised for the patient whose stash it reads (#3908).
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        when(mockRequest.getMethod()).thenReturn("POST");
        when(mockRequest.getSession()).thenReturn(mockSession);

        bean = new RxSessionBean();
        bean.setDemographicNo(123);
        bean.setListMedHistory(new ArrayList<>(List.of(historyEntry("take once daily"))));
        // Every history read explicitly names its patient (#4811).
        when(mockRequest.getParameterValues("demographicNo")).thenReturn(new String[]{"123"});
        RxSessionBeanResolver.PatientBeans beans = new RxSessionBeanResolver.PatientBeans();
        beans.put(123, bean);
        when(mockRequest.getSession(false)).thenReturn(mockSession);
        when(mockSession.getAttribute(RxSessionBeanResolver.BEANS_ATTRIBUTE)).thenReturn(beans);


        // The package-private constructor, not the Struts no-arg one: the latter resolves the
        // signature-stamp service from the Spring context, which a unit test has no business
        // standing up for a read-only history lookup.
        action = newController(RxWriteScriptController.class, mockSignatureStampService);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    @Test
    @DisplayName("should reject GET requests with 405 and Allow POST without mutating session history")
    void shouldRejectNonPostMethod_whenListingPreviousInstructions() throws Exception {
        when(mockRequest.getMethod()).thenReturn("GET");
        when(mockRequest.getParameter("randomId")).thenReturn("42");

        String result = action.listPreviousInstructions();

        assertThat(result).isEqualTo(RxWriteScriptController.NONE);
        verify(mockResponse).setHeader("Allow", "POST");
        verify(mockResponse).sendError(eq(HttpServletResponse.SC_METHOD_NOT_ALLOWED), anyString());
        assertThat(bean.getListMedHistory()).hasSize(1);
    }

    // @NullSource covers the parameter being absent altogether, which is the shape the
    // unguarded randomId.trim() used to throw on before the session-bean check even ran.
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"12\r\ninvalid", "999999999999999999999", "42"})
    @DisplayName("should clear history without sending an error for an invalid or missing randomId")
    void shouldClearHistory_whenRandomIdIsInvalidOrMissing(String randomId) throws Exception {
        when(mockRequest.getParameter("randomId")).thenReturn(randomId);

        String result = action.listPreviousInstructions();

        assertThat(result).isNull();
        assertThat(bean.getListMedHistory()).isEmpty();
        verify(mockResponse, never()).sendError(anyInt(), any(String.class));
    }

    @Test
    @DisplayName("should populate previous instructions when randomId has surrounding whitespace")
    void shouldPopulatePreviousInstructions_whenRandomIdHasWhitespace() throws Exception {
        RxPrescriptionData.Prescription prescription = new RxPrescriptionData.Prescription(0, "999998", 123);
        prescription.setRandomId(42);
        bean.getStashList().add(prescription);
        List<HashMap<String, String>> history = new ArrayList<>(List.of(historyEntry("take twice daily")));
        when(mockRequest.getParameter("randomId")).thenReturn(" 42 ");

        try (MockedStatic<RxUtil> rxUtilMock = mockStatic(RxUtil.class)) {
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            rxUtilMock.when(() -> RxUtil.getPreviousInstructions(prescription, 123, "999998")).thenReturn(history);

            String result = action.listPreviousInstructions();

            assertThat(result).isNull();
            assertThat(bean.getListMedHistory()).containsExactlyElementsOf(history);
            verify(mockResponse, never()).sendError(anyInt(), any(String.class));
        }
    }

    private HashMap<String, String> historyEntry(String instruction) {
        HashMap<String, String> entry = new HashMap<>();
        entry.put("instruction", instruction);
        return entry;
    }
}
