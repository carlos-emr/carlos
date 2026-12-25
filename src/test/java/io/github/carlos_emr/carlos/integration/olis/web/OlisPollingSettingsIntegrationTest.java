/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisConfigUpdateRequest;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisVaultStatus;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisAlertEventDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollRunDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisRequestNomenclatureDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisResultNomenclatureDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.jsoup.Connection;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.FormElement;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The OLIS settings page as a clinic meets it once the HL7 connection and polling are offered: each test opens the
 * real page through its action, fills in the form that the page sent, and saves it with the real action.
 */
@Tag("integration")
@Tag("olis")
@DisplayName("OLIS settings page with polling")
class OlisPollingSettingsIntegrationTest {

    private static final String SETTINGS = "/WEB-INF/jsp/admin/olis/settings.jsp";
    private static final Instant NOW = Instant.parse("2026-12-20T18:00:00Z");

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final OlisFeatureAvailability offered = mock(OlisFeatureAvailability.class);
    private final OlisCredentialVaultService vault = mock(OlisCredentialVaultService.class);
    private final OlisAlertEventDao alerts = mock(OlisAlertEventDao.class);
    private final OlisPollRunDao runs = mock(OlisPollRunDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final StoredTargets targets = new StoredTargets();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final LoggedInInfo administrator = new LoggedInInfo();

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(SETTINGS).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void openTheConnection() {
        when(rights.hasPrivilege(any(), eq("_admin.olis"), any(), isNull())).thenReturn(true);
        when(offered.isAvailable()).thenReturn(true);
        when(offered.isHl7TransportOffered()).thenReturn(true);
        when(vault.getStatus(any())).thenReturn(new OlisVaultStatus(
                true, true, true, "OLIS", "/DiagnosticReport", "https://hial.example.invalid/olis",
                "2.16.840.1.1:FAKE", "FAKE-PRODUCT", "2.16.840.1.1:FAKE-HIC", "FAKE HIC NAME", 30, 10, 60, 10_485_760, 3,
                0, "pcoi", "fhir", true, "CN=FAKE-MTLS", null, true, "CN=FAKE-WSS", null, true, true, null, null, null));
        when(providers.getActiveProviders()).thenReturn(List.of(
                new Provider("102", "FAKE-<Brown>", "nurse", "F", "", "Bea"),
                new Provider("101", "FAKE-Smith", "doctor", "M", "", "Al")));
        administrator.setLoggedInProvider(new Provider("999998"));
        ActionContext.of().bind();
    }

    @AfterEach
    void clearTheRequest() {
        ActionContext.clear();
    }

    @Test
    void shouldSaveTheSettings_whenThePollingTargetIsLeftAsItIs() throws Exception {
        Map<String, String> form = form(open());
        form.put("pollIntervalMinutes", "45");

        assertThat(save(form)).isEqualTo("SAVED");

        assertThat(savedSettings().getPollIntervalMinutes()).isEqualTo(45);
        assertThat(targets.rows).isEmpty();
    }

    @Test
    void shouldSwitchOlisOff_withoutAPollingTarget() throws Exception {
        Map<String, String> form = form(open());
        form.remove("enabled");

        assertThat(save(form)).isEqualTo("SAVED");

        assertThat(savedSettings().isEnabled()).isFalse();
        assertThat(targets.rows).isEmpty();
    }

    /** A page that was opened before the first option was empty sends the scope of a target with nothing else. */
    @ParameterizedTest
    @ValueSource(strings = {"PROVIDER_Z04", "FACILITY_Z06"})
    void shouldSaveTheSettings_whenOnlyTheScopeOfATargetWasSent(String scope) throws Exception {
        assertThat(saveWith(Map.of("pollTargetScopeType", scope))).isEqualTo("SAVED");

        assertThat(targets.rows).isEmpty();
    }

    @ParameterizedTest(name = "scope {0}, type {1}, number {2}, provider {3}")
    @CsvSource({
            "PROVIDER_Z04, MDL,       ,       ",
            "PROVIDER_Z04,    , 900001,       ",
            "PROVIDER_Z04,    ,       , 101   ",
            "            , MDL, 900001, 101   ",
            "FACILITY_Z06, MDL,      , 101   ",
            "FACILITY_Z06,    ,       , 101   "})
    void shouldRefuseAHalfFilledTarget_andSayWhatIsMissing(String scope, String type, String number, String provider)
            throws Exception {
        String outcome = saveWith(target(scope, type, number, provider));

        assertThat(outcome).isEqualTo("TARGET_INCOMPLETE");
        assertThat(targets.rows).isEmpty();
        verify(vault, never()).saveConfig(any(), any());
        assertSaysInEveryLanguage(outcome, "olis.settings.outcome.targetIncomplete");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldOfferThePublishedLicenceTypes_inEveryLanguage(String tag) throws Exception {
        Document page = open(tag, Map.of());

        Elements types = page.select("select#pollTargetLicenseType option");
        assertThat(types.eachAttr("value")).containsExactly("", "MDL", "NPL", "ML", "DDSL", "NAT", "PHARM");
        assertThat(types).filteredOn(type -> !type.val().isEmpty())
                .allSatisfy(type -> assertThat(type.text()).matches("\\p{L}.+ \\(" + type.val() + "\\)"));
        assertThat(page.text()).doesNotContain("NUR", "MID)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"MDL", "NPL", "ML", "DDSL", "NAT", "PHARM"})
    void shouldSaveATarget_withEachPublishedLicenceType(String type) throws Exception {
        assertThat(saveWith(target("PROVIDER_Z04", type, "900001", "101"))).isEqualTo("SAVED");

        assertThat(targets.rows).singleElement()
                .extracting(OlisProviderPollState::getLicenseType, OlisProviderPollState::getLicenseNumber)
                .containsExactly(type, "900001");
    }

    @ParameterizedTest
    @ValueSource(strings = {"NUR", "MID", "MDLX", "MD"})
    void shouldRefuseATarget_withALicenceTypeThatOlisDoesNotDefine(String type) throws Exception {
        String outcome = saveWith(target("PROVIDER_Z04", type, "900001", "101"));

        assertThat(outcome).isEqualTo("TARGET_LICENSE_TYPE");
        assertThat(targets.rows).isEmpty();
        verify(vault, never()).saveConfig(any(), any());
        assertSaysInEveryLanguage(outcome, "olis.settings.outcome.targetLicenseType");
    }

    /** The licence types name practitioners; a query for a facility carries no licence type. */
    @ParameterizedTest
    @CsvSource({"''", "MDL"})
    void shouldSaveAFacility_withoutALicenceType(String type) throws Exception {
        assertThat(saveWith(target("FACILITY_Z06", type, "2.16.840.1.113883.3.59.3:9999", "101"))).isEqualTo("SAVED");

        assertThat(targets.rows).singleElement()
                .extracting(OlisProviderPollState::getScopeType, OlisProviderPollState::getLicenseType)
                .containsExactly("FACILITY_Z06", "FAC");
    }

    @ParameterizedTest
    @CsvSource({"en-CA, Not chosen", "fr-CA, Non choisi", "es, Sin elegir", "pl, Nie wybrano", "pt-BR, Não escolhido"})
    void shouldOfferTheActiveProviders_byName(String tag, String none) throws Exception {
        Elements choices = open(tag, Map.of()).select("select#pollTargetProviderNo option");

        assertThat(choices.eachAttr("value")).containsExactly("", "102", "101");
        assertThat(choices.eachText()).containsExactly(none, "FAKE-<Brown>, Bea (102)", "FAKE-Smith, Al (101)");
    }

    @ParameterizedTest
    @CsvSource({"PROVIDER_Z04, 900001", "FACILITY_Z06, 2.16.840.1.113883.3.59.3:9999"})
    void shouldRefuseATarget_withANumberOfNoActiveProvider(String scope, String number) throws Exception {
        String outcome = saveWith(target(scope, "MDL", number, "103"));

        assertThat(outcome).isEqualTo("TARGET_PROVIDER_UNKNOWN");
        assertThat(targets.rows).isEmpty();
        verify(vault, never()).saveConfig(any(), any());
        assertSaysInEveryLanguage(outcome, "olis.settings.outcome.targetProviderUnknown");
    }

    /** OLIS has to be told who asks, and an automatic query has only the target to take that from. */
    @ParameterizedTest
    @CsvSource({"PROVIDER_Z04, 900001", "FACILITY_Z06, 2.16.840.1.113883.3.59.3:9999"})
    void shouldRefuseATarget_whenNobodyIsNamedForTheQuery(String scope, String number) throws Exception {
        String outcome = saveWith(target(scope, "MDL", number, ""));

        assertThat(outcome).isEqualTo("TARGET_PROVIDER_REQUIRED");
        assertThat(targets.rows).isEmpty();
        verify(vault, never()).saveConfig(any(), any());
        assertSaysInEveryLanguage(outcome, "olis.settings.outcome.targetProviderRequired");
    }

    @Test
    void shouldSaveATargetWithoutAProvider_whenAProviderRecordHasTheLicence() throws Exception {
        when(providers.getProviderByPractitionerNo("900001")).thenReturn(new Provider("101"));

        assertThat(saveWith(target("PROVIDER_Z04", "MDL", "900001", ""))).isEqualTo("SAVED");

        assertThat(targets.rows).singleElement().extracting(OlisProviderPollState::getProviderNo).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"9999", "FAKE-CLINIC", "2.16.840.1.113883.3.59.3"})
    void shouldRefuseAFacility_withoutTheIdentifierThatOlisUses(String number) throws Exception {
        String outcome = saveWith(target("FACILITY_Z06", "", number, "101"));

        assertThat(outcome).isEqualTo("TARGET_FACILITY_NUMBER");
        assertThat(targets.rows).isEmpty();
        verify(vault, never()).saveConfig(any(), any());
        assertSaysInEveryLanguage(outcome, "olis.settings.outcome.targetFacilityNumber");
    }

    @Test
    void shouldTakeALongFacilityIdentifier_asFarAsTheTableHoldsIt() throws Exception {
        String identifier = "2.16.840.1.113883.3.239.9999.123456:FAKE-CLINIC-1234567890123456";
        assertThat(identifier).hasSize(64);
        assertThat(open().getElementById("pollTargetLicenseNumber").attr("maxlength")).isEqualTo("64");

        assertThat(saveWith(target("FACILITY_Z06", "", identifier, "101"))).isEqualTo("SAVED");

        assertThat(targets.rows).singleElement().extracting(OlisProviderPollState::getLicenseNumber).isEqualTo(identifier);
    }

    private static Map<String, String> target(String scope, String type, String number, String provider) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("pollTargetScopeType", scope);
        fields.put("pollTargetLicenseType", type);
        fields.put("pollTargetLicenseNumber", number);
        fields.put("pollTargetProviderNo", provider);
        return fields;
    }

    private void assertSaysInEveryLanguage(String outcome, String key) throws Exception {
        for (String tag : List.of("en-CA", "fr-CA", "es", "pl", "pt-BR")) {
            String text = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(tag)).getString(key);
            assertThat(open(tag, Map.of("outcome", outcome)).select("main > .alert-danger[role=alert]").eachText())
                    .as(tag).containsExactly(text.replace("''", "'"));
        }
    }

    private Document open() throws Exception {
        return open("en-CA", Map.of());
    }

    private Document open(String tag, Map<String, String> parameters) throws Exception {
        MockHttpServletRequest request = request("GET", parameters);
        assertThat(new ViewOlisSettings2Action(rights, offered, vault, targets, runs, alerts,
                mock(OlisRequestNomenclatureDao.class), mock(OlisResultNomenclatureDao.class), providers).execute())
                .isEqualTo(ActionSupport.SUCCESS);
        Document page = server.request(SETTINGS).header("Accept-Language", tag).render(shown ->
                Collections.list(request.getAttributeNames())
                        .forEach(name -> shown.setAttribute(name, request.getAttribute(name)))).assertOk().document();
        assertThat(page.text()).doesNotContain("???");
        return page;
    }

    /** What a browser sends for the settings form when nothing on the page is touched. */
    private static Map<String, String> form(Document page) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (Connection.KeyVal field : ((FormElement) page.getElementById("olisSettingsForm")).formData()) {
            fields.put(field.key(), field.value());
        }
        return fields;
    }

    /** Saves the settings page after these fields were changed; a {@code null} stands for an emptied one. */
    private String saveWith(Map<String, String> changed) throws Exception {
        Map<String, String> form = form(open());
        changed.forEach((name, value) -> form.put(name, value == null ? "" : value));
        return save(form);
    }

    private String save(Map<String, String> form) throws Exception {
        request("POST", form);
        MockHttpServletResponse response = new MockHttpServletResponse();
        ServletActionContext.setResponse(response);
        assertThat(new SaveOlisSettings2Action(rights, offered, vault, targets, providers, clock).execute())
                .isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(303);
        return response.getHeader("Location").substring("/carlos/admin/olis/settings?outcome=".length());
    }

    private OlisConfigUpdateRequest savedSettings() {
        ArgumentCaptor<OlisConfigUpdateRequest> saved = ArgumentCaptor.forClass(OlisConfigUpdateRequest.class);
        verify(vault).saveConfig(any(), saved.capture());
        return saved.getValue();
    }

    private MockHttpServletRequest request(String method, Map<String, String> parameters) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/carlos/admin/olis/settings");
        request.setContextPath("/carlos");
        request.getSession(true).setAttribute(administrator.LOGGED_IN_INFO_KEY, administrator);
        parameters.forEach(request::setParameter);
        ServletActionContext.setRequest(request);
        ServletActionContext.setResponse(new MockHttpServletResponse());
        return request;
    }

    /** The table of polling targets, without a database. */
    private static final class StoredTargets extends OlisProviderPollStateDao {
        private final List<OlisProviderPollState> rows = new ArrayList<>();

        @Override
        public List<OlisProviderPollState> findAllTargets() {
            return List.copyOf(rows);
        }

        @Override
        public Optional<OlisProviderPollState> findByTargetKey(String scopeType, String licenseType, String number) {
            return rows.stream().filter(row -> row.getScopeType().equals(scopeType)
                    && row.getLicenseType().equalsIgnoreCase(licenseType)
                    && row.getLicenseNumber().equals(number)).findFirst();
        }

        @Override
        public OlisProviderPollState saveOrUpdate(OlisProviderPollState row) {
            if (row.getId() == null) {
                row.setId(rows.size() + 1L);
                rows.add(row);
            }
            return row;
        }
    }
}
