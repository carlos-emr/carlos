/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Pins how {@link FrmController} answers a form class it cannot service.
 *
 * <p>{@link FrmRecordFactory#factory(String)} returns {@code null} by design — it is the guard
 * on reflective instantiation and refuses anything outside
 * {@link FrmRecordFactory#ALLOWED_FORM_CLASSES}. Every later use of that record dereferences it,
 * so a refused class raised a {@code NullPointerException} which the action's own catch
 * downgraded to the {@code failure} forward, reaching the clinician as "CARLOS Error: 500".
 * ALPHA reached this until {@code FrmAlphaRecord} was added (issues #3735 and #4590); a Forms-menu
 * registration left behind by a removed form (the BC seed's hidden ECARES entry) still can.
 */
@DisplayName("FrmController unsupported form class Tests")
@Tag("unit")
@Tag("form")
class FrmControllerUnsupportedFormUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;
    @Mock private RemovedForms mockRemovedForms;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(RemovedForms.class, mockRemovedForms);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), eq("1")))
                .thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1)))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mocks != null) mocks.close();
    }

    @Test
    @DisplayName("should answer 400 when the form class is not on the allow-list")
    void shouldAnswerBadRequest_whenFormClassNotAllowed() throws Exception {
        // ECARES lost its record class in #2188; no FrmEcaresRecord exists.
        mockRequest.setParameter("form_class", "Ecares");
        mockRequest.setParameter("demographic_no", "1");
        mockRequest.setParameter("formId", "1");

        assertThat(newController(FrmController.class).saveForm(mockRequest, mockResponse)).isNull();
        assertThat(mockResponse.getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("should answer 400 when no form class is supplied at all")
    void shouldAnswerBadRequest_whenFormClassAbsent() throws Exception {
        // factory(null) is refused by the same guard, so this must not become a 500 either.
        mockRequest.setParameter("demographic_no", "1");

        assertThat(newController(FrmController.class).saveForm(mockRequest, mockResponse)).isNull();
        assertThat(mockResponse.getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("should answer 400 when the form class is refused and other parameters are malformed")
    void shouldAnswerBadRequest_whenOtherParametersMalformed() throws Exception {
        // The class is refused before formId / demographic_no are parsed, so these cannot turn it into a 500.
        mockRequest.setParameter("form_class", "Ecares");
        mockRequest.setParameter("formId", "not-a-number");

        assertThat(newController(FrmController.class).saveForm(mockRequest, mockResponse)).isNull();
        assertThat(mockResponse.getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("should forward to failure when an active form record cannot be constructed")
    void shouldForwardFailure_whenRecordConstructionThrows() throws Exception {
        // FrmCounsellorAssessmentRecord resolves DemographicManager in FrmRecord's constructor; none is registered here.
        mockRequest.setParameter("form_class", "CounsellorAssessment");
        mockRequest.setParameter("demographic_no", "1");

        assertThat(newController(FrmController.class).saveForm(mockRequest, mockResponse)).isEqualTo("error/errorpage");
        assertThat(mockResponse.getStatus()).isNotEqualTo(400);
    }

    @Test
    @DisplayName("should explain instead of returning 400 when a retired form class is submitted")
    void shouldExplainRetiredForm_whenRetiredFormClassSubmitted() throws Exception {
        mockRequest.setParameter("form_class", "BCAR2007");
        mockRequest.setParameter("demographic_no", "1");

        assertThat(newController(FrmController.class).saveForm(mockRequest, mockResponse)).isNull();
        verify(mockRemovedForms).explainRetiredSave(mockRequest, mockResponse, "BCAR2007");
        assertThat(mockResponse.getStatus()).isNotEqualTo(400);
    }

    @Test
    @DisplayName("should not echo the rejected class name into the error message")
    void shouldNotEchoClassName_inErrorMessage() throws Exception {
        // The value is caller-controlled and the container renders this message into an error
        // page, so it is logged rather than reflected.
        mockRequest.setParameter("form_class", "<script>alert(1)</script>");
        mockRequest.setParameter("demographic_no", "1");

        newController(FrmController.class).saveForm(mockRequest, mockResponse);

        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockResponse.getErrorMessage()).doesNotContain("script");
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveForm", "saveFormAndClose"})
    @DisplayName("should reject before resolving the form when _form write is denied")
    void shouldRejectRequest_whenFormWriteDenied(String handler) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setParameter("form_class", "Ecares");
        mockRequest.setParameter("demographic_no", "1");
        FrmController controller = newController(FrmController.class);

        assertThatThrownBy(() -> DeclaredRights.check(controller, handler, mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_form");

        assertThat(mockResponse.getStatus()).isEqualTo(200);
    }
}
