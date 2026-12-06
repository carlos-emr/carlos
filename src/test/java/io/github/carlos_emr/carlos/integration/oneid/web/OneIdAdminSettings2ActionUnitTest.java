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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService.ConfigActionOutcome;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.ProfileSecrets;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletResponse;

import java.util.List;

import org.apache.struts2.ActionSupport;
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

/**
 * Pins the OneId administrator settings action ({@code OneIdAdminSettings2Action}): the privilege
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
class OneIdAdminSettings2ActionUnitTest {

    private static final String CONFIG = "_admin.oneid.config";
    private static final String DEPLOYMENT = "fake-deployment";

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

    private OneIdAdminSettings2Action action(OneIdActionScenario scenario) {
        return new OneIdAdminSettings2Action(OneIdActionScenario.ontario(), scenario.securityInfoManager,
                configService, runtimeLoader);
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

            String result = action(scenario).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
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

            action(scenario).execute();

            assertThat(scenario.request.getAttribute("oneIdCanWrite")).isEqualTo(Boolean.FALSE);
        }
    }

    @Test
    @DisplayName("should tell the page the user can write when the write right is held")
    void shouldTellThePageTheUserCanWrite_whenTheWriteRightIsHeld() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");

            action(scenario).execute();

            assertThat(scenario.request.getAttribute("oneIdCanWrite")).isEqualTo(Boolean.TRUE);
        }
    }

    @Test
    @DisplayName("should refuse naming the config object and save nothing when a POST holds only the read right")
    void shouldRefuseNamingTheObject_whenAPostHoldsOnlyTheReadRight() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantEverythingBut(CONFIG, "w");
            scenario.request.setParameter("operation", "activate");

            assertThatThrownBy(() -> action(scenario).execute())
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

            action(scenario).execute();

            verify(scenario.securityInfoManager, never())
                    .hasPrivilege(any(LoggedInInfo.class), anyString(), eq("r"), isNull());
        }
    }

    @Test
    @DisplayName("should refuse naming the config object when a GET holds another object only")
    void shouldRefuseNamingTheObject_whenAGetHoldsAnotherObjectOnly() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantEverythingBut(CONFIG, "r");

            assertThatThrownBy(() -> action(scenario).execute())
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

            assertThatThrownBy(() -> action(scenario).execute())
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

            String result = action(scenario).execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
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
            assertThatThrownBy(() -> action(scenario).execute())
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

            String result = action(scenario).execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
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

            String result = action(scenario).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verifyNoServiceCalls();
        }
    }

    @Test
    @DisplayName("should answer 404 and touch nothing when the deployment is not in the Ontario billing region")
    void shouldAnswerNotFound_whenTheDeploymentIsNotOntario() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            scenario.request.setParameter("operation", "activate");

            String result = new OneIdAdminSettings2Action(OneIdActionScenario.notOntario(),
                    scenario.securityInfoManager, configService, runtimeLoader).execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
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

            action(scenario).execute();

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

            action(scenario).execute();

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

            action(scenario).execute();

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

            action(scenario).execute();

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

            action(scenario).execute();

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

            action(scenario).execute();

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

            action(scenario).execute();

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

            String result = action(scenario).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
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

            action(scenario).execute();

            assertThat(scenario.request.getAttribute("oneIdActionSuccess")).isNull();
            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isNull();
        }
    }

    // ---- draft binding ----

    private OneIdRegistrationProfile savedDraft(OneIdActionScenario scenario) throws Exception {
        scenario.grantOnly(CONFIG, "w");
        action(scenario).execute();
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
            assertThat(draft.getIssuer()).isEqualTo(OneIdEnvironment.PST.getOidcOrigin());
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

            action(scenario).execute();

            verify(configService).saveDraft(anyLong(), any(), eq(new ProfileSecrets("fake-1", "fake-2", "fake-3",
                    "fake-4", "fake-5", "fake-6", "fake-7")), any(), anyString(), anyString());
        }
    }
}
