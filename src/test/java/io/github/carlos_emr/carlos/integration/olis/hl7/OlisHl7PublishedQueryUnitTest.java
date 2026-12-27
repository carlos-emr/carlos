/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.hl7;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ca.uhn.hl7v2.DefaultHapiContext;
import ca.uhn.hl7v2.model.Message;
import ca.uhn.hl7v2.model.v231.message.SPQ_Q08;
import ca.uhn.hl7v2.util.Terser;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes.ConsentBasis;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The queries that CARLOS asks, compared with the examples printed in the OLIS Interface Specification R01.33. */
@Tag("unit")
@DisplayName("OLIS HL7 queries in the published format")
class OlisHl7PublishedQueryUnitTest {

    private static final String EMR = "2.16.840.1.113883.3.239.14:AZ123";
    private static final String PRODUCT = "SampleConformanceID1";
    private static final String QUANTITY = "~@QRD.7.1^100~@QRD.7.2.1^RD~@QRD.7.2.3^HL70126";
    private static final OlisHl7InitiatingPerson STAFF =
            new OlisHl7InitiatingPerson("FAKE-USER-1", "FAKE-JOHN FAKE-EVERYMAN");
    private static final OlisHl7RequestingHic PRACTITIONER =
            OlisHl7RequestingHic.practitioner("900001", "MDL", "FAKE-RICHARDS", "FAKE-REED", null);
    private static final OlisHl7RequestingHic HOSPITAL =
            OlisHl7RequestingHic.organization("2.16.840.1.113883.3.59.1:4004", "FAKE District Hospital");
    private TimeZone before;

    @BeforeEach
    void setClinicTimeZone() {
        before = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"));
    }

    @AfterEach
    void restoreTimeZone() {
        TimeZone.setDefault(before);
    }

    @Test
    void shouldAskForAPatientsResults_onBehalfOfAPractitioner() throws Exception {
        assertSent(patient("0000000001", "M", LocalDate.of(1931, 3, 8), "2009-08-17T00:00:00-04:00").build(),
                "2009-08-17T13:45:00-04:00", "TAG000007", PRACTITIONER, STAFF, "query-z01-practitioner.hl7", QUANTITY);
    }

    @Test
    void shouldAskForAPatientsResults_onBehalfOfAnOrganization() throws Exception {
        assertSent(patient("0000000001", "M", LocalDate.of(1931, 3, 8), "2009-08-17T00:00:00-04:00").build(),
                "2009-08-17T13:45:00-04:00", "TAG000008", HOSPITAL, STAFF, "query-z01-organization.hl7", QUANTITY);
    }

    @Test
    void shouldStateThePatientsConsent_inThePublishedParameter() throws Exception {
        OlisHl7QueryRequest request =
                patient("0000000002", "F", LocalDate.of(1987, 2, 18), "2009-05-06T09:56:26-04:00")
                        .inlineConsentOverride("900002", "DDSL", null, ConsentBasis.PATIENT_EXPRESS, "FAKE reason")
                        .build();

        assertSent(request, "2009-08-05T09:05:00-04:00", "TAG000028b",
                OlisHl7RequestingHic.practitioner("900002", "DDSL", "FAKE-LU", "FAKE-CHEN", ""), STAFF,
                "query-z01-consent.hl7", QUANTITY);
    }

    @Test
    void shouldAskForAPractitionersUpdates_inThePublishedFormat() throws Exception {
        OlisHl7QueryRequest request = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z04)
                .practitioner("900001", "MDL")
                .startTimestamp(at("2009-08-17T00:00:00-04:00"))
                .build();

        assertSent(request, "2009-08-21T10:00:00-04:00", "TAG000022", PRACTITIONER,
                new OlisHl7InitiatingPerson("FAKE-EMR\\Reed", "FAKE-REED FAKE-RICHARDS"), "query-z04.hl7", QUANTITY);
    }

    @Test
    void shouldAskForALaboratorysOrders_inThePublishedFormat() throws Exception {
        OlisHl7QueryRequest request = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z05)
                .destinationLabLicense("2.16.840.1.113883.3.59.1:5028")
                .startTimestamp(at("2009-05-19T23:09:14-04:00"))
                .endTimestamp(at("2009-05-20T12:22:12-04:00"))
                .build();

        assertSent(request, "2009-05-20T12:22:24-04:00", "20090520-000004", null, STAFF, "query-z05.hl7", QUANTITY);
    }

    @Test
    void shouldAskForAFacilitysUpdates_inThePublishedFormat() throws Exception {
        OlisHl7QueryRequest request = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z06)
                .facilityId("2.16.840.1.113883.3.59.1:4004")
                .startTimestamp(at("2009-05-20T09:00:00-04:00"))
                .endTimestamp(at("2009-05-21T09:00:00-04:00"))
                .build();

        assertSent(request, "2009-05-21T11:10:34-04:00", "LR_0003a", null, STAFF, "query-z06.hl7", QUANTITY);
    }

    @Test
    void shouldAskForAPatientsIdentity_inThePublishedFormat() throws Exception {
        OlisHl7QueryRequest request = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z50)
                .patientName("FAKE-STORM", "FAKE-SUSAN")
                .patientSecondName("S")
                .patientDob(LocalDate.of(1987, 2, 18))
                .patientSex("F")
                .build();

        assertSent(request, "2009-08-21T10:00:00-04:00", "TAG000025", null, null, "query-z50.hl7", "");
    }

    /** No example of this query is printed; Table 60 names its parameters and Table 61 writes each of them. */
    @Test
    void shouldAskForOneOrder_withOnlyTheParametersOfThatQuery() {
        OlisHl7QueryRequest request = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z02)
                .patientMrn("123456", "2.16.840.1.113883.3.59.3:1234")
                .patientDob(LocalDate.of(1931, 3, 8))
                .patientSex("M")
                .startTimestamp(at("2009-08-17T00:00:00-04:00"))
                .placerGroupNumber("ABC13579")
                .placerGroupAuthority("2.16.840.1.113883.3.59.3:7999")
                .build();

        assertThat(segments(request, "2009-08-17T13:45:00-04:00", "TAG1", HOSPITAL, STAFF).getLast()).isEqualTo(
                "SPR|TAG1|R|Z_QryLabInfoForOrderID^^HL70471|@PID.3.1^123456~@PID.3.4.2^2.16.840.1.113883.3.59.3:1234"
                        + "~@PID.3.4.3^ISO~@PID.3.5^MR~@PID.3.9.1~@PID.3.9.3~@ZRP.1.1^2.16.840.1.113883.3.59.1:4004"
                        + "~@ZRP.1.13^ISO~@ZRP.1.22.1^~@ZRP.1.22.3^~@ZRP.1.2^FAKE District Hospital~@ZRP.1.3^~@ZRP.1.4^"
                        + "~@ORC.4.1^ABC13579~@ORC.4.3^2.16.840.1.113883.3.59.3:7999~@ORC.4.4^ISO");
    }

    @ParameterizedTest
    @CsvSource({"Z07, Z_QryLabInfoByPHBReportFlag", "Z08, Z_QryLabInfoByCCOReportFlag"})
    void shouldAskForReportableResults_byPeriodAlone(OlisHl7QueryProfile profile, String procedure) {
        OlisHl7QueryRequest request = OlisHl7QueryRequest.builder(profile)
                .startTimestamp(at("2009-08-17T00:00:00-04:00"))
                .build();

        assertThat(segments(request, "2009-08-17T13:45:00-04:00", "TAG1", null, STAFF).getLast()).isEqualTo(
                "SPR|TAG1|R|" + procedure + "^^HL70471|@OBR.22^20090817000000-0400" + QUANTITY);
    }

    @Test
    void shouldRepeatTheQueryWithThePointer_forTheNextPartOfAnAnswer() {
        OlisHl7QueryRequest.Builder query =
                patient("0000000001", "M", LocalDate.of(1931, 3, 8), "2009-08-17T00:00:00-04:00");
        List<String> first = segments(query.build(), "2009-08-17T13:45:00-04:00", "TAG1", PRACTITIONER, STAFF);
        List<String> next = segments(query.continuationPointer("129fd2f2-c655-515f-b339-6dbdfa87a073").build(),
                "2009-08-17T13:45:00-04:00", "TAG1", PRACTITIONER, STAFF);

        assertThat(next.subList(0, 3)).isEqualTo(first);
        assertThat(next.getLast()).isEqualTo("DSC|129fd2f2-c655-515f-b339-6dbdfa87a073");
    }

    /** OLIS answers for the next part only what the query asks with it. */
    @Test
    void shouldKeepEveryDetailOfTheQuery_forTheNextPart() throws Exception {
        OlisHl7QueryRequest first = patient("0000000002", "F", LocalDate.of(1987, 2, 18), "2009-05-06T09:56:26-04:00")
                .demographicNo(7).patientMrn("FAKE-MRN", "2.16.840.1.113883.3.59.1:4004")
                .patientName("FAKE-LAST", "FAKE-FIRST").patientSecondName("FAKE-SECOND")
                .placerGroupNumber("FAKE-GROUP").placerGroupAuthority("2.16.840.1.113883.3.59.1:4005")
                .practitioner("900001", "MDL").forProvider("101")
                .destinationLabLicense("2.16.840.1.113883.3.59.1:5028").facilityId("2.16.840.1.113883.3.59.1:4006")
                .endTimestamp(at("2009-05-20T12:22:12-04:00"))
                .requestCodes(List.of("TR10101-1")).resultCodes(List.of("718-7")).maxQuantity(50)
                .inlineConsentOverride("900002", "DDSL", "Q", ConsentBasis.SDM_EXPRESS, "FAKE reason")
                .substituteDecisionMaker("FAKE-SDM-FIRST", "FAKE-SDM-LAST")
                .build();

        OlisHl7QueryRequest next = first.continuedAt("FAKE-NEXT");

        assertThat(next.getContinuationPointer()).isEqualTo("FAKE-NEXT");
        for (Field field : OlisHl7QueryRequest.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || "continuationPointer".equals(field.getName())) {
                continue;
            }
            field.setAccessible(true);
            assertThat(field.get(first)).as(field.getName() + " is given").isNotNull();
            assertThat(field.get(next)).as(field.getName()).isEqualTo(field.get(first));
        }
    }

    /** Empty quotes end every override between the patient and the requesting custodian (R01.33, 10.2.4.8.8). */
    @Test
    void shouldSendEmptyQuotes_whenTheOverrideIsWithdrawn() {
        OlisHl7QueryRequest request =
                patient("0000000001", "M", LocalDate.of(1931, 3, 8), "2009-08-17T00:00:00-04:00")
                        .withdrawConsentOverride().build();

        for (OlisHl7QueryRequest each : List.of(request, request.continuedAt("FAKE-NEXT"))) {
            assertThat(String.join("\n", segments(each, "2009-08-17T13:45:00-04:00", "TAG1", PRACTITIONER, STAFF)))
                    .contains("@ZRP.1.4^~@ZPD.1^\"\"~@QRD.7.1").doesNotContain("@ZSD");
        }
    }

    @Test
    void shouldRefuseAWithdrawal_togetherWithANewOverride() {
        OlisHl7QueryRequest.Builder both =
                patient("0000000001", "M", LocalDate.of(1931, 3, 8), "2009-08-17T00:00:00-04:00")
                        .inlineConsentOverride("900001", "MDL", null, ConsentBasis.PATIENT_EXPRESS, "FAKE reason")
                        .withdrawConsentOverride();
        OlisHl7QueryRequest.Builder otherQuery = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z04)
                .practitioner("900001", "MDL").withdrawConsentOverride();

        assertThatThrownBy(both::build).isInstanceOf(OlisValidationException.class);
        assertThatThrownBy(otherQuery::build).isInstanceOf(OlisValidationException.class);
    }

    @Test
    void shouldPairEachCodeWithItsCodingSystem_forSeveralCodes() {
        OlisHl7QueryRequest request =
                patient("0000000001", "M", LocalDate.of(1931, 3, 8), "2009-08-17T00:00:00-04:00")
                        .requestCodes(List.of("TR10120-4"))
                        .resultCodes(List.of("10470-3", "10488-5"))
                        .build();

        assertThat(segments(request, "2009-08-17T13:45:00-04:00", "TAG1", PRACTITIONER, STAFF).getLast())
                .contains("~@OBR.4.1^TR10120-4~@OBR.4.3^HL79901"
                        + "~@OBX.3.1^10470-3&10488-5~@OBX.3.3^HL79902&HL79902" + QUANTITY);
    }

    @ParameterizedTest
    @CsvSource({"SDM_EXPRESS, , ~@ZPD.1^X~@ZSD.1^FAKE-SUSIE S.~@ZSD.2^FAKE-STORM", "EMERGENCY, R, ~@ZPD.1^R",
            "EMERGENCY, Q, ~@ZPD.1^Q"})
    void shouldStateTheBasisOfTheOverride_withItsPublishedCode(ConsentBasis basis, String risk, String sent) {
        OlisHl7QueryRequest request =
                patient("0000000001", "M", LocalDate.of(1931, 3, 8), "2009-08-17T00:00:00-04:00")
                        .inlineConsentOverride("900001", "MDL", risk, basis, "FAKE reason")
                        .substituteDecisionMaker("FAKE-SUSIE S.", "FAKE-STORM")
                        .build();

        assertThat(segments(request, "2009-08-17T13:45:00-04:00", "TAG1", PRACTITIONER, STAFF).getLast())
                .contains("@ZRP.1.4^" + sent + "~@QRD.7.1");
    }

    /** What the parameters matrix calls mandatory is asked for before anything leaves the clinic. */
    @Test
    void shouldRefuseToAsk_whenOlisWouldMissSomething() {
        OlisHl7QueryRequest.Builder patient =
                patient("0000000001", "M", LocalDate.of(1931, 3, 8), "2009-08-17T00:00:00-04:00");
        assertRefused(patient.build(), EMR, null, "requesting practitioner or organization");
        assertRefused(patient.build(), "CARLOS_EMR", PRACTITIONER, "OID:instance");
        assertRefused(patient.startTimestamp(null).build(), EMR, PRACTITIONER, "start of the period");
        assertRefused(patient("0000000001", "M", LocalDate.of(1931, 3, 8), "2009-08-17T00:00:00-04:00")
                        .inlineConsentOverride("900001", "MDL", "B", ConsentBasis.EMERGENCY, "FAKE reason").build(),
                EMR, PRACTITIONER, "at risk");
        assertRefused(patient("0000000001", "M", LocalDate.of(1931, 3, 8), "2009-08-17T00:00:00-04:00")
                        .inlineConsentOverride("900001", "MDL", null, ConsentBasis.SDM_EXPRESS, "FAKE reason").build(),
                EMR, PRACTITIONER, "substitute decision maker");
        assertRefused(OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z04).practitioner("900001", "MDL")
                .startTimestamp(at("2009-08-17T00:00:00-04:00")).build(), EMR, HOSPITAL, "requesting practitioner");
        assertRefused(OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z06).facilityId("4004")
                .startTimestamp(at("2009-08-17T00:00:00-04:00")).build(), EMR, null, "ordering facility");
        assertRefused(OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z02).patientHin("0000000001")
                .placerGroupNumber("ABC13579").build(), EMR, PRACTITIONER, "gave the order number");
        assertThatThrownBy(() -> OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z50).patientHin("0000000001").build())
                .isInstanceOf(OlisValidationException.class);
    }

    @Test
    void shouldSendOnlyCharactersThatOlisReads_fromAName() {
        OlisHl7QueryRequest request = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z50)
                .patientName("FAKE-O\u2019B\u00e9la\u0161 \"J\"", "FAKE\u2013Ana")
                .patientDob(LocalDate.of(1987, 2, 18))
                .patientSex("F")
                .build();

        assertThat(segments(request, "2009-08-21T10:00:00-04:00", "TAG1", null, null).getLast())
                .contains("@PID.5.1^FAKE-O'B\u00e9las J~@PID.5.2^FAKE-Ana~@PID.5.3~@PID.7^19870218");
        OlisHl7QueryRequest unreadable = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z50)
                .patientName("FAKE-\u738b", null).patientDob(LocalDate.of(1987, 2, 18)).patientSex("F").build();
        assertThatThrownBy(() -> segments(unreadable, "2009-08-21T10:00:00-04:00", "TAG1", null, null))
                .isInstanceOf(OlisValidationException.class)
                .hasMessageNotContaining("\u738b");
    }

    @Test
    void shouldNameTheLicence_asOlisDefinesIt() {
        assertThat(List.of("CPSO", "CNORNP", "CMO", "OCP", "mdl", "NAT").stream()
                .map(OlisHl7RequestingHic::publishedLicenceType).toList())
                .containsExactly("MDL", "NPL", "ML", "PHARM", "MDL", "NAT");
        assertThatThrownBy(() -> OlisHl7RequestingHic.practitioner("900001", "CNORN", "FAKE-NURSE", null, null))
                .isInstanceOf(OlisValidationException.class);
        assertThatThrownBy(() -> OlisHl7RequestingHic.practitioner("900001", "MDL", " ", null, null))
                .isInstanceOf(OlisValidationException.class);
    }

    /** The query builder asks this for the authority of an order number, which a search takes at any length. */
    @Test
    void shouldAnswerForAVeryLongIdentifier_withoutRunningOutOfStack() {
        String numbers = "2" + ".16".repeat(100_000);

        assertThat(OlisHl7RequestingHic.isOrganizationIdentifier(numbers)).isFalse();
        assertThat(OlisHl7RequestingHic.isOrganizationIdentifier(numbers + ":4004")).isTrue();
        assertThat(OlisHl7RequestingHic.isOrganizationIdentifier("2.16.840.1.113883.3.59.1:4004")).isTrue();
        assertThat(List.of("900001", "2:4004", "2.16.:4004", "2..16:4004", "2.16:", "2.16:40:04", "2.16:40 04").stream()
                .filter(OlisHl7RequestingHic::isOrganizationIdentifier)).isEmpty();
    }

    @Test
    void shouldReadAsHl7Version231_withAnIndependentParser() throws Exception {
        String er7 = message(patient("0000000001", "M", LocalDate.of(1931, 3, 8), "2009-08-17T00:00:00-04:00").build(),
                "2009-08-17T13:45:00-04:00", "TAG000007", EMR, PRACTITIONER, STAFF);
        try (DefaultHapiContext context = new DefaultHapiContext()) {
            Message parsed = context.getPipeParser().parse(er7);
            assertThat(parsed).isInstanceOf(SPQ_Q08.class);
            Terser terser = new Terser(parsed);
            assertThat(terser.get("MSH-3-2")).isEqualTo(EMR);
            assertThat(terser.get("MSH-3-3")).isEqualTo("ISO");
            assertThat(terser.get("MSH-9-1") + terser.get("MSH-9-2") + terser.get("MSH-9-3")).isEqualTo("SPQZ01SPQ_Q08");
            assertThat(terser.get("MSH-12")).isEqualTo("2.3.1");
            assertThat(terser.get("MSH-18")).isEqualTo("8859/1");
            assertThat(terser.get("SPR-3-1")).isEqualTo("Z_QryLabInfoForPatientID");
            assertThat(terser.get("SPR-4(1)-1") + "=" + terser.get("SPR-4(1)-2")).isEqualTo("@PID.3.1=0000000001");
        }
    }

    private static OlisHl7QueryRequest.Builder patient(String hin, String sex, LocalDate born, String start) {
        return OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z01)
                .patientHin(hin).patientSex(sex).patientDob(born).startTimestamp(at(start));
    }

    private static void assertSent(
            OlisHl7QueryRequest request, String now, String controlId, OlisHl7RequestingHic hic,
            OlisHl7InitiatingPerson person, String example, String addition) throws IOException {
        List<String> expected = new ArrayList<>(published(example));
        expected.set(expected.size() - 1, expected.getLast() + addition);
        assertThat(segments(request, now, controlId, hic, person)).containsExactlyElementsOf(expected);
    }

    private static void assertRefused(
            OlisHl7QueryRequest request, String sendingApplication, OlisHl7RequestingHic hic, String reason) {
        assertThatThrownBy(() -> message(request, "2009-08-17T13:45:00-04:00", "TAG1", sendingApplication, hic, STAFF))
                .isInstanceOf(OlisValidationException.class)
                .hasMessageContaining(reason);
    }

    private static List<String> segments(OlisHl7QueryRequest request, String now, String controlId,
            OlisHl7RequestingHic hic, OlisHl7InitiatingPerson person) {
        String er7 = message(request, now, controlId, EMR, hic, person);
        assertThat(er7).endsWith("\r").doesNotContain("\n");
        return List.of(er7.split("\r"));
    }

    private static String message(OlisHl7QueryRequest request, String now, String controlId,
            String sendingApplication, OlisHl7RequestingHic hic, OlisHl7InitiatingPerson person) {
        return new OlisHl7QueryBuilder(Clock.fixed(at(now), ZoneOffset.UTC))
                .buildQuery(request, sendingApplication, PRODUCT, controlId, hic, person);
    }

    private static List<String> published(String name) throws IOException {
        try (InputStream in = OlisHl7PublishedQueryUnitTest.class.getResourceAsStream("/olis/published/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
    }

    private static Instant at(String local) {
        return OffsetDateTime.parse(local).toInstant();
    }
}
