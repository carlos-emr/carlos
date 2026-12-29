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

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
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
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletResponse;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * Pins the OneId administrator settings action ({@code OneIdAdminSettingsController}): the privilege
 * it asks for by method (read for a GET, write for a POST), which methods it answers and which
 * parameters a GET may not carry, how a POST's operation picks the service call, what each call
 * is handed, and how a saved draft is bound from the request.
 *
 * <p>This class pins the action as it is. An operation that is not {@code validate},
 * {@code activate} or {@code updateModes} (including none at all) saves the draft; that is
 * pinned in its own test.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("OneId administrator settings action: privilege by method, method rules, dispatch and draft binding")
class OneIdAdminSettingsControllerUnitTest {

    private static final String CONFIG = "_admin.oneid.config";
    private static final String DEPLOYMENT = "fake-deployment";
    private static final String PST_ISSUER =
            "https://login.pst.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaaspstoidc";
    private static final String PROD_ISSUER =
            "https://login.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaasoidc";

    private final OneIdProfileConfigService configService = mock(OneIdProfileConfigService.class);
    private final OneIdProfileRuntimeLoader runtimeLoader = mock(OneIdProfileRuntimeLoader.class);
    private final OneIdProfileConfig storedConfig = mock(OneIdProfileConfig.class);
    private final ConfigActionOutcome outcome = new ConfigActionOutcome(true, List.of(), null, "REF-5");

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
        when(configService.saveDraft(anyLong(), any(), any(), any(), anyString(), anyString())).thenReturn(outcome);
    }

    private OneIdAdminSettingsController action(OneIdActionScenario scenario) {
        return new OneIdAdminSettingsController(OneIdActionScenario.ontario(), scenario.securityInfoManager,
                providerOf(configService), providerOf(runtimeLoader));
    }

    private void verifyNoServiceCalls() {
        verify(configService, never()).validateDraft(anyBoolean(), any(), anyString());
        verify(configService, never()).activateDraft(anyBoolean(), any(), anyString(), anyString());
        verify(configService, never()).updateModeSwitches(anyBoolean(), anyBoolean(), anyBoolean(), any(), anyString(),
                anyString());
        verify(configService, never()).saveDraft(anyLong(), any(), any(), any(), anyString(), anyString());
    }

    // ---- privilege by method ----

    @ParameterizedTest(name = "a {0} is served with only {1} read granted")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should show the settings with only the read right when the request is a GET or HEAD")
    void shouldShowTheSettingsWithOnlyTheReadRight_whenTheRequestIsAGetOrHead(String method) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
            scenario.grantOnly(CONFIG, "r");

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, CONFIG, "r", null);
            assertThat(scenario.request.getAttribute("oneIdConfig")).isSameAs(storedConfig);
            assertThat(scenario.request.getAttribute("oneIdDraft")).isNotNull();
            assertThat(scenario.request.getAttribute("oneIdSecretSentinel"))
                    .isEqualTo(OneIdProfileConfigService.MASKED_SECRET_SENTINEL);
            verifyNoServiceCalls();
        }
    }

    @Test
    @DisplayName("should tell the page the user cannot write when a GET holds only the read right")
    void shouldTellThePageTheUserCannotWrite_whenAGetHoldsOnlyTheReadRight() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(CONFIG, "r");

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdCanWrite")).isEqualTo(Boolean.FALSE);
        }
    }

    @Test
    @DisplayName("should tell the page the user can write when the write right is held")
    void shouldTellThePageTheUserCanWrite_whenTheWriteRightIsHeld() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdCanWrite")).isEqualTo(Boolean.TRUE);
        }
    }

    @Test
    @DisplayName("should refuse naming the config object and save nothing when a POST holds only the read right")
    void shouldRefuseNamingTheObject_whenAPostHoldsOnlyTheReadRight() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantEverythingBut(CONFIG, "w");
            scenario.request.setParameter("operation", "activate");

            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.oneid.config)");
            verifyNoInteractions(configService);
        }
    }

    @Test
    @DisplayName("should ask for the write right, and not the read right, when the request is a POST")
    void shouldAskForWrite_whenTheRequestIsAPost() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");

            action(scenario).execute(scenario.request, scenario.response);

            verify(scenario.securityInfoManager, never())
                    .hasPrivilege(any(LoggedInInfo.class), anyString(), eq("r"), isNull());
        }
    }

    @Test
    @DisplayName("should refuse naming the config object when a GET holds another object only")
    void shouldRefuseNamingTheObject_whenAGetHoldsAnotherObjectOnly() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantEverythingBut(CONFIG, "r");

            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.oneid.config)");
        }
    }

    @Test
    @DisplayName("should refuse naming the config object when the session holds no signed-in user")
    void shouldRefuseNamingTheObject_whenThereIsNoSignedInUser() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.withNoSignedInUser();
            scenario.grantOnly(CONFIG, "r");

            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.oneid.config)");
        }
    }

    // ---- method rules ----

    @ParameterizedTest(name = "a {0} is answered 405 with Allow GET, HEAD, POST")
    @ValueSource(strings = {"PUT", "DELETE", "PATCH"})
    @DisplayName("should answer 405 with Allow GET, HEAD, POST when the method is not GET, HEAD or POST")
    void shouldAnswer405_whenTheMethodIsNotGetHeadOrPost(String method) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
            scenario.grantOnly(CONFIG, "r");

            DeclaredMethods.refuse(action(scenario), "execute", scenario.request, scenario.response);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("GET, HEAD, POST");
            assertThat(scenario.response.getHeader("Cache-Control")).contains("no-store");
            verifyNoInteractions(configService);
        }
    }

    @Test
    @DisplayName("should refuse a PUT from a user without the read right before it answers 405")
    void shouldRefuseBeforeAnswering405_whenAPutComesFromAUserWithoutThePrivilege() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("PUT")) {
            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.oneid.config)");
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        }
    }

    @ParameterizedTest(name = "a {0} carrying {1}={2} is answered 405 with Allow POST")
    @CsvSource({
            "GET,operation,activate",
            "HEAD,operation,validate",
            "GET,directLoginEnabled,true",
            "GET,stepUpEnabled,true",
            "GET,gatewayEnabled,true",
            "GET,clientId,fake-client"})
    @DisplayName("should answer 405 with Allow POST when a GET or HEAD carries an operation, a mode switch or a client id")
    void shouldAnswer405WithAllowPost_whenAGetCarriesAMutationParameter(String method, String name, String value)
            throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
            scenario.grantOnly(CONFIG, "r");
            scenario.request.setParameter(name, value);

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(configService);
        }
    }

    @Test
    @DisplayName("should still show the settings when a GET carries a parameter that is not one of the five")
    void shouldStillShowTheSettings_whenAGetCarriesAnotherParameter() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(CONFIG, "r");
            scenario.request.setParameter("issuer", "https://fake.example");

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            verifyNoServiceCalls();
        }
    }

    @Test
    @DisplayName("should answer 404 and touch nothing when the deployment is not in the Ontario billing region")
    void shouldAnswerNotFound_whenTheDeploymentIsNotOntario() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            scenario.request.setParameter("operation", "activate");

            String result = new OneIdAdminSettingsController(OneIdActionScenario.notOntario(),
                    scenario.securityInfoManager, providerOf(configService), providerOf(runtimeLoader)).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            verifyNoInteractions(configService, runtimeLoader);
        }
    }

    // ---- dispatch ----

    @ParameterizedTest(name = "validateGateway=\"{0}\" gives {1}")
    @CsvSource(value = {"true,true", "TRUE,true", "false,false", "yes,false", "NULL,false"}, nullValues = "NULL")
    @DisplayName("should validate the draft, asking for the gateway only when validateGateway is true in any case")
    void shouldValidateTheDraft_whenTheOperationIsValidate(String raw, boolean expected) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            scenario.request.setParameter("operation", "validate");
            if (raw != null) {
                scenario.request.setParameter("validateGateway", raw);
            }

            action(scenario).execute(scenario.request, scenario.response);

            verify(configService).validateDraft(expected, OneIdActionScenario.SECURITY_NO,
                    OneIdActionScenario.REMOTE_ADDR);
            verify(configService, never()).saveDraft(anyLong(), any(), any(), any(), anyString(), anyString());
        }
    }

    @ParameterizedTest(name = "confirmIssuerMigration=\"{0}\" gives {1}")
    @CsvSource(value = {"true,true", "TRUE,true", "false,false", "1,false", "NULL,false"}, nullValues = "NULL")
    @DisplayName("should activate the draft, confirming the migration only when confirmIssuerMigration is true in any case")
    void shouldActivateTheDraft_whenTheOperationIsActivate(String raw, boolean expected) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            scenario.request.setParameter("operation", "activate");
            if (raw != null) {
                scenario.request.setParameter("confirmIssuerMigration", raw);
            }

            action(scenario).execute(scenario.request, scenario.response);

            verify(configService).activateDraft(expected, OneIdActionScenario.SECURITY_NO,
                    OneIdActionScenario.PROVIDER_NO, OneIdActionScenario.REMOTE_ADDR);
            verify(configService, never()).saveDraft(anyLong(), any(), any(), any(), anyString(), anyString());
        }
    }

    @ParameterizedTest(name = "direct={0} stepUp={1} gateway={2}")
    @CsvSource({"true,false,false", "false,true,false", "false,false,true", "true,true,true", "false,false,false"})
    @DisplayName("should hand each of the three mode switches to its own place when the operation is updateModes")
    void shouldUpdateTheModes_whenTheOperationIsUpdateModes(boolean direct, boolean stepUp, boolean gateway)
            throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            scenario.request.setParameter("operation", "updateModes");
            scenario.request.setParameter("directLoginEnabled", direct ? "true" : "false");
            scenario.request.setParameter("stepUpEnabled", stepUp ? "TRUE" : "false");
            scenario.request.setParameter("gatewayEnabled", gateway ? "true" : "false");

            action(scenario).execute(scenario.request, scenario.response);

            verify(configService).updateModeSwitches(direct, stepUp, gateway, OneIdActionScenario.SECURITY_NO,
                    OneIdActionScenario.PROVIDER_NO, OneIdActionScenario.REMOTE_ADDR);
        }
    }

    @Test
    @DisplayName("should switch every mode off when updateModes carries no switch")
    void shouldSwitchEveryModeOff_whenUpdateModesCarriesNoSwitch() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            scenario.request.setParameter("operation", "updateModes");

            action(scenario).execute(scenario.request, scenario.response);

            verify(configService).updateModeSwitches(false, false, false, OneIdActionScenario.SECURITY_NO,
                    OneIdActionScenario.PROVIDER_NO, OneIdActionScenario.REMOTE_ADDR);
        }
    }

    @ParameterizedTest(name = "operation=\"{0}\" saves the draft")
    @ValueSource(strings = {"", "save", "Validate", "ACTIVATE", "updatemodes", "validate "})
    @DisplayName("should save the draft when the operation is none of validate, activate or updateModes")
    void shouldSaveTheDraft_whenTheOperationIsNoneOfTheThree(String operation) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            scenario.request.setParameter("operation", operation);

            action(scenario).execute(scenario.request, scenario.response);

            verify(configService).saveDraft(anyLong(), any(OneIdRegistrationProfile.class), any(ProfileSecrets.class),
                    eq(OneIdActionScenario.SECURITY_NO), eq(OneIdActionScenario.PROVIDER_NO),
                    eq(OneIdActionScenario.REMOTE_ADDR));
            verify(configService, never()).validateDraft(anyBoolean(), any(), anyString());
            verify(configService, never()).activateDraft(anyBoolean(), any(), anyString(), anyString());
        }
    }

    @Test
    @DisplayName("should save the draft when no operation is sent")
    void shouldSaveTheDraft_whenNoOperationIsSent() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");

            action(scenario).execute(scenario.request, scenario.response);

            verify(configService).saveDraft(anyLong(), any(OneIdRegistrationProfile.class), any(ProfileSecrets.class),
                    any(), anyString(), anyString());
        }
    }

    @ParameterizedTest(name = "configVersion=\"{0}\" is sent on as {1}")
    @CsvSource(value = {"NULL,0", "'',0", "'  ',0", "7,7", "' 7 ',7", "abc,-1", "1.5,-1", "-3,-3"}, nullValues = "NULL")
    @DisplayName("should send the expected config version on as a number: none is zero and an unreadable one is minus one")
    void shouldSendTheVersionOn_whenTheDraftIsSaved(String raw, long expected) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            if (raw != null) {
                scenario.request.setParameter("configVersion", raw);
            }

            action(scenario).execute(scenario.request, scenario.response);

            verify(configService).saveDraft(eq(expected), any(), any(), any(), anyString(), anyString());
        }
    }

    @Test
    @DisplayName("should show the outcome's success, errors and support reference after an operation")
    void shouldShowTheOutcome_whenAnOperationRuns() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            scenario.request.setParameter("operation", "validate");
            when(configService.validateDraft(anyBoolean(), any(), anyString()))
                    .thenReturn(new ConfigActionOutcome(false, List.of("FAKE error"), null, "REF-8"));

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("oneIdActionSuccess")).isEqualTo(Boolean.FALSE);
            assertThat(scenario.request.getAttribute("oneIdErrors")).isEqualTo(List.of("FAKE error"));
            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isEqualTo("REF-8");
        }
    }

    @Test
    @DisplayName("should show no outcome when the request is a GET")
    void shouldShowNoOutcome_whenTheRequestIsAGet() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(CONFIG, "r");

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdActionSuccess")).isNull();
            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isNull();
        }
    }

    // ---- draft binding ----

    private OneIdRegistrationProfile savedDraft(OneIdActionScenario scenario) throws Exception {
        scenario.grantOnly(CONFIG, "w");
        action(scenario).execute(scenario.request, scenario.response);
        ArgumentCaptor<OneIdRegistrationProfile> draft = ArgumentCaptor.forClass(OneIdRegistrationProfile.class);
        verify(configService).saveDraft(anyLong(), draft.capture(), any(), any(), anyString(), anyString());
        return draft.getValue();
    }

    @Test
    @DisplayName("should force the loader's deployment id and keep the default draft's values when the request sends none")
    void shouldKeepTheDefaults_whenTheRequestSendsNoDraftFields() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getDeploymentId()).isEqualTo(DEPLOYMENT);
            assertThat(draft.getEnvironment()).isEqualTo(OneIdEnvironment.PST);
            assertThat(draft.getIssuer()).isEqualTo(PST_ISSUER);
        }
    }

    @Test
    @DisplayName("should take a posted issuer and client id trimmed, and ignore a blank one")
    void shouldBindTrimmedFields_whenTheRequestSendsThem() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("issuer", "  https://fake.example/issuer  ");
            scenario.request.setParameter("clientId", "   ");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getIssuer()).isEqualTo("https://fake.example/issuer");
            assertThat(draft.getClientId()).isNull();
        }
    }

    @Test
    @DisplayName("should hand the page the published issuer when the stored draft holds the bare host")
    void shouldShowThePublishedIssuer_whenTheStoredDraftHoldsTheBareHost() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(CONFIG, "r");
            OneIdRegistrationProfile stored = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
            stored.setIssuer("https://login.pst.oneidfederation.ehealthontario.ca");
            stored.setProvisionalFields(java.util.Set.of());
            when(storedConfig.getDraftProfileJson()).thenReturn(
                    OneIdProfileRuntimeLoader.serializeProfileJson(stored));

            action(scenario).execute(scenario.request, scenario.response);

            OneIdRegistrationProfile shown =
                    (OneIdRegistrationProfile) scenario.request.getAttribute("oneIdDraft");
            assertThat(shown.getIssuer()).isEqualTo(PST_ISSUER);
            assertThat(shown.getProvisionalFields()).containsExactly("issuer");
        }
    }

    @Test
    @DisplayName("should show the issuer on the page in a field of its own that is saved with the draft")
    void shouldOfferTheIssuerAsAField_onTheSettingsPage() throws Exception {
        String page = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/webapp/WEB-INF/jsp/admin/oneid/settings.jsp"));
        String draftForm = page.substring(page.indexOf("value=\"saveDraft\""), page.indexOf("oneid.admin.settings.saveDraftButton"));

        assertThat(draftForm).containsPattern("<input id=\"issuer\" name=\"issuer\"[^>]*>?")
                .contains("<carlos:encode value='${oneIdDraft.issuer}' context='htmlAttribute'/>")
                .contains("<label class=\"form-label\" for=\"issuer\">");
    }

    @ParameterizedTest(name = "issuer posted as {0}")
    @CsvSource(value = {"NULL", "' '", PST_ISSUER, "https://login.pst.oneidfederation.ehealthontario.ca"},
            nullValues = "NULL")
    @DisplayName("should take the new environment's issuer, unconfirmed, when the environment changes and the issuer was not")
    void shouldResetTheIssuer_whenTheEnvironmentChanges(String postedIssuer) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            OneIdRegistrationProfile stored = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
            stored.setIssuer(PST_ISSUER);
            stored.setClientId("fake-client");
            stored.setProvisionalFields(java.util.Set.of());
            when(storedConfig.getDraftProfileJson()).thenReturn(
                    OneIdProfileRuntimeLoader.serializeProfileJson(stored));
            scenario.request.setParameter("environment", "PROD");
            if (postedIssuer != null) {
                scenario.request.setParameter("issuer", postedIssuer);
            }
            // The page this came from still showed the test service's issuer beside the tick.
            scenario.request.setParameter("confirmOnboardingFields", "true");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getEnvironment()).isEqualTo(OneIdEnvironment.PROD);
            assertThat(draft.getIssuer()).isEqualTo(PROD_ISSUER);
            assertThat(draft.getProvisionalFields()).contains("issuer");
        }
    }

    @Test
    @DisplayName("should keep an issuer typed together with a new environment, and confirm it with the tick")
    void shouldKeepATypedIssuer_whenTheEnvironmentChanges() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("environment", "PROD");
            scenario.request.setParameter("issuer", "https://login.oneidfederation.ehealthontario.ca/fake/registered");
            scenario.request.setParameter("confirmOnboardingFields", "true");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getIssuer()).isEqualTo("https://login.oneidfederation.ehealthontario.ca/fake/registered");
            assertThat(draft.getProvisionalFields()).doesNotContain("issuer");
        }
    }

    @Test
    @DisplayName("should keep and confirm the shown issuer when the environment stays the same")
    void shouldConfirmTheIssuer_whenTheEnvironmentStaysTheSame() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("environment", "PST");
            scenario.request.setParameter("issuer", PST_ISSUER);
            scenario.request.setParameter("confirmOnboardingFields", "true");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getIssuer()).isEqualTo(PST_ISSUER);
            assertThat(draft.getProvisionalFields()).doesNotContain("issuer");
        }
    }

    @ParameterizedTest(name = "environment=\"{0}\" gives {1}")
    @CsvSource({"QA,QA", "PROD,PROD", "' QA ',QA", "NOPE,PST", "qa,PST"})
    @DisplayName("should take a posted environment by its exact name and keep the current one for any other value")
    void shouldBindTheEnvironment_whenItIsAnExactName(String raw, OneIdEnvironment expected) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("environment", raw);

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getEnvironment()).isEqualTo(expected);
        }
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
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            OneIdRegistrationProfile stored = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, from);
            stored.setClientId("fake-client");
            stored.setDiscoveryUrl(from.getOidcOrigin() + "/.well-known/openid-configuration");
            storeADraft(stored);
            scenario.request.setParameter("environment", to.name());
            // The page shows this field and sends it back as it was; it has no field for the others.
            scenario.request.setParameter("gatewayBaseOrigin", from.getDefaultGatewayOrigin().orElseThrow());

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertAddressesOf(draft, to);
            assertThat(draft.getClientId()).isEqualTo("fake-client");
        }
    }

    @Test
    @DisplayName("should save a production draft that passes the gateway checks once the page's own fields and the shown issuer are confirmed")
    void shouldSaveAValidProductionDraft_whenOnlyThePageFieldsArePosted() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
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
            page.forEach(scenario.request::setParameter);
            OneIdRegistrationProfile first = savedDraft(scenario);
            assertThat(first.getProvisionalFields()).as("the page still showed the test service's issuer")
                    .containsExactly("issuer");

            // The page now shows the production issuer, and the administrator confirms that one.
            storeADraft(first);
            org.mockito.Mockito.clearInvocations(configService);
            scenario.request.setParameter("issuer", first.getIssuer());
            scenario.request.setParameter("gatewayBaseOrigin", first.getGatewayBaseOrigin());
            OneIdRegistrationProfile draft = savedDraft(scenario);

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
    }

    @Test
    @DisplayName("should correct a stored draft that is named PROD but holds test addresses when it is saved again")
    void shouldRefillEveryAddress_whenTheStoredDraftHoldsThoseOfAnotherEnvironment() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            OneIdRegistrationProfile stored = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
            stored.setEnvironment(OneIdEnvironment.PROD);
            stored.setGatewayBaseOrigin(OneIdEnvironment.PROD.getDefaultGatewayOrigin().orElseThrow());
            storeADraft(stored);
            scenario.request.setParameter("environment", "PROD");
            // The page shows the stored issuer and sends it back as it was.
            scenario.request.setParameter("issuer", stored.getIssuer());
            scenario.request.setParameter("gatewayBaseOrigin", stored.getGatewayBaseOrigin());

            assertAddressesOf(savedDraft(scenario), OneIdEnvironment.PROD);
        }
    }

    @Test
    @DisplayName("should keep the addresses that are posted together with a change of environment")
    void shouldKeepPostedAddresses_whenTheEnvironmentChanges() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("environment", "PROD");
            scenario.request.setParameter("jwksUrl", "https://fake.example/jwks");
            scenario.request.setParameter("gatewayBaseOrigin", "https://gateway.fake.example");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getJwksUrl()).isEqualTo("https://fake.example/jwks");
            assertThat(draft.getTokenUrl()).isEqualTo(OneIdEnvironment.PROD.getDefaultTokenUrl());
            assertThat(draft.getGatewayBaseOrigin()).isEqualTo("https://gateway.fake.example");
            assertThat(draft.getAllowedCoAudiences()).containsExactly("https://gateway.fake.example");
        }
    }

    @Test
    @DisplayName("should let the co-audience follow the gateway origin and keep the other stored addresses and audiences")
    void shouldFollowTheGatewayOrigin_withTheCoAudience() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            OneIdRegistrationProfile stored = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
            stored.setTokenUrl("https://broker.fake.example/token");
            stored.setAllowedCoAudiences(List.of(stored.getGatewayBaseOrigin(), "fake-other-audience"));
            storeADraft(stored);
            scenario.request.setParameter("environment", "PST");
            scenario.request.setParameter("gatewayBaseOrigin", "https://gateway.fake.example");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getTokenUrl()).isEqualTo("https://broker.fake.example/token");
            assertThat(draft.getAllowedCoAudiences())
                    .containsExactlyInAnyOrder("https://gateway.fake.example", "fake-other-audience");
        }
    }

    @Test
    @DisplayName("should read the provisional fields as a trimmed list without empty entries, as given")
    void shouldBindTheProvisionalFields_whenTheyAreSentAsAList() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("provisionalFields", " clientId, issuer ,,jwksUrl ");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getProvisionalFields()).containsExactlyInAnyOrder("clientId", "issuer", "jwksUrl");
        }
    }

    @Test
    @DisplayName("should clear the provisional marker of a field that has a value when onboarding is confirmed")
    void shouldClearTheMarkersOfPopulatedFields_whenOnboardingIsConfirmed() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("confirmOnboardingFields", "true");
            scenario.request.setParameter("clientId", "fake-client");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getProvisionalFields()).doesNotContain("clientId", "issuer");
            assertThat(draft.getProvisionalFields()).contains("callbackUri");
        }
    }

    @Test
    @DisplayName("should leave the provisional markers alone when onboarding is not confirmed")
    void shouldLeaveTheMarkers_whenOnboardingIsNotConfirmed() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("clientId", "fake-client");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getProvisionalFields()).contains("clientId", "issuer", "callbackUri");
        }
    }

    @Test
    @DisplayName("should read the gateway scopes split on spaces and commas")
    void shouldBindTheGatewayScopes_whenTheyAreSentSeparatedBySpacesAndCommas() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("registeredGatewayScopes", " scope.a scope.b,scope.c ");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getApprovedGatewayScopes()).containsExactly("scope.a", "scope.b", "scope.c");
        }
    }

    @Test
    @DisplayName("should hand each posted password and the gateway client secret to its own place in the secrets")
    void shouldHandOverTheSecrets_whenTheyAreSent() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            scenario.request.setParameter("signingKeystorePassword", "fake-1");
            scenario.request.setParameter("signingKeyPassword", "fake-2");
            scenario.request.setParameter("decryptionKeystorePassword", "fake-3");
            scenario.request.setParameter("decryptionKeyPassword", "fake-4");
            scenario.request.setParameter("oidcMtlsKeystorePassword", "fake-5");
            scenario.request.setParameter("gatewayMtlsKeystorePassword", "fake-6");
            scenario.request.setParameter("gatewayClientSecret", "fake-7");

            action(scenario).execute(scenario.request, scenario.response);

            verify(configService).saveDraft(anyLong(), any(), eq(new ProfileSecrets("fake-1", "fake-2", "fake-3",
                    "fake-4", "fake-5", "fake-6", "fake-7")), any(), anyString(), anyString());
        }
    }

    @Test
    @DisplayName("should treat a lower-case post as a POST because the method is compared ignoring case")
    void shouldTreatALowerCasePostAsAPost_whenTheMethodIsCompared() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("post")) {
            scenario.grantOnly(CONFIG, "w");
            scenario.request.setParameter("operation", "validate");

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.response.getStatus()).isNotEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            verify(configService).validateDraft(false, OneIdActionScenario.SECURITY_NO,
                    OneIdActionScenario.REMOTE_ADDR);
        }
    }

    @Test
    @DisplayName("should confirm onboarding when confirmOnboardingFields is true in capitals")
    void shouldClearTheMarkers_whenConfirmOnboardingFieldsIsTrueInCapitals() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("confirmOnboardingFields", "TRUE");
            scenario.request.setParameter("clientId", "fake-client");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getProvisionalFields()).doesNotContain("clientId");
        }
    }

    @Test
    @DisplayName("should force the loader's deployment id onto a stored draft that carries another one")
    void shouldForceTheDeploymentId_whenTheStoredDraftCarriesAnotherOne() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            when(storedConfig.getDraftProfileJson()).thenReturn(OneIdProfileRuntimeLoader.serializeProfileJson(
                    OneIdRegistrationProfile.defaultDraft("fake-other-deployment", OneIdEnvironment.PST)));

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getDeploymentId()).isEqualTo(DEPLOYMENT);
        }
    }

    @Test
    @DisplayName("should drop control characters at both ends of the gateway scopes text")
    void shouldTrimControlCharacters_whenTheGatewayScopesAreSent() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("registeredGatewayScopes", "\u0001scope.a scope.b\u0001");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getApprovedGatewayScopes()).containsExactly("scope.a", "scope.b");
        }
    }

    @Test
    @DisplayName("should bind every posted text field to its own draft field, each trimmed")
    void shouldBindEachTextField_whenEveryFieldIsPostedWithItsOwnValue() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            String[] names = {"issuer", "authorizeUrl", "tokenUrl", "tokenAssertionAudience", "revocationUrl",
                    "revocationAssertionAudience", "endSessionUrl", "jwksUrl", "clientId", "callbackUri",
                    "postLogoutRedirectUri", "signingKeystorePath", "activeSigningKeyAlias",
                    "decryptionKeystorePath", "activeDecryptionKeyAlias", "gatewayBaseOrigin",
                    "gatewayClientId", "gatewayMtlsKeystorePath", "gatewayMtlsKeyAlias"};
            for (String name : names) {
                scenario.request.setParameter(name, "  fake-" + name + "  ");
            }

            OneIdRegistrationProfile draft = savedDraft(scenario);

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
    }

    @Test
    @DisplayName("should take the response mode, JWE mode, authority mode and UAO source each from its own parameter")
    void shouldBindEachMode_whenEveryModeIsPostedWithANonDefaultValue() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("responseMode", " FORM_POST ");
            scenario.request.setParameter("jweMode", " REQUIRED ");
            scenario.request.setParameter("authorityMode", " FEDERATION_ENTITLEMENT ");
            scenario.request.setParameter("uaoSelectionSource", " BROKER ");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getResponseMode()).isEqualTo(OneIdResponseMode.FORM_POST);
            assertThat(draft.getJweMode()).isEqualTo(OneIdJweMode.REQUIRED);
            assertThat(draft.getAuthorityMode()).isEqualTo(OneIdAuthorityMode.FEDERATION_ENTITLEMENT);
            assertThat(draft.getUaoSelectionSource()).isEqualTo(OneIdUaoSelectionSource.BROKER);
        }
    }

    @Test
    @DisplayName("should keep the default of each mode when its parameter is blank or not a known value")
    void shouldKeepEachDefaultMode_whenTheModeParameterIsBlankOrUnknown() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("responseMode", "   ");
            scenario.request.setParameter("jweMode", "NOPE");
            scenario.request.setParameter("authorityMode", "form_post");
            scenario.request.setParameter("uaoSelectionSource", "");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getResponseMode()).isEqualTo(OneIdResponseMode.QUERY);
            assertThat(draft.getJweMode()).isEqualTo(OneIdJweMode.NONE);
            assertThat(draft.getAuthorityMode()).isEqualTo(OneIdAuthorityMode.LOCAL_AUTHORIZATION);
            assertThat(draft.getUaoSelectionSource()).isEqualTo(OneIdUaoSelectionSource.RP_PICKER);
        }
    }

    @ParameterizedTest(name = "provisionalFields=\"{0}\" empties the list")
    @ValueSource(strings = {"", "   ", " , ,"})
    @DisplayName("should clear the provisional fields when the list is sent empty or blank")
    void shouldClearTheProvisionalFields_whenTheListIsSentEmptyOrBlank(String raw) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("provisionalFields", raw);

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST).getProvisionalFields())
                    .isNotEmpty();
            assertThat(draft.getProvisionalFields()).isEmpty();
        }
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
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            String[] params = {"issuer", "authorizeUrl", "tokenUrl", "tokenAssertionAudience", "revocationUrl",
                    "revocationAssertionAudience", "endSessionUrl", "jwksUrl", "clientId", "callbackUri",
                    "postLogoutRedirectUri", "signingKeystorePath", "activeSigningKeyAlias",
                    "decryptionKeystorePath", "activeDecryptionKeyAlias", "gatewayBaseOrigin",
                    "gatewayClientId", "gatewayMtlsKeystorePath", "gatewayMtlsKeyAlias"};
            java.util.Set<String> listed = new java.util.LinkedHashSet<>();
            for (String name : params) {
                scenario.request.setParameter(name, "fake-" + name);
                listed.add("tokenAssertionAudience".equals(name) ? "canonicalAssertionAudience" : name);
            }
            listed.add("fake-unrelated-marker");
            storeADraftListingAsProvisional(listed, profile -> { });
            scenario.request.setParameter("confirmOnboardingFields", "true");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getProvisionalFields()).containsExactly("fake-unrelated-marker");
        }
    }

    @Test
    @DisplayName("should keep the marker of a field whose value is blank when onboarding is confirmed")
    void shouldKeepTheMarker_whenOnboardingIsConfirmedAndTheFieldIsBlank() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            storeADraftListingAsProvisional(java.util.Set.of("gatewayMtlsKeyAlias", "gatewayClientId"), profile -> {
                profile.setGatewayMtlsKeyAlias("   ");
                profile.setGatewayClientId(null);
            });
            scenario.request.setParameter("confirmOnboardingFields", "true");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getProvisionalFields()).containsExactlyInAnyOrder("gatewayMtlsKeyAlias", "gatewayClientId");
        }
    }

    @Test
    @DisplayName("should clear the canonical audience marker by the canonical audience and not by the revocation audience")
    void shouldClearTheCanonicalAudienceMarker_whenOnlyTheCanonicalAudienceHasAValue() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            storeADraftListingAsProvisional(
                    java.util.Set.of("canonicalAssertionAudience", "revocationAssertionAudience"), profile -> {
                        profile.setCanonicalAssertionAudience("fake-audience");
                        profile.setRevocationAssertionAudience(null);
                    });
            scenario.request.setParameter("confirmOnboardingFields", "true");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getProvisionalFields()).containsExactly("revocationAssertionAudience");
        }
    }

    @Test
    @DisplayName("should drop the empty entry a leading comma would give the gateway scopes")
    void shouldDropTheEmptyScope_whenTheScopesStartWithAComma() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("registeredGatewayScopes", ",scope.a,scope.b");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getApprovedGatewayScopes()).containsExactly("scope.a", "scope.b");
        }
    }

    @ParameterizedTest(name = "registeredGatewayScopes=\"{0}\" keeps the stored scopes")
    @ValueSource(strings = {"", "   "})
    @DisplayName("should keep the stored gateway scopes when the scopes are sent blank")
    void shouldKeepTheStoredScopes_whenTheScopesAreSentBlank(String raw) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            storeADraftListingAsProvisional(java.util.Set.of(), profile ->
                    profile.setApprovedGatewayScopes(java.util.List.of("fake.stored.scope")));
            scenario.request.setParameter("registeredGatewayScopes", raw);

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getApprovedGatewayScopes()).containsExactly("fake.stored.scope");
        }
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
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("inboundBackchannelLogoutEnabled", "TRUE");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.isInboundBackchannelLogoutEnabled()).isTrue();
        }
    }

    @Test
    @DisplayName("should switch inbound back-channel logout off when only the submitted marker is sent (box unticked)")
    void shouldDisableBackchannelLogout_whenOnlyTheSubmittedMarkerIsSent() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            storeADraftWithBackchannelLogoutOn();
            scenario.request.setParameter("inboundBackchannelLogoutSubmitted", "1");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.isInboundBackchannelLogoutEnabled()).isFalse();
        }
    }

    @Test
    @DisplayName("should switch inbound back-channel logout off when the checkbox value is anything but true")
    void shouldDisableBackchannelLogout_whenTheCheckboxValueIsNotTrue() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            storeADraftWithBackchannelLogoutOn();
            scenario.request.setParameter("inboundBackchannelLogoutEnabled", "yes");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.isInboundBackchannelLogoutEnabled()).isFalse();
        }
    }

    @Test
    @DisplayName("should leave inbound back-channel logout as stored when neither the checkbox nor the marker is sent")
    void shouldKeepBackchannelLogout_whenNeitherParameterIsSent() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            storeADraftWithBackchannelLogoutOn();

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.isInboundBackchannelLogoutEnabled()).isTrue();
        }
    }

    // ---- resource profiles and subscribed gateway products ----

    @Test
    @DisplayName("should read the resource profiles split on white space, each once and in order")
    void shouldBindTheResourceProfiles_whenTheyAreSentOneToALine() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("approvedResourceProfiles",
                    " http://fake.example/StructureDefinition/a\r\nhttp://fake.example/StructureDefinition/b"
                            + "  http://fake.example/StructureDefinition/a\n");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getApprovedResourceProfiles()).containsExactly(
                    "http://fake.example/StructureDefinition/a", "http://fake.example/StructureDefinition/b");
        }
    }

    @ParameterizedTest(name = "approvedResourceProfiles=\"{0}\" clears the stored profiles")
    @ValueSource(strings = {"", "   ", "\r\n"})
    @DisplayName("should clear the stored resource profiles when the field is sent empty, unlike every other field")
    void shouldClearTheResourceProfiles_whenTheFieldIsSentEmpty(String raw) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            storeADraftListingAsProvisional(java.util.Set.of(), profile ->
                    profile.setApprovedResourceProfiles(java.util.List.of("http://fake.example/StructureDefinition/a")));
            scenario.request.setParameter("approvedResourceProfiles", raw);

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getApprovedResourceProfiles()).isEmpty();
            // And an empty list is left out of the stored text, so an older release can read it.
            assertThat(OneIdProfileRuntimeLoader.serializeProfileJson(draft)).doesNotContain("approvedResourceProfiles");
        }
    }

    @Test
    @DisplayName("should keep the stored resource profiles when the request does not carry the field")
    void shouldKeepTheResourceProfiles_whenTheFieldIsNotSent() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            storeADraftListingAsProvisional(java.util.Set.of(), profile ->
                    profile.setApprovedResourceProfiles(java.util.List.of("http://fake.example/StructureDefinition/a")));

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getApprovedResourceProfiles())
                    .containsExactly("http://fake.example/StructureDefinition/a");
        }
    }

    @Test
    @DisplayName("should read the subscribed products one to a line or comma, with =, : or a space before the version")
    void shouldBindTheSubscribedProducts_whenTheyAreSentInAnyAcceptedForm() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("gatewaySubscribedProductVersions",
                    " DHDR=1.0.0.0\r\nDHIR : 2.1.0.3\n\nOLIS 3.0.0.1, PCOI=4.0.0.0 ; HRM = 5.0.0.0 ");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getGatewaySubscribedProductVersions()).containsExactly(
                    java.util.Map.entry("DHDR", "1.0.0.0"),
                    java.util.Map.entry("DHIR", "2.1.0.3"),
                    java.util.Map.entry("OLIS", "3.0.0.1"),
                    java.util.Map.entry("PCOI", "4.0.0.0"),
                    java.util.Map.entry("HRM", "5.0.0.0"));
        }
    }

    @Test
    @DisplayName("should replace the stored products with the ones sent")
    void shouldReplaceTheSubscribedProducts_whenAListIsSent() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            storeADraftListingAsProvisional(java.util.Set.of(), profile ->
                    profile.setGatewaySubscribedProductVersions(java.util.Map.of("OLD", "9.9.9.9")));
            scenario.request.setParameter("gatewaySubscribedProductVersions", "DHDR=1.0.0.0");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getGatewaySubscribedProductVersions())
                    .containsExactly(java.util.Map.entry("DHDR", "1.0.0.0"));
        }
    }

    @ParameterizedTest(name = "gatewaySubscribedProductVersions=\"{0}\" keeps the stored products")
    @ValueSource(strings = {"", "   ", "\r\n"})
    @DisplayName("should keep the stored products when the field is sent blank")
    void shouldKeepTheSubscribedProducts_whenTheFieldIsSentBlank(String raw) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            storeADraftListingAsProvisional(java.util.Set.of(), profile ->
                    profile.setGatewaySubscribedProductVersions(java.util.Map.of("DHDR", "1.0.0.0")));
            scenario.request.setParameter("gatewaySubscribedProductVersions", raw);

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getGatewaySubscribedProductVersions())
                    .containsExactly(java.util.Map.entry("DHDR", "1.0.0.0"));
        }
    }

    @Test
    @DisplayName("should read a product followed by a long run of spaces in linear time, with an empty version")
    void shouldBindProductQuickly_whenFollowedByLongRunOfSpaces() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            // A pattern that tried "\\s*[=:]\\s*" at every space took quadratic time on this.
            scenario.request.setParameter("gatewaySubscribedProductVersions", "DHDR" + "\t".repeat(200_000) + "x");

            OneIdRegistrationProfile draft = org.junit.jupiter.api.Assertions.assertTimeout(
                    java.time.Duration.ofSeconds(5), () -> savedDraft(scenario));

            assertThat(draft.getGatewaySubscribedProductVersions())
                    .containsExactly(java.util.Map.entry("DHDR", "x"));
        }
    }

    @Test
    @DisplayName("should keep a line that has no version or no name, so that validation can refuse it")
    void shouldKeepAnIncompleteProductLine_whenItIsSent() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("gatewaySubscribedProductVersions", "DHDR\n=1.0.0.0");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            // Neither line vanishes: one has an empty version, the other is kept whole as a
            // name no product can have. Validation refuses both.
            assertThat(draft.getGatewaySubscribedProductVersions()).containsOnly(
                    java.util.Map.entry("DHDR", ""),
                    java.util.Map.entry("=1.0.0.0", "1.0.0.0"));
        }
    }

    @ParameterizedTest(name = "\"{0}\" is refused")
    @ValueSource(strings = {"DHDR=1.0.0.0\nDHDR=2.0.0.0", "DHDR=1.0.0.0, DHDR 1.0.0.0", "DHDR\nDHDR:1.0.0.0"})
    @DisplayName("should save nothing and say why when a product is named twice")
    void shouldSaveNothing_whenAProductIsNamedTwice(String raw) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            scenario.request.setParameter("clientId", "fake-client");
            scenario.request.setParameter("gatewaySubscribedProductVersions", raw);

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            verify(configService, never()).saveDraft(anyLong(), any(), any(), any(), anyString(), anyString());
            assertThat(scenario.request.getAttribute("oneIdActionSuccess")).isEqualTo(Boolean.FALSE);
            assertThat(scenario.request.getAttribute("oneIdErrors")).asInstanceOf(
                    org.assertj.core.api.InstanceOfAssertFactories.list(String.class))
                    .singleElement().asString()
                    .contains("more than once")
                    // What was typed is not echoed.
                    .doesNotContain("DHDR");
        }
    }

    @Test
    @DisplayName("should treat product names that differ only in case as different products")
    void shouldKeepBothProducts_whenTheNamesDifferOnlyInCase() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.request.setParameter("gatewaySubscribedProductVersions", "DHDR=1.0.0.0\ndhdr=2.0.0.0");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            // The gateway client compares the service code exactly; the page does not fold case either.
            assertThat(draft.getGatewaySubscribedProductVersions()).containsOnlyKeys("DHDR", "dhdr");
        }
    }

    @Test
    @DisplayName("should start from the default draft when the stored draft text is blank")
    void shouldStartFromTheDefaultDraft_whenTheStoredDraftTextIsBlank() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            // The page that follows a save reads the stored text again without the blank guard, so the
            // blank text is served only until the draft is saved.
            java.util.concurrent.atomic.AtomicBoolean saved = new java.util.concurrent.atomic.AtomicBoolean();
            when(configService.saveDraft(anyLong(), any(), any(), any(), anyString(), anyString())).thenAnswer(call -> {
                saved.set(true);
                return outcome;
            });
            when(storedConfig.getDraftProfileJson()).thenAnswer(call -> saved.get() ? null : "   ");

            OneIdRegistrationProfile draft = savedDraft(scenario);

            assertThat(draft.getEnvironment()).isEqualTo(OneIdEnvironment.PST);
            assertThat(draft.getIssuer()).isEqualTo(PST_ISSUER);
        }
    }
}
