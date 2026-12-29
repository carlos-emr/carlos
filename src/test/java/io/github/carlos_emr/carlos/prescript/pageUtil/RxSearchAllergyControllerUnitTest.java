/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.prescript.util.SimpleXmlRpcClient;
import io.github.carlos_emr.carlos.prescript.util.XmlRpcFaultException;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import java.io.IOException;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Vector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class RxSearchAllergyControllerUnitTest extends CarlosWebTestBase {
    private RxSearchAllergyController action;
    private final RxSearchAllergyForm form = new RxSearchAllergyForm();

    @BeforeEach
    void prepareSearch() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_allergy"), eq("r"), isNull())).thenReturn(true);
        action = newController(RxSearchAllergyController.class);
        form.setSearchString("Synthetic");
        form.setType1(true);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReportAnUnavailableSearchForAjaxAndStandaloneForms(boolean ajax) throws Exception {
        if (ajax) {
            mockRequest.setParameter("jsonData", "{\"searchString\":\"Synthetic\",\"type1\":true}");
        }
        try (var clients = mockConstruction(SimpleXmlRpcClient.class, (client, context) ->
                when(client.execute(anyString(), any())).thenThrow(new IOException("Service unavailable")))) {
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("success");
            assertThat(clients.constructed()).hasSize(1);
            assertThat(mockResponse.getStatus()).isEqualTo(503);
            assertThat(mockRequest.getAttribute("allergySearchUnavailable")).isEqualTo(Boolean.TRUE);
            assertThat(mockRequest.getAttribute("allergies")).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Database unavailable", "No method 'list_search_element_select_categories' is available", "Unknown fault"})
    void shouldReportUnavailableSearchWhenServerReturnsGenericZeroFault(String reason) throws Exception {
        try (var clients = mockConstruction(SimpleXmlRpcClient.class, (client, context) ->
                when(client.execute(anyString(), any())).thenThrow(new XmlRpcFaultException(0, reason)))) {
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("success");
            assertThat(clients.constructed()).hasSize(1);
            assertThat(mockResponse.getStatus()).isEqualTo(503);
            assertThat(mockRequest.getAttribute("allergySearchUnavailable")).isEqualTo(Boolean.TRUE);
            assertThat(mockRequest.getAttribute("allergies")).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"missingName", "badCategory", "badEnvelope", "mixedPlaceholder",
            "badRow", "blankName", "missingId", "zeroId"})
    void shouldReportUnavailableForMalformedCatalogueResults(String kind) throws Exception {
        var placeholder = new Hashtable<>(Map.of("id", "0", "name", "None found"));
        try (var clients = mockConstruction(SimpleXmlRpcClient.class, (client, context) ->
                when(client.execute(anyString(), any())).thenAnswer(call -> switch (kind) {
                    case "missingName" -> new Vector<>(List.of(Map.of("id", 3, "category", 13)));
                    case "badRow" -> new Vector<>(List.of("unexpected"));
                    case "blankName" -> new Vector<>(List.of(Map.of("id", 3, "category", 13, "name", " ")));
                    case "missingId" -> new Vector<>(List.of(Map.of("category", "13", "name", "Synthetic")));
                    case "zeroId" -> new Vector<>(List.of(Map.of("category", "13", "name", "Synthetic", "id", 0)));
                    case "badCategory" -> new Vector<>(List.of(Map.of("id", 3, "name", "Synthetic", "category", "invalid")));
                    case "mixedPlaceholder" -> new Vector<>(List.of(placeholder, placeholder));
                    default -> new Hashtable<>();
                }))) {
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("success");
            assertThat(clients.constructed()).hasSize(1);
            assertThat(mockResponse.getStatus()).isEqualTo(503);
            assertThat(mockRequest.getAttribute("allergySearchUnavailable")).isEqualTo(Boolean.TRUE);
            assertThat(mockRequest.getAttribute("allergies")).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty", "placeholder", "No result", "None found"})
    void shouldKeepACompletedSearchWithNoMatches(String answer) throws Exception {
        try (var clients = mockConstruction(SimpleXmlRpcClient.class, (client, context) ->
                when(client.execute(anyString(), any())).thenAnswer(call -> switch (answer) {
                    case "empty" -> new Vector<>();
                    case "placeholder" -> new Vector<>(List.of(new Hashtable<>(Map.of("id", 0, "name", "None found"))));
                    default -> throw new XmlRpcFaultException(0, answer);
                }))) {
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("success");
            assertThat(clients.constructed()).hasSize(1);
            assertThat(mockResponse.getStatus()).isEqualTo(200);
            assertThat(mockRequest.getAttribute("allergySearchUnavailable")).isNull();
            assertThat(mockRequest.getAttribute("allergies")).isNull();
        }
    }

    @Test
    void shouldKeepGenericMatchesWithoutRequestingBrandClasses() throws Exception {
        form.setType1(false);
        form.setType2(true);
        var generic = new Hashtable<>(Map.of("id", 8, "category", 11, "name", "Synthetic generic"));
        try (var clients = mockConstruction(SimpleXmlRpcClient.class, (client, context) ->
                when(client.execute(anyString(), any())).thenReturn(new Vector<>(List.of(generic))))) {
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("success");
            assertThat(clients.constructed()).hasSize(1);
            assertThat(mockResponse.getStatus()).isEqualTo(200);
            assertThat((Allergy[]) mockRequest.getAttribute("allergies"))
                    .extracting(Allergy::getDrugrefId).containsExactly("8");
            assertThat((Map<?, ?>) mockRequest.getAttribute("drugClasses")).isEmpty();
            assertThat(mockRequest.getAttribute("allergyClassesUnavailable")).isNull();
        }
    }

    @Test
    void shouldSkipClassLookupForBrandMatches_whenAhfsClassesAreDisabled() throws Exception {
        var settings = mock(CarlosProperties.class);
        when(settings.getProperty("allergies.include_ahfs_class_in_results", "true")).thenReturn("false");
        var brand = new Hashtable<>(Map.of("id", "9", "category", "13", "name", "Synthetic"));
        try (var properties = mockStatic(CarlosProperties.class);
             var clients = mockConstruction(SimpleXmlRpcClient.class, (client, context) ->
                     when(client.execute(anyString(), any())).thenReturn(new Vector<>(List.of(brand))))) {
            properties.when(CarlosProperties::getInstance).thenReturn(settings);
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("success");
            assertThat(clients.constructed()).hasSize(1);
            assertThat((Allergy[]) mockRequest.getAttribute("allergies"))
                    .extracting(Allergy::getDrugrefId).containsExactly("9");
            assertThat((Map<?, ?>) mockRequest.getAttribute("drugClasses")).isEmpty();
            assertThat(mockRequest.getAttribute("allergyClassesUnavailable")).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"unavailable", "serverError", "placeholder", "mixed", "empty", "zeroFault", "found"})
    void shouldKeepBrandMatchesAndWarnOnlyWhenClassLookupFails(String answer) throws Exception {
        var brand = new Hashtable<>(Map.of("id", "9", "category", "13", "name", "Synthetic"));
        var drugClass = new Hashtable<>(Map.of("id_drug", "9", "id_class", "55", "name", "Synthetic class"));
        try (var clients = mockConstruction(SimpleXmlRpcClient.class, (client, context) ->
                when(client.execute(anyString(), any())).thenAnswer(call -> {
                    if (!"list_drug_class".equals(call.getArgument(0))) {
                        return new Vector<>(List.of(brand));
                    }
                    return switch (answer) {
                        case "unavailable" -> throw new XmlRpcFaultException(42, "Unavailable");
                        case "placeholder" -> new Vector<>(List.of(new Hashtable<>(
                                Map.of("pharm_cd_form_code", "", "pharmaceutical_cd_form", "None found"))));
                        case "mixed" -> new Vector<>(List.of(drugClass, "unexpected",
                                Map.of("id_drug", 9, "id_class", 56, "name", " "),
                                Map.of("name", "Missing brand", "id_class", 55),
                                Map.of("name", "Missing class", "id_drug", 9)));
                        case "empty" -> new Vector<>();
                        case "serverError" -> throw new XmlRpcFaultException(0, "Database unavailable");
                        case "zeroFault" -> throw new XmlRpcFaultException(0, "No result");
                        default -> new Vector<>(List.of(drugClass));
                    };
                }))) {
            assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo("success");
            assertThat(clients.constructed()).hasSize(2);
            assertThat(mockResponse.getStatus()).isEqualTo(200);
            assertThat(mockRequest.getAttribute("allergySearchUnavailable")).isNull();
            assertThat((Allergy[]) mockRequest.getAttribute("allergies"))
                    .extracting(Allergy::getDescription).containsExactly("Synthetic");
            assertThat(mockRequest.getAttribute("allergyClassesUnavailable"))
                    .isEqualTo(List.of("unavailable", "serverError", "placeholder", "mixed").contains(answer)
                            ? Boolean.TRUE : null);
            Map<?, ?> classes = (Map<?, ?>) mockRequest.getAttribute("drugClasses");
            if ("found".equals(answer) || "mixed".equals(answer)) {
                assertThat(classes).hasSize(1);
                List<?> rows = (List<?>) classes.get("9");
                assertThat(rows).hasSize(1);
                assertThat((String[]) rows.getFirst()).containsExactly("55", "Synthetic class");
            } else {
                assertThat(classes).isEmpty();
            }
        }
    }
}
