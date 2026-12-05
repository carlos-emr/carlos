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
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugSearchTo1;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Hashtable;
import java.util.List;
import java.util.Vector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DrugLookUpManager} DrugRef XML-RPC payload mapping and error handling.
 *
 * @since 2026-11-29
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DrugLookUpManager Unit Tests")
@Tag("unit")
@Tag("manager")
@Tag("rx")
class DrugLookUpManagerUnitTest extends CarlosUnitTestBase {

    @Mock
    private RxDrugRef mockRxDrugRef;

    private DrugLookUpManager manager;

    @BeforeEach
    void setUp() {
        manager = new DrugLookUpManager() {
            @Override
            RxDrugRef newRxDrugRef() {
                return mockRxDrugRef;
            }
        };
    }

    @Test
    @DisplayName("should populate drug details when DrugRef XML-RPC returns String component strengths")
    @Tag("read")
    void shouldPopulateDetails_whenDrugRefReturnsXmlRpcStringComponentStrengths() throws Exception {
        Hashtable<String, Object> drug = new Hashtable<>();
        drug.put("name", "CODEINE PHOSPHATE/ ACETAMINOPHEN/ CAFFEINE");
        drug.put("product", "(EXTRA STRENGTH) ACETAMINOPHEN, CAFFEINE & 8MG CODEINE PHOSPHATE CAPLETS");
        drug.put("atc", "N02AJ06");
        drug.put("regional_identifier", "02236871");
        drug.put("drugForm", "TABLET");

        Vector<Hashtable<String, Object>> components = new Vector<>();
        components.add(component("CODEINE PHOSPHATE", "8.0", "MG"));
        components.add(component("ACETAMINOPHEN", "500.0", "MG"));
        components.add(component("CAFFEINE", "15.0", "MG"));
        drug.put("components", components);

        Hashtable<String, Object> generic = new Hashtable<>();
        generic.put("id", 42582);
        generic.put("category", 12);
        generic.put("name", "CODEINE PHOSPHATE/ ACETAMINOPHEN/ CAFFEINE");

        when(mockRxDrugRef.getDrug2("26746", true)).thenReturn(drug);
        when(mockRxDrugRef.getGenericName("26746")).thenReturn(generic);

        DrugSearchTo1 result = manager.details(" 0026746 ");

        assertThat(result).isNotNull();
        assertThat(result.getName())
            .isEqualTo("(EXTRA STRENGTH) ACETAMINOPHEN, CAFFEINE & 8MG CODEINE PHOSPHATE CAPLETS");
        assertThat(result.getAtc()).isEqualTo("N02AJ06");
        assertThat(result.getRegionalId()).isEqualTo(2236871);
        assertThat(result.getForm()).isEqualTo("TABLET");
        assertThat(result.getGenericName()).isEqualTo("CODEINE PHOSPHATE/ ACETAMINOPHEN/ CAFFEINE");
        assertThat(result.getComponents()).hasSize(3);
        assertThat(result.getComponents().get(0).getName()).isEqualTo("CODEINE PHOSPHATE");
        assertThat(result.getComponents().get(0).getStrength()).isEqualTo(8.0d);
        assertThat(result.getComponents().get(0).getUnit()).isEqualTo("MG");
        assertThat(result.getComponents().get(1).getStrength()).isEqualTo(500.0d);
        assertThat(result.getComponents().get(2).getStrength()).isEqualTo(15.0d);
    }

    @Test
    @DisplayName("should fall back to ingredient and product names when generic name or product is absent")
    @Tag("read")
    void shouldFallBackToIngredientName_whenGenericNameIsNoneFoundAndRegionalIdIsBlank() throws Exception {
        Hashtable<String, Object> drug = new Hashtable<>();
        drug.put("name", "ACETAMINOPHEN");
        drug.put("product", "");
        drug.put("atc", "N02BE01");
        drug.put("regional_identifier", "");
        drug.put("drugForm", "TABLET");

        Vector<Hashtable<String, Object>> components = new Vector<>();
        components.add(component("ACETAMINOPHEN", 325, "MG"));
        drug.put("components", components);

        Hashtable<String, Object> generic = new Hashtable<>();
        generic.put("id", "0");
        generic.put("name", "None found");

        when(mockRxDrugRef.getDrug2("500", true)).thenReturn(drug);
        when(mockRxDrugRef.getGenericName("500")).thenReturn(generic);

        DrugSearchTo1 result = manager.details("500");

        assertThat(result).isNotNull();
        assertThat(result.getName()).isEqualTo("ACETAMINOPHEN");
        assertThat(result.getRegionalId()).isNull();
        assertThat(result.getGenericName()).isEqualTo("ACETAMINOPHEN");
        assertThat(result.getComponents()).singleElement().satisfies(comp -> {
            assertThat(comp.getStrength()).isEqualTo(325.0d);
            assertThat(comp.getUnit()).isEqualTo("MG");
        });
    }

    @Test
    @DisplayName("should ignore non-finite or malformed component strengths and out-of-range numeric IDs")
    @Tag("read")
    void shouldIgnoreMalformedStrengthsAndOutOfRangeRegionalIds_whenPopulatingDetails() throws Exception {
        Hashtable<String, Object> drug = new Hashtable<>();
        drug.put("product", "TEST COMPOUND");
        drug.put("regional_identifier", Long.MAX_VALUE);
        Vector<Hashtable<String, Object>> components = new Vector<>();
        components.add(component("   ", "NaN", "MG"));
        components.add(component("ING-INF", Double.POSITIVE_INFINITY, "MG"));
        components.add(component("ING-TEXT", "not-a-number", "ML"));
        drug.put("components", components);

        when(mockRxDrugRef.getDrug2("77", true)).thenReturn(drug);
        when(mockRxDrugRef.getGenericName("77")).thenReturn(null);

        DrugSearchTo1 result = manager.details("77");

        assertThat(result).isNotNull();
        assertThat(result.getRegionalId()).isNull();
        assertThat(result.getGenericName()).isEqualTo("TEST COMPOUND");
        assertThat(result.getComponents())
            .hasSize(3)
            .extracting(DrugSearchTo1.DrugComponentTo1::getStrength)
            .containsExactly(null, null, null);

        DrugSearchTo1 fractionalRegional = new DrugSearchTo1();
        Hashtable<String, Object> fractionalTable = new Hashtable<>();
        fractionalTable.put("product", "   ");
        fractionalTable.put("name", "   ");
        fractionalTable.put("regional_identifier", 12.5d);
        Vector<Object> mixedComponents = new Vector<>();
        mixedComponents.add("non-map-entry");
        mixedComponents.add(component("INGREDIENT B", 500.0d, "MG"));
        fractionalTable.put("components", mixedComponents);
        manager.extractAndPopulateDetails(fractionalRegional, fractionalTable, " 77 ");
        assertThat(fractionalRegional.getName()).isEqualTo("   ");
        assertThat(fractionalRegional.getRegionalId()).isNull();
        assertThat(fractionalRegional.getComponents()).hasSize(2);
        assertThat(fractionalRegional.getComponents().get(0).getStrength()).isNull();
        assertThat(fractionalRegional.getComponents().get(1).getName()).isEqualTo("INGREDIENT B");
        verify(mockRxDrugRef, times(2)).getGenericName("77");

        manager.extractAndPopulateDetails(null, fractionalTable, "77");
        manager.extractAndPopulateDetails(fractionalRegional, null, "77");

        DrugSearchTo1 integralNumbers = new DrugSearchTo1();
        Hashtable<String, Object> shortTable = new Hashtable<>();
        shortTable.put("regional_identifier", Short.valueOf((short) 123));
        manager.extractAndPopulateDetails(integralNumbers, shortTable, "0");
        assertThat(integralNumbers.getRegionalId()).isEqualTo(123);

        Hashtable<String, Object> doubleTable = new Hashtable<>();
        doubleTable.put("regional_identifier", 456.0d);
        manager.extractAndPopulateDetails(integralNumbers, doubleTable, "-5");
        assertThat(integralNumbers.getRegionalId()).isEqualTo(456);

        Hashtable<String, Object> longTable = new Hashtable<>();
        longTable.put("regional_identifier", 789L);
        manager.extractAndPopulateDetails(integralNumbers, longTable, "not-an-id");
        assertThat(integralNumbers.getRegionalId()).isEqualTo(789);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "0", "-1", "abc", "999999999999999999"})
    @DisplayName("should return null without calling DrugRef when detail ID is invalid")
    @Tag("read")
    void shouldReturnNull_whenDetailIdIsInvalid(String invalidId) throws Exception {
        assertThat(manager.details(invalidId)).isNull();
        verifyNoInteractions(mockRxDrugRef);
    }

    @Test
    @DisplayName("should return null when DrugRef returns null or empty record")
    @Tag("read")
    void shouldReturnNull_whenDrugRefReturnsNullOrEmptyRecord() throws Exception {
        when(mockRxDrugRef.getDrug2("99999", true)).thenReturn(null);
        when(mockRxDrugRef.getDrug2("99998", true)).thenReturn(new Hashtable<>());

        assertThat(manager.details("99999")).isNull();
        assertThat(manager.details("99998")).isNull();
    }

    @Test
    @DisplayName("should filter DrugRef None found placeholder rows and map valid search results without errors")
    @Tag("read")
    void shouldReturnEmptyOrMappedList_whenSearchEndpointsReturnPlaceholderOrMatches() throws Exception {
        Vector<Object> noneFoundVector = new Vector<>();
        Hashtable<String, Object> placeholder = new Hashtable<>();
        placeholder.put("id", "0");
        placeholder.put("category", "");
        placeholder.put("name", "None found");
        noneFoundVector.add(placeholder);
        noneFoundVector.add("non-map-row");

        Vector<Hashtable<String, Object>> populatedVector = new Vector<>();
        Hashtable<String, Object> validRow = new Hashtable<>();
        validRow.put("id", (byte) 42);
        validRow.put("category", 13);
        validRow.put("name", "ACETAMINOPHEN 500MG");
        validRow.put("isInactive", Boolean.FALSE);
        populatedVector.add(validRow);

        when(mockRxDrugRef.list_drug_element3("zzznone", false)).thenReturn(noneFoundVector);
        when(mockRxDrugRef.list_drug_element("zzznone")).thenReturn(noneFoundVector);
        when(mockRxDrugRef.list_brands_from_element("42")).thenReturn(populatedVector);

        try (LogCapture capture = LogCapture.forLogger(DrugLookUpManager.class)) {
            assertThat(manager.search("zzznone")).isEmpty();
            assertThat(manager.fullSearch("zzznone")).isEmpty();
            assertThat(manager.search("   ")).isEmpty();
            assertThat(manager.fullSearch(null)).isEmpty();
            assertThat(manager.searchByElement("not-an-id")).isEmpty();
            assertThat(manager.searchByElement("0")).isEmpty();

            List<DrugSearchTo1> brands = manager.searchByElement(" 42 ");
            assertThat(brands).singleElement().satisfies(drug -> {
                assertThat(drug.getId()).isEqualTo(42);
                assertThat(drug.getCategory()).isEqualTo(13);
                assertThat(drug.getName()).isEqualTo("ACETAMINOPHEN 500MG");
                assertThat(drug.getActive()).isTrue();
            });
            assertThat(capture.messages()).isEmpty();
        }
    }

    @Test
    @DisplayName("should return null and log fixed error messages when fullSearch or searchByElement throws fault exception")
    @Tag("read")
    void shouldReturnNull_whenSearchBackendThrowsFaultException() throws Exception {
        when(mockRxDrugRef.list_drug_element("secret-full-query"))
            .thenThrow(new IllegalStateException("DrugRef: no result (fault code 0) for 'list_search_element'"));
        when(mockRxDrugRef.list_brands_from_element("10"))
            .thenThrow(new IllegalStateException("DrugRef: no result (fault code 0) for 'list_brands_from_element'"));

        try (LogCapture capture = LogCapture.forLogger(DrugLookUpManager.class)) {
            assertThat(manager.fullSearch("secret-full-query")).isNull();
            assertThat(manager.searchByElement("10")).isNull();
            assertThat(capture.messages())
                .containsExactly("Drug lookup fullSearch failed", "Drug lookup searchByElement failed")
                .allSatisfy(msg -> assertThat(msg).doesNotContain("secret-full-query", "10"));
            assertThat(capture.events())
                .allSatisfy(event -> assertThat(event.getThrown().getMessage())
                    .doesNotContain("secret-full-query", "10"));
        }
    }

    @Test
    @DisplayName("should log readable error message without query text when search fails")
    @Tag("read")
    void shouldLogReadableErrorWithoutQueryText_whenSearchFails() throws Exception {
        when(mockRxDrugRef.list_drug_element3("secret-drug-query", false))
            .thenThrow(new IllegalStateException("xmlrpc offline"));

        try (LogCapture capture = LogCapture.forLogger(DrugLookUpManager.class)) {
            assertThat(manager.search("secret-drug-query")).isNull();
            assertThat(capture.messages())
                .containsExactly("Drug lookup search failed")
                .allSatisfy(msg -> assertThat(msg)
                    .doesNotContain("secret-drug-query", "[Ljava.lang.StackTraceElement;"));
            assertThat(capture.events().get(0).getThrown())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("secret-drug-query");
        }
    }

    private static Hashtable<String, Object> component(String name, Object strength, String unit) {
        Hashtable<String, Object> table = new Hashtable<>();
        table.put("name", name);
        table.put("strength", strength);
        table.put("unit", unit);
        return table;
    }
}
