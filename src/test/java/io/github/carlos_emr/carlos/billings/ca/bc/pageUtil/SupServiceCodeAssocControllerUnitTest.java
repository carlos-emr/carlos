// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.billings.ca.bc.data.SupServiceCodeAssocDAO;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.assertj.core.api.InstanceOfAssertFactories;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

class SupServiceCodeAssocControllerUnitTest extends CarlosUnitTestBase {
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SupServiceCodeAssocDAO dao;
    private SecurityInfoManager security;
    private MockedConstruction<BillingAssociationPersistence> persistence;
    private SupServiceCodeAssocController action;
    private final SupServiceCodeAssocForm form = new SupServiceCodeAssocForm();
    private final PageMessages messages = PageRequests.messageKeys();
    private LoggedInInfo info;
    @BeforeEach void setUp() {
        request = new MockHttpServletRequest("POST", "/billing/CA/BC/supServiceCodeAssocAction");
        request.setContextPath("/carlos"); response = new MockHttpServletResponse();
        info = mock(LoggedInInfo.class); LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(info, "_billing", "w", null)).thenReturn(true);
        when(security.hasPrivilege(info, "_admin.billing,_admin", "w", null)).thenReturn(true);
        dao = createAndRegisterMock(SupServiceCodeAssocDAO.class);
        when(dao.getServiceCodeAssociationsPage(0)).thenReturn(new io.github.carlos_emr.carlos.commn.dao.QueryPage<>(List.of(), 0, 0, 50));
        persistence = mockConstruction(BillingAssociationPersistence.class, (mock, context) -> {
            when(mock.serviceCodeExists("00100")).thenReturn(true);
            when(mock.serviceCodeExists("11000")).thenReturn(true);
        });
        action = new SupServiceCodeAssocController(registered(SecurityInfoManager.class), registered(SupServiceCodeAssocDAO.class));
    }
    @AfterEach void tearDown() { persistence.close(); }
    @Test void shouldSaveAssociation_whenBothCodesAreValid() {
        form.setActionMode("edit"); form.setPrimaryCode("00100"); form.setSecondaryCode("11000");
        action.execute(request, response, form, messages); verify(dao).saveOrUpdateServiceCodeAssociation("00100", "11000");
    }
    @ParameterizedTest @ValueSource(strings = {"", "invalid"})
    void shouldRejectAssociation_whenPrimaryCodeIsInvalid(String code) {
        form.setActionMode("edit"); form.setPrimaryCode(code); form.setSecondaryCode("11000");
        assertThat(action.execute(request, response, form, messages)).isEqualTo("success");
        assertThat(!messages.errors().isEmpty()).isTrue();
        verify(dao, never()).saveOrUpdateServiceCodeAssociation(any(), any());
        assertThat(request.getAttribute("list")).isNotNull(); assertThat(response.getRedirectedUrl()).isNull();
    }
    @ParameterizedTest @ValueSource(strings = {"", "invalid"})
    void shouldRejectAssociation_whenSecondaryCodeIsInvalid(String code) {
        form.setActionMode("edit"); form.setPrimaryCode("00100"); form.setSecondaryCode(code);
        assertThat(action.execute(request, response, form, messages)).isEqualTo("success"); assertThat(!messages.errors().isEmpty()).isTrue();
        verify(dao, never()).saveOrUpdateServiceCodeAssociation(any(), any());
    }
    @Test void shouldDeleteAssociation_whenDeleteIsRequested() {
        form.setActionMode("delete"); form.setId("77"); action.execute(request, response, form, messages);
        verify(dao).deleteServiceCodeAssociation("77");
    }
    @Test
    void shouldRejectInvalidPage_beforeListingServiceAssociations() {
        request.setParameter("tablePage", "-1");

        assertThat(action.execute(request, response, form, messages)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(400);
        verify(dao, never()).getServiceCodeAssociationsPage(anyInt());
    }

    @Test void shouldRenderList_withoutWritingOnDefaultView() {
        request.setMethod("GET"); assertThat(action.execute(request, response, form, messages)).isEqualTo("success");
        verify(dao).getServiceCodeAssociationsPage(0);
        verify(dao, never()).saveOrUpdateServiceCodeAssociation(any(), any());
        verify(dao, never()).deleteServiceCodeAssociation(any());
    }
    @ParameterizedTest @ValueSource(strings = {"edit", "delete"})
    void shouldRejectMutation_whenRequestedUsingGet(String mode) {
        request.setMethod("GET"); form.setActionMode(mode);
        assertThat(action.execute(request, response, form, messages)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405); assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(dao);
    }
    @Test void shouldRejectUnknownMode_withoutPersistence() {
        form.setActionMode("unknown"); action.execute(request, response, form, messages);
        assertThat(response.getStatus()).isEqualTo(400); verifyNoInteractions(dao);
    }
    @ParameterizedTest @ValueSource(strings = {"", "bad", "-1"})
    void shouldRejectDeletion_whenIdentifierIsInvalid(String id) {
        form.setActionMode("delete"); form.setId(id); action.execute(request, response, form, messages);
        assertThat(response.getStatus()).isEqualTo(400); verifyNoInteractions(dao);
    }

    @ParameterizedTest @ValueSource(strings = {"edit", "delete"})
    void shouldRejectMutation_whenBillingAdminRightsAreMissing(String mode) {
        when(security.hasPrivilege(info, "_admin.billing,_admin", "w", null)).thenReturn(false);
        form.setActionMode(mode); form.setPrimaryCode("00100"); form.setSecondaryCode("11000"); form.setId("77");
        assertThatExceptionOfType(SecurityException.class).isThrownBy(() -> action.execute(request, response, form, messages))
            .withMessage("missing required sec object (_admin.billing or _admin)");
        verifyNoInteractions(dao);
    }
    @Test void shouldRenderList_forBillingUserWithoutAdminRights() {
        when(security.hasPrivilege(info, "_admin.billing,_admin", "w", null)).thenReturn(false);
        request.setMethod("GET"); assertThat(action.execute(request, response, form, messages)).isEqualTo("success");
        verify(dao).getServiceCodeAssociationsPage(0);
    }
    @ParameterizedTest @ValueSource(booleans = {true, false})
    void shouldNameTheRefusedCode_inTheErrorMessage(boolean primary) {
        PageMessages messages = PageRequests.messages();
        form.setActionMode("edit");
        form.setPrimaryCode(primary ? "99999" : "00100"); form.setSecondaryCode(primary ? "11000" : "99999");
        assertThat(action.execute(request, response, form, messages)).isEqualTo("success");
        assertThat(messages.errors())
            .asInstanceOf(InstanceOfAssertFactories.list(String.class))
            .containsExactly("Service code: 99999 doesn't exist in database");
    }
    @Test void shouldExposeErrors_toTheJspRenderer() {
        form.setActionMode("edit"); form.setPrimaryCode("invalid"); form.setSecondaryCode("11000");
        assertThat(action.execute(request, response, form, messages)).isEqualTo("success");
        assertThat((java.util.List<?>) messages.errors()).isNotEmpty();
    }
}
