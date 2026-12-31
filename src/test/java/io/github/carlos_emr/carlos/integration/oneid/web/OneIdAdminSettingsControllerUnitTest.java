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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdAuthorityMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdJweMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdResponseMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdUaoSelectionSource;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfileValidator;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService.ConfigActionOutcome;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.ProfileSecrets;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.integration.oneid.web.OneIdAdminPages.PROVIDER_NO;
import static io.github.carlos_emr.carlos.integration.oneid.web.OneIdAdminPages.REMOTE_ADDR;
import static io.github.carlos_emr.carlos.integration.oneid.web.OneIdAdminPages.SECURITY_NO;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.mockito.Mockito.clearInvocations;

/**
 * The settings page of ONE ID: the right for each address, what each form hands to the service, what the page says of
 * the answer, and how the draft is read from its form.
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID settings: rights, methods, operations and the form of the draft")
class OneIdAdminSettingsControllerUnitTest {

    private static final String CONFIG = "_admin.oneid.config";
    private static final String ADDRESS = "/admin/oneId/settings";
    private static final String SAVE = ADDRESS + "SaveDraft";
    private static final String PAGE = "/WEB-INF/jsp/admin/oneid/settings.jsp";
    private static final String DEPLOYMENT = "fake-deployment";
    private static final String PST_ISSUER =
            "https://login.pst.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaaspstoidc";
    private static final String PROD_ISSUER =
            "https://login.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaasoidc";

    private final OneIdProfileConfigService configService = mock(OneIdProfileConfigService.class);
    private final OneIdProfileRuntimeLoader runtimeLoader = mock(OneIdProfileRuntimeLoader.class);
    private final OneIdProfileConfig storedConfig = mock(OneIdProfileConfig.class);
    private final ConfigActionOutcome outcome = new ConfigActionOutcome(true, List.of(), null, "REF-5");
    private final Map<String, String> form = new HashMap<>();
    private final OneIdAdminPages pages = new OneIdAdminPages(OneIdAdminSettingsController.class,
            rights -> new OneIdAdminSettingsController(rights, providerOf(configService), providerOf(runtimeLoader)));

    @BeforeEach
    void setUp() {
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn(DEPLOYMENT);
        when(runtimeLoader.getTrustRoots()).thenReturn(roots);
        when(configService.loadOrDefaultConfig()).thenReturn(storedConfig);
        when(configService.validateDraft(anyBoolean(), any(), anyString())).thenReturn(outcome);
        when(configService.activateDraft(anyBoolean(), any(), anyString(), anyString())).thenReturn(outcome);
        when(configService.updateModeSwitches(anyBoolean(), anyBoolean(), anyBoolean(), any(), anyString(), anyString()))
                .thenReturn(outcome);
        when(configService.withdrawKey(any(), anyBoolean(), any(), anyString(), anyString())).thenReturn(outcome);
        when(configService.saveDraft(anyLong(), any(), any(), any(), anyString(), anyString())).thenReturn(outcome);
        pages.grantOnly(CONFIG, "w");
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private void verifyNoServiceCalls() {
        verify(configService, never()).validateDraft(anyBoolean(), any(), anyString());
        verify(configService, never()).activateDraft(anyBoolean(), any(), anyString(), anyString());
        verify(configService, never()).updateModeSwitches(anyBoolean(), anyBoolean(), anyBoolean(), any(), anyString(),
                anyString());
        verify(configService, never()).withdrawKey(any(), anyBoolean(), any(), anyString(), anyString());
        verify(configService, never()).saveDraft(anyLong(), any(), any(), any(), anyString(), anyString());
    }

    @ParameterizedTest(name = "a {0} is served with only the read right granted")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should show the settings with only the read right, and tell the page that the user cannot write")
    void shouldShowTheSettingsWithOnlyTheReadRight_forALink(String method) throws Exception {
        pages.grantOnly(CONFIG, "r");
        // Only operation= stands for an earlier form of the page; other values of a link change nothing.
        form.putAll(Map.of("issuer", "https://fake.example", "clientId", "fake-client", "directLoginEnabled", "true",
                "stepUpEnabled", "true", "gatewayEnabled", "true"));

        pages.send(method, ADDRESS, form);

        assertThat(pages.response.getForwardedUrl()).isEqualTo(PAGE);
        verify(pages.rights).hasPrivilege(any(), eq(CONFIG), eq("r"), isNull());
        assertThat(pages.shown("oneIdConfig")).isSameAs(storedConfig);
        assertThat(pages.shown("oneIdDraft")).isNotNull();
        assertThat(pages.shown("oneIdSecretSentinel")).isEqualTo(OneIdProfileConfigService.MASKED_SECRET_SENTINEL);
        assertThat(pages.shown("oneIdCanWrite")).isEqualTo(Boolean.FALSE);
        assertThat(pages.shown("oneIdActionSuccess")).isNull();
        assertThat(pages.shown("oneIdSupportRef")).isNull();
        assertThat(pages.response.getHeader("Cache-Control")).contains("no-store");
        verifyNoServiceCalls();
    }

    @ParameterizedTest(name = "{0} {1} needs {2}")
    @CsvSource({"GET,'',r", "POST,SaveDraft,w", "POST,Validate,w", "POST,Activate,w", "POST,UpdateModes,w",
            "POST,WithdrawKey,w"})
    @DisplayName("should refuse whoever has every right but the one of the address")
    void shouldRefuse_withoutTheRightOfTheAddress(String method, String operation, String right) throws Exception {
        pages.grantEverythingBut(CONFIG, right);

        pages.send(method, ADDRESS + operation, form);

        assertThat(pages.response.getStatus()).isEqualTo(403);
        verifyNoInteractions(configService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"SaveDraft", "Validate", "Activate", "UpdateModes", "WithdrawKey"})
    @DisplayName("should ask for the write right alone when something is changed, and tell the page that the user can write")
    void shouldAskForWrite_whenSomethingIsChanged(String operation) throws Exception {
        assertThat(pages.post(ADDRESS + operation, form).getForwardedUrl()).isEqualTo(PAGE);

        verify(pages.rights, never()).hasPrivilege(any(), anyString(), eq("r"), isNull());
        assertThat(pages.shown("oneIdCanWrite")).isEqualTo(Boolean.TRUE);
    }

    @ParameterizedTest(name = "{0} {1} is answered 405")
    @CsvSource({"PUT,''", "DELETE,''", "PATCH,''", "POST,''", "GET,SaveDraft", "HEAD,SaveDraft", "GET,Validate",
            "HEAD,Validate", "GET,Activate", "HEAD,Activate", "GET,UpdateModes", "HEAD,UpdateModes", "GET,WithdrawKey",
            "HEAD,WithdrawKey"})
    @DisplayName("should answer 405 when the page is posted to or a change is asked for by a link")
    void shouldAnswer405_forAnyOtherMethod(String method, String operation) throws Exception {
        pages.send(method, ADDRESS + operation, form);

        assertThat(pages.response.getStatus()).isEqualTo(405);
        verifyNoInteractions(configService);
    }

    @ParameterizedTest
    @CsvSource({"GET,activate", "HEAD,validate"})
    @DisplayName("should refuse a link to the page that names an operation")
    void shouldRefuseTheLink_whenItNamesAnOperation(String method, String operation) throws Exception {
        pages.grantOnly(CONFIG, "r");

        pages.send(method, ADDRESS, Map.of("operation", operation));

        assertThat(pages.response.getStatus()).isEqualTo(400);
        verifyNoInteractions(configService);
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"GET,''", "POST,SaveDraft", "POST,Validate", "POST,Activate", "POST,UpdateModes", "POST,WithdrawKey"})
    @DisplayName("should answer 404 and touch nothing when the clinic is not in Ontario")
    void shouldAnswerNotFound_whenTheClinicIsNotInOntario(String method, String operation) throws Exception {
        pages.inProvince("BC");

        pages.send(method, ADDRESS + operation, form);

        assertThat(pages.response.getStatus()).isEqualTo(404);
        verifyNoInteractions(configService, runtimeLoader);
    }

    @ParameterizedTest(name = "validateGateway=\"{0}\" gives {1}")
    @CsvSource(value = {"true,true", "TRUE,true", "false,false", "NULL,false"}, nullValues = "NULL")
    @DisplayName("should check the draft, with the gateway only when that is ticked")
    void shouldValidateTheDraft_whenThatIsAskedFor(String ticked, boolean expected) throws Exception {
        if (ticked != null) {
            form.put("validateGateway", ticked);
        }

        pages.post(ADDRESS + "Validate", form);

        verify(configService).validateDraft(expected, SECURITY_NO, REMOTE_ADDR);
        verify(configService, never()).saveDraft(anyLong(), any(), any(), any(), anyString(), anyString());
    }

    @ParameterizedTest(name = "confirmIssuerMigration=\"{0}\" gives {1}")
    @CsvSource(value = {"true,true", "TRUE,true", "false,false", "NULL,false"}, nullValues = "NULL")
    @DisplayName("should activate the draft, confirming the change of issuer only when that is ticked")
    void shouldActivateTheDraft_whenThatIsAskedFor(String ticked, boolean expected) throws Exception {
        if (ticked != null) {
            form.put("confirmIssuerMigration", ticked);
        }

        pages.post(ADDRESS + "Activate", form);

        verify(configService).activateDraft(expected, SECURITY_NO, PROVIDER_NO, REMOTE_ADDR);
        verify(configService, never()).saveDraft(anyLong(), any(), any(), any(), anyString(), anyString());
    }

    @ParameterizedTest(name = "direct={0} stepUp={1} gateway={2}")
    @CsvSource({"true,false,false", "false,true,false", "false,false,true", "true,true,true", "false,false,false"})
    @DisplayName("should hand each of the three switches to its own place")
    void shouldUpdateTheModes_asTheyAreTicked(boolean direct, boolean stepUp, boolean gateway) throws Exception {
        form.put("directLoginEnabled", direct ? "true" : "false");
        form.put("stepUpEnabled", stepUp ? "TRUE" : "false");
        form.put("gatewayEnabled", gateway ? "true" : "false");

        pages.post(ADDRESS + "UpdateModes", form);

        verify(configService).updateModeSwitches(direct, stepUp, gateway, SECURITY_NO, PROVIDER_NO, REMOTE_ADDR);
    }

    @Test
    @DisplayName("should switch every mode off when no switch is sent, as a browser does for boxes without a tick")
    void shouldSwitchEveryModeOff_whenNoSwitchIsSent() throws Exception {
        pages.post(ADDRESS + "UpdateModes", form);

        verify(configService).updateModeSwitches(false, false, false, SECURITY_NO, PROVIDER_NO, REMOTE_ADDR);
    }

    @ParameterizedTest(name = "confirmWithdrawKey=\"{0}\" gives {1}")
    @CsvSource(value = {"true,true", "NULL,false"}, nullValues = "NULL")
    @DisplayName("should hand over the key to withdraw and whether that is confirmed")
    void shouldWithdrawTheKey_whenThatIsAskedFor(String ticked, boolean expected) throws Exception {
        form.put("withdrawKeyAlias", "fake key");
        if (ticked != null) {
            form.put("confirmWithdrawKey", ticked);
        }

        pages.post(ADDRESS + "WithdrawKey", form);

        verify(configService).withdrawKey("fake key", expected, SECURITY_NO, PROVIDER_NO, REMOTE_ADDR);
    }

    @ParameterizedTest(name = "{0} with {1}=yes")
    @CsvSource({"Validate,validateGateway", "Activate,confirmIssuerMigration", "UpdateModes,directLoginEnabled",
            "WithdrawKey,confirmWithdrawKey"})
    @DisplayName("should take a value that is not true for a box without a tick")
    void shouldLeaveTheBoxOff_forAnyOtherValue(String operation, String box) throws Exception {
        form.put(box, "yes");
        form.put("withdrawKeyAlias", "fake key");

        pages.post(ADDRESS + operation, form);

        switch (operation) {
            case "Validate" -> verify(configService).validateDraft(eq(false), any(), anyString());
            case "Activate" -> verify(configService).activateDraft(eq(false), any(), anyString(), anyString());
            case "UpdateModes" -> verify(configService)
                    .updateModeSwitches(eq(false), eq(false), eq(false), any(), anyString(), anyString());
            default -> verify(configService).withdrawKey(any(), eq(false), any(), anyString(), anyString());
        }
    }

    @Test
    @DisplayName("should save the draft for the administrator and do nothing else")
    void shouldSaveTheDraft_forTheAdministrator() throws Exception {
        pages.post(SAVE, form);

        verify(configService).saveDraft(anyLong(), any(OneIdRegistrationProfile.class), any(ProfileSecrets.class),
                eq(SECURITY_NO), eq(PROVIDER_NO), eq(REMOTE_ADDR));
        verify(configService, never()).validateDraft(anyBoolean(), any(), anyString());
        verify(configService, never()).activateDraft(anyBoolean(), any(), anyString(), anyString());
    }

    @ParameterizedTest(name = "configVersion=\"{0}\" is sent on as {1}")
    @CsvSource(value = {"NULL,0", "'',0", "'  ',0", "7,7", "' 7 ',7", "abc,-1", "1.5,-1", "-3,-3"}, nullValues = "NULL")
    @DisplayName("should send the expected config version on as a number: none is zero and an unreadable one is minus one")
    void shouldSendTheVersionOn_whenTheDraftIsSaved(String raw, long expected) throws Exception {
        if (raw != null) {
            form.put("configVersion", raw);
        }

        pages.post(SAVE, form);

        verify(configService).saveDraft(eq(expected), any(), any(), any(), anyString(), anyString());
    }

    @Test
    @DisplayName("should show the success, the errors and the support reference of an operation")
    void shouldShowTheOutcome_whenAnOperationRuns() throws Exception {
        when(configService.validateDraft(anyBoolean(), any(), anyString()))
                .thenReturn(new ConfigActionOutcome(false, List.of("FAKE error"), null, "REF-8"));

        assertThat(pages.post(ADDRESS + "Validate", form).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(pages.shown("oneIdActionSuccess")).isEqualTo(Boolean.FALSE);
        assertThat(pages.shown("oneIdErrors")).isEqualTo(List.of("FAKE error"));
        assertThat(pages.shown("oneIdSupportRef")).isEqualTo("REF-8");
    }

    /** Sends the form of the draft and returns what the service was given to store. */
    private OneIdRegistrationProfile savedDraft() throws Exception {
        assertThat(pages.post(SAVE, form).getForwardedUrl()).isEqualTo(PAGE);
        ArgumentCaptor<OneIdRegistrationProfile> draft = ArgumentCaptor.forClass(OneIdRegistrationProfile.class);
        verify(configService).saveDraft(anyLong(), draft.capture(), any(), any(), anyString(), anyString());
        return draft.getValue();
    }

    @Test
    @DisplayName("should force the loader's deployment id and keep the default draft's values when the request sends none")
    void shouldKeepTheDefaults_whenTheRequestSendsNoDraftFields() throws Exception {
        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getDeploymentId()).isEqualTo(DEPLOYMENT);
        assertThat(draft.getEnvironment()).isEqualTo(OneIdEnvironment.PST);
        assertThat(draft.getIssuer()).isEqualTo(PST_ISSUER);
    }

    @Test
    @DisplayName("should take a posted issuer and client id trimmed, and ignore a blank one")
    void shouldBindTrimmedFields_whenTheRequestSendsThem() throws Exception {
        form.put("issuer", "  https://fake.example/issuer  ");
        form.put("clientId", "   ");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getIssuer()).isEqualTo("https://fake.example/issuer");
        assertThat(draft.getClientId()).isNull();
    }

    @Test
    @DisplayName("should hand the page the published issuer when the stored draft holds the bare host")
    void shouldShowThePublishedIssuer_whenTheStoredDraftHoldsTheBareHost() throws Exception {
        OneIdRegistrationProfile stored = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
        stored.setIssuer("https://login.pst.oneidfederation.ehealthontario.ca");
        stored.setProvisionalFields(java.util.Set.of());
        when(storedConfig.getDraftProfileJson()).thenReturn(
                OneIdProfileRuntimeLoader.serializeProfileJson(stored));
        pages.grantOnly(CONFIG, "r");

        pages.get(ADDRESS);

        OneIdRegistrationProfile shown =
                (OneIdRegistrationProfile) pages.shown("oneIdDraft");
        assertThat(shown.getIssuer()).isEqualTo(PST_ISSUER);
        assertThat(shown.getProvisionalFields()).containsExactly("issuer");
    }

    @Test
    @DisplayName("should show the issuer on the page in a field of its own that is saved with the draft")
    void shouldOfferTheIssuerAsAField_onTheSettingsPage() throws Exception {
        String page = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/webapp/WEB-INF/jsp/admin/oneid/settings.jsp"));
        String draftForm = page.substring(page.indexOf("/admin/oneId/settingsSaveDraft"), page.indexOf("oneid.admin.settings.saveDraftButton"));

        assertThat(draftForm).containsPattern("<input id=\"issuer\" name=\"issuer\"[^>]*>?")
                .contains("<carlos:encode value='${oneIdDraft.issuer}' context='htmlAttribute'/>")
                .contains("<label class=\"form-label\" for=\"issuer\">");
    }

    @ParameterizedTest(name = "issuer posted as {0}")
    @CsvSource(value = {"NULL", "' '", PST_ISSUER, "https://login.pst.oneidfederation.ehealthontario.ca"},
            nullValues = "NULL")
    @DisplayName("should take the new environment's issuer, unconfirmed, when the environment changes and the issuer was not")
    void shouldResetTheIssuer_whenTheEnvironmentChanges(String postedIssuer) throws Exception {
        OneIdRegistrationProfile stored = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
        stored.setIssuer(PST_ISSUER);
        stored.setClientId("fake-client");
        stored.setProvisionalFields(java.util.Set.of());
        when(storedConfig.getDraftProfileJson()).thenReturn(
                OneIdProfileRuntimeLoader.serializeProfileJson(stored));
        form.put("environment", "PROD");
        if (postedIssuer != null) {
            form.put("issuer", postedIssuer);
        }
        // The page this came from still showed the test service's issuer beside the tick.
        form.put("confirmOnboardingFields", "true");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getEnvironment()).isEqualTo(OneIdEnvironment.PROD);
        assertThat(draft.getIssuer()).isEqualTo(PROD_ISSUER);
        assertThat(draft.getProvisionalFields()).contains("issuer");
    }

    @Test
    @DisplayName("should keep an issuer typed together with a new environment, and confirm it with the tick")
    void shouldKeepATypedIssuer_whenTheEnvironmentChanges() throws Exception {
        form.put("environment", "PROD");
        form.put("issuer", "https://login.oneidfederation.ehealthontario.ca/fake/registered");
        form.put("confirmOnboardingFields", "true");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getIssuer()).isEqualTo("https://login.oneidfederation.ehealthontario.ca/fake/registered");
        assertThat(draft.getProvisionalFields()).doesNotContain("issuer");
    }

    @Test
    @DisplayName("should keep and confirm the shown issuer when the environment stays the same")
    void shouldConfirmTheIssuer_whenTheEnvironmentStaysTheSame() throws Exception {
        form.put("environment", "PST");
        form.put("issuer", PST_ISSUER);
        form.put("confirmOnboardingFields", "true");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getIssuer()).isEqualTo(PST_ISSUER);
        assertThat(draft.getProvisionalFields()).doesNotContain("issuer");
    }

    @ParameterizedTest(name = "environment=\"{0}\" gives {1}")
    @CsvSource({"QA,QA", "PROD,PROD", "' QA ',QA", "NOPE,PST", "qa,PST"})
    @DisplayName("should take a posted environment by its exact name and keep the current one for any other value")
    void shouldBindTheEnvironment_whenItIsAnExactName(String raw, OneIdEnvironment expected) throws Exception {
        form.put("environment", raw);

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getEnvironment()).isEqualTo(expected);
    }

    private static void assertAddressesOf(OneIdRegistrationProfile draft, OneIdEnvironment environment) {
        assertThat(draft.getEnvironment()).isEqualTo(environment);
        assertThat(draft.getIssuer()).isEqualTo(environment.getPublishedIssuer());
        assertThat(draft.getAuthorizeUrl()).isEqualTo(environment.getDefaultAuthorizeUrl());
        assertThat(draft.getTokenUrl()).isEqualTo(environment.getDefaultTokenUrl());
        assertThat(draft.getCanonicalAssertionAudience()).isEqualTo(environment.getCanonicalAssertionAudience());
        assertThat(draft.getRevocationUrl()).isEqualTo(environment.getDefaultRevocationUrl());
        assertThat(draft.getRevocationAssertionAudience()).isEqualTo(environment.getCanonicalAssertionAudience());
        assertThat(draft.getEndSessionUrl()).isEqualTo(environment.getDefaultEndSessionUrl());
        assertThat(draft.getJwksUrl()).isEqualTo(environment.getDefaultJwksUrl());
        assertThat(draft.getDiscoveryUrl()).isNull();
        assertThat(draft.getGatewayBaseOrigin()).isEqualTo(environment.getDefaultGatewayOrigin().orElse(null));
        assertThat(draft.getAllowedCoAudiences()).isEqualTo(environment.getGatewayOrigins());
    }

    private void storeADraft(OneIdRegistrationProfile stored) {
        when(storedConfig.getDraftProfileJson())
                .thenReturn(OneIdProfileRuntimeLoader.serializeProfileJson(stored));
    }

    @ParameterizedTest(name = "{0} to {1}")
    @CsvSource({"PST,PROD", "PROD,PST", "PST,QA"})
    @DisplayName("should change every address and audience with the environment, though the page posts the old gateway origin")
    void shouldRefillEveryAddress_whenTheEnvironmentChanges(OneIdEnvironment from, OneIdEnvironment to)
            throws Exception {
        OneIdRegistrationProfile stored = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, from);
        stored.setClientId("fake-client");
        stored.setDiscoveryUrl(from.getOidcOrigin() + "/.well-known/openid-configuration");
        storeADraft(stored);
        form.put("environment", to.name());
        // The page shows this field and sends it back as it was; it has no field for the others.
        form.put("gatewayBaseOrigin", from.getDefaultGatewayOrigin().orElseThrow());

        OneIdRegistrationProfile draft = savedDraft();

        assertAddressesOf(draft, to);
        assertThat(draft.getClientId()).isEqualTo("fake-client");
    }

    @Test
    @DisplayName("should save a production draft that passes the gateway checks once the page's own fields and the shown issuer are confirmed")
    void shouldSaveAValidProductionDraft_whenOnlyThePageFieldsArePosted() throws Exception {
        java.util.Map<String, String> page = java.util.Map.ofEntries(
                java.util.Map.entry("environment", "PROD"),
                java.util.Map.entry("clientId", "fake-client"),
                java.util.Map.entry("callbackUri", "https://emr.fake.example/carlos/oneId/callback"),
                java.util.Map.entry("postLogoutRedirectUri", "https://emr.fake.example/carlos/oneId/logoutReturn"),
                java.util.Map.entry("signingKeystorePath", "fake-sign.p12"),
                java.util.Map.entry("activeSigningKeyAlias", "fake-sign"),
                java.util.Map.entry("gatewayClientId", "fake-gateway-client"),
                java.util.Map.entry("gatewayMtlsKeystorePath", "fake-mtls.p12"),
                java.util.Map.entry("gatewayMtlsKeyAlias", "fake-mtls"),
                java.util.Map.entry("gatewayBaseOrigin",
                        OneIdEnvironment.PST.getDefaultGatewayOrigin().orElseThrow()),
                java.util.Map.entry("confirmOnboardingFields", "true"));
        page.forEach(form::put);
        OneIdRegistrationProfile first = savedDraft();
        assertThat(first.getProvisionalFields()).as("the page still showed the test service's issuer")
                .containsExactly("issuer");

        // The page now shows the production issuer, and the administrator confirms that one.
        storeADraft(first);
        clearInvocations(configService);
        form.put("issuer", first.getIssuer());
        form.put("gatewayBaseOrigin", first.getGatewayBaseOrigin());
        OneIdRegistrationProfile draft = savedDraft();

        java.util.Properties server = new java.util.Properties();
        server.setProperty(OneIdDeploymentTrustRoots.PROP_DEPLOYMENT_ID, DEPLOYMENT);
        server.setProperty(OneIdDeploymentTrustRoots.PROP_PUBLIC_BASE_URL, "https://emr.fake.example");
        server.setProperty(OneIdDeploymentTrustRoots.PROP_DEDICATED_ORIGIN_CONFIRMED, "true");
        server.setProperty(OneIdDeploymentTrustRoots.PROP_ALLOWED_OIDC_ORIGINS,
                OneIdEnvironment.PROD.getOidcOrigin());
        assertThat(new OneIdRegistrationProfileValidator().validateForGatewayActivation(
                draft, OneIdDeploymentTrustRoots.fromProperties(server)).errors()).isEmpty();
        assertAddressesOf(draft, OneIdEnvironment.PROD);
    }

    @Test
    @DisplayName("should correct a stored draft that is named PROD but holds test addresses when it is saved again")
    void shouldRefillEveryAddress_whenTheStoredDraftHoldsThoseOfAnotherEnvironment() throws Exception {
        OneIdRegistrationProfile stored = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
        stored.setEnvironment(OneIdEnvironment.PROD);
        stored.setGatewayBaseOrigin(OneIdEnvironment.PROD.getDefaultGatewayOrigin().orElseThrow());
        storeADraft(stored);
        form.put("environment", "PROD");
        // The page shows the stored issuer and sends it back as it was.
        form.put("issuer", stored.getIssuer());
        form.put("gatewayBaseOrigin", stored.getGatewayBaseOrigin());

        assertAddressesOf(savedDraft(), OneIdEnvironment.PROD);
    }

    @Test
    @DisplayName("should keep the addresses that are posted together with a change of environment")
    void shouldKeepPostedAddresses_whenTheEnvironmentChanges() throws Exception {
        form.put("environment", "PROD");
        form.put("jwksUrl", "https://fake.example/jwks");
        form.put("gatewayBaseOrigin", "https://gateway.fake.example");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getJwksUrl()).isEqualTo("https://fake.example/jwks");
        assertThat(draft.getTokenUrl()).isEqualTo(OneIdEnvironment.PROD.getDefaultTokenUrl());
        assertThat(draft.getGatewayBaseOrigin()).isEqualTo("https://gateway.fake.example");
        assertThat(draft.getAllowedCoAudiences()).containsExactly("https://gateway.fake.example");
    }

    @Test
    @DisplayName("should let the co-audience follow the gateway origin and keep the other stored addresses and audiences")
    void shouldFollowTheGatewayOrigin_withTheCoAudience() throws Exception {
        OneIdRegistrationProfile stored = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
        stored.setTokenUrl("https://broker.fake.example/token");
        stored.setAllowedCoAudiences(List.of(stored.getGatewayBaseOrigin(), "fake-other-audience"));
        storeADraft(stored);
        form.put("environment", "PST");
        form.put("gatewayBaseOrigin", "https://gateway.fake.example");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getTokenUrl()).isEqualTo("https://broker.fake.example/token");
        assertThat(draft.getAllowedCoAudiences())
                .containsExactlyInAnyOrder("https://gateway.fake.example", "fake-other-audience");
    }

    @Test
    @DisplayName("should read the provisional fields as a trimmed list without empty entries, as given")
    void shouldBindTheProvisionalFields_whenTheyAreSentAsAList() throws Exception {
        form.put("provisionalFields", " clientId, issuer ,,jwksUrl ");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getProvisionalFields()).containsExactlyInAnyOrder("clientId", "issuer", "jwksUrl");
    }

    @Test
    @DisplayName("should clear the provisional marker of a field that has a value when onboarding is confirmed")
    void shouldClearTheMarkersOfPopulatedFields_whenOnboardingIsConfirmed() throws Exception {
        form.put("confirmOnboardingFields", "true");
        form.put("clientId", "fake-client");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getProvisionalFields()).doesNotContain("clientId", "issuer");
        assertThat(draft.getProvisionalFields()).contains("callbackUri");
    }

    @Test
    @DisplayName("should leave the provisional markers alone when onboarding is not confirmed")
    void shouldLeaveTheMarkers_whenOnboardingIsNotConfirmed() throws Exception {
        form.put("clientId", "fake-client");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getProvisionalFields()).contains("clientId", "issuer", "callbackUri");
    }

    @Test
    @DisplayName("should read the gateway scopes split on spaces and commas")
    void shouldBindTheGatewayScopes_whenTheyAreSentSeparatedBySpacesAndCommas() throws Exception {
        form.put("registeredGatewayScopes", " scope.a scope.b,scope.c ");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getApprovedGatewayScopes()).containsExactly("scope.a", "scope.b", "scope.c");
    }

    @Test
    @DisplayName("should hand each posted password and the gateway client secret to its own place in the secrets")
    void shouldHandOverTheSecrets_whenTheyAreSent() throws Exception {
        form.put("signingKeystorePassword", "fake-1");
        form.put("signingKeyPassword", "fake-2");
        form.put("decryptionKeystorePassword", "fake-3");
        form.put("decryptionKeyPassword", "fake-4");
        form.put("oidcMtlsKeystorePassword", "fake-5");
        form.put("gatewayMtlsKeystorePassword", "fake-6");
        form.put("gatewayClientSecret", "fake-7");

        pages.post(SAVE, form);

        verify(configService).saveDraft(anyLong(), any(), eq(new ProfileSecrets("fake-1", "fake-2", "fake-3",
                "fake-4", "fake-5", "fake-6", "fake-7")), any(), anyString(), anyString());
    }

    @Test
    @DisplayName("should confirm onboarding when confirmOnboardingFields is true in capitals")
    void shouldClearTheMarkers_whenConfirmOnboardingFieldsIsTrueInCapitals() throws Exception {
        form.put("confirmOnboardingFields", "TRUE");
        form.put("clientId", "fake-client");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getProvisionalFields()).isNotEmpty().doesNotContain("clientId");
    }

    @Test
    @DisplayName("should force the loader's deployment id onto a stored draft that carries another one")
    void shouldForceTheDeploymentId_whenTheStoredDraftCarriesAnotherOne() throws Exception {
        when(storedConfig.getDraftProfileJson()).thenReturn(OneIdProfileRuntimeLoader.serializeProfileJson(
                OneIdRegistrationProfile.defaultDraft("fake-other-deployment", OneIdEnvironment.PST)));

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getDeploymentId()).isEqualTo(DEPLOYMENT);
    }

    @Test
    @DisplayName("should drop control characters at both ends of the gateway scopes text")
    void shouldTrimControlCharacters_whenTheGatewayScopesAreSent() throws Exception {
        form.put("registeredGatewayScopes", "\u0001scope.a scope.b\u0001");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getApprovedGatewayScopes()).containsExactly("scope.a", "scope.b");
    }

    @Test
    @DisplayName("should bind every posted text field to its own draft field, each trimmed")
    void shouldBindEachTextField_whenEveryFieldIsPostedWithItsOwnValue() throws Exception {
        String[] names = {"issuer", "authorizeUrl", "tokenUrl", "tokenAssertionAudience", "revocationUrl",
                "revocationAssertionAudience", "endSessionUrl", "jwksUrl", "clientId", "callbackUri",
                "postLogoutRedirectUri", "signingKeystorePath", "activeSigningKeyAlias",
                "decryptionKeystorePath", "activeDecryptionKeyAlias", "gatewayBaseOrigin",
                "gatewayClientId", "gatewayMtlsKeystorePath", "gatewayMtlsKeyAlias"};
        for (String name : names) {
            form.put(name, "  fake-" + name + "  ");
        }

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getIssuer()).isEqualTo("fake-issuer");
        assertThat(draft.getAuthorizeUrl()).isEqualTo("fake-authorizeUrl");
        assertThat(draft.getTokenUrl()).isEqualTo("fake-tokenUrl");
        assertThat(draft.getCanonicalAssertionAudience()).isEqualTo("fake-tokenAssertionAudience");
        assertThat(draft.getRevocationUrl()).isEqualTo("fake-revocationUrl");
        assertThat(draft.getRevocationAssertionAudience()).isEqualTo("fake-revocationAssertionAudience");
        assertThat(draft.getEndSessionUrl()).isEqualTo("fake-endSessionUrl");
        assertThat(draft.getJwksUrl()).isEqualTo("fake-jwksUrl");
        assertThat(draft.getClientId()).isEqualTo("fake-clientId");
        assertThat(draft.getCallbackUri()).isEqualTo("fake-callbackUri");
        assertThat(draft.getPostLogoutRedirectUri()).isEqualTo("fake-postLogoutRedirectUri");
        assertThat(draft.getSigningKeystorePath()).isEqualTo("fake-signingKeystorePath");
        assertThat(draft.getActiveSigningKeyAlias()).isEqualTo("fake-activeSigningKeyAlias");
        assertThat(draft.getDecryptionKeystorePath()).isEqualTo("fake-decryptionKeystorePath");
        assertThat(draft.getActiveDecryptionKeyAlias()).isEqualTo("fake-activeDecryptionKeyAlias");
        assertThat(draft.getGatewayBaseOrigin()).isEqualTo("fake-gatewayBaseOrigin");
        assertThat(draft.getGatewayClientId()).isEqualTo("fake-gatewayClientId");
        assertThat(draft.getGatewayMtlsKeystorePath()).isEqualTo("fake-gatewayMtlsKeystorePath");
        assertThat(draft.getGatewayMtlsKeyAlias()).isEqualTo("fake-gatewayMtlsKeyAlias");
    }

    @Test
    @DisplayName("should take the response mode, JWE mode, authority mode and UAO source each from its own parameter")
    void shouldBindEachMode_whenEveryModeIsPostedWithANonDefaultValue() throws Exception {
        form.put("responseMode", " FORM_POST ");
        form.put("jweMode", " REQUIRED ");
        form.put("authorityMode", " FEDERATION_ENTITLEMENT ");
        form.put("uaoSelectionSource", " BROKER ");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getResponseMode()).isEqualTo(OneIdResponseMode.FORM_POST);
        assertThat(draft.getJweMode()).isEqualTo(OneIdJweMode.REQUIRED);
        assertThat(draft.getAuthorityMode()).isEqualTo(OneIdAuthorityMode.FEDERATION_ENTITLEMENT);
        assertThat(draft.getUaoSelectionSource()).isEqualTo(OneIdUaoSelectionSource.BROKER);
    }

    @Test
    @DisplayName("should keep the default of each mode when its parameter is blank or not a known value")
    void shouldKeepEachDefaultMode_whenTheModeParameterIsBlankOrUnknown() throws Exception {
        form.put("responseMode", "   ");
        form.put("jweMode", "NOPE");
        form.put("authorityMode", "form_post");
        form.put("uaoSelectionSource", "");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getResponseMode()).isEqualTo(OneIdResponseMode.QUERY);
        assertThat(draft.getJweMode()).isEqualTo(OneIdJweMode.NONE);
        assertThat(draft.getAuthorityMode()).isEqualTo(OneIdAuthorityMode.LOCAL_AUTHORIZATION);
        assertThat(draft.getUaoSelectionSource()).isEqualTo(OneIdUaoSelectionSource.RP_PICKER);
    }

    @ParameterizedTest(name = "provisionalFields=\"{0}\" empties the list")
    @ValueSource(strings = {"", "   ", " , ,"})
    @DisplayName("should clear the provisional fields when the list is sent empty or blank")
    void shouldClearTheProvisionalFields_whenTheListIsSentEmptyOrBlank(String raw) throws Exception {
        form.put("provisionalFields", raw);

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST).getProvisionalFields())
                .isNotEmpty();
        assertThat(draft.getProvisionalFields()).isEmpty();
    }

    private void storeADraftListingAsProvisional(java.util.Set<String> listed,
                                                 java.util.function.Consumer<OneIdRegistrationProfile> shape) {
        OneIdRegistrationProfile stored = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
        shape.accept(stored);
        stored.setProvisionalFields(new java.util.LinkedHashSet<>(listed));
        when(storedConfig.getDraftProfileJson())
                .thenReturn(OneIdProfileRuntimeLoader.serializeProfileJson(stored));
    }

    @Test
    @DisplayName("should clear the marker of each of the 19 text fields when onboarding is confirmed and each has a value")
    void shouldClearEveryMarker_whenOnboardingIsConfirmedAndEveryFieldHasAValue() throws Exception {
        String[] params = {"issuer", "authorizeUrl", "tokenUrl", "tokenAssertionAudience", "revocationUrl",
                "revocationAssertionAudience", "endSessionUrl", "jwksUrl", "clientId", "callbackUri",
                "postLogoutRedirectUri", "signingKeystorePath", "activeSigningKeyAlias",
                "decryptionKeystorePath", "activeDecryptionKeyAlias", "gatewayBaseOrigin",
                "gatewayClientId", "gatewayMtlsKeystorePath", "gatewayMtlsKeyAlias"};
        java.util.Set<String> listed = new java.util.LinkedHashSet<>();
        for (String name : params) {
            form.put(name, "fake-" + name);
            listed.add("tokenAssertionAudience".equals(name) ? "canonicalAssertionAudience" : name);
        }
        listed.add("fake-unrelated-marker");
        storeADraftListingAsProvisional(listed, _ -> { });
        form.put("confirmOnboardingFields", "true");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getProvisionalFields()).containsExactly("fake-unrelated-marker");
    }

    @Test
    @DisplayName("should keep the marker of a field whose value is blank when onboarding is confirmed")
    void shouldKeepTheMarker_whenOnboardingIsConfirmedAndTheFieldIsBlank() throws Exception {
        storeADraftListingAsProvisional(java.util.Set.of("gatewayMtlsKeyAlias", "gatewayClientId"), profile -> {
            profile.setGatewayMtlsKeyAlias("   ");
            profile.setGatewayClientId(null);
        });
        form.put("confirmOnboardingFields", "true");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getProvisionalFields()).containsExactlyInAnyOrder("gatewayMtlsKeyAlias", "gatewayClientId");
    }

    @Test
    @DisplayName("should clear the canonical audience marker by the canonical audience and not by the revocation audience")
    void shouldClearTheCanonicalAudienceMarker_whenOnlyTheCanonicalAudienceHasAValue() throws Exception {
        storeADraftListingAsProvisional(
                java.util.Set.of("canonicalAssertionAudience", "revocationAssertionAudience"), profile -> {
                    profile.setCanonicalAssertionAudience("fake-audience");
                    profile.setRevocationAssertionAudience(null);
                });
        form.put("confirmOnboardingFields", "true");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getProvisionalFields()).containsExactly("revocationAssertionAudience");
    }

    @Test
    @DisplayName("should drop the empty entry a leading comma would give the gateway scopes")
    void shouldDropTheEmptyScope_whenTheScopesStartWithAComma() throws Exception {
        form.put("registeredGatewayScopes", ",scope.a,scope.b");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getApprovedGatewayScopes()).containsExactly("scope.a", "scope.b");
    }

    @ParameterizedTest(name = "registeredGatewayScopes=\"{0}\" keeps the stored scopes")
    @ValueSource(strings = {"", "   "})
    @DisplayName("should keep the stored gateway scopes when the scopes are sent blank")
    void shouldKeepTheStoredScopes_whenTheScopesAreSentBlank(String raw) throws Exception {
        storeADraftListingAsProvisional(java.util.Set.of(), profile ->
                profile.setApprovedGatewayScopes(java.util.List.of("fake.stored.scope")));
        form.put("registeredGatewayScopes", raw);

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getApprovedGatewayScopes()).containsExactly("fake.stored.scope");
    }

    /** Stubs a stored draft that has inbound back-channel logout switched on. */
    private void storeADraftWithBackchannelLogoutOn() {
        OneIdRegistrationProfile stored = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
        stored.setInboundBackchannelLogoutEnabled(true);
        when(storedConfig.getDraftProfileJson())
                .thenReturn(OneIdProfileRuntimeLoader.serializeProfileJson(stored));
    }

    @Test
    @DisplayName("should switch inbound back-channel logout on when the checkbox value is true in any case")
    void shouldEnableBackchannelLogout_whenTheCheckboxIsSentAsTrueInCapitals() throws Exception {
        form.put("inboundBackchannelLogoutEnabled", "TRUE");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.isInboundBackchannelLogoutEnabled()).isTrue();
    }

    @Test
    @DisplayName("should switch inbound back-channel logout off when only the submitted marker is sent (box unticked)")
    void shouldDisableBackchannelLogout_whenOnlyTheSubmittedMarkerIsSent() throws Exception {
        storeADraftWithBackchannelLogoutOn();
        form.put("inboundBackchannelLogoutSubmitted", "1");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.isInboundBackchannelLogoutEnabled()).isFalse();
    }

    @Test
    @DisplayName("should switch inbound back-channel logout off when the checkbox value is anything but true")
    void shouldDisableBackchannelLogout_whenTheCheckboxValueIsNotTrue() throws Exception {
        storeADraftWithBackchannelLogoutOn();
        form.put("inboundBackchannelLogoutEnabled", "yes");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.isInboundBackchannelLogoutEnabled()).isFalse();
    }

    @Test
    @DisplayName("should leave inbound back-channel logout as stored when neither the checkbox nor the marker is sent")
    void shouldKeepBackchannelLogout_whenNeitherParameterIsSent() throws Exception {
        storeADraftWithBackchannelLogoutOn();

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.isInboundBackchannelLogoutEnabled()).isTrue();
    }

    // ---- resource profiles and subscribed gateway products ----

    @Test
    @DisplayName("should read the resource profiles split on white space, each once and in order")
    void shouldBindTheResourceProfiles_whenTheyAreSentOneToALine() throws Exception {
        form.put("approvedResourceProfiles",
                " http://fake.example/StructureDefinition/a\r\nhttp://fake.example/StructureDefinition/b"
                        + "  http://fake.example/StructureDefinition/a\n");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getApprovedResourceProfiles()).containsExactly(
                "http://fake.example/StructureDefinition/a", "http://fake.example/StructureDefinition/b");
    }

    @ParameterizedTest(name = "approvedResourceProfiles=\"{0}\" clears the stored profiles")
    @ValueSource(strings = {"", "   ", "\r\n"})
    @DisplayName("should clear the stored resource profiles when the field is sent empty, unlike every other field")
    void shouldClearTheResourceProfiles_whenTheFieldIsSentEmpty(String raw) throws Exception {
        storeADraftListingAsProvisional(java.util.Set.of(), profile ->
                profile.setApprovedResourceProfiles(java.util.List.of("http://fake.example/StructureDefinition/a")));
        form.put("approvedResourceProfiles", raw);

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getApprovedResourceProfiles()).isEmpty();
        // And an empty list is left out of the stored text, so an older release can read it.
        assertThat(OneIdProfileRuntimeLoader.serializeProfileJson(draft)).doesNotContain("approvedResourceProfiles");
    }

    @Test
    @DisplayName("should keep the stored resource profiles when the request does not carry the field")
    void shouldKeepTheResourceProfiles_whenTheFieldIsNotSent() throws Exception {
        storeADraftListingAsProvisional(java.util.Set.of(), profile ->
                profile.setApprovedResourceProfiles(java.util.List.of("http://fake.example/StructureDefinition/a")));

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getApprovedResourceProfiles())
                .containsExactly("http://fake.example/StructureDefinition/a");
    }

    @Test
    @DisplayName("should read the subscribed products one to a line or comma, with =, : or a space before the version")
    void shouldBindTheSubscribedProducts_whenTheyAreSentInAnyAcceptedForm() throws Exception {
        form.put("gatewaySubscribedProductVersions",
                " DHDR=1.0.0.0\r\nDHIR : 2.1.0.3\n\nOLIS 3.0.0.1, PCOI=4.0.0.0 ; HRM = 5.0.0.0 ");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getGatewaySubscribedProductVersions()).containsExactly(
                java.util.Map.entry("DHDR", "1.0.0.0"),
                java.util.Map.entry("DHIR", "2.1.0.3"),
                java.util.Map.entry("OLIS", "3.0.0.1"),
                java.util.Map.entry("PCOI", "4.0.0.0"),
                java.util.Map.entry("HRM", "5.0.0.0"));
    }

    @Test
    @DisplayName("should replace the stored products with the ones sent")
    void shouldReplaceTheSubscribedProducts_whenAListIsSent() throws Exception {
        storeADraftListingAsProvisional(java.util.Set.of(), profile ->
                profile.setGatewaySubscribedProductVersions(java.util.Map.of("OLD", "9.9.9.9")));
        form.put("gatewaySubscribedProductVersions", "DHDR=1.0.0.0");

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getGatewaySubscribedProductVersions())
                .containsExactly(java.util.Map.entry("DHDR", "1.0.0.0"));
    }

    @ParameterizedTest(name = "gatewaySubscribedProductVersions=\"{0}\" keeps the stored products")
    @ValueSource(strings = {"", "   ", "\r\n"})
    @DisplayName("should keep the stored products when the field is sent blank")
    void shouldKeepTheSubscribedProducts_whenTheFieldIsSentBlank(String raw) throws Exception {
        storeADraftListingAsProvisional(java.util.Set.of(), profile ->
                profile.setGatewaySubscribedProductVersions(java.util.Map.of("DHDR", "1.0.0.0")));
        form.put("gatewaySubscribedProductVersions", raw);

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getGatewaySubscribedProductVersions())
                .containsExactly(java.util.Map.entry("DHDR", "1.0.0.0"));
    }

    @Test
    @DisplayName("should read a product followed by a long run of spaces in linear time, with an empty version")
    void shouldBindProductQuickly_whenFollowedByLongRunOfSpaces() throws Exception {
        // A pattern that tried "\\s*[=:]\\s*" at every space took quadratic time on this.
        form.put("gatewaySubscribedProductVersions", "DHDR" + "\t".repeat(200_000) + "x");

        OneIdRegistrationProfile draft = assertTimeout(
                java.time.Duration.ofSeconds(5), () -> savedDraft());

        assertThat(draft.getGatewaySubscribedProductVersions())
                .containsExactly(java.util.Map.entry("DHDR", "x"));
    }

    @Test
    @DisplayName("should keep a line that has no version or no name, so that validation can refuse it")
    void shouldKeepAnIncompleteProductLine_whenItIsSent() throws Exception {
        form.put("gatewaySubscribedProductVersions", "DHDR\n=1.0.0.0");

        OneIdRegistrationProfile draft = savedDraft();

        // Neither line vanishes: one has an empty version, the other is kept whole as a
        // name no product can have. Validation refuses both.
        assertThat(draft.getGatewaySubscribedProductVersions()).containsOnly(
                java.util.Map.entry("DHDR", ""),
                java.util.Map.entry("=1.0.0.0", "1.0.0.0"));
    }

    @ParameterizedTest(name = "\"{0}\" is refused")
    @ValueSource(strings = {"DHDR=1.0.0.0\nDHDR=2.0.0.0", "DHDR=1.0.0.0, DHDR 1.0.0.0", "DHDR\nDHDR:1.0.0.0"})
    @DisplayName("should save nothing and say why when a product is named twice")
    void shouldSaveNothing_whenAProductIsNamedTwice(String raw) throws Exception {
        form.put("clientId", "fake-client");
        form.put("gatewaySubscribedProductVersions", raw);

        assertThat(pages.post(SAVE, form).getForwardedUrl()).isEqualTo(PAGE);

        verify(configService, never()).saveDraft(anyLong(), any(), any(), any(), anyString(), anyString());
        assertThat(pages.shown("oneIdActionSuccess")).isEqualTo(Boolean.FALSE);
        assertThat(pages.shown("oneIdErrors")).asInstanceOf(
                org.assertj.core.api.InstanceOfAssertFactories.list(String.class))
                .singleElement().asString()
                .contains("more than once")
                // What was typed is not echoed.
                .doesNotContain("DHDR");
    }

    @Test
    @DisplayName("should treat product names that differ only in case as different products")
    void shouldKeepBothProducts_whenTheNamesDifferOnlyInCase() throws Exception {
        form.put("gatewaySubscribedProductVersions", "DHDR=1.0.0.0\ndhdr=2.0.0.0");

        OneIdRegistrationProfile draft = savedDraft();

        // The gateway client compares the service code exactly; the page does not fold case either.
        assertThat(draft.getGatewaySubscribedProductVersions()).containsOnlyKeys("DHDR", "dhdr");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "   ")
    @DisplayName("should save and show the default draft when none is stored")
    void shouldStartFromTheDefaultDraft_whenTheStoredDraftTextIsBlank(String stored) throws Exception {
        when(storedConfig.getDraftProfileJson()).thenReturn(stored);

        OneIdRegistrationProfile draft = savedDraft();

        assertThat(draft.getEnvironment()).isEqualTo(OneIdEnvironment.PST);
        assertThat(draft.getIssuer()).isEqualTo(PST_ISSUER);
        assertThat(((OneIdRegistrationProfile) pages.shown("oneIdDraft")).getIssuer()).isEqualTo(PST_ISSUER);
    }
}
