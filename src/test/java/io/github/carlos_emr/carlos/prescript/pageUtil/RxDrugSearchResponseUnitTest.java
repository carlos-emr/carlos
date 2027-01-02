/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import java.util.Arrays;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Vector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;


@Tag("unit")
class RxDrugSearchResponseUnitTest extends CarlosWebTestBase {
    private final ObjectMapper json = new ObjectMapper();
    private final RxDrugRef catalogue = mock(RxDrugRef.class);
    private PageServletFixture pages;
    private MockedConstruction<RxDrugRef> drugRef;

    @BeforeEach
    void prepareSearch() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), eq(1001))).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        pages = PageServletFixture.with(mockSecurityInfoManager, RxSearchDrugController.class,
                () -> new RxSearchDrugController(mockSecurityInfoManager));
        drugRef = mockConstruction(RxDrugRef.class, withSettings().defaultAnswer(delegatesTo(catalogue)));
    }

    @AfterEach
    void closePages() {
        drugRef.close();
        pages.close();
    }

    private MockHttpServletResponse suggest(String... wildcard) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/rx/searchDrugSuggestions");
        request.setParameter("query", "SYNTH + &");
        if (wildcard.length > 0) request.setParameter("wildcard", wildcard);
        return pages.send(request);
    }

    private MockHttpServletRequest showResults(String name, String value) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/rx/searchDrug");
        RxSessionBeanResolver.activate(request, 1001, "999998");
        request.setParameter("demographicNo", "1001");
        request.setParameter(name, value);
        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/ChooseDrug.jsp");
        return request;
    }

    @Test
    void shouldOpenSearchWithoutLoadingTheCatalogue_whenOnlyThePatientIsSpecified() throws Exception {
        try (var data = mockConstruction(RxDrugData.class)) {
            MockHttpServletRequest request = showResults("demographicNo", "1001");
            assertThat(request.getAttribute("demoNo")).isEqualTo("1001");
            data.constructed().forEach(drugData -> verifyNoInteractions(drugData));
            assertThat(request.getAttribute("rxSearchNotSubmitted")).isEqualTo(Boolean.TRUE);
            verifyNoInteractions(catalogue);
        }
    }

    @Test
    void shouldKeepRouteAndGenericLookups_whenTheLegacyChooserReceivesCriteria() throws Exception {
        try (var data = mockConstruction(RxDrugData.class)) {
            showResults("searchRoute", "Oral");
            verify(data.constructed().getFirst()).listDrugByRoute(null, "Oral");
            MockHttpServletRequest request = showResults("genericSearch", "1234");
            verify(data.constructed().getLast()).listDrugFromElement("1234");
            assertThat(request.getAttribute("rxSearchNotSubmitted")).isNull();
        }
    }

    @Test
    void shouldShowThePageWithoutResults_whenTheCatalogueFails() throws Exception {
        try (var _ = mockConstruction(RxDrugData.class, (data, context) ->
                when(data.listDrug("SYNTH")).thenThrow(new Exception("private diagnostic")))) {
            MockHttpServletRequest request = showResults("searchString", "SYNTH");
            assertThat(request.getAttribute("drugSearch")).isNull();
            assertThat(request.getAttribute("rxSearchNotSubmitted")).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPerformAFreshAuthorizedSearch_whenTheTermAndModeAreRepeated(boolean exact) throws Exception {
        var row = new Hashtable<String, Object>(Map.of("id", 17, "name", "Synthetic product", "isInactive", true));
        when(catalogue.searchDrugSuggestions("SYNTH + &", exact)).thenAnswer(call -> List.of(row));
        for (int i = 0; i < 2; i++) {
            mockResponse = suggest(String.valueOf(exact));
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
        mockResponse = suggest();
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(json.readTree(mockResponse.getContentAsString()).at("/results/0/id").asInt()).isZero();
    }

    @Test
    void shouldReturnJsonAndAllowRetry_whenTheCatalogueFailsOrReturnsNoEnvelope() throws Exception {
        var sentinel = new Hashtable<String, Object>(Map.of("id", 0, "name", "None found"));
        when(catalogue.searchDrugSuggestions("SYNTH + &", false)).thenThrow(new Exception("private diagnostic"))
                .thenReturn(null).thenReturn(new Vector<>()).thenAnswer(call -> List.of(sentinel));
        for (int i = 0; i < 3; i++) {
            mockResponse = suggest();
            assertThat(mockResponse.getStatus()).isEqualTo(503);
            assertThat(mockResponse.getContentType()).startsWith("application/json");
            assertThat(mockResponse.getCharacterEncoding()).isEqualTo("UTF-8");
            assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(json.readTree(mockResponse.getContentAsString())).isEqualTo(json.readTree("{\"error\":\"search_unavailable\"}"));
        }
        mockResponse = suggest();
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        verify(catalogue, times(4)).searchDrugSuggestions("SYNTH + &", false);
    }

    @Test
    void shouldShowTheSearchAsUnavailable_whenAnyRowCannotIdentifyAProduct() throws Exception {
        var valid = Map.of("id", "0123", "name", "Synthetic product");
        for (Object malformed : Arrays.asList(null, "unexpected", Map.of("name", "No ID"),
                Map.of("id", "", "name", "Synthetic"), Map.of("id", "2147483648", "name", "Synthetic"), Map.of("id", "-4", "name", "Synthetic"),
                Map.of("id", "1a", "name", "Synthetic"), Map.of("id", 42), Map.of("id", 42, "name", " "))) {
            var rows = new Vector<>(Arrays.asList(valid, malformed));
            when(catalogue.searchDrugSuggestions("SYNTH + &", false)).thenAnswer(call -> rows);
            mockResponse = suggest();
            assertThat(mockResponse.getStatus()).isEqualTo(503);
            assertThat(json.readTree(mockResponse.getContentAsString()).get("error").asText()).isEqualTo("search_unavailable");
        }
    }

    @Test
    void shouldShowTheSearchAsUnavailable_whenNoMatchRowsAreAmbiguousOrUnnamed() throws Exception {
        var sentinel = Map.of("id", "0", "name", "None found");
        var product = Map.of("id", 27, "name", "Synthetic product");
        for (List<?> rows : List.of(List.of(Map.of("id", 0)), List.of(Map.of("id", 0, "name", " ")),
                List.of(sentinel, product), List.of(product, sentinel), List.of(sentinel, sentinel))) {
            when(catalogue.searchDrugSuggestions("SYNTH + &", false)).thenAnswer(call -> rows);
            mockResponse = suggest();
            assertThat(mockResponse.getStatus()).isEqualTo(503);
            assertThat(json.readTree(mockResponse.getContentAsString()).get("error").asText()).isEqualTo("search_unavailable");
        }
    }

    @Test
    void shouldReturnForbiddenJsonWithoutReadingTheCatalogue_whenRxAccessIsDenied() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(false);
        mockResponse = suggest();
        assertThat(mockResponse.getStatus()).isEqualTo(403);
        assertThat(mockResponse.getContentType()).startsWith("application/json");
        assertThat(mockResponse.getCharacterEncoding()).isEqualTo("UTF-8");
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(json.readTree(mockResponse.getContentAsString()).get("error").asText()).isEqualTo("search_forbidden");
        verifyNoInteractions(catalogue);
    }
}
