/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.prescript.service;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Vector;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.stubbing.Answer;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.prescript.service.AllergenSearchService.Allergens;
import io.github.carlos_emr.carlos.prescript.service.AllergenSearchService.DrugClass;
import io.github.carlos_emr.carlos.prescript.util.SimpleXmlRpcClient;
import io.github.carlos_emr.carlos.prescript.util.XmlRpcFaultException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@DisplayName("The search for an allergen in DrugRef")
@Tag("unit")
@Tag("rx")
class AllergenSearchServiceUnitTest {

    private static final Map<String, Object> NONE_FOUND = Map.of("id", 0, "name", "None found");
    private static final Map<String, Object> BRAND = Map.of("id", "9", "category", "13", "name", "FAKE brand");
    private static final Map<String, Object> CLASS_OF_BRAND = Map.of("id_drug", "9", "id_class", "55", "name", "FAKE class");

    /** Answers that are neither a list of allergens nor the one that nothing was found. */
    static final List<Object> MALFORMED = List.of(
            Map.of(),
            rows("unexpected"),
            rows(NONE_FOUND, NONE_FOUND),
            rows(Map.of("id", 3, "category", 13)),
            rows(Map.of("id", 3, "category", 13, "name", " ")),
            rows(Map.of("category", "13", "name", "FAKE brand")),
            rows(Map.of("category", "13", "name", "FAKE brand", "id", 0)),
            rows(Map.of("id", 3, "name", "FAKE brand", "category", "invalid")));

    /** The answers of DrugRef about the classes of a brand from which one class is missing. */
    static final List<Object> INCOMPLETE_CLASSES = List.of(
            rows(Map.of("pharm_cd_form_code", "", "pharmaceutical_cd_form", "None found")),
            rows("unexpected"),
            rows(Map.of("id_drug", 9, "id_class", 56, "name", " ")),
            rows(Map.of("name", "Missing brand", "id_class", 55)),
            rows(Map.of("name", "Missing class", "id_drug", 9)));

    private final AllergenSearchService allergens = new AllergenSearchService();

    private static Vector<Object> rows(Object... rows) {
        return new Vector<>(List.of(rows));
    }

    private static MockedConstruction<SimpleXmlRpcClient> drugRef(Answer<?> answer) {
        return mockConstruction(SimpleXmlRpcClient.class,
                (client, _) -> when(client.execute(anyString(), any())).thenAnswer(answer));
    }

    /** DrugRef finds one brand and gives this answer when it is asked for the classes of it. */
    private static MockedConstruction<SimpleXmlRpcClient> drugRefWithBrand(Answer<?> classes) {
        return drugRef(call -> "list_drug_class".equals(call.getArgument(0)) ? classes.answer(call) : rows(BRAND));
    }

    private Allergens search() {
        return allergens.search("FAKE", List.of("13"));
    }

    @Test
    void shouldGiveNoResult_whenDrugRefCannotBeReached() {
        try (var _ = drugRef(_ -> {
            throw new IOException("Service unavailable");
        })) {
            assertThat(search()).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Database unavailable", "Unknown fault",
            "No method 'list_search_element_select_categories' is available"})
    void shouldGiveNoResult_whenDrugRefReportsAFault(String fault) {
        try (var _ = drugRef(_ -> {
            throw new XmlRpcFaultException(0, fault);
        })) {
            assertThat(search()).isNull();
        }
    }

    @ParameterizedTest
    @FieldSource("MALFORMED")
    void shouldGiveNoResult_whenOneRowCannotBeRead(Object answer) {
        try (var _ = drugRef(_ -> answer)) {
            assertThat(search()).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"No result", "None found"})
    void shouldFindNothing_whenDrugRefSaysSoWithAFault(String fault) {
        try (var _ = drugRef(_ -> {
            throw new XmlRpcFaultException(0, fault);
        })) {
            assertThat(search().byName()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldFindNothing_whenTheAnswerIsEmpty(boolean placeholder) {
        try (var _ = drugRef(_ -> placeholder ? rows(NONE_FOUND) : rows())) {
            assertThat(search().byName()).isEmpty();
        }
    }

    @Test
    void shouldGroupAllergensByCategory_andOrderThemByName() {
        try (var clients = drugRef(_ -> rows(Map.of("id", 8, "category", 11, "name", "FAKE salt"),
                Map.of("id", 7, "category", 14, "name", "FAKE acid"),
                Map.of("id", 6, "category", 14, "name", "FAKE salt")))) {
            Allergens found = search();

            assertThat(found.byName().values()).extracting(Allergy::getDrugrefId).containsExactly("7", "8");
            assertThat(found.byCategory()).containsOnlyKeys("11", "14");
            assertThat(found.byCategory().get("14")).extracting(Allergy::getDrugrefId).containsExactly("7", "6");
            assertThat(found.classes().byBrand()).isEmpty();
            assertThat(found.classes().complete()).isTrue();
            assertThat(clients.constructed()).as("classes are asked for brands only").hasSize(1);
        }
    }

    @Test
    void shouldNameTheClassesOfABrand() {
        try (var _ = drugRefWithBrand(_ -> rows(CLASS_OF_BRAND))) {
            Allergens found = search();

            assertThat(found.classes().byBrand())
                    .containsExactly(Map.entry("9", List.of(new DrugClass("55", "FAKE class"))));
            assertThat(found.classes().complete()).isTrue();
        }
    }

    @Test
    void shouldNotAskForClasses_whenTheClinicSwitchedThemOff() {
        CarlosProperties settings = mock(CarlosProperties.class);
        when(settings.getProperty("allergies.include_ahfs_class_in_results", "true")).thenReturn("false");
        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class);
             var clients = drugRefWithBrand(_ -> rows(CLASS_OF_BRAND))) {
            properties.when(CarlosProperties::getInstance).thenReturn(settings);

            Allergens found = search();

            assertThat(found.byName()).containsOnlyKeys("FAKE brand");
            assertThat(found.classes().byBrand()).isEmpty();
            assertThat(found.classes().complete()).isTrue();
            assertThat(clients.constructed()).hasSize(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Unavailable", "Database unavailable"})
    void shouldKeepTheBrandsAndSaySo_whenTheirClassesCannotBeRead(String fault) {
        try (var _ = drugRefWithBrand(_ -> {
            throw new XmlRpcFaultException(0, fault);
        })) {
            Allergens found = search();

            assertThat(found.byName()).containsOnlyKeys("FAKE brand");
            assertThat(found.classes().complete()).isFalse();
        }
    }

    @ParameterizedTest
    @FieldSource("INCOMPLETE_CLASSES")
    void shouldKeepTheClassesThatCanBeRead_andSaySo(Vector<Object> unreadable) {
        Vector<Object> classes = rows(CLASS_OF_BRAND);
        classes.addAll(unreadable);
        try (var _ = drugRefWithBrand(_ -> classes)) {
            Allergens found = search();

            assertThat(found.classes().byBrand().get("9")).containsExactly(new DrugClass("55", "FAKE class"));
            assertThat(found.classes().complete()).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldBeComplete_whenABrandHasNoClass(boolean fault) {
        try (var _ = drugRefWithBrand(_ -> {
            if (fault) {
                throw new XmlRpcFaultException(0, "No result");
            }
            return rows();
        })) {
            Allergens found = search();

            assertThat(found.classes().byBrand()).isEmpty();
            assertThat(found.classes().complete()).isTrue();
        }
    }
}
