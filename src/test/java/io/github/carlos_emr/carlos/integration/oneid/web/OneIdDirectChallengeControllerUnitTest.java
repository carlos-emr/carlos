/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import static org.mockito.Mockito.only;
import static org.mockito.Mockito.verifyNoInteractions;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;
import io.github.carlos_emr.carlos.PMmodule.web.utils.UserRoleUtils;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionOutcome;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import jakarta.servlet.http.HttpSession;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Where a ONE ID sign-in ends once the local proof is done.
 *
 * <p>FAKE data only.</p>
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID direct sign-in: the page it ends on")
class OneIdDirectChallengeControllerUnitTest {

    private final OneIdProfileRuntimeLoader profileLoader = mock(OneIdProfileRuntimeLoader.class);
    private final OneIdDirectLoginService directLoginService = mock(OneIdDirectLoginService.class);
    private final PrimarySessionCompletionService completionService = mock(PrimarySessionCompletionService.class);

    /** CARLOS no longer has the page on which the role "Patient Intake" used to start; its address is a 404. */
    @ParameterizedTest
    @ValueSource(strings = {"doctor", "Patient Intake", "receptionist,Patient Intake"})
    @DisplayName("should open the schedule, whatever roles the user has")
    void shouldOpenTheSchedule_whateverRolesTheUserHas(String roles) throws Exception {
        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setDirectLoginEnabled(true);
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(
                config, OneIdRegistrationProfile.defaultDraft("fake-deployment", OneIdEnvironment.PST))));
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            HttpSession session = scenario.request.getSession(true);
            session.setAttribute(UserRoleUtils.USER_ROLE_SESSION_KEY, roles);
            when(directLoginService.submitLocalProof(any(), any(), any(), any(), any(), any(), any()))
                    .thenReturn(new OneIdDirectLoginService.DirectLoginOutcome(
                            OneIdDirectLoginService.OutcomeStatus.COMPLETED,
                            PrimarySessionCompletionOutcome.completed(session, new Provider(), null, "provider", "", null),
                            null, null));

            String shown = send(scenario);

            assertThat(shown).isNull();
            verify(completionService).deliverPostCommitRedirect(
                    any(), startsWith("/carlos/provider/providercontrol?"), any());
            verifyNoMoreInteractions(completionService);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should show the page and check no proof when a link carries one")
    void shouldCheckNoProof_forALink(String method) throws Exception {
        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setDirectLoginEnabled(true);
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(
                config, OneIdRegistrationProfile.defaultDraft("fake-deployment", OneIdEnvironment.PST))));
        OneIdDirectLoginService.ChallengeViewState waiting = mock(OneIdDirectLoginService.ChallengeViewState.class);
        when(waiting.valid()).thenReturn(true);
        when(directLoginService.inspectPendingChallenge(any(), any(), any(), any())).thenReturn(waiting);
        try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
            scenario.request.setParameters(
                    Map.of("localPassword", "FAKE", "newPassword", "FAKE", "pin", "1", "mfaCode", "1", "auaAccepted", "true"));

            assertThat(send(scenario)).isEqualTo("/WEB-INF/jsp/login/oneIdDirectChallenge.jsp");

            verify(directLoginService, only()).inspectPendingChallenge(any(), any(), any(), any());
            verifyNoInteractions(completionService);
        }
    }

    private String send(OneIdActionScenario scenario) throws Exception {
        return scenario.send(OneIdDirectChallengeController.class,
                () -> new OneIdDirectChallengeController(OneIdActionScenario.ontario(), providerOf(profileLoader),
                        providerOf(directLoginService), providerOf(completionService)), "/oneId/directChallenge");
    }
}
