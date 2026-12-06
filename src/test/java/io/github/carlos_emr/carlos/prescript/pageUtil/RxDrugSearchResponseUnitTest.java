/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import java.io.IOException;
import java.util.Arrays;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Vector;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class RxDrugSearchResponseUnitTest extends CarlosWebTestBase {
    private final ObjectMapper json = new ObjectMapper();
    private final RxDrugRef catalogue = mock(RxDrugRef.class);
    private RxSearchDrug2Action action;

    @BeforeEach
    void prepareSearch() {
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        mockRequest.setParameter("method", "searchAllCategories");
        mockRequest.setParameter("query", "SYNTH + &");
        startRequest();
    }

    private void startRequest() {
        mockResponse = new MockHttpServletResponse();
        setUpActionContext();
        action = new RxSearchDrug2Action();
        ReflectionTestUtils.setField(action, "drugref", catalogue);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPerformAFreshAuthorizedSearch_whenTheTermAndModeAreRepeated(boolean exact) throws Exception {
        mockRequest.setParameter("wildcard", String.valueOf(exact));
        var row = new Hashtable<String, Object>(Map.of("id", 17, "name", "Synthetic product", "isInactive", true));
        when(catalogue.list_drug_element3("SYNTH + &", exact)).thenReturn(new Vector<>(List.of(row)));
        for (int i = 0; i < 2; i++) {
            startRequest();
            assertThat(action.execute()).isEqualTo("none");
            assertThat(mockResponse.getStatus()).isEqualTo(200);
            assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(json.readTree(mockResponse.getContentAsString()).get("results").get(0)).isEqualTo(json.valueToTree(row));
        }
        verify(catalogue, times(2)).list_drug_element3("SYNTH + &", exact);
        verify(mockSecurityInfoManager, times(2)).hasPrivilege(any(), eq("_rx"), eq("r"), isNull());
    }

    @Test
    void shouldKeepTheNoMatchSentinel_whenDrugRefCompletesTheSearch() throws Exception {
        var sentinel = new Hashtable<String, Object>(Map.of("id", 0, "name", "None found"));
        when(catalogue.list_drug_element3("SYNTH + &", false)).thenReturn(new Vector<>(List.of(sentinel)));
        assertThat(action.execute()).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(json.readTree(mockResponse.getContentAsString()).at("/results/0/id").asInt()).isZero();
    }

    @Test
    void shouldReturnJsonAndAllowRetry_whenTheCatalogueFailsOrReturnsNoEnvelope() throws Exception {
        var sentinel = new Hashtable<String, Object>(Map.of("id", 0, "name", "None found"));
        when(catalogue.list_drug_element3("SYNTH + &", false)).thenThrow(new Exception("private diagnostic"))
                .thenReturn(null).thenReturn(new Vector<>()).thenReturn(new Vector<>(List.of(sentinel)));
        for (int i = 0; i < 3; i++) {
            assertThat(action.execute()).isEqualTo("none");
            assertThat(mockResponse.getStatus()).isEqualTo(503);
            assertThat(mockResponse.getContentType()).startsWith("application/json");
            assertThat(mockResponse.getCharacterEncoding()).isEqualTo("UTF-8");
            assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(json.readTree(mockResponse.getContentAsString())).isEqualTo(json.readTree("{\"error\":\"search_unavailable\"}"));
            startRequest();
        }
        assertThat(action.execute()).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        verify(catalogue, times(4)).list_drug_element3("SYNTH + &", false);
    }

    @Test
    void shouldShowTheSearchAsUnavailable_whenAnyRowCannotIdentifyAProduct() throws Exception {
        var valid = Map.of("id", "0123", "name", "Synthetic product");
        for (Object malformed : Arrays.asList(null, "unexpected", Map.of("name", "No ID"),
                Map.of("id", ""), Map.of("id", "2147483648"), Map.of("id", "-4"),
                Map.of("id", "1a"), Map.of("id", 42), Map.of("id", 42, "name", " "))) {
            startRequest();
            var rows = new Vector<>(Arrays.asList(valid, malformed));
            when(catalogue.list_drug_element3("SYNTH + &", false)).thenReturn(rows);
            assertThat(action.execute()).isEqualTo("none");
            assertThat(mockResponse.getStatus()).isEqualTo(503);
            assertThat(json.readTree(mockResponse.getContentAsString()).get("error").asText()).isEqualTo("search_unavailable");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"searchBrandName", "searchGenericName"})
    void shouldReturnTheLegacyErrorResult_whenTheCategoryResponseCannotBeWritten(String method) throws Exception {
        mockRequest.setParameter("method", method);
        mockRequest.setParameter("wildcard", "false");
        when(catalogue.list_search_element_select_categories(eq("SYNTH + &"), any(), eq(false))).thenReturn(new Vector<>());
        var failedResponse = mock(HttpServletResponse.class);
        when(failedResponse.getWriter()).thenThrow(new IOException("Synthetic response write failure"));
        action.response = failedResponse;

        assertThat(action.execute()).isEqualTo("error");
        verify(failedResponse).getWriter();
    }

    @Test
    void shouldReturnForbiddenJsonWithoutReadingTheCatalogue_whenRxAccessIsDenied() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(false);
        assertThat(action.execute()).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(403);
        assertThat(mockResponse.getContentType()).startsWith("application/json");
        assertThat(mockResponse.getCharacterEncoding()).isEqualTo("UTF-8");
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(json.readTree(mockResponse.getContentAsString()).get("error").asText()).isEqualTo("search_forbidden");
        verifyNoInteractions(catalogue);
    }
}
