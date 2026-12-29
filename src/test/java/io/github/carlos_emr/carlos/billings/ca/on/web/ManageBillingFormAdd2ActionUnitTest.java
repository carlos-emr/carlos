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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.CtlBillingService;
import io.github.carlos_emr.carlos.commn.model.CtlBillingType;
import io.github.carlos_emr.carlos.commn.model.CtlDiagCode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit coverage for the server-side rules of {@code ManageBillingFormAdd2Action} (#7154 D4) and the
 * request encoding and failure message of the Manage Billing Form page's bill-type loader.
 */
@DisplayName("ManageBillingFormAdd2Action")
@Tag("unit")
@Tag("billing")
class ManageBillingFormAdd2ActionUnitTest extends CarlosUnitTestBase {

    private static final String BASE = "/billing/CA/ON/ManageBillingform";

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private CtlBillingServiceDao ctlBillingServiceDao;
    @Mock private BillingFormConfigurationService billingFormConfigurationService;
    @Mock private LoggedInInfo loggedInInfo;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("POST");

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(ctlBillingServiceDao.findByServiceTypeId("Z01")).thenReturn(List.of());

        baseFields();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    private void baseFields() {
        request.setParameter("typeid", "Z01");
        request.setParameter("type", "Test Form");
        request.setParameter("group1", "G1");
        request.setParameter("group2", "G2");
        request.setParameter("group3", "G3");
        request.setParameter("billtype", "no");
    }

    private ManageBillingFormAdd2Action action() {
        return new ManageBillingFormAdd2Action(securityInfoManager, ctlBillingServiceDao,
                billingFormConfigurationService);
    }

    private void assertRefusedWith(String encodedMessage) throws Exception {
        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).startsWith(BASE + "?errorMessage=")
                .contains("errorMessage=" + encodedMessage);
        verifyNoInteractions(billingFormConfigurationService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"A&B", "", "ABCD", "A B"})
    void shouldRedirectWithError_whenTypeIdIsNotOneToThreeLettersOrDigits(String typeid) throws Exception {
        request.setParameter("typeid", typeid);

        assertRefusedWith("Error%3A+Service+Type+ID+must+be+1+to+3+letters+or+digits.");
    }

    static Stream<Arguments> descriptionsBreakingLimits() {
        return Stream.of(
                Arguments.of("type", "x".repeat(151)),
                Arguments.of("type", "Bad\tName"),
                Arguments.of("group1", "x".repeat(31)),
                Arguments.of("group2", "x".repeat(31)),
                Arguments.of("group3", "x".repeat(31)));
    }

    @ParameterizedTest
    @MethodSource("descriptionsBreakingLimits")
    void shouldRedirectWithError_whenDescriptionBreaksLimit(String field, String value) throws Exception {
        request.setParameter(field, value);

        assertRefusedWith("Error%3A+Type+Description+must+be+at+most+150+characters");
    }

    @ParameterizedTest
    @ValueSource(strings = {"XXXXXX", "", "pat"})
    void shouldRedirectWithError_whenBillTypeIsNotOffered(String billtype) throws Exception {
        request.setParameter("billtype", billtype);

        assertRefusedWith("Error%3A+Invalid+bill+type.");
    }

    @Test
    void shouldEchoEncodedFields_whenTypeIdAlreadyExists() throws Exception {
        request.setParameter("type", "A&B #1");
        when(ctlBillingServiceDao.findByServiceTypeId("Z01")).thenReturn(List.of(new CtlBillingService()));

        assertRefusedWith("Error%3A+Service+Type+ID+%27Z01%27+already+exists.");
        assertThat(response.getRedirectedUrl()).contains("&type=A%26B+%231&typeid=Z01&");
    }

    @Test
    void shouldReturnServerError_whenPersistenceFails() throws Exception {
        doThrow(new IllegalStateException("write failed")).when(billingFormConfigurationService)
                .addBillingForm(any(), any(), isNull());

        assertThat(action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    void shouldAddBillingForm_whenAllFieldsValid() throws Exception {
        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo(BASE);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<CtlBillingService>> services = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<CtlDiagCode> seed = ArgumentCaptor.forClass(CtlDiagCode.class);
        verify(billingFormConfigurationService).addBillingForm(services.capture(), seed.capture(), isNull());
        assertThat(services.getValue()).hasSize(3).allSatisfy(s -> assertThat(s.getServiceType()).isEqualTo("Z01"));
        assertThat(seed.getValue().getServiceType()).isEqualTo("Z01");
    }

    @Test
    void shouldAddBillingForm_whenDescriptionsAreAtMaximumLength() throws Exception {
        request.setParameter("type", "x".repeat(150));
        request.setParameter("group1", "y".repeat(30));
        request.setParameter("group2", "y".repeat(30));
        request.setParameter("group3", "y".repeat(30));
        request.setParameter("billtype", "PAT");

        action().execute();

        ArgumentCaptor<CtlBillingType> billType = ArgumentCaptor.forClass(CtlBillingType.class);
        verify(billingFormConfigurationService).addBillingForm(any(), any(), billType.capture());
        assertThat(billType.getValue().getBillType()).isEqualTo("PAT");
    }

    @Test
    void shouldRefuseGetBeforeAnySideEffect_whenMethodIsGet() throws Exception {
        request.setMethod("GET");

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(billingFormConfigurationService);
    }

    @Test
    void shouldEncodeBillTypeRequestAndReportFailure_forPageContract() throws Exception {
        String jsp = Files.readString(
                Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/ON/manageBillingform.jsp"), StandardCharsets.UTF_8);

        assertThat(jsp).contains("new URLSearchParams(")
                .contains("if (!response.ok)")
                .contains("carlos:forJavaScript(msgLoadBillTypeFailed)")
                .doesNotContain("\"type_id=\" + stype");
    }
}
