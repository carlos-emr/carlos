/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.provider.web;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class ConsultationPreferenceValidationUnitTest extends CarlosUnitTestBase {
    @BeforeEach
    void registerDependencies() {
        registerMock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class,
                mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class));
        registerMock(io.github.carlos_emr.carlos.managers.ProviderManager2.class,
                mock(io.github.carlos_emr.carlos.managers.ProviderManager2.class));
    }
    @Test
    void shouldRetainSubmittedPopupValueAndShowError_whenPeriodIsInvalid() {
        var request = request();
        var response = new MockHttpServletResponse();
        var properties = mock(UserPropertyDAO.class);
        registerMock(UserPropertyDAO.class, properties);
        var submitted = new UserProperty();
        submitted.setValue("6 months");
        var action = newController(ProviderPropertyController.class);
        action.setDateProperty(submitted);
        assertThat(action.saveConsultationRequestCuffOffDate(request, response, PageRequests.messages())).isEqualTo("gen");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("dateProperty")).isSameAs(submitted);
        assertThat(submitted.getValue()).isEqualTo("6 months");
        assertThat(request.getAttribute("preferenceValidationError")).isNotNull();
        verify(properties, never()).saveProp(any(UserProperty.class));
    }

    @Test
    void shouldStoreCanonicalMonths_whenPopupValueHasWhitespace() {
        var request = request();
        var properties = mock(UserPropertyDAO.class);
        registerMock(UserPropertyDAO.class, properties);
        var submitted = new UserProperty();
        submitted.setValue(" 006 ");
        var action = newController(ProviderPropertyController.class);
        action.setDateProperty(submitted);
        assertThat(action.saveConsultationRequestCuffOffDate(request, new MockHttpServletResponse(), PageRequests.messages())).isEqualTo("gen");
        var saved = org.mockito.ArgumentCaptor.forClass(UserProperty.class);
        verify(properties).saveProp(saved.capture());
        assertThat(saved.getValue().getValue()).isEqualTo("6");
    }

    private MockHttpServletRequest request() {
        var request = new MockHttpServletRequest("POST", "/preferences");
        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        return request;
    }

}
