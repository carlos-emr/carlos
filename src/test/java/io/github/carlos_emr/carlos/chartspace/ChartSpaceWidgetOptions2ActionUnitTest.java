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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.AfterEach;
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
 * Unit tests for {@link ChartSpaceWidgetOptions2Action} (#4349): the choices "Add a widget" offers,
 * read-only, for a provider who may change their layout.
 */
@Tag("unit")
@DisplayName("ChartSpaceWidgetOptions2Action")
class ChartSpaceWidgetOptions2ActionUnitTest {

    private static final String SESSION_KEY = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
    private static final ObjectMapper JSON = new ObjectMapper();

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private MeasurementReadingLoader measurements;
    private LinksWidgetType links;
    private ChartSpaceWidgetOptions2Action action;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("GET", "/carlos/encounter/chartspace/widgetOptions");
        response = new MockHttpServletResponse();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        session.setAttribute(SESSION_KEY, mock(LoggedInInfo.class));
        ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);
        measurements = mock(MeasurementReadingLoader.class);
        links = mock(LinksWidgetType.class);
        action = new ChartSpaceWidgetOptions2Action(security, measurements, links);
    }

    @AfterEach
    void tearDown() {
        ActionContext.clear();
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    @DisplayName("should refuse every method but GET and HEAD with 405, reading nothing")
    void shouldRefuseMethod_whenNotGetOrHead(String method) throws Exception {
        request.setMethod(method);
        request.setParameter("list", "measurements");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
        verifyNoInteractions(security, measurements, links);
    }

    @Test
    @DisplayName("should refuse without _pref w, listing nothing")
    void shouldRefuse_withoutPrefWrite() {
        when(security.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(false);
        request.setParameter("list", "measurements");

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verifyNoInteractions(measurements, links);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "documents", "MEASUREMENTS"})
    @DisplayName("should answer 400 for a list it does not offer")
    void shouldAnswerBadRequest_forUnknownList(String list) throws Exception {
        request.setParameter("list", list);

        action.execute();

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(measurements, links);
    }

    @Test
    @DisplayName("should list the clinic's measurement types by code and name")
    void shouldListMeasurementTypes() throws Exception {
        when(measurements.types()).thenReturn(List.of(new MeasurementReadingLoader.TypeOption("ECG", "Electrocardiogram")));
        request.setParameter("list", "measurements");

        action.execute();

        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(body.get(0).get("value").asText()).isEqualTo("ECG");
        assertThat(body.get(0).get("label").asText()).isEqualTo("Electrocardiogram");
    }

    @Test
    @DisplayName("should list the active eForms by id and name, leaving out one without an id")
    void shouldListActiveEForms() throws Exception {
        EForm echo = new EForm();
        org.springframework.test.util.ReflectionTestUtils.setField(echo, "id", 3);
        echo.setFormName("FAKE Echo Requisition");
        when(links.activeForms()).thenReturn(List.of(echo, new EForm()));
        request.setParameter("list", "eforms");

        action.execute();

        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body).hasSize(1);
        assertThat(body.get(0).get("value").asInt()).isEqualTo(3);
        assertThat(body.get(0).get("label").asText()).isEqualTo("FAKE Echo Requisition");
    }
}
