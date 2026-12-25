/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisVaultStatus;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the OLIS settings and search pages the way the release answers: over FHIR only, with the
 * HL7 connection and polling closed by {@link OlisFeatureAvailability#isHl7TransportOffered()}.
 */
@Tag("integration")
@Tag("olis")
@DisplayName("OLIS pages without the HL7 connection and polling")
class OlisClosedHl7JspIntegrationTest {

    private static final String SETTINGS = "/WEB-INF/jsp/admin/olis/settings.jsp";
    private static final String SEARCH = "/WEB-INF/jsp/olis/search.jsp";
    private static final List<String> CLOSED_FIELDS = List.of(
            "hl7SoapEnabled", "soapEndpointUrl", "sendingApplication", "sendingFacility", "hicId", "hicName",
            "pollIntervalMinutes", "maxResponseBytes", "outageAlertThreshold", "mtlsKeystoreBase64", "mtlsPassword",
            "wssKeystoreBase64", "wssPassword", "truststorePem", "pollTargetScopeType", "pollTargetProviderNo",
            "pollTargetLicenseType", "pollTargetLicenseNumber", "pollTargetStart", "pollTargetEnabled");
    private static final List<String> FHIR_FIELDS = List.of(
            "enabled", "fhirEnabled", "fhirServiceCode", "fhirEndpointPath", "connectTimeoutSeconds",
            "readTimeoutSeconds", "pcoiToolbarKey", "fhirIssuerToolbarKey", "customClientSecret",
            "clearCustomClientSecret");
    private static final List<String> CLOSED_PARTS = List.of(
            "olisPollTargetHeading", "olisPollNowBtn", "olisTargetsHeading", "olisAlertsHeading", "olisRunsHeading");

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(SETTINGS, SEARCH).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldHideHl7AndPollingAndSaySo_whenTheReleaseDoesNotOfferThem(String tag) throws Exception {
        ResourceBundle labels = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(tag));
        Document page = settings(tag, new OlisFeatureAvailability(() -> "ON").isHl7TransportOffered(), "POLL_NOT_OFFERED");

        assertThat(page.select("#olisNotOffered").text()).isEqualTo(labels.getString("olis.settings.notOffered"));
        assertThat(page.select("main > .alert").eachText())
                .contains(labels.getString("olis.settings.outcome.pollNotOffered"));
        assertThat(page.select("#olisSettingsForm [name]").eachAttr("name")).containsExactlyInAnyOrderElementsOf(FHIR_FIELDS);
        assertThat(page.select("form").eachAttr("action")).containsExactly(
                "/carlos/admin/olis/settings/save", "/carlos/admin/olis/nomenclature/upload");
        assertThat(page.select("#" + String.join(", #", CLOSED_PARTS))).isEmpty();
        assertThat(page.select("main").text())
                .doesNotContain(labels.getString("olis.settings.vault.mtls"))
                .doesNotContain(labels.getString("olis.settings.vault.wss"))
                .doesNotContain(labels.getString("olis.settings.vault.truststore"))
                .contains(labels.getString("olis.settings.vault.clientSecret"))
                .doesNotContain("???");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldSayThatTheCodeListWasNotImported_whenItWasRefused(String tag) throws Exception {
        ResourceBundle labels = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(tag));

        assertThat(settings(tag, false, "NOMENCLATURE_ERROR").select("main > .alert-danger").eachText())
                .containsExactly(labels.getString("olis.settings.outcome.nomenclatureError"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldSayHowManyCodesWereLoaded_afterAnUpload(String tag) throws Exception {
        String message = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(tag))
                .getString("olis.settings.outcome.nomenclatureUploaded");

        Element complete = uploaded(tag, 3520, 0);
        assertThat(complete.text().replaceAll("\\D", "")).isEqualTo("35200");
        assertThat(complete.text()).startsWith(message.substring(0, message.indexOf("{0}")).strip());
        assertThat(complete.hasClass("alert-success")).isTrue();

        Element partly = uploaded(tag, 41, 7);
        assertThat(partly.text().replaceAll("\\D", "")).isEqualTo("417");
        assertThat(partly.hasClass("alert-warning")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldNameTheExpectedColumns_besideTheUploadField(String tag) throws Exception {
        Document page = settings(tag, false, null);

        Element layout = page.getElementById(page.getElementById("nomenclatureFile").attr("aria-describedby"));
        assertThat(layout.select("li span").eachText()).containsExactly(
                "OLIS Test Request Code, Test Request Name, Test Request Category, Sort Key, Validation Status Indicator",
                "LOINC Code, Result Alternate Name 1, Result Category, Units, Validation Status Indicator");
        assertThat(layout.text()).contains("CSV UTF-8").contains("sort_key").doesNotContain("???");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldNameTheRecordsWithoutALicenceType_forTheAdministrator(String tag) throws Exception {
        ResourceBundle labels = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(tag));
        Provider untyped = new Provider("977001", "FAKE-<b>LAST", "nurse", "F", "", "FAKE-FIRST");

        Element card = settings(tag, List.of(untyped)).selectFirst("section[aria-labelledby=olisUntypedProvidersHeading]");
        assertThat(card.selectFirst("h2").text()).isEqualTo(
                labels.getString("olis.settings.section.untypedProviders").replace("{0}", labels.getString("admin.provider.formCPSIDType")));
        assertThat(card.selectFirst("p").text()).contains(labels.getString("admin.provider.formCPSIDType"))
                .doesNotContain("???").doesNotContain("{0}");
        assertThat(card.select("li").eachText()).containsExactly("FAKE-<b>LAST, FAKE-FIRST (977001)");

        assertThat(settings(tag, List.of()).getElementById("olisUntypedProvidersHeading")).isNull();
    }

    private static Element uploaded(String tag, int loaded, int skipped) throws Exception {
        return settings(tag, false, "NOMENCLATURE_UPLOADED", loaded, skipped).selectFirst("main > .alert[role=status]");
    }

    @Test
    void shouldStillShowTheHl7AndPollingFields_whenATransportIsOfferedAgain() throws Exception {
        Document page = settings("en-CA", true, null);

        assertThat(page.select("#olisSettingsForm [name]").eachAttr("name")).containsAll(CLOSED_FIELDS).containsAll(FHIR_FIELDS);
        assertThat(CLOSED_PARTS).allSatisfy(id -> assertThat(page.getElementById(id)).isNotNull());
        assertThat(page.getElementById("olisNotOffered")).isNull();
    }

    @Test
    void shouldOfferOnlyFhir_onTheSearchPage() throws Exception {
        Document page = search("en-CA", true);

        assertThat(page.select("#olisTransport option").eachAttr("value")).containsExactly("FHIR_R4");
        assertThat(page.select("#olisConsentSdm, #olisConsentRisk")).as("the Ontario Health window asks").isEmpty();
        assertThat(page.getElementById("olisSearchSubmitBtn").hasAttr("disabled")).isFalse();
        assertThat(page.getElementById("olisNoTransport")).isNull();
    }

    /** Over HL7 the page itself asks what OLIS wants to know about an override (R01.33, 10.2.4.8.8). */
    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldAskForTheDecisionMakerAndTheRisk_whenHl7IsOffered(String tag) throws Exception {
        Document page = search(tag, true, true);

        assertThat(page.getElementById("olisConsentSdmFirstName").attr("maxlength")).isEqualTo("20");
        assertThat(page.getElementById("olisConsentSdmLastName").attr("maxlength")).isEqualTo("30");
        assertThat(page.select("#olisConsentRiskOf option").eachAttr("value")).containsExactly("", "PATIENT", "OTHERS");
        for (String field : List.of("olisConsentSdmFirstName", "olisConsentSdmLastName", "olisConsentRiskOf")) {
            assertThat(page.getElementById(field).hasAttr("required")).as(field).isTrue();
            assertThat(page.select("label[for=" + field + "]").text()).as(field).isNotBlank().doesNotContain("???");
        }
        assertThat(page.select("#olisConsentRiskOf option").text()).isNotBlank().doesNotContain("???");
        assertThat(page.select("#olisConsentSdm, #olisConsentRisk")).hasSize(2)
                .allSatisfy(group -> assertThat(group.hasClass("d-none")).isTrue());
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldSayWhySearchingIsNotPossible_whenFhirIsSwitchedOff(String tag) throws Exception {
        ResourceBundle labels = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(tag));
        Document page = search(tag, false);

        assertThat(page.select("#olisNoTransport").text()).isEqualTo(labels.getString("olis.search.transport.none"));
        assertThat(page.getElementById("olisSearchSubmitBtn").hasAttr("disabled")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldOfferALookupAndSayThatTheListIsShortened_forBothCodeFilters(String tag) throws Exception {
        Document page = search(tag, true);

        assertThat(page.select("[data-code-table]").eachAttr("data-code-table")).containsExactly("REQUEST", "RESULT");
        for (Element field : page.select("[data-code-table]")) {
            assertThat(page.getElementById(field.attr("data-code-list")).normalName()).isEqualTo("select");
            assertThat(field.attr("aria-label")).isNotBlank().doesNotContain("???");
        }
        String notice = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(tag))
                .getString("olis.search.codes.shortened");
        // Only the list of result codes is full.
        assertThat(page.getElementById("olisRequestCodesNote").text()).isEmpty();
        assertThat(page.getElementById("olisResultCodesNote").text()).isEqualTo(notice);
        Element app = page.getElementById("olisSearchApp");
        assertThat(app.attr("data-codes-url")).isEqualTo("/carlos/olis/codes");
        assertThat(app.attr("data-codes-shortened")).isEqualTo(notice);
        assertThat(app.attr("data-codes-none") + app.attr("data-codes-failed")).isNotBlank().doesNotContain("???");
        assertThat(page.select("script[src$=/share/javascript/olis-code-lookup.js]")).hasSize(1);
    }

    private static Document settings(String tag, boolean hl7Offered, String outcome) throws Exception {
        return settings(tag, hl7Offered, outcome, 0, 0);
    }

    private static Document settings(String tag, List<Provider> untyped) throws Exception {
        return settings(tag, false, null, 0, 0, untyped);
    }

    private static Document settings(String tag, boolean hl7Offered, String outcome, int loaded, int skipped)
            throws Exception {
        return settings(tag, hl7Offered, outcome, loaded, skipped, List.of());
    }

    private static Document settings(
            String tag, boolean hl7Offered, String outcome, int loaded, int skipped, List<Provider> untyped)
            throws Exception {
        OlisVaultStatus status = new OlisVaultStatus(
                true, true, false, "OLIS", "/DiagnosticReport", "https://hial.example.invalid/olis",
                "FAKE-APP", "FAKE-CLINIC", "FAKE-HIC", "FAKE HIC NAME", 15, 10, 60, 4_194_304, 3, 0,
                "pcoi", "fhir", true, "CN=FAKE-MTLS", null, true, "CN=FAKE-WSS", null, true, true, null, null, null);
        return server.request(SETTINGS).header("Accept-Language", tag).render(request -> {
            request.setAttribute("olisStatus", status);
            request.setAttribute("olisCanWrite", true);
            request.setAttribute("olisOutcome", outcome);
            request.setAttribute("olisHl7Offered", hl7Offered);
            request.setAttribute("olisCodesLoaded", loaded);
            request.setAttribute("olisRowsSkipped", skipped);
            request.setAttribute("olisRequestNomenclatureCount", 12L);
            request.setAttribute("olisResultNomenclatureCount", 24L);
            request.setAttribute("olisUntypedProviders", untyped);
        }).assertOk().document();
    }

    private static Document search(String tag, boolean fhirEnabled) throws Exception {
        return search(tag, fhirEnabled, false);
    }

    private static Document search(String tag, boolean fhirEnabled, boolean hl7Enabled) throws Exception {
        return server.request(SEARCH).header("Accept-Language", tag).render(request -> {
            request.setAttribute("olisFhirEnabled", fhirEnabled);
            request.setAttribute("olisHl7SoapEnabled", hl7Enabled);
            request.setAttribute("olisDemographicNo", 1001);
            request.setAttribute("olisRequestCodesShortened", false);
            request.setAttribute("olisResultCodesShortened", true);
        }).assertOk().document();
    }
}
