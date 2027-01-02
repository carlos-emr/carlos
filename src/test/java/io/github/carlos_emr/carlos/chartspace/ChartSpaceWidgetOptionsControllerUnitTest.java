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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ChartSpaceWidgetOptionsController}: read-only, {@code _pref w}, and the two
 * lists "Add a widget" offers, as JSON.
 */
@Tag("unit")
@DisplayName("ChartSpaceWidgetOptionsController")
class ChartSpaceWidgetOptionsControllerUnitTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private final MeasurementReadingLoader measurements = mock(MeasurementReadingLoader.class);
    private final LinksWidgetType links = mock(LinksWidgetType.class);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(securityInfoManager.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);
        pages = PageServletFixture.with(securityInfoManager, ChartSpaceWidgetOptionsController.class,
                () -> new ChartSpaceWidgetOptionsController(measurements, links));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private MockHttpServletResponse send(String method, String list) throws Exception {
        return pages.send(pages.signedIn(method, "/encounter/chartspace/widgetOptions" + list));
    }

    private static JsonNode options(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        return JSON.readTree(response.getContentAsByteArray());
    }

    private static EForm form(Integer id, String name) {
        EForm form = mock(EForm.class);
        when(form.getId()).thenReturn(id);
        when(form.getFormName()).thenReturn(name);
        return form;
    }

    @Test
    @DisplayName("should answer the clinic's measurement types as value and label")
    void shouldListMeasurementTypes_asJson() throws Exception {
        when(measurements.types()).thenReturn(List.of(new MeasurementReadingLoader.TypeOption("ECG", "Electrocardiogram")));

        JsonNode options = options(send("GET", "Measurements"));

        assertThat(options).hasSize(1);
        assertThat(options.get(0).get("value").asText()).isEqualTo("ECG");
        assertThat(options.get(0).get("label").asText()).isEqualTo("Electrocardiogram");
    }

    @Test
    @DisplayName("should answer the active eForms, skipping one without an id and blanking a missing name")
    void shouldListActiveEForms_withIdAndName() throws Exception {
        List<EForm> forms = List.of(form(3, "FAKE Rourke"), form(null, "FAKE unsaved"), form(5, null));
        when(links.activeForms()).thenReturn(forms);

        JsonNode options = options(send("GET", "Eforms"));

        assertThat(options).hasSize(2);
        assertThat(options.get(0).get("value").isInt()).isTrue();
        assertThat(options.get(0).get("value").asInt()).isEqualTo(3);
        assertThat(options.get(0).get("label").asText()).isEqualTo("FAKE Rourke");
        assertThat(options.get(1).get("value").asInt()).isEqualTo(5);
        assertThat(options.get(1).get("label").asText()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Measurements", "Eforms"})
    @DisplayName("should refuse a request from somebody who is not signed in")
    void shouldRefuse_withoutSession(String list) throws Exception {
        var response = pages.send(pages.request("GET", "/encounter/chartspace/widgetOptions" + list));

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(securityInfoManager, measurements, links);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Measurements", "Eforms"})
    @DisplayName("should answer GET only")
    void shouldRefuseOtherMethods_withMethodNotAllowed(String list) throws Exception {
        for (String method : List.of("POST", "PUT", "DELETE")) {
            assertThat(send(method, list).getStatus()).as(method).isEqualTo(405);
        }
        verifyNoInteractions(measurements, links);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Measurements", "Eforms"})
    @DisplayName("should refuse a provider who may not change their own layout")
    void shouldRefuse_withoutPrefWrite(String list) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(false);

        assertThat(send("GET", list).getStatus()).isEqualTo(403);
        verifyNoInteractions(measurements, links);
    }
}
