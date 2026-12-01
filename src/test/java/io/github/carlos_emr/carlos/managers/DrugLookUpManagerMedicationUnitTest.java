/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugSearchTo1;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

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
        for (String badStrength : List.of("0", "0.0", "-5", "1e-400")) {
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
}
