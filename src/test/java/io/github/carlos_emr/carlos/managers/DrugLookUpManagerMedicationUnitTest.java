/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugSearchTo1;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Vector;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

@Tag("unit")
class DrugLookUpManagerMedicationUnitTest {
    @Test
    void shouldDistinguishAnUnevaluatedSearchResultFromACompleteOrEmptyIngredientList() {
        var complete = new DrugSearchTo1();
        assertThat(complete.getComponentDataComplete()).isNull();
        DrugLookUpManager.populateComponents(complete, List.of(Map.of("name", "First", "unit", "mg", "strength", "10")));
        assertThat(complete.getComponentDataComplete()).isTrue();
        assertThat(complete.getComponents().getFirst().getRawStrength()).isEqualTo("10");
        var precise = new DrugSearchTo1();
        DrugLookUpManager.populateComponents(precise, List.of(Map.of("name", "First", "unit", "mg",
                "strength", "1.00000000000000001")));
        assertThat(precise.getComponents().getFirst().getStrength()).isEqualTo(1d);
        assertThat(precise.getComponents().getFirst().getRawStrength()).isEqualTo("1.00000000000000001");
        var empty = new DrugSearchTo1();
        DrugLookUpManager.populateComponents(empty, List.of());
        assertThat(empty.getComponentDataComplete()).isFalse();
    }

    @Test
    void retainsOrderAndRecordedUnitsFromXmlRpcComponents() {
        var result = new DrugSearchTo1();
        DrugLookUpManager.populateComponents(result, List.of(
                Map.of("name", "First", "strength", 250.0d, "unit", "mg/5 mL"),
                Map.of("name", "Second", "strength", "62.50", "unit", "mg/5 mL"),
                Map.of("name", "Third", "strength", "unavailable", "unit", "IU"),
                Map.of("name", "Fourth", "unit", "mL")));
        assertThat(result.getComponents()).extracting(DrugSearchTo1.DrugComponentTo1::getStrength)
                .containsExactly(250.0d, 62.5d, null, null);
        assertThat(result.getComponents()).extracting(DrugSearchTo1.DrugComponentTo1::getUnit)
                .containsExactly("mg/5 mL", "mg/5 mL", "IU", "mL");
        assertThat(result.getComponents().get(2).getRawStrength()).isEqualTo("unavailable");
        assertThat(result.getComponentDataComplete()).isFalse();
    }

    @Test
    void shouldRejectNonPositiveOrUnderflowedComponentStrengths_whenPopulatingComponents() {
        for (String badStrength : List.of("0", "0.0", "-5", "1e-400", "1e400")) {
            var searchTo = new DrugSearchTo1();
            DrugLookUpManager.populateComponents(
                    searchTo,
                    List.of(Map.of("name", "Active", "strength", badStrength, "unit", "mg")));
            assertThat(searchTo.getComponentDataComplete()).as(badStrength).isFalse();
            assertThat(searchTo.getComponents()).singleElement().satisfies(component -> {
                assertThat(component.getStrength()).isNull();
                assertThat(component.getRawStrength()).isEqualTo(badStrength);
            });
        }
    }

    @Test
    void shouldLeaveCompletenessUnknown_whenComponentsPayloadIsNullOrNonIterable() {
        var nullResult = new DrugSearchTo1();
        DrugLookUpManager.populateComponents(nullResult, null);
        assertThat(nullResult.getComponentDataComplete()).isNull();
        assertThat(nullResult.getComponents()).isEmpty();

        var scalarResult = new DrugSearchTo1();
        DrugLookUpManager.populateComponents(scalarResult, "not-iterable");
        assertThat(scalarResult.getComponentDataComplete()).isNull();
        assertThat(scalarResult.getComponents()).isEmpty();
    }

    @Test
    void shouldMarkIncomplete_whenComponentEntryIsNotMapOrHasBlankFields() {
        var result = new DrugSearchTo1();
        DrugLookUpManager.populateComponents(result, List.of(
                "not-a-map",
                Map.of("name", "   ", "strength", 5, "unit", "mg"),
                Map.of("name", "ValidName", "strength", 10, "unit", "  "),
                Map.of("name", 123, "strength", true, "unit", 456)));

        assertThat(result.getComponentDataComplete()).isFalse();
        assertThat(result.getComponents()).hasSize(4);
        assertThat(result.getComponents().get(0).getName()).isNull();
        assertThat(result.getComponents().get(1).getStrength()).isEqualTo(5.0d);
        assertThat(result.getComponents().get(3).getRawStrength()).isNull();
    }

    @Test
    void shouldResolveGenericNameFallbacks_whenExtractingDrugDetails() throws Exception {
        DrugLookUpManager manager = new DrugLookUpManager();
        Hashtable<String, Object> raw = new Hashtable<>();
        raw.put("atc", "J01CA04");
        raw.put("regional_identifier", "12345678");
        raw.put("drugForm", "TABLET");
        raw.put("product", "BRANDEX");
        Vector<Map<String, Object>> components = new Vector<>();
        components.add(Map.of("name", "   ", "strength", "250", "unit", "mg"));
        components.add(Map.of("name", "AMOXICILLIN", "strength", "250", "unit", "mg"));
        raw.put("components", components);

        try (MockedConstruction<RxDrugRef> drugRef = mockConstruction(RxDrugRef.class, (mock, ctx) -> {
            when(mock.getGenericName("1")).thenReturn(null);
            Hashtable<String, Object> noneFound = new Hashtable<>();
            noneFound.put("name", "None Found");
            when(mock.getGenericName("2")).thenReturn(noneFound);
            Hashtable<String, Object> valid = new Hashtable<>();
            valid.put("name", "EXPLICIT GENERIC");
            when(mock.getGenericName("3")).thenReturn(valid);
        })) {
            var fromNull = new DrugSearchTo1();
            manager.extractAndPopulateDetails(fromNull, raw, "1");
            assertThat(fromNull.getGenericName()).isEqualTo("AMOXICILLIN");

            var noNamedComponents = new Hashtable<>(raw);
            noNamedComponents.put("components", new Vector<>(List.of(Map.of("name", "  ", "strength", "10", "unit", "mg"))));
            var fromProduct = new DrugSearchTo1();
            manager.extractAndPopulateDetails(fromProduct, noNamedComponents, "2");
            assertThat(fromProduct.getGenericName()).isEqualTo("BRANDEX");

            var fromExplicit = new DrugSearchTo1();
            manager.extractAndPopulateDetails(fromExplicit, raw, "3");
            assertThat(fromExplicit.getGenericName()).isEqualTo("EXPLICIT GENERIC");
        }
    }
    @Test
    void shouldMapEachDrugRefRow_whenSearchSucceeds() {
        Hashtable<String, Object> row = new Hashtable<>();
        row.put("name", "AMOXICILLIN 250 MG");
        row.put("isInactive", Boolean.TRUE);
        row.put("id", 42);
        row.put("category", 13);
        try (MockedConstruction<RxDrugRef> drugRef = mockConstruction(RxDrugRef.class, (mock, ctx) ->
                when(mock.list_drug_element3("amox", false)).thenReturn(new Vector<>(List.of(row))))) {
            List<DrugSearchTo1> results = new DrugLookUpManager().search("amox");

            assertThat(drugRef.constructed()).hasSize(1);
            assertThat(results).singleElement().satisfies(drug -> {
                assertThat(drug.getName()).isEqualTo("AMOXICILLIN 250 MG");
                assertThat(drug.getActive()).isFalse();
                assertThat(drug.getId()).isEqualTo(42);
                assertThat(drug.getCategory()).isEqualTo(13);
            });
        }
    }

    @Test
    void shouldRedactQueryFromLogsAndReturnNull_whenDrugRefSearchFails() {
        try (LogCapture logs = LogCapture.forLogger(DrugLookUpManager.class);
             MockedConstruction<RxDrugRef> drugRef = mockConstruction(RxDrugRef.class, (mock, ctx) -> {
                 var failure = new IllegalStateException("lookup failed for FAKE-QUERY");
                 when(mock.list_drug_element3("FAKE-QUERY", false)).thenThrow(failure);
                 when(mock.list_drug_element("FAKE-QUERY")).thenThrow(failure);
                 when(mock.list_brands_from_element("FAKE-QUERY")).thenThrow(failure);
             })) {
            var manager = new DrugLookUpManager();
            assertThat(manager.search("FAKE-QUERY")).isNull();
            assertThat(manager.fullSearch("FAKE-QUERY")).isNull();
            assertThat(manager.searchByElement("FAKE-QUERY")).isNull();
            assertThat(drugRef.constructed()).hasSize(3);
            assertThat(logs.events()).hasSize(3).allSatisfy(event -> {
                assertThat(event.getMessage().getFormattedMessage()).doesNotContain("FAKE-QUERY");
                assertThat(event.getThrown()).hasMessageContaining("IllegalStateException")
                        .hasMessageNotContaining("FAKE-QUERY");
            });
        }
    }
}
