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
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Unit tests for {@link ChartSpaceWidgetOptionsController}: read-only, {@code _pref w}, and the two
 * lists "Add a widget" offers, as JSON that is never cached.
 */
@Tag("unit")
@DisplayName("ChartSpaceWidgetOptionsController")
class ChartSpaceWidgetOptionsControllerUnitTest {

    private static final String SESSION_KEY = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
    private static final ObjectMapper JSON = new ObjectMapper();

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockHttpSession session;
    private SecurityInfoManager securityInfoManager;
    private MeasurementReadingLoader measurements;
    private LinksWidgetType links;
    private ChartSpaceWidgetOptionsController action;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        session = new MockHttpSession();
        request.setSession(session);
        request.setMethod("GET");
        session.setAttribute(SESSION_KEY, mock(LoggedInInfo.class));
        securityInfoManager = mock(SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(any(), eq("_pref"), eq("w"), eq(null))).thenReturn(true);
        measurements = mock(MeasurementReadingLoader.class);
        links = mock(LinksWidgetType.class);
        action = new ChartSpaceWidgetOptionsController(measurements, links);
    }

    private static EForm form(Integer id, String name) {
        EForm form = mock(EForm.class);
        when(form.getId()).thenReturn(id);
        when(form.getFormName()).thenReturn(name);
        return form;
    }

    @Test
    @DisplayName("should answer the clinic's measurement types as value and label, never cached")
    void shouldListMeasurementTypes_asJson() throws Exception {
        request.setParameter("list", "measurements");
        when(measurements.types()).thenReturn(List.of(new MeasurementReadingLoader.TypeOption("ECG", "Electrocardiogram")));

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode options = JSON.readTree(response.getContentAsByteArray());
        assertThat(options).hasSize(1);
        assertThat(options.get(0).get("value").asText()).isEqualTo("ECG");
        assertThat(options.get(0).get("label").asText()).isEqualTo("Electrocardiogram");
    }

    @Test
    @DisplayName("should answer the active eForms, skipping one without an id and blanking a missing name")
    void shouldListActiveEForms_withIdAndName() throws Exception {
        request.setParameter("list", "eforms");
        List<EForm> forms = List.of(form(3, "FAKE Rourke"), form(null, "FAKE unsaved"), form(5, null));
        when(links.activeForms()).thenReturn(forms);

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        JsonNode options = JSON.readTree(response.getContentAsByteArray());
        assertThat(options).hasSize(2);
        assertThat(options.get(0).get("value").asInt()).isEqualTo(3);
        assertThat(options.get(0).get("label").asText()).isEqualTo("FAKE Rourke");
        assertThat(options.get(1).get("value").asInt()).isEqualTo(5);
        assertThat(options.get(1).get("label").asText()).isEmpty();
    }

    @Test
    @DisplayName("should refuse a list it does not offer with 400")
    void shouldRefuseUnknownList_withBadRequest() throws Exception {
        request.setParameter("list", "demographics");

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(measurements, links);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE", "get"})
    @DisplayName("should answer 405 with Allow for anything but GET or HEAD")
    void shouldRefuseOtherMethods_withMethodNotAllowed(String method) throws Exception {
        request.setMethod(method);
        request.setParameter("list", "measurements");

        DeclaredMethods.refuse(action, "execute", request, response);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
        verifyNoInteractions(securityInfoManager, measurements, links);
    }

    @Test
    @DisplayName("should refuse a provider who may not change their own layout")
    void shouldThrowSecurityException_withoutPrefWrite() {
        request.setParameter("list", "measurements");
        when(securityInfoManager.hasPrivilege(any(), eq("_pref"), eq("w"), eq(null))).thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", securityInfoManager, request)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verifyNoInteractions(measurements, links);
    }

    @Test
    @DisplayName("should refuse a request without a logged-in session")
    void shouldThrowSecurityException_withoutSession() {
        session.removeAttribute(SESSION_KEY);
        request.setParameter("list", "measurements");

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", securityInfoManager, request)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(securityInfoManager, measurements, links);
    }
}
