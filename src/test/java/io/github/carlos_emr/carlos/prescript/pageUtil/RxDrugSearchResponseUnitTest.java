/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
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
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class RxDrugSearchResponseUnitTest extends CarlosWebTestBase {
    private final ObjectMapper json = new ObjectMapper();
    private final RxDrugRef catalogue = mock(RxDrugRef.class);
    private RxSearchDrugController action;
    private final RxSearchDrugForm form = new RxSearchDrugForm();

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
        action = newController(RxSearchDrugController.class);
        ReflectionTestUtils.setField(action, "drugref", catalogue);
    }

    @Test
    void shouldOpenSearchWithoutLoadingTheCatalogue_whenOnlyThePatientIsSpecified() throws Exception {
        mockRequest.removeParameter("method");
        mockRequest.removeParameter("query");
        mockRequest.setParameter("demographicNo", "1001");
        try (var data = mockConstruction(RxDrugData.class)) {
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("success");
            assertThat(mockRequest.getAttribute("demoNo")).isEqualTo("1001");
            data.constructed().forEach(drugData -> verifyNoInteractions(drugData));
            assertThat(mockRequest.getAttribute("rxSearchNotSubmitted")).isEqualTo(Boolean.TRUE);
            verifyNoInteractions(catalogue);
        }
    }

    @Test
    void shouldKeepRouteAndGenericLookups_whenTheLegacyChooserReceivesCriteria() throws Exception {
        mockRequest.removeParameter("method");
        mockRequest.removeParameter("query");
        try (var data = mockConstruction(RxDrugData.class)) {
            form.setSearchRoute("Oral");
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("success");
            verify(data.constructed().getFirst()).listDrugByRoute(null, "Oral");
            startRequest();
            form.setGenericSearch("1234");
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("success");
            verify(data.constructed().getLast()).listDrugFromElement("1234");
            assertThat(mockRequest.getAttribute("rxSearchNotSubmitted")).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPerformAFreshAuthorizedSearch_whenTheTermAndModeAreRepeated(boolean exact) throws Exception {
        mockRequest.setParameter("wildcard", String.valueOf(exact));
        var row = new Hashtable<String, Object>(Map.of("id", 17, "name", "Synthetic product", "isInactive", true));
        when(catalogue.searchDrugSuggestions("SYNTH + &", exact)).thenAnswer(call -> List.of(row));
        for (int i = 0; i < 2; i++) {
            startRequest();
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("none");
            assertThat(mockResponse.getStatus()).isEqualTo(200);
            assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(json.readTree(mockResponse.getContentAsString()).get("results").get(0)).isEqualTo(json.valueToTree(row));
        }
        verify(catalogue, times(2)).searchDrugSuggestions("SYNTH + &", exact);
        verify(mockSecurityInfoManager, times(2)).hasPrivilege(any(), eq("_rx"), eq("r"), isNull());
    }

    @Test
    void shouldKeepTheNoMatchSentinel_whenDrugRefCompletesTheSearch() throws Exception {
        var sentinel = new Hashtable<String, Object>(Map.of("id", 0, "name", "None found"));
        when(catalogue.searchDrugSuggestions("SYNTH + &", false)).thenAnswer(call -> List.of(sentinel));
        assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(json.readTree(mockResponse.getContentAsString()).at("/results/0/id").asInt()).isZero();
    }

    @Test
    void shouldReturnJsonAndAllowRetry_whenTheCatalogueFailsOrReturnsNoEnvelope() throws Exception {
        var sentinel = new Hashtable<String, Object>(Map.of("id", 0, "name", "None found"));
        when(catalogue.searchDrugSuggestions("SYNTH + &", false)).thenThrow(new Exception("private diagnostic"))
                .thenReturn(null).thenReturn(new Vector<>()).thenAnswer(call -> List.of(sentinel));
        for (int i = 0; i < 3; i++) {
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("none");
            assertThat(mockResponse.getStatus()).isEqualTo(503);
            assertThat(mockResponse.getContentType()).startsWith("application/json");
            assertThat(mockResponse.getCharacterEncoding()).isEqualTo("UTF-8");
            assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(json.readTree(mockResponse.getContentAsString())).isEqualTo(json.readTree("{\"error\":\"search_unavailable\"}"));
            startRequest();
        }
        assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        verify(catalogue, times(4)).searchDrugSuggestions("SYNTH + &", false);
    }

    @Test
    void shouldShowTheSearchAsUnavailable_whenAnyRowCannotIdentifyAProduct() throws Exception {
        var valid = Map.of("id", "0123", "name", "Synthetic product");
        for (Object malformed : Arrays.asList(null, "unexpected", Map.of("name", "No ID"),
                Map.of("id", "", "name", "Synthetic"), Map.of("id", "2147483648", "name", "Synthetic"), Map.of("id", "-4", "name", "Synthetic"),
                Map.of("id", "1a", "name", "Synthetic"), Map.of("id", 42), Map.of("id", 42, "name", " "))) {
            startRequest();
            var rows = new Vector<>(Arrays.asList(valid, malformed));
            when(catalogue.searchDrugSuggestions("SYNTH + &", false)).thenAnswer(call -> rows);
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("none");
            assertThat(mockResponse.getStatus()).isEqualTo(503);
            assertThat(json.readTree(mockResponse.getContentAsString()).get("error").asText()).isEqualTo("search_unavailable");
        }
    }

    @Test
    void shouldRejectAmbiguousOrUnnamedNoMatchRows() throws Exception {
        var sentinel = Map.of("id", "0", "name", "None found");
        var product = Map.of("id", 27, "name", "Synthetic product");
        for (List<?> rows : List.of(List.of(Map.of("id", 0)), List.of(Map.of("id", 0, "name", " ")),
                List.of(sentinel, product), List.of(product, sentinel), List.of(sentinel, sentinel))) {
            startRequest();
            when(catalogue.searchDrugSuggestions("SYNTH + &", false)).thenAnswer(call -> rows);
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("none");
            assertThat(mockResponse.getStatus()).isEqualTo(503);
            assertThat(json.readTree(mockResponse.getContentAsString()).get("error").asText()).isEqualTo("search_unavailable");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"searchBrandName", "searchGenericName"})
    void shouldReturnUnavailableJsonAndAllowRetryWhenCategoryLookupFails(String method) throws Exception {
        mockRequest.setParameter("method", method);
        mockRequest.setParameter("wildcard", "false");
        int category = "searchBrandName".equals(method) ? RxDrugRef.CAT_BRAND : RxDrugRef.CAT_AI_COMPOSITE_GENERIC;
        when(catalogue.list_search_element_select_categories(
                eq("SYNTH + &"), eq(new Vector<>(List.of(category))), eq(false)))
                .thenReturn(null).thenReturn(new Vector<>());

        assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(503);
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(mockResponse.getContentType()).startsWith("application/json");
        assertThat(json.readTree(mockResponse.getContentAsString()))
                .isEqualTo(json.readTree("{\"error\":\"search_unavailable\"}"));

        startRequest();
        assertThat(action.execute(mockRequest, mockResponse, form)).isNull();
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(json.readTree(mockResponse.getContentAsString())).isEqualTo(json.readTree("{\"results\":[]}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"searchBrandName", "searchGenericName"})
    void shouldReturnTheLegacyErrorResult_whenTheCategoryResponseCannotBeWritten(String method) throws Exception {
        mockRequest.setParameter("method", method);
        mockRequest.setParameter("wildcard", "false");
        when(catalogue.list_search_element_select_categories(eq("SYNTH + &"), any(), eq(false))).thenReturn(new Vector<>());
        var failedResponse = mock(HttpServletResponse.class);
        when(failedResponse.getWriter()).thenThrow(new IOException("Synthetic response write failure"));

        assertThat(action.execute(mockRequest, failedResponse, form)).isEqualTo("error");
        verify(failedResponse).getWriter();
    }

    @Test
    void shouldReturnForbiddenJsonWithoutReadingTheCatalogue_whenRxAccessIsDenied() throws Exception {
        var observed = spy(mockRequest);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(false);
        assertThat(action.execute(observed, mockResponse, form)).isEqualTo("none");
        var order = inOrder(mockSecurityInfoManager, observed);
        order.verify(mockSecurityInfoManager).hasPrivilege(any(), eq("_rx"), eq("r"), isNull());
        order.verify(observed).getParameter("method");
        assertThat(mockResponse.getStatus()).isEqualTo(403);
        assertThat(mockResponse.getContentType()).startsWith("application/json");
        assertThat(mockResponse.getCharacterEncoding()).isEqualTo("UTF-8");
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(json.readTree(mockResponse.getContentAsString()).get("error").asText()).isEqualTo("search_forbidden");
        verifyNoInteractions(catalogue);
    }
}
