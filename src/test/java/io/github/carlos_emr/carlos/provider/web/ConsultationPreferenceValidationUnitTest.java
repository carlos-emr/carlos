/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.provider.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
        registerMock(io.github.carlos_emr.carlos.managers.SecurityManager.class,
                mock(io.github.carlos_emr.carlos.managers.SecurityManager.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.SecurityDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.SecurityDao.class));
    }
    @Test
    void shouldRefuseToSaveGeneralPreferences_whenTheSessionIsMissing() {
        var request = new MockHttpServletRequest("POST", "/provider/UserPreference");
        var properties = mock(UserPropertyDAO.class);
        registerMock(UserPropertyDAO.class, properties);
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            var action = newController(UserPreferenceController.class);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("missing logged-in provider");
            assertThatThrownBy(action::saveGeneral)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("missing logged-in provider");
            verifyNoInteractions(properties);
        }
    }

    @Test
    void shouldRetainSubmittedPreferencesAndShowError_whenGeneralPeriodIsInvalid() {
        var request = request();
        var response = new MockHttpServletResponse();
        var properties = mock(UserPropertyDAO.class);
        registerMock(UserPropertyDAO.class, properties);
        var saved = new UserProperty();
        saved.setName("pref.colour");
        saved.setValue("red");
        when(properties.getDemographicProperties("999998")).thenReturn(List.of(saved));
        request.setParameter("pref.colour", "blue");
        request.setParameter("pref." + UserProperty.CONSULTATION_TIME_PERIOD_WARNING, "6 months");
        request.setParameter("new_password", "FAKE-new-password");
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            var action = spy(newController(UserPreferenceController.class));
            doNothing().when(action).init();
            doReturn("Enter a positive whole number of months").when(action).getText("provider.consultationWarning.invalid");
            assertThat(action.saveGeneral()).isEqualTo("form");
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(request.getAttribute("prefs")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                    .containsEntry("pref.colour", "blue");
            assertThat(request.getAttribute("preferenceValidationError")).isNotNull();
            verify(properties, never()).saveProp(any(UserProperty.class));
        }
    }

    @Test
    void shouldRetainSubmittedPopupValueAndShowError_whenPeriodIsInvalid() {
        var request = request();
        var response = new MockHttpServletResponse();
        var properties = mock(UserPropertyDAO.class);
        registerMock(UserPropertyDAO.class, properties);
        var submitted = new UserProperty();
        submitted.setValue("6 months");
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            var action = spy(newController(ProviderPropertyController.class));
            doReturn("Enter a positive whole number of months").when(action).getText("provider.consultationWarning.invalid");
            action.setDateProperty(submitted);
            assertThat(action.saveConsultationRequestCuffOffDate()).isEqualTo("gen");
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(request.getAttribute("dateProperty")).isSameAs(submitted);
            assertThat(submitted.getValue()).isEqualTo("6 months");
            assertThat(request.getAttribute("preferenceValidationError")).isNotNull();
            verify(properties, never()).saveProp(any(UserProperty.class));
        }
    }

    @Test
    void shouldStoreCanonicalMonths_whenPopupValueHasWhitespace() {
        var request = request();
        var properties = mock(UserPropertyDAO.class);
        registerMock(UserPropertyDAO.class, properties);
        var submitted = new UserProperty();
        submitted.setValue(" 006 ");
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            var action = spy(newController(ProviderPropertyController.class));
            doReturn("Enter a positive whole number of months").when(action).getText("provider.consultationWarning.invalid");
            action.setDateProperty(submitted);
            assertThat(action.saveConsultationRequestCuffOffDate()).isEqualTo("gen");
            var saved = org.mockito.ArgumentCaptor.forClass(UserProperty.class);
            verify(properties).saveProp(saved.capture());
            assertThat(saved.getValue().getValue()).isEqualTo("6");
        }
    }

    private MockHttpServletRequest request() {
        var request = new MockHttpServletRequest("POST", "/preferences");
        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        return request;
    }

    @Test
    void shouldEscapeTextAttributes_whenPreferencesContainQuotesAndMarkup() {
        String value = "Dr. \"Sam\" Lee \"><img src=x onerror=alert(1)> &";
        String rendered = UserPreferenceFieldComposer.getTextData(java.util.Map.of("pref.signature", value), "pref.signature");
        var input = org.jsoup.Jsoup.parse("<input " + rendered + ">").selectFirst("input");
        assertThat(input.attr("value")).isEqualTo(value);
        assertThat(input.attributes().size()).isEqualTo(2);
        assertThat(org.jsoup.Jsoup.parse("<input " + rendered + ">").select("img")).isEmpty();
    }

    @Test
    void shouldSaveAndLoadCanonicalPeriod_whenGeneralPreferencesUseTheSharedSetting() {
        var request = request();
        var properties = mock(UserPropertyDAO.class);
        registerMock(UserPropertyDAO.class, properties);
        authorizeEndpoint("w", "_pref");
        request.setParameter("method", "saveGeneral");
        request.setParameter("pref." + UserProperty.CONSULTATION_TIME_PERIOD_WARNING, " 006 ");
        var stored = new UserProperty();
        stored.setName(UserProperty.CONSULTATION_TIME_PERIOD_WARNING);
        stored.setValue("6");
        when(properties.getDemographicProperties("999998")).thenReturn(List.of(stored));
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            var action = spy(newController(UserPreferenceController.class));
            doNothing().when(action).init();
            assertThat(action.execute()).isEqualTo("form");
            var saved = org.mockito.ArgumentCaptor.forClass(UserProperty.class);
            verify(properties).saveProp(saved.capture());
            assertThat(saved.getValue().getName()).isEqualTo(UserProperty.CONSULTATION_TIME_PERIOD_WARNING);
            assertThat(saved.getValue().getValue()).isEqualTo("6");
            assertThat(request.getAttribute("prefs")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                    .containsEntry("pref." + UserProperty.CONSULTATION_TIME_PERIOD_WARNING, "6");
        }
    }
}
