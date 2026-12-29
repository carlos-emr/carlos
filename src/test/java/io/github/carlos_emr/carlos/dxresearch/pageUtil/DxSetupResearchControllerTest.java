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
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListBeanHandler;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListItemsHandler;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.*;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link DxSetupResearchController} input validation.
 *
 * <p>Verifies that unsanitized HTTP request parameters are rejected before
 * any data crosses the trust boundary into the HttpSession (CWE-501).</p>
 *
 * @since 2026-04-06
 */
@DisplayName("DxSetupResearchController Input Validation Tests")
@Tag("unit")
@Tag("web")
@Tag("dxresearch")
class DxSetupResearchControllerTest extends CarlosWebTestBase {

    private static final String VALID_DEMO_NO = "12345";
    private static final String VALID_PROVIDER_NO = "9001";
    private static final String TEST_PROVIDER = "999998";

    private DxSetupResearchController action;
    private QuickListDao quickListDao;

    @BeforeEach
    void setUp() throws Exception {
        MockitoAnnotations.openMocks(this);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        quickListDao = mock(QuickListDao.class);
        replaceSpringUtilsBean(QuickListDao.class, quickListDao);
        when(quickListDao.findDistinct()).thenReturn(List.of());

        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(TEST_PROVIDER);
        String key = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
        setSessionAttribute(key, mockLoggedInInfo);

        action = new DxSetupResearchController();

        java.lang.reflect.Field secField = DxSetupResearchController.class.getDeclaredField("securityInfoManager");
        secField.setAccessible(true);
        secField.set(action, mockSecurityInfoManager);
    }

    @Nested
    @DisplayName("Security Enforcement")
    class SecurityEnforcement {

        @Test
        @DisplayName("should throw SecurityException when user lacks _dxresearch read privilege")
        void shouldThrowSecurityException_whenUserLacksDxresearchReadPrivilege() {
            denyPrivilege("_dxresearch", "r");

            assertThatThrownBy(() -> executeAction(action))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("missing required sec object (_dxresearch)");
        }

        @ParameterizedTest
        @ValueSource(strings = {"_dxresearch", "_demographic"})
        void shouldDenyRegistry_whenPatientPrivilegeIsMissing(String object) {
            allowPrivilege("_dxresearch", "r");
            addRequestParameter("demographicNo", VALID_DEMO_NO);
            when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, object, "r", VALID_DEMO_NO))
                    .thenReturn(false);

            assertThatThrownBy(() -> executeAction(action)).isInstanceOf(SecurityException.class);
            verifyNoInteractions(quickListDao);
            assertThat(mockRequest.getAttribute("allDiagnostics")).isNull();
        }

        @Test
        void shouldDenyRegistry_whenPatientRecordIsRestricted() {
            allowPrivilege("_dxresearch", "r");
            addRequestParameter("demographicNo", VALID_DEMO_NO);
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 12345))
                    .thenReturn(false);

            assertThatThrownBy(() -> executeAction(action)).isInstanceOf(SecurityException.class);
            verifyNoInteractions(quickListDao);
            assertThat(mockRequest.getAttribute("allDiagnostics")).isNull();
        }
    }

    @Nested
    @DisplayName("demographicNo Validation")
    class DemographicNoValidation {

        @BeforeEach
        void allowAccess() {
            allowPrivilege("_dxresearch", "r");
        }

        @Test
        @DisplayName("should return ERROR when demographicNo is null")
        void shouldReturnError_whenDemographicNoIsNull() throws Exception {
            // no demographicNo parameter

            String result = executeAction(action);

            assertThat(result).isEqualTo(PageSupport.ERROR);
        }

        @Test
        @DisplayName("should return ERROR when demographicNo is empty")
        void shouldReturnError_whenDemographicNoIsEmpty() throws Exception {
            addRequestParameter("demographicNo", "");

            String result = executeAction(action);

            assertThat(result).isEqualTo(PageSupport.ERROR);
        }

        @Test
        @DisplayName("should return ERROR when demographicNo is non-numeric")
        void shouldReturnError_whenDemographicNoIsNonNumeric() throws Exception {
            addRequestParameter("demographicNo", "abc");

            String result = executeAction(action);

            assertThat(result).isEqualTo(PageSupport.ERROR);
        }

        @Test
        @DisplayName("should return ERROR when demographicNo contains SQL injection attempt")
        void shouldReturnError_whenDemographicNoContainsSqlInjection() throws Exception {
            addRequestParameter("demographicNo", "1; DROP TABLE demographic;--");

            String result = executeAction(action);

            assertThat(result).isEqualTo(PageSupport.ERROR);
        }

        @Test
        @DisplayName("should return ERROR when demographicNo is negative")
        void shouldReturnError_whenDemographicNoIsNegative() throws Exception {
            addRequestParameter("demographicNo", "-1");

            String result = executeAction(action);

            assertThat(result).isEqualTo(PageSupport.ERROR);
        }

        @ParameterizedTest
        @ValueSource(strings = {"0", "2147483648", "99999999999"})
        void shouldReturnError_whenPatientIdentifierIsOutsidePositiveIntegerRange(String patient) throws Exception {
            addRequestParameter("demographicNo", patient);

            assertThat(executeAction(action)).isEqualTo(PageSupport.ERROR);
            verifyNoInteractions(quickListDao);
            assertThat(mockRequest.getAttribute("demographicNo")).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {"1000000000", "2147483647", "0000012345"})
        void shouldRenderAuthorizedPatient_whenValidIdentifierUsesTenDigits(String patient) throws Exception {
            addRequestParameter("demographicNo", patient);
            String canonicalPatient = Integer.toString(Integer.parseInt(patient));
            try (var coding = mockConstruction(dxResearchCodingSystem.class);
                 var diagnostics = mockConstruction(dxResearchBeanHandler.class);
                 var lists = mockConstruction(dxQuickListBeanHandler.class,
                         (mock, context) -> when(mock.getLastUsedQuickList()).thenReturn("Default"));
                 var items = mockConstruction(dxQuickListItemsHandler.class)) {
                assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
                verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_dxresearch", "r", canonicalPatient);
                verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_demographic", "r", canonicalPatient);
                assertThat(mockRequest.getAttribute("demographicNo")).isEqualTo(canonicalPatient);
                assertThat(diagnostics.constructed()).hasSize(1);
                assertThat(mockRequest.getAttribute("allDiagnostics")).isSameAs(diagnostics.constructed().getFirst());
            }
        }
    }

    @Nested
    @DisplayName("providerNo Validation")
    class ProviderNoValidation {

        @BeforeEach
        void allowAccess() {
            allowPrivilege("_dxresearch", "r");
        }

        @Test
        @DisplayName("should return ERROR when providerNo is non-numeric")
        void shouldReturnError_whenProviderNoIsNonNumeric() throws Exception {
            addRequestParameter("demographicNo", VALID_DEMO_NO);
            addRequestParameter("providerNo", "not-a-number");

            String result = executeAction(action);

            assertThat(result).isEqualTo(PageSupport.ERROR);
        }

        @Test
        @DisplayName("should return ERROR when providerNo contains XSS payload")
        void shouldReturnError_whenProviderNoContainsXssPayload() throws Exception {
            addRequestParameter("demographicNo", VALID_DEMO_NO);
            addRequestParameter("providerNo", "<script>alert(1)</script>");

            String result = executeAction(action);

            assertThat(result).isEqualTo(PageSupport.ERROR);
        }
    }

    @Nested
    @DisplayName("quickList Validation")
    class QuickListValidation {

        @BeforeEach
        void allowAccess() {
            allowPrivilege("_dxresearch", "r");
        }

        @Test
        @DisplayName("should reject a quick-list name absent from stored lists")
        void shouldReturnError_whenQuickListIsUnknown() throws Exception {
            addRequestParameter("demographicNo", VALID_DEMO_NO);
            addRequestParameter("quickList", "injected-name");

            String result = executeAction(action);

            assertThat(result).isEqualTo(PageSupport.ERROR);
        }

        @ParameterizedTest
        @ValueSource(strings = {"Diabetes", "Clinic \"A\"&", "123"})
        void shouldLoadStoredListByItsLiteralName(String name) throws Exception {
            when(quickListDao.findDistinct()).thenReturn(List.of(name));
            addRequestParameter("quickList", name);
            assertLoadsList(name);
        }

        @Test
        void shouldKeepDefaultList_whenSelectionIsEmpty() throws Exception {
            addRequestParameter("quickList", "");
            assertLoadsList("Default");
            verifyNoInteractions(quickListDao);
        }

        private void assertLoadsList(String expectedName) throws Exception {
            addRequestParameter("demographicNo", VALID_DEMO_NO);
            Object sessionPatientBefore = mockSession.getAttribute("demographicNo");
            Object sessionDiagnosesBefore = mockSession.getAttribute("allDiagnostics");
            try (var coding = mockConstruction(dxResearchCodingSystem.class);
                 var diagnostics = mockConstruction(dxResearchBeanHandler.class);
                 var lists = mockConstruction(dxQuickListBeanHandler.class,
                         (mock, context) -> when(mock.getLastUsedQuickList()).thenReturn("Default"));
                 var items = mockConstruction(dxQuickListItemsHandler.class, (mock, context) ->
                         assertThat(context.arguments()).isEqualTo(List.of(expectedName, TEST_PROVIDER)))) {
                assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
                assertThat(items.constructed()).hasSize(1);
                assertThat(mockSession.getAttribute("allQuickListItems")).isSameAs(items.constructed().getFirst());
                // The page's patient and diagnoses belong to this request, never to the login:
                // in the session they were the registry opened last in any window (issue #4673).
                assertThat(mockRequest.getAttribute("demographicNo")).isEqualTo(VALID_DEMO_NO);
                assertThat(mockRequest.getAttribute("allDiagnostics")).isSameAs(diagnostics.constructed().getFirst());
                assertThat(mockRequest.getAttribute("providerNo")).isEqualTo(TEST_PROVIDER);
                // Nothing about this patient is written to the session.
                assertThat(mockSession.getAttribute("demographicNo")).isSameAs(sessionPatientBefore);
                assertThat(mockSession.getAttribute("allDiagnostics")).isSameAs(sessionDiagnosesBefore);
                assertThat(diagnostics.constructed()).hasSize(1);
            }
        }

        @Test
        void shouldRenderItsOwnPatient_whenAnotherWindowOpenedARegistryLast() throws Exception {
            // Another window's registry, under the names the page used to read from the session.
            mockSession.setAttribute("demographicNo", "67890");
            mockSession.setAttribute("allDiagnostics", "patient 67890's diagnoses");
            addRequestParameter("quickList", "");
            assertLoadsList("Default");
            assertThat(mockRequest.getAttribute("demographicNo")).isEqualTo(VALID_DEMO_NO);
        }

        @Test
        @DisplayName("should return ERROR when quickList contains path traversal")
        void shouldReturnError_whenQuickListContainsPathTraversal() throws Exception {
            addRequestParameter("demographicNo", VALID_DEMO_NO);
            addRequestParameter("quickList", "../../etc/passwd");

            String result = executeAction(action);

            assertThat(result).isEqualTo(PageSupport.ERROR);
        }
    }
}
