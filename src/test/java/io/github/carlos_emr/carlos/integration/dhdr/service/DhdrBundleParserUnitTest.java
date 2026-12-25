/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrBundlePage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrDispenseEvent;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrDosage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrOutcomeIssue;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reading DHDR replies in the current document-Bundle shape and in the older shape that returns
 * the dispenses themselves. Every fixture is synthetic: the names begin with FAKE and the health
 * card number is not a real one.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@ExtendWith(MockInvocationReleaseExtension.class)
class DhdrBundleParserUnitTest {

    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");

    private final DhdrBundleParser parser = new DhdrBundleParser(new DhdrOperationOutcomeParser(), TORONTO);

    /** One document of the current shape: the dispense points at everything by urn:uuid. */
    private static String document(String suffix, String whenPrepared, String generic, String strength,
            String form, String din) {
        return """
            {"resourceType":"Bundle","id":"doc-%1$s","type":"document",
             "identifier":{"system":"https://example.test/documents","value":"D-%1$s"},
             "entry":[
              {"fullUrl":"urn:uuid:AAAAAAAA-0000-0000-0000-00000000000%1$s","resource":{"resourceType":"Composition","status":"final",
                "type":{"coding":[{"system":"http://loinc.org","code":"29550-1"}]},"date":"2026-01-01","title":"FAKE","author":[{"display":"FAKE"}]}},
              {"fullUrl":"urn:uuid:pat-%1$s","resource":{"resourceType":"Patient",
                "identifier":[{"system":"https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn","value":"9999999999"}],
                "name":[{"use":"official","family":"FAKE-Tester","given":["FAKE-Ada","FAKE-May"]}],
                "gender":"female","birthDate":"1980-02-29"}},
              {"fullUrl":"urn:uuid:med-%1$s","resource":{"resourceType":"Medication",
                "code":{"coding":[
                  {"system":"https://fhir.infoway-inforoute.ca/CodeSystem/ca-drug-gen-name","code":"G","display":"%3$s"},
                  {"system":"http://hl7.org/fhir/NamingSystem/ca-hc-din","code":"%6$s"}]},
                "form":{"text":"%5$s"},
                "extension":[{"url":"http://ehealthontario.ca/fhir/StructureDefinition/ext-medication-strength-description","valueString":"%4$s"}]}},
              {"fullUrl":"urn:uuid:prac-%1$s","resource":{"resourceType":"Practitioner",
                "identifier":[{"system":"https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-physician","value":"00001"}],
                "name":[{"family":"FAKE-Prescriber","given":["FAKE-Pat"]}]}},
              {"fullUrl":"urn:uuid:role-%1$s","resource":{"resourceType":"PractitionerRole",
                "practitioner":{"reference":"urn:uuid:prac-%1$s"},
                "telecom":[{"system":"phone","value":"555-0100"}]}},
              {"fullUrl":"urn:uuid:req-%1$s","resource":{"resourceType":"MedicationRequest","status":"active","intent":"order",
                "subject":{"reference":"urn:uuid:pat-%1$s"},"medicationReference":{"reference":"urn:uuid:med-%1$s"},
                "requester":{"reference":"urn:uuid:role-%1$s"},
                "reasonCode":[{"text":"FAKE reason"}]}},
              {"fullUrl":"urn:uuid:pharmacist-%1$s","resource":{"resourceType":"Practitioner","name":[{"family":"FAKE-Pharmacist","given":["FAKE-Lee"]}]}},
              {"fullUrl":"urn:uuid:pharmacy-%1$s","resource":{"resourceType":"Organization","name":"FAKE Pharmacy",
                "telecom":[{"system":"phone","value":"555-0101"},{"system":"fax","value":"555-0102"}]}},
              {"fullUrl":"urn:uuid:perf-%1$s","resource":{"resourceType":"PractitionerRole",
                "practitioner":{"reference":"urn:uuid:pharmacist-%1$s"},"organization":{"reference":"urn:uuid:pharmacy-%1$s"}}},
              {"fullUrl":"urn:uuid:disp-%1$s","resource":{"resourceType":"MedicationDispense","id":"disp-%1$s","status":"completed",
                "category":{"coding":[{"code":"drug"}]},
                "identifier":[{"value":"RX-%1$s"}],
                "medicationReference":{"reference":"URN:UUID:MED-%1$s"},
                "subject":{"reference":"urn:uuid:pat-%1$s"},
                "authorizingPrescription":[{"reference":"urn:uuid:req-%1$s"}],
                "performer":[{"actor":{"reference":"urn:uuid:perf-%1$s"}}],
                "quantity":{"value":30,"unit":"TAB"},
                "daysSupply":{"value":30,"unit":"days"},
                "whenPrepared":"%2$s",
                "dosageInstruction":[{"text":"FAKE take one daily","timing":{"repeat":{"frequency":1,"period":1,"periodUnit":"d"}},
                  "doseAndRate":[{"doseQuantity":{"value":1,"unit":"TAB"}}]}],
                "extension":[{"url":"http://ehealthontario.ca/fhir/StructureDefinition/ca-on-medications-ext-refills-remaining","valueInteger":2}]}}
             ]}
            """.formatted(suffix, whenPrepared, generic, strength, form, din);
    }

    private static String searchset(String nextLink, String... documents) {
        StringBuilder entries = new StringBuilder();
        for (int i = 0; i < documents.length; i++) {
            if (i > 0) {
                entries.append(',');
            }
            entries.append("{\"fullUrl\":\"urn:uuid:outer-").append(i).append("\",\"resource\":")
                    .append(documents[i]).append('}');
        }
        String links = nextLink == null ? "" : "\"link\":[{\"relation\":\"next\",\"url\":\"" + nextLink + "\"}],";
        return "{\"resourceType\":\"Bundle\",\"id\":\"result-1\",\"type\":\"searchset\"," + links
                + "\"entry\":[" + entries + "]}";
    }

    @Test
    @DisplayName("should read every displayed item of a current-shape document")
    void shouldReadEveryItem_fromDocumentBundle() {
        DhdrBundlePage page = parser.parse(searchset(null,
                document("1", "2026-03-04", "FAKEDRUGINE", "10 MG", "TABLET", "00000001")));

        assertThat(page.readable()).isTrue();
        assertThat(page.bundleId()).isEqualTo("result-1");
        assertThat(page.documentIds()).containsExactly("doc-1 [https://example.test/documents|D-1]");
        assertThat(page.dispenseRefs()).containsExactly("MedicationDispense/disp-1");
        assertThat(page.nextLink()).isNull();
        assertThat(page.events()).hasSize(1);

        DhdrDispenseEvent event = page.events().get(0);
        assertThat(event.pharmacyService()).isFalse();
        assertThat(event.category()).isEqualTo("drug");
        assertThat(event.dispensed().date()).isEqualTo(LocalDate.of(2026, 3, 4));
        assertThat(event.dispensed().display()).isEqualTo("2026-03-04");
        assertThat(event.genericName()).isEqualTo("FAKEDRUGINE");
        assertThat(event.strength()).isEqualTo("10 MG");
        assertThat(event.strengthIsProductDescription()).isFalse();
        assertThat(event.dosageForm()).isEqualTo("TABLET");
        assertThat(event.drugIdentifier()).isEqualTo("00000001");
        assertThat(event.drugIdentifierType()).isEqualTo(DhdrDispenseEvent.DrugIdentifierType.DIN);
        assertThat(event.quantity().value()).isEqualByComparingTo(new BigDecimal("30"));
        assertThat(event.quantity().unit()).isEqualTo("TAB");
        assertThat(event.refillsRemaining()).isEqualTo("2");
        assertThat(event.dosages()).hasSize(1);
        assertThat(event.dosages().get(0).text()).isEqualTo("FAKE take one daily");
        assertThat(event.dosages().get(0).frequency()).isNotNull();
        assertThat(event.prescriber().firstName()).isEqualTo("FAKE-Pat");
        assertThat(event.prescriber().lastName()).isEqualTo("FAKE-Prescriber");
        assertThat(event.prescriber().phone()).isEqualTo("555-0100");
        assertThat(event.prescriber().identifier()).isEqualTo("00001");
        assertThat(event.reasonsForUse()).containsExactly("FAKE reason");
        assertThat(event.pharmacistName()).isEqualTo("FAKE-Lee FAKE-Pharmacist");
        assertThat(event.pharmacy().name()).isEqualTo("FAKE Pharmacy");
        assertThat(event.pharmacy().phone()).isEqualTo("555-0101");
        assertThat(event.pharmacy().fax()).isEqualTo("555-0102");
        assertThat(event.rxNumbers()).containsExactly("RX-1");
        assertThat(event.patient().givenNames()).containsExactly("FAKE-Ada", "FAKE-May");
        assertThat(event.patient().familyName()).isEqualTo("FAKE-Tester");
        assertThat(event.patient().healthCardNumber()).isEqualTo("9999999999");
        assertThat(event.patient().gender()).isEqualTo("female");
        assertThat(event.patient().birthDate()).isEqualTo(LocalDate.of(1980, 2, 29));
        assertThat(event.groupKey()).isEqualTo("drug|fakedrugine|10 mg|tablet");
    }

    @Test
    @DisplayName("should keep the precision a date was given in and show a time in the clinic's zone")
    void shouldKeepDatePrecision_forEachForm() {
        DhdrBundlePage page = parser.parse(searchset(null,
                document("1", "2026", "A", "1 MG", "TABLET", "00000001"),
                document("2", "2026-05", "B", "1 MG", "TABLET", "00000002"),
                document("3", "2026-05-06T14:30:00Z", "C", "1 MG", "TABLET", "00000003")));

        assertThat(page.events()).extracting(event -> event.dispensed().display())
                .containsExactly("2026", "2026-05", "2026-05-06 10:30");
        assertThat(page.events()).extracting(event -> event.dispensed().date())
                .containsExactly(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 6));
    }

    /** One dispense of the older shape, whose contained Medication holds these JSON members. */
    private DhdrDispenseEvent product(String members) {
        return parser.parse("""
            {"resourceType":"Bundle","type":"searchset","entry":[{"resource":{"resourceType":"MedicationDispense",
             "id":"1","status":"completed","medicationReference":{"reference":"#m"},"contained":[
              {"resourceType":"Substance","id":"s","code":{"coding":[{"code":"1"},{"code":"2","display":"FAKE-THREE"}]}},
              {"resourceType":"Medication","id":"m",%s}]}}]}
            """.formatted(members)).events().get(0);
    }

    private static final String DIN_CODING =
            "{\"system\":\"http://hl7.org/fhir/NamingSystem/ca-hc-din\",\"code\":\"00000001\"%s}";
    private static final String CCDD_CODING = "{\"system\":\"https://fhir.infoway-inforoute.ca/CodeSystem/hc-ccdd\","
            + "\"code\":\"1\",\"display\":\"FAKEDRUGINE 5 mg tablet\"}";

    @Test
    @DisplayName("should keep the brand name of the DIN apart from the generic name, and never group by it")
    void shouldReadProductName_apartFromGenericName() {
        String brand = DIN_CODING.formatted(",\"display\":\"FAKE-BRAND\"");
        DhdrDispenseEvent both = parser.parse(searchset(null,
                document("1", "2026-01-01", "FAKEDRUGINE", "10 MG", "TABLET", "00000001")
                        .replace(DIN_CODING.formatted(""), brand))).events().get(0);

        assertThat(both.genericName()).isEqualTo("FAKEDRUGINE");
        assertThat(both.productName()).isEqualTo("FAKE-BRAND");
        assertThat(both.groupKey()).isEqualTo("drug|fakedrugine|10 mg|tablet");

        // The Ontario profile makes the brand name mandatory and the generic name and the text optional.
        DhdrDispenseEvent brandOnly = product("\"code\":{\"coding\":[" + CCDD_CODING + "," + brand + "]},"
                + "\"form\":{\"text\":\"tablet\"},\"amount\":{\"numerator\":{\"value\":5,\"unit\":\"mg\"}}");

        assertThat(brandOnly.productName()).isEqualTo("FAKE-BRAND");
        assertThat(brandOnly.genericName()).isNull();
        assertThat(brandOnly.strength()).isEqualTo("5 mg");
        assertThat(brandOnly.groupKey()).startsWith("single|");
    }

    @Test
    @DisplayName("should name the product by its PIN or its drug data set text when the DIN carries no name")
    void shouldReadProductName_fromPinOrDataSet() {
        assertThat(product("\"code\":{\"coding\":[" + CCDD_CODING + "," + DIN_CODING.formatted("") + "]}")
                .productName()).isEqualTo("FAKEDRUGINE 5 mg tablet");
        assertThat(product("\"code\":{\"coding\":[" + CCDD_CODING + ",{\"system\":"
                + "\"http://ehealthontario.ca/fhir/NamingSystem/ca-on-local-pin\",\"code\":\"09999999\","
                + "\"display\":\"FAKE COMPOUND CREAM\"}]}").productName()).isEqualTo("FAKE COMPOUND CREAM");

        // Ontario's older examples give the brand name under the data set's older system name.
        DhdrDispenseEvent older = product("\"code\":{\"coding\":[{\"system\":"
                + "\"https://fhir.infoway-inforoute.ca/CodeSystem/canadianclinicaldrugdataset\",\"code\":\"1\","
                + "\"display\":\"FAKE-BRAND\"}]}");
        assertThat(older.productName()).isEqualTo("FAKE-BRAND");
        assertThat(older.strength()).isNull();
        assertThat(product("\"code\":{\"text\":\"FAKEDRUGINE\"}").productName()).isNull();
    }

    @Test
    @DisplayName("should list each ingredient of a compound with its own strength")
    void shouldReadIngredients_ofCompound() {
        DhdrDispenseEvent compound = product("""
            "code":{"text":"FAKE cream"},"ingredient":[
              {"itemCodeableConcept":{"text":"FAKE-ONE"},"strength":{"numerator":{"value":1,"unit":"%"}}},
              {"itemCodeableConcept":{"coding":[{"display":"FAKE-TWO"}]}},
              {"itemReference":{"reference":"#s"},
               "strength":{"numerator":{"value":2,"unit":"mg"},"denominator":{"value":1,"unit":"mL"}}},
              {"itemReference":{"reference":"#none","display":"FAKE-FOUR"}},
              {"strength":{"numerator":{"value":9,"unit":"mg"}},"itemCodeableConcept":{"coding":[{"code":"9"}]}}]
            """);

        assertThat(compound.ingredients())
                .containsExactly("FAKE-ONE 1 %", "FAKE-TWO", "FAKE-THREE 2 mg / 1 mL", "FAKE-FOUR");
        assertThat(compound.genericName()).isEqualTo("FAKE cream");
        assertThat(product("\"code\":{\"text\":\"FAKEDRUGINE\"}").ingredients()).isEmpty();
    }

    /** The dosage instructions of one dispense, each given as its JSON members. */
    private List<DhdrDosage> dosages(String... instructions) {
        return parser.parse("""
            {"resourceType":"Bundle","type":"searchset","entry":[{"resource":{"resourceType":"MedicationDispense",
             "id":"1","status":"completed","dosageInstruction":[{%s}]}}]}
            """.formatted(String.join("},{", instructions))).events().get(0).dosages();
    }

    @Test
    @DisplayName("should say which end of a dose range was sent when the other is missing")
    void shouldReadDoseLimit_whenRangeHasOneEnd() {
        String range = "\"doseAndRate\":[{\"doseRange\":{%s}}]";
        String low = "\"low\":{\"value\":1,\"unit\":\"tablet\"}";
        String high = "\"high\":{\"value\":4,\"unit\":\"tablet\"}";

        List<DhdrDosage> dosages = dosages(range.formatted(high), range.formatted(low),
                range.formatted(low + "," + high),
                "\"doseAndRate\":[{\"doseQuantity\":{\"value\":2,\"unit\":\"tablet\"}}]");

        assertThat(dosages).extracting(DhdrDosage::dose)
                .containsExactly("4 tablet", "1 tablet", "1 to 4 tablet", "2 tablet");
        assertThat(dosages).extracting(DhdrDosage::doseLimit)
                .containsExactly(DhdrDosage.DoseLimit.UP_TO, DhdrDosage.DoseLimit.AT_LEAST, null, null);
    }

    @Test
    @DisplayName("should read the maximum dose with its comparator, and the additional instructions")
    void shouldReadMaximumDose_andAdditionalInstructions() {
        List<DhdrDosage> dosages = dosages("""
            "text":"FAKE take when sore",
            "maxDosePerPeriod":{"numerator":{"comparator":"<=","value":8,"unit":"tablet"},"denominator":{"value":1,"unit":"day"}},
            "additionalInstruction":[{"text":"FAKE with food"},{"coding":[{"display":"FAKE no alcohol"}]},{}]
            """, "\"maxDosePerPeriod\":{\"numerator\":{\"value\":3,\"unit\":\"g\"},\"denominator\":{\"value\":24,\"unit\":\"hours\"}}",
                "\"additionalInstruction\":[{\"text\":\"FAKE shake well\"}]", "\"sequence\":4");

        assertThat(dosages).extracting(DhdrDosage::maximumDose)
                .containsExactly("<= 8 tablet / 1 day", "3 g / 24 hours", null);
        assertThat(dosages.get(0).additionalInstructions()).containsExactly("FAKE with food", "FAKE no alcohol");
        assertThat(dosages.get(2).additionalInstructions()).containsExactly("FAKE shake well");
    }

    @Test
    @DisplayName("should read the as-needed mark, the route and the instruction for the patient")
    void shouldReadAsNeeded_withRouteAndPatientInstruction() {
        List<DhdrDosage> dosages = dosages("""
            "text":"FAKE two tablets","asNeededBoolean":true,"patientInstruction":"FAKE with food",
            "route":{"coding":[{"code":"PO"}],"text":"FAKE swallow"}
            """, "\"asNeededBoolean\":false,\"route\":{\"coding\":[{\"code\":\"PO\",\"display\":\"FAKE oral\"}]}",
                "\"asNeededCodeableConcept\":{\"text\":\"FAKE pain\"},\"route\":{\"coding\":[{\"code\":\"PO\"}]}",
                "\"asNeededBoolean\":true", "\"patientInstruction\":\"FAKE rinse\"", "\"asNeededBoolean\":false");

        assertThat(dosages).extracting(DhdrDosage::asNeeded).containsExactly(true, false, true, true, false);
        assertThat(dosages).extracting(DhdrDosage::route)
                .containsExactly("FAKE swallow", "FAKE oral", "PO", null, null);
        assertThat(dosages).extracting(DhdrDosage::patientInstruction)
                .containsExactly("FAKE with food", null, null, null, "FAKE rinse");
    }

    @Test
    @DisplayName("should group the same drug, strength and form and give an ungroupable event a key of its own")
    void shouldGroupEvents_byDrugStrengthAndForm() {
        DhdrBundlePage page = parser.parse(searchset(null,
                document("1", "2026-01-01", "FAKEDRUGINE", "10 MG", "TABLET", "00000001"),
                document("2", "2026-02-01", "fakedrugine", "10  mg", "Tablet", "00000001"),
                document("3", "2026-03-01", "FAKEDRUGINE", "20 MG", "TABLET", "00000002")));

        assertThat(page.events().get(0).groupKey()).isEqualTo(page.events().get(1).groupKey());
        assertThat(page.events().get(2).groupKey()).isNotEqualTo(page.events().get(0).groupKey());

        String bare = """
            {"resourceType":"Bundle","type":"searchset","entry":[
             {"resource":{"resourceType":"MedicationDispense","id":"1","status":"completed","whenPrepared":"2026-01-01"}},
             {"resource":{"resourceType":"MedicationDispense","id":"1","status":"completed","whenPrepared":"2026-01-02"}}]}
            """;
        DhdrBundlePage ungrouped = parser.parse(bare);
        assertThat(ungrouped.events()).hasSize(2);
        assertThat(ungrouped.events().get(0).groupKey()).startsWith("single|")
                .isNotEqualTo(ungrouped.events().get(1).groupKey());
    }

    @ParameterizedTest
    @CsvSource({"completed,COMPLETED,false", "entered-in-error,REVERSED,true", "cancelled,NOT_COMPLETED,true",
            "declined,NOT_COMPLETED,true", "stopped,NOT_COMPLETED,true", "on-hold,NOT_COMPLETED,true",
            "preparation,NOT_COMPLETED,true", "in-progress,NOT_COMPLETED,true", "unknown,,false",
            "FAKE-no-such-code,,false"})
    @DisplayName("should read what became of the dispense in both shapes, and claim nothing DHDR did not say")
    void shouldReadDispenseStatus_forEachCode(String code, DhdrDispenseEvent.DispenseStatus expected,
            boolean notCompleted) {
        String current = document("1", "2026-01-01", "FAKEDRUGINE", "10 MG", "TABLET", "00000001")
                .replace("\"status\":\"completed\"", "\"status\":\"" + code + "\"");
        String older = """
            {"resourceType":"Bundle","type":"searchset","entry":[{"resource":{"resourceType":"MedicationDispense",
             "id":"1","status":"%s","medicationCodeableConcept":{"text":"FAKEDRUGINE"}}}]}
            """.formatted(code);

        for (String reply : List.of(searchset(null, current), older)) {
            assertThat(parser.parse(reply).events()).singleElement().satisfies(event -> {
                assertThat(event.genericName()).isEqualTo("FAKEDRUGINE");
                assertThat(event.status()).isEqualTo(expected);
                assertThat(event.notCompleted()).isEqualTo(notCompleted);
            });
        }
    }

    @Test
    @DisplayName("should read every dispense of a document that is itself entered in error as reversed")
    void shouldReadDispenseAsReversed_whenItsDocumentIsEnteredInError() {
        String deleted = document("1", "2026-01-01", "FAKEDRUGINE", "10 MG", "TABLET", "00000001")
                .replace("\"status\":\"final\"", "\"status\":\"entered-in-error\"");
        String amended = document("2", "2026-02-01", "FAKEDRUGINE", "10 MG", "TABLET", "00000001")
                .replace("\"status\":\"final\"", "\"status\":\"amended\"");

        DhdrBundlePage page = parser.parse(searchset(null, deleted, amended));

        assertThat(page.events()).extracting(DhdrDispenseEvent::status).containsExactly(
                DhdrDispenseEvent.DispenseStatus.REVERSED, DhdrDispenseEvent.DispenseStatus.COMPLETED);
    }

    @Test
    @DisplayName("should read the older shape with contained resources and keep the next link as returned")
    void shouldReadLegacyShape_withContainedResources() {
        String legacy = """
            {"resourceType":"Bundle","type":"searchset",
             "link":[{"relation":"self","url":"https://fhir.example.test/x"},
                     {"relation":"next","url":"https://fhir.example.test/api/v1/dhdr/MedicationDispense?page=2&id=sys|1"}],
             "entry":[{"fullUrl":"https://fhir.example.test/MedicationDispense/77","resource":{
               "resourceType":"MedicationDispense","id":"77","status":"completed",
               "contained":[
                 {"resourceType":"Medication","id":"m","code":{"text":"FAKE PRODUCT",
                   "coding":[{"system":"https://fhir.infoway-inforoute.ca/CodeSystem/hc-ccdd","display":"FAKEDRUGINE 5MG TAB"},
                             {"system":"http://ehealthontario.ca/fhir/NamingSystem/ca-on-provincial-pin","code":"09850000","display":"FAKE SERVICE"}]}},
                 {"resourceType":"Organization","id":"o","name":"FAKE Legacy Pharmacy"}],
               "category":{"coding":[{"system":"https://example.test","code":"service"}]},
               "medicationReference":{"reference":"#m"},
               "performer":[{"actor":{"reference":"#o"}}],
               "whenPrepared":"2026-04-01"}}]}
            """;

        DhdrBundlePage page = parser.parse(legacy);

        assertThat(page.nextLink()).isEqualTo("https://fhir.example.test/api/v1/dhdr/MedicationDispense?page=2&id=sys|1");
        assertThat(page.dispenseRefs()).containsExactly("MedicationDispense/77");
        DhdrDispenseEvent event = page.events().get(0);
        assertThat(event.pharmacyService()).isTrue();
        assertThat(event.pharmacy().name()).isEqualTo("FAKE Legacy Pharmacy");
        assertThat(event.strength()).isEqualTo("FAKEDRUGINE 5MG TAB");
        assertThat(event.strengthIsProductDescription()).isTrue();
        assertThat(event.drugIdentifierType()).isEqualTo(DhdrDispenseEvent.DrugIdentifierType.PIN);
        assertThat(event.serviceType()).isEqualTo("09850000");
        assertThat(event.serviceDescription()).isEqualTo("FAKE SERVICE");
        assertThat(event.groupKey()).isEqualTo("service-type|09850000");
        assertThat(event.patient()).isNull();
    }

    @Test
    @DisplayName("should keep a dispense that has neither an id nor an entry address, and log only the others")
    void shouldReadDispense_whenItHasNoIdAndNoEntryAddress() {
        String bundle = """
            {"resourceType":"Bundle","type":"searchset",
             "entry":[{"resource":{"resourceType":"MedicationDispense","status":"completed",
                        "medicationCodeableConcept":{"text":"FAKEDRUGINE"},"whenPrepared":"2026-04-01"}},
                      {"fullUrl":"https://fhir.example.test/MedicationDispense/78","resource":{
                        "resourceType":"MedicationDispense","id":"78","status":"completed",
                        "medicationCodeableConcept":{"text":"FAKEDRUGOL"},"whenPrepared":"2026-04-02"}}]}
            """;

        DhdrBundlePage page = parser.parse(bundle);

        assertThat(page.readable()).isTrue();
        assertThat(page.events()).hasSize(2);
        assertThat(page.events().get(0).reference()).isNull();
        assertThat(page.dispenseRefs()).containsExactly("MedicationDispense/78");
    }

    @Test
    @DisplayName("should count the entries that should have given an event and gave none")
    void shouldCountUnreadEntries_whenEntryGivesNoEvent() {
        String withoutDispense = document("2", "2026-01-01", "FAKEDRUGINE", "10 MG", "TABLET", "00000001")
                .replace("\"resourceType\":\"MedicationDispense\"", "\"resourceType\":\"MedicationAdministration\"");
        String reply = searchset(null,
                document("1", "2026-01-01", "FAKEDRUGINE", "10 MG", "TABLET", "00000001"), withoutDispense,
                "{\"resourceType\":\"Bundle\",\"type\":\"document\"}",
                "{\"resourceType\":\"MedicationStatement\",\"status\":\"active\"}")
                .replace("\"entry\":[{\"fullUrl\":\"urn:uuid:outer-0\"",
                        "\"entry\":[{\"fullUrl\":\"urn:uuid:no-resource\"},{\"fullUrl\":\"urn:uuid:outer-0\"");

        DhdrBundlePage page = parser.parse(reply);

        assertThat(page.events()).hasSize(1);
        assertThat(page.unreadEntries()).isEqualTo(4);
    }

    @Test
    @DisplayName("should not count messages from DHDR or the supporting resources of an older search as unread")
    void shouldNotCountEntry_whenItNeverHoldsAnEvent() {
        String message = """
            {"resourceType":"OperationOutcome","issue":[{"severity":"information","code":"informational"}]}
            """;
        String older = """
            {"resourceType":"Bundle","type":"searchset","entry":[
              {"resource":{"resourceType":"MedicationDispense","id":"1","status":"completed"},"search":{"mode":"match"}},
              {"resource":{"resourceType":"Medication","id":"2"},"search":{"mode":"include"}},
              {"resource":{"resourceType":"Location","id":"3"},"search":{"mode":"include"}},
              {"resource":{"resourceType":"Patient","id":"4"}},
              {"resource":{"resourceType":"Practitioner","id":"5"}},
              {"resource":{"resourceType":"PractitionerRole","id":"6"}},
              {"resource":{"resourceType":"Organization","id":"7"}},
              {"resource":{"resourceType":"MedicationRequest","id":"8","status":"active","intent":"order"}},
              {"resource":%1$s},
              {"resource":{"resourceType":"Bundle","type":"document","entry":[{"resource":%1$s}]}}]}
            """.formatted(message);

        assertThat(parser.parse(older).unreadEntries()).isZero();
        assertThat(parser.parse(older).events()).hasSize(1);
        assertThat(parser.parse(message).unreadEntries()).isZero();
        assertThat(parser.parse(searchset(null)).unreadEntries()).isZero();
    }

    @Test
    @DisplayName("should classify a consent block, a temporary unblock and another issue wherever they appear")
    void shouldClassifyIssues_inEveryPlace() {
        String blocked = """
            {"resourceType":"OperationOutcome","issue":[
              {"severity":"error","code":"suppressed","details":{"coding":[{"code":"CONSENT_EXISTS"}],"text":"FAKE blocked"}}]}
            """;
        String withNotice = """
            {"resourceType":"Bundle","type":"searchset","entry":[
              {"resource":{"resourceType":"OperationOutcome","issue":[
                {"severity":"information","code":"informational","details":{"coding":[{"code":"CONSENT_TEMP_UNBLOCK"}]}},
                {"severity":"warning","code":"processing","diagnostics":"FAKE note"}]}}]}
            """;

        DhdrBundlePage blockedPage = parser.parse(blocked);
        DhdrBundlePage noticePage = parser.parse(withNotice);

        assertThat(blockedPage.readable()).isTrue();
        assertThat(blockedPage.hasConsentBlock()).isTrue();
        assertThat(blockedPage.hasErrorIssue()).isTrue();
        assertThat(blockedPage.issues().get(0).description()).isEqualTo("FAKE blocked");
        assertThat(noticePage.issues()).extracting(DhdrOutcomeIssue::kind)
                .containsExactly(DhdrOutcomeIssue.Kind.TEMPORARY_UNBLOCK, DhdrOutcomeIssue.Kind.OTHER);
        assertThat(noticePage.hasConsentBlock()).isFalse();
        assertThat(noticePage.hasErrorIssue()).isFalse();
        assertThat(noticePage.issues().get(1).description()).isEqualTo("FAKE note");
    }

    @Test
    @DisplayName("should report a body that is not a FHIR Bundle or OperationOutcome as unreadable without logging it")
    void shouldReportUnreadable_withoutLoggingBody() {
        try (LogCapture capture = LogCapture.forLogger(DhdrBundleParser.class)) {
            assertThat(parser.parse(null)).isSameAs(DhdrBundlePage.UNREADABLE);
            assertThat(parser.parse("  ")).isSameAs(DhdrBundlePage.UNREADABLE);
            assertThat(parser.parse("{\"FAKE-Secret\": 9999999999")).isSameAs(DhdrBundlePage.UNREADABLE);
            assertThat(parser.parse("{\"resourceType\":\"Patient\",\"name\":[{\"family\":\"FAKE-Secret\"}]}"))
                    .isSameAs(DhdrBundlePage.UNREADABLE);

            assertThat(capture.messages()).hasSize(1);
            assertThat(capture.messages()).noneMatch(message -> message.contains("FAKE-Secret")
                    || message.contains("9999999999"));
        }
    }

    @Test
    @DisplayName("should cut a long item and replace control characters")
    void shouldCleanItems_forDisplay() {
        String longName = "X".repeat(DhdrBundleParser.MAX_ITEM_LENGTH + 50);
        DhdrBundlePage page = parser.parse(searchset(null,
                document("1", "2026-01-01", longName, "1\\u0007MG", "TABLET", "00000001")));

        DhdrDispenseEvent event = page.events().get(0);
        assertThat(event.genericName()).hasSize(DhdrBundleParser.MAX_ITEM_LENGTH);
        assertThat(event.strength()).isEqualTo("1 MG");
    }
}
