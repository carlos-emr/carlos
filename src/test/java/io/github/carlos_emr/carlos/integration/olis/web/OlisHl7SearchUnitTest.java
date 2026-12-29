/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisInboxIngestionService;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.service.OlisHl7GatewayHarness;
import io.github.carlos_emr.carlos.integration.olis.service.OlisQueryGateway;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/** The clinician's search over HL7 from the page to the message for OLIS and back. */
@Tag("unit")
@Tag("olis")
@DisplayName("OLIS HL7 search of a clinician")
class OlisHl7SearchUnitTest {

    private final OlisHl7GatewayHarness olis = new OlisHl7GatewayHarness();
    private final DemographicDao charts = mock(DemographicDao.class);
    private final OlisConfigDao settings = mock(OlisConfigDao.class);
    private final OlisNomenclatureLoaderService codeLists = mock(OlisNomenclatureLoaderService.class);
    private final Demographic chart = new Demographic();
    private final LoggedInInfo login = OlisHl7GatewayHarness.login();
    private final Provider clinician = login.getLoggedInProvider();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/olis/query");
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        chart.setDemographicNo(7);
        chart.setLastName("FAKE-LAST");
        chart.setFirstName("FAKE-FIRST");
        chart.setHin("0000000001");
        chart.setSex("F");
        chart.setYearOfBirth("1985");
        chart.setMonthOfBirth("05");
        chart.setDateOfBirth("10");
        when(charts.getDemographicById(7)).thenReturn(chart);
        OlisConfig config = new OlisConfig();
        config.setEnabled(true);
        config.setHl7SoapEnabled(true);
        when(settings.findSingleton()).thenReturn(Optional.of(config));
        when(codeLists.findRequestCategoryByCode(any())).thenReturn(Optional.empty());
        request.setParameter("demographicNo", "7");
        request.setParameter("transport", "HL7_SOAP");
        request.setParameter("startDate", "2026-12-01");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(true), login);
        PageRequests.clear();
        PageRequests.request(request);
    }

    @AfterEach
    void tearDown() {
        PageRequests.clear();
    }

    /** "Nothing found" and "not carried out" are different answers, and only OLIS knows why it did not (OLIS05.01). */
    @ParameterizedTest(name = "{0} {1} {2}")
    @CsvSource(nullValues = "-", value = {
            "AE, AE, 109,     HL7_APP_ERROR,        FAKE-TEXT (109)",
            "AR, AR, 401~904, HL7_APP_REJECT,       FAKE-TEXT (401); FAKE-TEXT (904)",
            "AA, AE, 324,     HL7_APP_ERROR,        FAKE-TEXT (324)",
            "AE, AE, 320~404, HL7_APP_ERROR,        FAKE-TEXT (404)",
            "AR, AR, -,       HL7_APP_REJECT,       gave no reason",
            "AA, -,  -,       HL7_NOT_ACKNOWLEDGED, not as expected"})
    void shouldSayWhatOlisReported_whenOlisDidNotCarryOutTheSearch(String acknowledgement, String queryStatus,
            String codes, String category, String words) throws Exception {
        olis.olisAnswers(OlisHl7GatewayHarness.reply(acknowledgement, queryStatus, codes, 0));

        JsonNode shown = search();

        assertThat(shown.get("ok").asBoolean()).isFalse();
        assertThat(shown.get("errorCode").asText()).isEqualTo(category);
        assertThat(shown.get("message").asText()).contains(words);
        assertThat(shown.get("reports")).isEmpty();
        assertThat(shown.path("resultHandle").asText("")).isEmpty();
        assertThat(shown.get("transactionLogId").asLong()).isEqualTo(401L);
    }

    @Test
    void shouldShowTheErrorAsText_andKeepItOutOfTheLog() throws Exception {
        olis.olisAnswers(OlisHl7GatewayHarness.reply("AE", "AE", "109", 0)
                .replace("FAKE-TEXT", "<b>FAKE\\T\\1</b> is not valid"));

        try (LogCapture page = LogCapture.forLogger(ExecuteOlisQueryController.class);
                LogCapture gateway = LogCapture.forLogger(OlisQueryGateway.class)) {
            assertThat(search().get("message").asText()).contains("<b>FAKE&1</b> is not valid (109)");
            assertThat(page.messages()).noneMatch(line -> line.contains("FAKE"));
            assertThat(gateway.messages()).noneMatch(line -> line.contains("FAKE"));
        }
        assertThat(response.getContentAsString()).doesNotContain("<b>");
    }

    @Test
    void shouldTellThatNothingWasFound_withoutAnyError() throws Exception {
        JsonNode shown = search();

        assertThat(shown.get("ok").asBoolean()).isTrue();
        assertThat(shown.has("message")).isFalse();
        assertThat(shown.path("truncated").asBoolean()).isFalse();
    }

    /** The page asks for consent only when the search counts as answered. */
    @Test
    void shouldOfferTheOverride_whenOnlyConsentKeepsResultsBack() throws Exception {
        olis.olisAnswers(OlisHl7GatewayHarness.reply("AE", "NF", "920", 0));

        JsonNode shown = search();

        assertThat(shown.get("ok").asBoolean()).isTrue();
        assertThat(shown.get("blocked920").asBoolean()).isTrue();
        assertThat(shown.get("consentNotices")).hasSize(1);
    }

    /** The published example: 250 orders, at most 100 in one answer (Interface Specification R01.33, rule 30119). */
    @Test
    void shouldAskForTheRest_whenOlisSendsAPart() throws Exception {
        olis.olisAnswers(query -> {
            olis.pass(Duration.ofMinutes(4));
            return OlisHl7GatewayHarness.answered(switch (olis.sent.size()) {
                case 1 -> OlisHl7GatewayHarness.part(1, 100, "FAKE-NEXT-1");
                case 2 -> OlisHl7GatewayHarness.part(101, 200, "FAKE-NEXT-2");
                // OLIS repeats an order that was changed in the meantime.
                default -> OlisHl7GatewayHarness.part(200, 250, null);
            });
        });
        override("PATIENT_EXPRESS", "FAKE reason");

        JsonNode shown = search();

        assertThat(shown.get("ok").asBoolean()).isTrue();
        assertThat(shown.path("truncated").asBoolean()).isFalse();
        assertThat(shown.get("reports")).hasSize(250)
                .allSatisfy(report -> assertThat(report.get("overrideApplied").asBoolean()).isTrue());
        assertThat(olis.sent).hasSize(3);
        assertThat(olis.sent.get(0)).doesNotContain("DSC|");
        assertThat(olis.sent.get(1)).endsWith("DSC|FAKE-NEXT-1\r");
        assertThat(olis.sent.get(2)).endsWith("DSC|FAKE-NEXT-2\r");
        assertThat(olis.sent.stream().map(query -> segment(query, "SPR").replaceFirst("^SPR\\|[^|]*", "")).distinct())
                .as("the original parameters in every part").hasSize(1);
        assertThat(olis.overrides).as("one override for the search, with the first part").singleElement()
                .satisfies(row -> assertThat(row.getTransactionLogId()).isEqualTo(401L));
        assertThat(olis.transactions).extracting(OlisTransactionLog::getResultCount).containsExactly(100, 100, 51);
        assertThat(shown.get("transactionLogId").asLong()).isEqualTo(401L);
    }

    @Test
    void shouldSayThatTheListIsShortened_afterTwentyParts() throws Exception {
        olis.olisAnswers(_ -> OlisHl7GatewayHarness.answered(OlisHl7GatewayHarness.part(
                olis.sent.size(), olis.sent.size(), "FAKE-NEXT-" + olis.sent.size())));

        assertShortened(search(), 20);
    }

    /** After ten minutes OLIS may have forgotten the rest (rule 30119). */
    @Test
    void shouldSayThatTheListIsShortened_afterTenMinutes() throws Exception {
        olis.olisAnswers(_ -> {
            olis.pass(Duration.ofMinutes(5));
            return OlisHl7GatewayHarness.answered(OlisHl7GatewayHarness.part(
                    olis.sent.size(), olis.sent.size(), "FAKE-NEXT-" + olis.sent.size()));
        });

        assertShortened(search(), 3);
    }

    @Test
    void shouldNotAskAgain_forAPartThatWasSent() throws Exception {
        olis.olisAnswers(_ -> OlisHl7GatewayHarness.answered(
                OlisHl7GatewayHarness.part(olis.sent.size(), olis.sent.size(), "FAKE-SAME")));

        assertShortened(search(), 2);
    }

    private void assertShortened(JsonNode shown, int parts) {
        assertThat(olis.sent).hasSize(parts);
        assertThat(shown.get("ok").asBoolean()).isTrue();
        assertThat(shown.get("truncated").asBoolean()).isTrue();
        assertThat(shown.get("message").asText()).startsWith("This list is not complete.");
        assertThat(shown.get("reports")).hasSize(parts);
        assertThat(stored(shown).incomplete()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"refused", "unreadable", "silent"})
    void shouldShowWhatArrived_whenALaterPartFails(String failure) throws Exception {
        olis.olisAnswers(_ -> {
            if (olis.sent.size() == 1) {
                return OlisHl7GatewayHarness.answered(OlisHl7GatewayHarness.part(1, 2, "FAKE-NEXT"));
            }
            return switch (failure) {
                case "refused" -> OlisHl7GatewayHarness.answered(
                        OlisHl7GatewayHarness.reply("AE", "AE", "206", 0));
                case "unreadable" -> OlisHl7GatewayHarness.answered("FAKE");
                default -> throw new OlisTransportException("TIMEOUT", "NO_ANSWER_IN_TIME", "FAKE");
            };
        });

        JsonNode shown = search();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(shown.get("ok").asBoolean()).isFalse();
        assertThat(shown.get("message").asText()).contains("The search stopped before OLIS had sent everything.");
        assertThat(shown.get("reports")).hasSize(2);
        assertThat(stored(shown).incomplete()).isTrue();
        assertThat(olis.transactions).hasSize(2);
    }

    @ParameterizedTest
    @CsvSource({
            "TIMEOUT,              did not answer",
            "CONNECTION_CLOSED,    did not answer",
            "HOST_UNKNOWN,         could not connect",
            "TRANSPORT_ERROR,      could not connect",
            "CERTIFICATE_EXPIRED,  certificate",
            "CERTIFICATE_REFUSED,  certificate",
            "REPLY_ALTERED,        cannot confirm",
            "REPLY_SIGNER_UNKNOWN, cannot confirm"})
    void shouldNameTheCause_whenTheExchangeFails(String category, String words) throws Exception {
        olis.olisAnswers(_ -> {
            throw new OlisTransportException(category, "FAKE_CODE", "FAKE");
        });

        JsonNode shown = search();

        assertThat(response.getStatus()).isEqualTo(502);
        assertThat(shown.get("ok").asBoolean()).isFalse();
        assertThat(shown.get("errorCode").asText()).isEqualTo(category);
        assertThat(shown.get("message").asText()).contains(words).doesNotContain("FAKE");
    }

    @ParameterizedTest
    @CsvSource({
            "HTTP_ERROR,              could not connect",
            "SOAP_FAULT,              not as expected",
            "SOAP_RESPONSE_TOO_LARGE, shorter period"})
    void shouldNameTheCause_whenAServerAnswersWithoutResults(String category, String words) throws Exception {
        olis.olisAnswers(_ -> new OlisSoapResponse(false, 500, null, null, "FAKE_CODE", category, 5L));

        JsonNode shown = search();

        assertThat(shown.get("ok").asBoolean()).isFalse();
        assertThat(shown.get("errorCode").asText()).isEqualTo(category);
        assertThat(shown.get("message").asText()).contains(words).doesNotContain("FAKE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldNameEveryCause_inEveryLanguage(String tag) throws Exception {
        request.addPreferredLocale(Locale.forLanguageTag(tag));
        Set<String> texts = new HashSet<>();
        for (String category : List.of("TIMEOUT", "TRANSPORT_ERROR", "CERTIFICATE_EXPIRED", "REPLY_ALTERED",
                "SOAP_RESPONSE_TOO_LARGE", "SOAP_FAULT")) {
            olis.olisAnswers(_ -> new OlisSoapResponse(false, 500, null, null, "FAKE_CODE", category, 5L));
            texts.add(search().get("message").asText());
        }
        olis.olisAnswers(OlisHl7GatewayHarness.reply("AR", "AR", null, 0));
        texts.add(search().get("message").asText());
        olis.olisAnswers(OlisHl7GatewayHarness.reply("AR", "AR", "401", 0));
        String refused = search().get("message").asText();

        assertThat(texts).hasSize(7).allMatch(text -> text.contains("OLIS")).noneMatch(text -> text.contains("???"));
        assertThat(refused).endsWith("FAKE-TEXT (401)").doesNotContain("???", "{0}");
    }

    /** Interface Specification R01.33, 10.2.4.8.8. A block indicator from the browser counts for nothing. */
    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "PATIENT_EXPRESS, PATIENT, PATIENT_EXPRESS, @ZPD.1^Z",
            "SDM_EXPRESS,     PATIENT, SDM_EXPRESS,     @ZPD.1^X~@ZSD.1^FAKE-SUSIE S.~@ZSD.2^FAKE-STORM",
            "EMERGENCY,       PATIENT, EMERGENCY,       @ZPD.1^R",
            "EMERGENCY,       OTHERS,  EMERGENCY,       @ZPD.1^Q",
            "-,               -,       PATIENT_EXPRESS, @ZPD.1^Z"})
    void shouldTellOlisWhoAllowedTheOverride_forEachBasis(String basis, String risk, String recorded, String sent)
            throws Exception {
        override(basis, "FAKE reason");
        request.setParameter("emergencyRisk", risk);
        request.setParameter("blockIndicator", "FAKE");

        assertThat(search().get("ok").asBoolean()).isTrue();

        assertThat(List.of(segment(olis.sent.get(0), "SPR").split("~@"))
                .stream().filter(parameter -> parameter.matches("Z[PS]D.*")).collect(Collectors.joining("~@", "@", "")))
                .isEqualTo(sent);
        assertThat(olis.overrides).singleElement()
                .satisfies(row -> assertThat(row.getConsentBasis()).isEqualTo(recorded));
    }

    /** The clinician pressed Continue, so an answer without the withheld results needs a word. */
    @ParameterizedTest(name = "{0} {1} {2}")
    @CsvSource({"AA, OK, 320", "AA, OK, 925", "AE, NF, 920"})
    void shouldSayThatOlisDidNotApplyTheOverride_besideWhatItSent(
            String acknowledgement, String queryStatus, String code) throws Exception {
        olis.olisAnswers(OlisHl7GatewayHarness.reply(acknowledgement, queryStatus, code, 1));
        override("PATIENT_EXPRESS", "FAKE reason");

        JsonNode shown = search();

        assertThat(shown.get("ok").asBoolean()).isTrue();
        assertThat(shown.path("message").asText()).startsWith("OLIS did not apply the consent override");
        assertThat(shown.path("truncated").asBoolean()).isFalse();
        assertThat(shown.get("reports")).singleElement()
                .satisfies(report -> assertThat(report.get("overrideApplied").asBoolean()).isFalse());
        assertThat(stored(shown).overrideVerified()).isFalse();
    }

    @Test
    void shouldSayBoth_whenTheListIsShortenedToo() throws Exception {
        olis.olisAnswers(OlisHl7GatewayHarness.part(1, 2, "FAKE-NEXT")
                .replace("QAK|", "ERR|^^^925&FAKE-TEXT&HL70357\rQAK|"));
        override("PATIENT_EXPRESS", "FAKE reason");

        JsonNode shown = search();

        assertThat(shown.get("truncated").asBoolean()).isTrue();
        assertThat(shown.get("message").asText())
                .contains("OLIS did not apply the consent override").doesNotStartWith("OLIS did not apply");
    }

    @Test
    void shouldSayNothingAboutAnOverride_thatWasAppliedOrNeverGiven() throws Exception {
        olis.olisAnswers(OlisHl7GatewayHarness.reply("AA", "OK", "320", 1));
        assertThat(search().has("message")).isFalse();

        olis.olisAnswers(OlisHl7GatewayHarness.reply("AA", "OK", "920", 1));
        override("PATIENT_EXPRESS", "FAKE reason");
        assertThat(search().has("message")).isFalse();
    }

    /** The page asks for all of it before it sends anything; the attempt is on record all the same (OLIS03.06). */
    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "SDM_EXPRESS, -,                     FAKE-STORM,                      -,    first name",
            "SDM_EXPRESS, FAKE-SUSIE,            '  ',                            -,    last name",
            "SDM_EXPRESS, FAKE-SUSIE-0123456789, FAKE-STORM,                      -,    20 characters",
            "SDM_EXPRESS, FAKE-SUSIE,            FAKE-STORM-0123456789-012345678, -,    30 characters",
            "EMERGENCY,   -,                     -,                               -,    who is at risk",
            "EMERGENCY,   -,                     -,                               FAKE, who is at risk"})
    void shouldAskForWhatIsMissing_beforeAnOverrideIsSent(String basis, String firstName, String lastName, String risk,
            String words) throws Exception {
        override(basis, "FAKE reason");
        request.setParameter("sdmFirstName", firstName);
        request.setParameter("sdmLastName", lastName);
        request.setParameter("emergencyRisk", risk);

        JsonNode shown = search();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(shown.get("message").asText()).contains(words).doesNotContain("FAKE");
        assertThat(olis.events).containsExactly("override HL7_UNKNOWN", "override HL7_NOT_SENT");
    }

    @Test
    void shouldRefuseTheOverride_onABasisThatDoesNotExist() throws Exception {
        override("FAKE", "FAKE reason");

        assertThat(search().get("message").asText()).contains("consent basis").doesNotContain("FAKE");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(olis.events).isEmpty();
    }

    @Test
    void shouldAcceptADecisionMaker_withNamesAsLongAsOlisTakes() throws Exception {
        override("SDM_EXPRESS", "FAKE reason");
        request.setParameter("sdmFirstName", " FAKE-SUSIE-012345678 ");
        request.setParameter("sdmLastName", "FAKE-STORM-0123456789-01234567");

        assertThat(search().get("ok").asBoolean()).isTrue();

        assertThat(segment(olis.sent.get(0), "SPR"))
                .contains("@ZSD.1^FAKE-SUSIE-012345678~@ZSD.2^FAKE-STORM-0123456789-01234567");
    }

    /** Table 90 of the specification has the licence types; the provider page stores the colleges. */
    @ParameterizedTest
    @CsvSource({"CPSO, MDL", "CNORNP, NPL", "CMO, ML", "OCP, PHARM", "nat, NAT", "DDSL, DDSL"})
    void shouldNameTheLicenceOfTheClinician_whoOverrides(String college, String licenceType) throws Exception {
        clinician.setPractitionerNoType(college);
        override("PATIENT_EXPRESS", "FAKE reason");

        assertThat(search().get("ok").asBoolean()).isTrue();

        assertThat(segment(olis.sent.get(0), "SPR")).contains("@ZRP.1.1^900001~@ZRP.1.13^" + licenceType + "~");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"-, CPSO", "'  ', CPSO", "900001, -", "900001, CNORN", "900001, RNEC"})
    void shouldRefuseTheOverride_withoutALicenceThatOlisKnows(String number, String college) throws Exception {
        // The clinic can stand in for a clinician without a licence in a search, but it overrides nothing.
        OlisDecryptedSoapCredentials clinic = olis.vault.loadDecryptedSoapCredentials();
        when(clinic.getHicId()).thenReturn("2.16.840.1.113883.3.59.1:4004");
        when(clinic.getHicName()).thenReturn("FAKE CLINIC");
        clinician.setPractitionerNo(number);
        clinician.setPractitionerNoType(college);
        clinician.setOhipNo("012345");
        override("PATIENT_EXPRESS", "FAKE reason");

        JsonNode shown = search();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(shown.get("message").asText()).contains("licence number").contains("Nothing was sent");
        assertThat(olis.sent).isEmpty();
        assertThat(olis.overrides).singleElement()
                .satisfies(row -> assertThat(row.getPcoiOutcomeCode()).isEqualTo("HL7_NOT_SENT"));
    }

    /**
     * Those queries are about a practitioner, a laboratory or a facility. From a chart they would bring results of
     * other people under the name of its patient.
     */
    @ParameterizedTest
    @ValueSource(strings = {"Z04", "Z05", "Z06", "Z07", "Z08", " z04 ", "FAKE"})
    void shouldRefuseAQuery_thatIsNotAboutThePatient(String profile) throws Exception {
        request.setParameter("profile", profile);

        JsonNode shown = search();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(shown.get("message").asText()).isEqualTo("Unsupported OLIS HL7 query profile");
        override("PATIENT_EXPRESS", "FAKE reason");
        assertThat(search().get("ok").asBoolean()).isFalse();
        assertThat(olis.events).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Z01", "z01", "Z02", ""})
    void shouldAskForThePatientOfTheChart_overThePatientQueries(String profile) throws Exception {
        request.setParameter("profile", profile);
        request.setParameter("placerGroupNumber", "FAKE-GROUP");
        request.setParameter("placerGroupAuthority", "2.16.840.1.113883.3.59.1:4004");

        assertThat(search().get("ok").asBoolean()).isTrue();

        assertThat(segment(olis.sent.get(0), "SPR")).contains("@PID.3.1^0000000001~");
        assertThat(olis.transactions).singleElement()
                .satisfies(row -> assertThat(row.getDemographicNo()).isEqualTo(7));
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldExplainARefusedOverride_inEveryLanguage(String tag) throws Exception {
        request.addPreferredLocale(Locale.forLanguageTag(tag));
        Set<String> texts = new HashSet<>();
        override("EMERGENCY", "FAKE reason");
        request.removeParameter("emergencyRisk");
        texts.add(search().get("message").asText());
        override("SDM_EXPRESS", "FAKE reason");
        request.removeParameter("sdmLastName");
        texts.add(search().get("message").asText());
        olis.olisAnswers(OlisHl7GatewayHarness.reply("AA", "NF", "925", 0));
        override("PATIENT_EXPRESS", "FAKE reason");
        texts.add(search().path("message").asText("???"));
        clinician.setPractitionerNoType(null);
        override("PATIENT_EXPRESS", "FAKE reason");
        texts.add(search().get("message").asText());

        assertThat(texts).hasSize(4).noneMatch(text -> text.contains("???"));
    }

    @Test
    void shouldRecordTheOverride_whenTheChartLacksWhatOlisNeeds() throws Exception {
        chart.setHin(null);
        override("EMERGENCY", "FAKE reason");

        assertThat(search().get("ok").asBoolean()).isFalse();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(olis.sent).isEmpty();
        assertThat(olis.overrides).singleElement().satisfies(row -> {
            assertThat(row.getProviderNo()).isEqualTo("101");
            assertThat(row.getDemographicNo()).isEqualTo(7);
            assertThat(row.getConsentBasis()).isEqualTo("EMERGENCY");
            assertThat(row.getReasonText()).isEqualTo("FAKE reason");
            assertThat(row.getPcoiOutcomeCode()).isEqualTo("HL7_NOT_SENT");
        });
    }

    /** Without a reason nobody has decided anything yet; the page asks for it. */
    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void shouldAskForAReason_beforeAnOverrideIsRecorded(String reason) throws Exception {
        override("PATIENT_EXPRESS", reason);

        assertThat(search().get("message").asText()).contains("reason is required");

        assertThat(olis.events).isEmpty();
    }

    private void override(String basis, String reason) {
        request.setParameter("consentOverride", "true");
        request.setParameter("consentBasis", basis);
        request.setParameter("consentReason", reason);
        request.setParameter("sdmFirstName", "FAKE-SUSIE S.");
        request.setParameter("sdmLastName", "FAKE-STORM");
        request.setParameter("emergencyRisk", "PATIENT");
    }

    private static String segment(String message, String name) {
        return message.lines().filter(line -> line.startsWith(name + "|")).findFirst().orElseThrow();
    }

    private OlisSearchSessionStore.StoredSearchResult stored(JsonNode shown) {
        return OlisSearchSessionStore.lookupResult(request.getSession(false), shown.get("resultHandle").asText(),
                "101", 7, Instant.now()).orElseThrow();
    }

    private JsonNode search() throws Exception {
        response = new MockHttpServletResponse();
        PageRequests.response(response);
        new ExecuteOlisQueryController(olis.rights, olis.availability, providerOf(settings), charts, providerOf(olis.gateway),
                providerOf(new OlisFhirBundleParser()), providerOf(olis.coordinator), providerOf(codeLists),
                providerOf(mock(OlisInboxIngestionService.class)), providerOf(new OlisPatientResolver(mock(LabRoutingLookupDao.class),
                        charts, new DemographicMergeResolver(mock(DemographicMergedDao.class))))).execute();
        return new ObjectMapper().readTree(response.getContentAsString());
    }
}
