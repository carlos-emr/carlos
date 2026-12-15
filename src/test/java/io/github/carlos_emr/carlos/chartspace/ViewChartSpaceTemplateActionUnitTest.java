/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ViewChartSpaceTemplateAction}: the template editor's checks, in order, and a
 * page that shows a made-up patient and the provider's own layout.
 */
@Tag("unit")
@DisplayName("ViewChartSpaceTemplateAction")
class ViewChartSpaceTemplateActionUnitTest {

    private static final String SESSION_KEY = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockHttpSession session;
    private SecurityInfoManager securityInfoManager;
    private ChartSpaceLayoutService layoutService;
    private ViewChartSpaceTemplateAction action;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        session = new MockHttpSession();
        request.setSession(session);
        request.setMethod("GET");
        LoggedInInfo info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        session.setAttribute(SESSION_KEY, info);
        ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        securityInfoManager = mock(SecurityInfoManager.class);
        layoutService = mock(ChartSpaceLayoutService.class);
        when(layoutService.resolve("999998")).thenReturn(new ChartSpaceLayoutService.Resolved(
                ChartSpacePreset.CARDIOLOGY.layout(), ChartSpaceLayoutService.Source.PROVIDER, true));
        when(layoutService.versions("999998")).thenReturn(new ChartSpaceLayoutService.Versions("p-version", "c-version"));
        EchartDisplayPreferenceResolver displayPreferences = mock(EchartDisplayPreferenceResolver.class);
        when(displayPreferences.resolve("999998")).thenReturn(EchartDisplayPreferences.fromStoredValues(Map.of()));
        action = new ViewChartSpaceTemplateAction(layoutService, securityInfoManager,
                new ChartSpaceViewModelAssembler(displayPreferences, securityInfoManager,
                        mock(ChartSpaceHeaderViewModelAssembler.class),
                        new ChartSpaceLayoutValidator(ChartSpaceTestBlocks.resolver(), java.util.List.of(
                                ChartSpaceTestBlocks.widgetType("latestResult", false),
                                ChartSpaceTestBlocks.widgetType("photos", true))), layoutService));
    }

    @AfterEach
    void tearDown() {
        ActionContext.clear();
    }

    private void grantEditing() {
        when(securityInfoManager.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);
    }

    @Test
    @DisplayName("should show the provider's own layout on a made-up patient, with the editor's options")
    void shouldShowOwnLayoutOnSamplePatient_whenEditingAllowed() throws Exception {
        grantEditing();
        request.setParameter("sample", "lots");

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        var options = new com.fasterxml.jackson.databind.ObjectMapper().readTree(page().layout().catalogueJson());
        assertThat(options.path("latestResult").path("label").asText()).isEqualTo("Latest result");
        assertThat(options.path("latestResult").path("single").booleanValue()).isFalse();
        assertThat(options.path("photos").path("single").booleanValue()).isTrue();
        assertThat(options.size()).isEqualTo(2);
        assertThat(page().sample()).isNotNull();
        assertThat(page().sample().id()).isEqualTo("lots");
        assertThat(page().sample().from()).isEqualTo("preferences");
        assertThat(page().chart()).as("no patient, upload, or live routes").isNull();
        assertThat(page().sample().choices()).containsExactly(ChartSpaceSamplePatient.Sample.values());
        assertThat(page().layout().presetId()).isEqualTo("cardiology");
        assertThat(page().layout().canEdit()).isEqualTo(true);
        assertThat(page().ocean().host()).isEmpty();
        assertThat(page().ocean().script()).as("nothing loaded from Ocean").isEqualTo(false);
        assertThat(page().patientName()).startsWith("FAKE-");
        assertThat(page().headerValuesJson()).contains("\"hin\"").contains("FAKE-Town");
        assertThat(page().assetVersion()).matches("[0-9a-f]{10}");
    }

    @Test
    @DisplayName("should name widget types in the first browser language the clinic has text for, as the page does")
    void shouldNameWidgetTypes_inFirstSupportedBrowserLanguage() throws Exception {
        // The page's own text (fmt:message) tries each browser preference in turn; the widget names
        // are built here and must follow the same choice, not fall back to the server's language
        // because the first preference (German) has no text.
        grantEditing();
        request.addHeader("Accept-Language", "de-DE,fr;q=0.8");
        request.addPreferredLocale(java.util.Locale.FRENCH);
        request.addPreferredLocale(java.util.Locale.GERMANY);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        var options = new com.fasterxml.jackson.databind.ObjectMapper().readTree(page().layout().catalogueJson());
        assertThat(options.path("latestResult").path("label").asText()).isEqualTo("Dernier r\u00e9sultat");
    }

    @Test
    @DisplayName("should show the patient with some data by default, opened from Preferences")
    void shouldUseSomeData_byDefault() throws Exception {
        grantEditing();

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(page().sample().id()).isEqualTo("some");
        assertThat(page().sample().from()).isEqualTo("preferences");
    }

    @Test
    @DisplayName("should refuse a provider who may not edit their own layout, before reading it")
    void shouldRefuse_whenPrefWriteMissing() {
        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verifyNoInteractions(layoutService);
    }

    @Test
    @DisplayName("should refuse a request without a session")
    void shouldRefuse_whenNoSession() {
        session.removeAttribute(SESSION_KEY);

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class).hasMessage("missing session");
        verifyNoInteractions(securityInfoManager, layoutService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    @DisplayName("should answer 405 to anything but GET and HEAD, before any check")
    void shouldRejectMethod_whenNotGetOrHead(String method) throws Exception {
        request.setMethod(method);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
        verifyNoInteractions(securityInfoManager, layoutService);
    }

    @ParameterizedTest
    @CsvSource({"bogus,preferences", "some,elsewhere", "'',preferences"})
    @DisplayName("should answer 400 to an unknown sample patient or origin")
    void shouldAnswerBadRequest_whenParametersUnknown(String sample, String from) throws Exception {
        grantEditing();
        request.setParameter("sample", sample);
        request.setParameter("from", from);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(layoutService);
    }

    private ChartSpaceViewModel page() {
        return (ChartSpaceViewModel) request.getAttribute(ChartSpaceViewModel.ATTRIBUTE);
    }
}
