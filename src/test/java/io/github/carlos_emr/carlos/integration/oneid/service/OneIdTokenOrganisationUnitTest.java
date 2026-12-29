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
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdAuthorityMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdUaoSelectionSource;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The organisation a ONE ID token pair was issued for, and how a grant's organisation is settled
 * once the gateway is enabled ({@link OneIdUaoService#tokenOrganisation},
 * {@link OneIdUaoService#resolveInitialUao(OneIdRegistrationProfile, OneIdVerifiedTokens, String,
 * OneIdUaoService.OrganisationChoice)}, {@link OneIdUaoService#settleLaunchOrganisation},
 * {@link OneIdUaoService#bindSelectedUao}).
 *
 * <p>Two cases these tests exist for. A user authorised for two organisations must be asked by
 * CARLOS, from the organisations CARLOS holds, and never have the choice made by what a token
 * happens to say (OntarioMD SSO03.01, SSO03.03). And a grant that holds a gateway token must be
 * for the organisation that token names: otherwise the gateway would act under one organisation
 * while CARLOS recorded, and told the province, the other.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID token organisation")
class OneIdTokenOrganisationUnitTest extends CarlosUnitTestBase {

    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String DEPLOY_ID = "carlos-on-clinic-1";
    private static final String PROVIDER = "999998";
    private static final String ORG_A = "2.16.840.1.113883.3.239.9:100000000001";
    private static final String ORG_B = "2.16.840.1.113883.3.239.9:100000000002";
    private static final String ORG_OTHER = "2.16.840.1.113883.3.239.9:100000000009";
    /** {@link #ORG_B} as ONE ID also writes it: the UPI without its namespace. */
    private static final String ORG_B_BARE = "100000000002";

    private static final OneIdUaoService.OrganisationChoice REGISTERED =
            OneIdUaoService.OrganisationChoice.REGISTERED_SOURCE;
    private static final OneIdUaoService.OrganisationChoice CARLOS =
            OneIdUaoService.OrganisationChoice.CARLOS_CHOOSES;
    private static final OneIdUaoService.OrganisationChoice CONFIRMS =
            OneIdUaoService.OrganisationChoice.TOKEN_CONFIRMS;

    private OneIdUaoAuthorityDao uaoDao;
    private OneIdBrowserGrantDao grantDao;
    private OneIdSecurityAuditService auditService;
    private OneIdUaoService uaoService;

    @BeforeEach
    void setUp() {
        uaoDao = mock(OneIdUaoAuthorityDao.class);
        grantDao = mock(OneIdBrowserGrantDao.class);
        auditService = mock(OneIdSecurityAuditService.class);
        when(grantDao.transitionStatusConditionally(any(), any(), any(), any())).thenReturn(1);
        uaoService = new OneIdUaoService(uaoDao, grantDao, null, auditService, CLOCK);
        OneIdUaoAuthority a = authority(ORG_A, "Clinic A");
        OneIdUaoAuthority b = authority(ORG_B, "Clinic B");
        when(uaoDao.findActiveByProviderNo(PROVIDER)).thenReturn(List.of(a, b));
        when(uaoDao.findByProviderNoAndUaoUpi(eq(PROVIDER), any())).thenAnswer(inv -> {
            String upi = OneIdExactBytes.fromUtf8Bytes(inv.getArgument(1));
            return ORG_A.equals(upi) ? Optional.of(a) : ORG_B.equals(upi) ? Optional.of(b) : Optional.empty();
        });
    }

    // ---- which organisation the tokens name ----

    @Test
    @DisplayName("should take the access token's organisation when only the access token names one")
    void shouldTakeAccessTokenOrganisation_whenIdTokenNamesNone() {
        OneIdUaoService.TokenOrganisation organisation = OneIdUaoService.tokenOrganisation(tokens(null, ORG_B));

        assertThat(organisation.uaoUpi()).isEqualTo(ORG_B);
        assertThat(organisation.claimsDisagree()).isFalse();
    }

    @Test
    @DisplayName("should take the ID token's organisation when the access token names none")
    void shouldTakeIdTokenOrganisation_whenAccessTokenNamesNone() {
        OneIdUaoService.TokenOrganisation organisation = OneIdUaoService.tokenOrganisation(tokens(ORG_A, null));

        assertThat(organisation.uaoUpi()).isEqualTo(ORG_A);
        assertThat(organisation.claimsDisagree()).isFalse();
    }

    @Test
    @DisplayName("should take the shared organisation when both tokens name the same one, ignoring surrounding spaces")
    void shouldTakeSharedOrganisation_whenBothTokensAgree() {
        OneIdUaoService.TokenOrganisation organisation =
                OneIdUaoService.tokenOrganisation(tokens(" " + ORG_A + " ", ORG_A));

        assertThat(organisation.uaoUpi()).isEqualTo(ORG_A);
        assertThat(organisation.claimsDisagree()).isFalse();
    }

    @Test
    @DisplayName("should name no organisation and report the disagreement when the two tokens name different ones")
    void shouldReportDisagreement_whenTokensNameDifferentOrganisations() {
        OneIdUaoService.TokenOrganisation organisation = OneIdUaoService.tokenOrganisation(tokens(ORG_A, ORG_B));

        assertThat(organisation.uaoUpi()).isNull();
        assertThat(organisation.claimsDisagree()).isTrue();
    }

    @Test
    @DisplayName("should name no organisation when neither token names one or both carry the Not Authorized placeholder")
    void shouldNameNoOrganisation_whenNeitherTokenNamesOne() {
        assertThat(OneIdUaoService.tokenOrganisation(tokens(null, null)))
                .isEqualTo(new OneIdUaoService.TokenOrganisation(null, false));
        assertThat(OneIdUaoService.tokenOrganisation(tokens("Not Authorized", "not authorized")))
                .isEqualTo(new OneIdUaoService.TokenOrganisation(null, false));
        assertThat(OneIdUaoService.tokenOrganisation(tokens("  ", "")))
                .isEqualTo(new OneIdUaoService.TokenOrganisation(null, false));
    }

    @Test
    @DisplayName("should name no organisation when the access token's claim cannot be read, whatever the ID token names")
    void shouldNameNoOrganisation_whenAccessTokenClaimIsUnreadable() {
        OneIdUaoService.TokenOrganisation organisation =
                OneIdUaoService.tokenOrganisation(tokensWithUnreadableAccessTokenClaim(ORG_A));

        // The ID token's organisation is not taken for the access token's.
        assertThat(organisation).isEqualTo(new OneIdUaoService.TokenOrganisation(null, false));
    }

    @Test
    @DisplayName("should deny a request that named an organisation when the access token's claim cannot be read")
    void shouldDeny_whenRequestNamedAnOrganisationAndAccessTokenClaimIsUnreadable() {
        OneIdUaoService.ResolutionResult result = uaoService.resolveInitialUao(
                pickerProfile(), tokensWithUnreadableAccessTokenClaim(ORG_A), PROVIDER, CONFIRMS);

        assertThat(result.status()).isEqualTo(OneIdUaoService.ResolutionStatus.DENIED);
        assertThat(result.reasonCode()).isEqualTo(OneIdUaoService.REASON_TOKEN_NAMES_NO_ORGANISATION);
        assertThat(result.selectedUao()).isNull();
    }

    @Test
    @DisplayName("should treat the placeholder in one token as absent and take the other token's organisation")
    void shouldTakeOtherTokenOrganisation_whenOneTokenCarriesThePlaceholder() {
        assertThat(OneIdUaoService.tokenOrganisation(tokens("Not Authorized", ORG_B)).uaoUpi()).isEqualTo(ORG_B);
        assertThat(OneIdUaoService.tokenOrganisation(tokens(ORG_A, "Not Authorized")).uaoUpi()).isEqualTo(ORG_A);
    }

    // ---- the gateway on, the request named the organisation: the token confirms it ----

    @Test
    @DisplayName("should resolve to the token's organisation without a picker when the request named it and the user has two")
    void shouldResolveToTokenOrganisation_whenGatewayOnAndUserHasTwoOrganisations() {
        OneIdUaoService.ResolutionResult result =
                uaoService.resolveInitialUao(pickerProfile(), tokens(null, ORG_B), PROVIDER, CONFIRMS);

        assertThat(result.status()).isEqualTo(OneIdUaoService.ResolutionStatus.RESOLVED);
        assertThat(result.selectedUao().uaoUpi()).isEqualTo(ORG_B);
        assertThat(result.selectedUao().friendlyName()).isEqualTo("Clinic B");
        assertThat(result.availableOptions()).extracting(OneIdUaoService.UaoOption::uaoUpi)
                .containsExactly(ORG_A, ORG_B);
    }

    @Test
    @DisplayName("should deny, never adopt, a token organisation the user is not authorised for locally when the gateway is on")
    void shouldDeny_whenGatewayOnAndTokenOrganisationIsNotAuthorisedLocally() {
        OneIdUaoService.ResolutionResult result =
                uaoService.resolveInitialUao(pickerProfile(), tokens(null, ORG_OTHER), PROVIDER, CONFIRMS);

        assertThat(result.status()).isEqualTo(OneIdUaoService.ResolutionStatus.DENIED);
        assertThat(result.reasonCode()).isEqualTo("UAO_NOT_AUTHORIZED");
        assertThat(result.selectedUao()).isNull();
    }

    @Test
    @DisplayName("should deny with a reason of its own when the two tokens name different organisations and the gateway is on")
    void shouldDeny_whenGatewayOnAndTokensDisagree() {
        OneIdUaoService.ResolutionResult result =
                uaoService.resolveInitialUao(pickerProfile(), tokens(ORG_A, ORG_B), PROVIDER, CONFIRMS);

        assertThat(result.status()).isEqualTo(OneIdUaoService.ResolutionStatus.DENIED);
        assertThat(result.reasonCode())
                .isEqualTo(OneIdUaoService.REASON_TOKEN_CLAIMS_DISAGREE)
                .isEqualTo("UAO_TOKEN_CLAIMS_DISAGREE");
        assertThat(result.availableOptions()).isEmpty();
    }

    @Test
    @DisplayName("should deny, and never ask at the picker, when the request named an organisation and neither token names one")
    void shouldDeny_whenRequestNamedAnOrganisationAndTokensNameNone() {
        OneIdUaoService.ResolutionResult result =
                uaoService.resolveInitialUao(pickerProfile(), tokens(null, null), PROVIDER, CONFIRMS);

        assertThat(result.status()).isEqualTo(OneIdUaoService.ResolutionStatus.DENIED);
        assertThat(result.reasonCode())
                .isEqualTo(OneIdUaoService.REASON_TOKEN_NAMES_NO_ORGANISATION)
                .isEqualTo("UAO_SWITCH_MISMATCH");
        assertThat(result.selectedUao()).isNull();
    }

    // ---- the gateway on, the request named no organisation: CARLOS chooses ----

    @Test
    @DisplayName("should ask at the CARLOS picker when the user has two organisations, whatever organisation the tokens name")
    void shouldRequirePicker_whenCarlosChoosesAndUserHasTwoOrganisations() {
        // The case OntarioMD SSO03.03 is about: a token that happens to name one of the two
        // must not make the choice for the user.
        for (OneIdVerifiedTokens tokens : List.of(
                tokens(null, null), tokens(ORG_B, ORG_B), tokens(null, ORG_A), tokens(ORG_A, ORG_B),
                tokens(null, ORG_OTHER))) {
            OneIdUaoService.ResolutionResult result =
                    uaoService.resolveInitialUao(pickerProfile(), tokens, PROVIDER, CARLOS);

            assertThat(result.status()).isEqualTo(OneIdUaoService.ResolutionStatus.PICKER_REQUIRED);
            assertThat(result.selectedUao()).isNull();
            assertThat(result.availableOptions()).extracting(OneIdUaoService.UaoOption::uaoUpi)
                    .containsExactly(ORG_A, ORG_B);
        }
    }

    @Test
    @DisplayName("should take the user's only organisation without asking, whatever the tokens name, when CARLOS chooses")
    void shouldResolveToOnlyOrganisation_whenCarlosChoosesAndUserHasOne() {
        when(uaoDao.findActiveByProviderNo(PROVIDER)).thenReturn(List.of(authority(ORG_A, "Clinic A")));

        OneIdUaoService.ResolutionResult result =
                uaoService.resolveInitialUao(pickerProfile(), tokens(ORG_OTHER, ORG_OTHER), PROVIDER, CARLOS);

        assertThat(result.status()).isEqualTo(OneIdUaoService.ResolutionStatus.RESOLVED);
        assertThat(result.selectedUao().uaoUpi()).isEqualTo(ORG_A);
    }

    @Test
    @DisplayName("should deny when CARLOS chooses and the user has no organisation, even if a token names one")
    void shouldDeny_whenCarlosChoosesAndUserHasNoOrganisation() {
        when(uaoDao.findActiveByProviderNo(PROVIDER)).thenReturn(List.of());

        OneIdUaoService.ResolutionResult result =
                uaoService.resolveInitialUao(pickerProfile(), tokens(ORG_A, ORG_A), PROVIDER, CARLOS);

        assertThat(result.status()).isEqualTo(OneIdUaoService.ResolutionStatus.DENIED);
        assertThat(result.reasonCode()).isEqualTo("NO_ACTIVE_UAO");
    }

    @Test
    @DisplayName("should ask at the CARLOS picker even when the profile registers ONE ID as the selection source")
    void shouldRequirePicker_whenCarlosChoosesAndProfileRegistersTheBroker() {
        OneIdRegistrationProfile broker = pickerProfile();
        broker.setUaoSelectionSource(OneIdUaoSelectionSource.BROKER);

        OneIdUaoService.ResolutionResult result =
                uaoService.resolveInitialUao(broker, tokens(ORG_B, ORG_B), PROVIDER, CARLOS);

        assertThat(result.status()).isEqualTo(OneIdUaoService.ResolutionStatus.PICKER_REQUIRED);
    }

    @Test
    @DisplayName("should ask a federation user at the CARLOS picker over the verified entitlements when CARLOS chooses")
    void shouldRequirePickerOverEntitlements_whenCarlosChoosesForFederationUser() {
        OneIdRegistrationProfile federation = pickerProfile();
        federation.setAuthorityMode(OneIdAuthorityMode.FEDERATION_ENTITLEMENT);
        String two = entitlements(ORG_A, ORG_B);
        String one = entitlements(ORG_B);

        OneIdUaoService.ResolutionResult asked =
                uaoService.resolveInitialUao(federation, tokens(ORG_B, ORG_B, two), PROVIDER, CARLOS);
        OneIdUaoService.ResolutionResult only =
                uaoService.resolveInitialUao(federation, tokens(ORG_OTHER, null, one), PROVIDER, CARLOS);

        assertThat(asked.status()).isEqualTo(OneIdUaoService.ResolutionStatus.PICKER_REQUIRED);
        assertThat(asked.availableOptions()).extracting(OneIdUaoService.UaoOption::uaoUpi)
                .containsExactly(ORG_A, ORG_B);
        assertThat(only.status()).isEqualTo(OneIdUaoService.ResolutionStatus.RESOLVED);
        assertThat(only.selectedUao().uaoUpi()).isEqualTo(ORG_B);
    }

    // ---- before the user leaves for ONE ID ----

    @Test
    @DisplayName("should name the user's only organisation, as CARLOS stores it, when a connect asks for none")
    void shouldNameOnlyOrganisation_whenConnectAsksForNone() {
        when(uaoDao.findActiveByProviderNo(PROVIDER)).thenReturn(List.of(authority(ORG_A, "Clinic A")));

        OneIdUaoService.LaunchOrganisation settled =
                uaoService.settleLaunchOrganisation(pickerProfile(), PROVIDER, "  ");

        assertThat(settled).isEqualTo(new OneIdUaoService.LaunchOrganisation(
                OneIdUaoService.LaunchOrganisationStatus.NAMED, ORG_A));
    }

    @Test
    @DisplayName("should leave the choice until after sign-in when a connect asks for none and the user has two organisations")
    void shouldAskAfterSignIn_whenConnectAsksForNoneAndUserHasTwo() {
        OneIdUaoService.LaunchOrganisation settled =
                uaoService.settleLaunchOrganisation(pickerProfile(), PROVIDER, null);

        assertThat(settled).isEqualTo(new OneIdUaoService.LaunchOrganisation(
                OneIdUaoService.LaunchOrganisationStatus.ASK_AFTER_SIGN_IN, null));
    }

    @Test
    @DisplayName("should refuse before ONE ID is contacted when the user has no organisation in CARLOS")
    void shouldRefuseLaunch_whenUserHasNoOrganisation() {
        when(uaoDao.findActiveByProviderNo(PROVIDER)).thenReturn(List.of());

        assertThat(uaoService.settleLaunchOrganisation(pickerProfile(), PROVIDER, null).status())
                .isEqualTo(OneIdUaoService.LaunchOrganisationStatus.NONE_ASSIGNED);
        when(uaoDao.findActiveByProviderNo(PROVIDER)).thenReturn(null);
        assertThat(uaoService.settleLaunchOrganisation(pickerProfile(), PROVIDER, null).status())
                .isEqualTo(OneIdUaoService.LaunchOrganisationStatus.NONE_ASSIGNED);
        // No signed-in user to look organisations up for.
        assertThat(uaoService.settleLaunchOrganisation(pickerProfile(), null, null).status())
                .isEqualTo(OneIdUaoService.LaunchOrganisationStatus.NONE_ASSIGNED);
    }

    @Test
    @DisplayName("should name an organisation that was asked for in the notation CARLOS stores, whichever notation asked")
    void shouldNameStoredNotation_whenAskedOrganisationIsTheUsers() {
        OneIdUaoService.LaunchOrganisation asStored =
                uaoService.settleLaunchOrganisation(pickerProfile(), PROVIDER, " " + ORG_B + " ");
        OneIdUaoService.LaunchOrganisation bare =
                uaoService.settleLaunchOrganisation(pickerProfile(), PROVIDER, ORG_B_BARE);

        assertThat(asStored).isEqualTo(new OneIdUaoService.LaunchOrganisation(
                OneIdUaoService.LaunchOrganisationStatus.NAMED, ORG_B));
        assertThat(bare).isEqualTo(asStored);
    }

    @Test
    @DisplayName("should refuse before ONE ID is contacted when the organisation asked for is not one of the user's")
    void shouldRefuseLaunch_whenAskedOrganisationIsNotTheUsers() {
        OneIdUaoService.LaunchOrganisation settled =
                uaoService.settleLaunchOrganisation(pickerProfile(), PROVIDER, ORG_OTHER);

        assertThat(settled).isEqualTo(new OneIdUaoService.LaunchOrganisation(
                OneIdUaoService.LaunchOrganisationStatus.NOT_ASSIGNED, null));
    }

    @Test
    @DisplayName("should pass a federation user's asked organisation on for the tokens to confirm, and otherwise ask after sign-in")
    void shouldDeferToTokens_whenFederationUserConnects() {
        OneIdRegistrationProfile federation = pickerProfile();
        federation.setAuthorityMode(OneIdAuthorityMode.FEDERATION_ENTITLEMENT);

        assertThat(uaoService.settleLaunchOrganisation(federation, PROVIDER, " " + ORG_OTHER + " "))
                .isEqualTo(new OneIdUaoService.LaunchOrganisation(
                        OneIdUaoService.LaunchOrganisationStatus.NAMED, ORG_OTHER));
        assertThat(uaoService.settleLaunchOrganisation(federation, PROVIDER, null))
                .isEqualTo(new OneIdUaoService.LaunchOrganisation(
                        OneIdUaoService.LaunchOrganisationStatus.ASK_AFTER_SIGN_IN, null));
        verify(uaoDao, never()).findActiveByProviderNo(any());
    }

    @Test
    @DisplayName("should resolve a federation user to the access token's organisation when the request named it and the ID token names none")
    void shouldResolveFederationUserToAccessTokenOrganisation_whenGatewayOn() {
        OneIdRegistrationProfile federation = pickerProfile();
        federation.setAuthorityMode(OneIdAuthorityMode.FEDERATION_ENTITLEMENT);
        String entitlements = Base64.getEncoder().encodeToString(("{\"UAO\":["
                + "{\"type\":\"Organization\",\"id\":\"" + ORG_A + "\",\"friendName\":\"Clinic A\"},"
                + "{\"type\":\"Organization\",\"id\":\"" + ORG_B + "\",\"friendName\":\"Clinic B\"}]}")
                .getBytes(StandardCharsets.UTF_8));

        OneIdUaoService.ResolutionResult resolved = uaoService.resolveInitialUao(
                federation, tokens(null, ORG_B, entitlements), PROVIDER, CONFIRMS);
        OneIdUaoService.ResolutionResult outside = uaoService.resolveInitialUao(
                federation, tokens(null, ORG_OTHER, entitlements), PROVIDER, CONFIRMS);
        // With the gateway off the access token's organisation is not looked at: two entitlements, a picker.
        OneIdUaoService.ResolutionResult gatewayOff = uaoService.resolveInitialUao(
                federation, tokens(null, ORG_B, entitlements), PROVIDER, REGISTERED);

        assertThat(resolved.status()).isEqualTo(OneIdUaoService.ResolutionStatus.RESOLVED);
        assertThat(resolved.selectedUao().uaoUpi()).isEqualTo(ORG_B);
        assertThat(outside.status()).isEqualTo(OneIdUaoService.ResolutionStatus.DENIED);
        assertThat(outside.reasonCode()).isEqualTo("UAO_OUTSIDE_FEDERATION_ENTITLEMENTS");
        assertThat(gatewayOff.status()).isEqualTo(OneIdUaoService.ResolutionStatus.PICKER_REQUIRED);
    }

    // ---- the gateway off: nothing changes ----

    @Test
    @DisplayName("should still ask at the picker and ignore the tokens' organisation when the gateway is off and CARLOS picks")
    void shouldRequirePicker_whenGatewayOffAndCarlosPicks() {
        OneIdVerifiedTokens named = tokens(ORG_B, ORG_B);

        OneIdUaoService.ResolutionResult fourArgument =
                uaoService.resolveInitialUao(pickerProfile(), named, PROVIDER, REGISTERED);
        OneIdUaoService.ResolutionResult threeArgument =
                uaoService.resolveInitialUao(pickerProfile(), named, PROVIDER);

        assertThat(fourArgument.status()).isEqualTo(OneIdUaoService.ResolutionStatus.PICKER_REQUIRED);
        assertThat(threeArgument).isEqualTo(fourArgument);
        // Even a disagreement between the tokens changes nothing with the gateway off.
        assertThat(uaoService.resolveInitialUao(pickerProfile(), tokens(ORG_A, ORG_B), PROVIDER, REGISTERED).status())
                .isEqualTo(OneIdUaoService.ResolutionStatus.PICKER_REQUIRED);
    }

    @Test
    @DisplayName("should go by the ID token alone, not the access token, when the gateway is off and ONE ID picks")
    void shouldGoByIdTokenAlone_whenGatewayOffAndBrokerPicks() {
        OneIdRegistrationProfile broker = pickerProfile();
        broker.setUaoSelectionSource(OneIdUaoSelectionSource.BROKER);

        OneIdUaoService.ResolutionResult idTokenNamesA =
                uaoService.resolveInitialUao(broker, tokens(ORG_A, ORG_B), PROVIDER, REGISTERED);
        OneIdUaoService.ResolutionResult onlyAccessTokenNamesB =
                uaoService.resolveInitialUao(broker, tokens(null, ORG_B), PROVIDER, REGISTERED);

        assertThat(idTokenNamesA.status()).isEqualTo(OneIdUaoService.ResolutionStatus.RESOLVED);
        assertThat(idTokenNamesA.selectedUao().uaoUpi()).isEqualTo(ORG_A);
        assertThat(onlyAccessTokenNamesB.status()).isEqualTo(OneIdUaoService.ResolutionStatus.PICKER_REQUIRED);
    }

    // ---- binding a picker choice ----

    @Test
    @DisplayName("should refuse to bind a picker choice that is not the organisation the grant's token was issued for")
    void shouldRefuseBinding_whenChoiceIsNotTheTokenOrganisation() {
        OneIdBrowserGrant grant = pendingGrant();
        grant.setTokenUaoUpi(ORG_B);

        assertThatThrownBy(() -> uaoService.bindSelectedUao(
                grant, pickerProfile(), gatewayConfig(), ORG_A, PROVIDER, false, "127.0.0.1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("token was issued for");
        assertThat(grant.getSelectedUaoUpi()).isNull();
        verify(grantDao, never()).merge(any());
    }

    @Test
    @DisplayName("should bind a picker choice that is the token's organisation, and any authorised choice when the token named none")
    void shouldBindChoice_whenItIsTheTokenOrganisationOrTheTokenNamedNone() {
        OneIdBrowserGrant matching = pendingGrant();
        matching.setTokenUaoUpi(ORG_B);
        OneIdBrowserGrant unnamed = pendingGrant();
        unnamed.setId(78L);

        uaoService.bindSelectedUao(matching, pickerProfile(), gatewayConfig(), ORG_B, PROVIDER, false, "127.0.0.1");
        uaoService.bindSelectedUao(unnamed, pickerProfile(), gatewayConfig(), ORG_A, PROVIDER, false, "127.0.0.1");

        assertThat(matching.getSelectedUaoUpi()).isEqualTo(ORG_B);
        assertThat(matching.getSelectedUaoName()).isEqualTo("Clinic B");
        assertThat(unnamed.getSelectedUaoUpi()).isEqualTo(ORG_A);
        assertThat(unnamed.getTokenUaoUpi()).isNull();
        verify(grantDao).merge(matching);
        verify(grantDao).merge(unnamed);
    }

    @Test
    @DisplayName("should neither save nor report a choice when the grant has ended since it was read")
    void shouldRefuseBinding_whenTheGrantEndedMeanwhile() {
        OneIdBrowserGrant readBeforeTheEnd = pendingGrant();
        when(grantDao.transitionStatusConditionally(any(), any(), any(), any())).thenReturn(0);
        OneIdBrowserGrant revoked = pendingGrant();
        revoked.setStatus("REVOKED");

        for (OneIdBrowserGrant grant : List.of(readBeforeTheEnd, revoked)) {
            assertThatThrownBy(() -> uaoService.bindSelectedUao(
                    grant, pickerProfile(), gatewayConfig(), ORG_A, PROVIDER, false, "127.0.0.1"))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(grant.getSelectedUaoUpi()).isNull();
        }
        verify(grantDao, never()).merge(any());
        verifyNoInteractions(auditService);
    }

    // ---- one organisation, two notations ----

    @Test
    @DisplayName("should not call it a disagreement when the two tokens write one organisation with and without the UPI namespace")
    void shouldNotReportDisagreement_whenTokensDifferOnlyInNotation() {
        OneIdUaoService.TokenOrganisation organisation =
                OneIdUaoService.tokenOrganisation(tokens(ORG_B, ORG_B_BARE));

        assertThat(organisation.claimsDisagree()).isFalse();
        // The access token's own notation is the one kept.
        assertThat(organisation.uaoUpi()).isEqualTo(ORG_B_BARE);
        assertThat(OneIdUaoService.tokenOrganisation(tokens(ORG_B_BARE, ORG_B)).uaoUpi()).isEqualTo(ORG_B);
        // Another organisation is still a disagreement, whatever the notation.
        assertThat(OneIdUaoService.tokenOrganisation(tokens(ORG_A, ORG_B_BARE)).claimsDisagree()).isTrue();
    }

    @Test
    @DisplayName("should resolve to the stored organisation when the token writes it without the namespace the administrator entered")
    void shouldResolveToStoredOrganisation_whenTokenIsBareAndRowIsPrefixed() {
        OneIdUaoService.ResolutionResult result =
                uaoService.resolveInitialUao(pickerProfile(), tokens(null, ORG_B_BARE), PROVIDER, CONFIRMS);

        assertThat(result.status()).isEqualTo(OneIdUaoService.ResolutionStatus.RESOLVED);
        // What is selected is the administrator's row, in the notation it was stored in.
        assertThat(result.selectedUao().uaoUpi()).isEqualTo(ORG_B);
        assertThat(result.selectedUao().friendlyName()).isEqualTo("Clinic B");
    }

    @Test
    @DisplayName("should resolve to the stored organisation when the administrator entered the bare UPI and the token writes the namespace")
    void shouldResolveToStoredOrganisation_whenRowIsBareAndTokenIsPrefixed() {
        OneIdUaoAuthority bare = authority(ORG_B_BARE, "Clinic B");
        when(uaoDao.findActiveByProviderNo(PROVIDER)).thenReturn(List.of(authority(ORG_A, "Clinic A"), bare));

        OneIdUaoService.ResolutionResult result =
                uaoService.resolveInitialUao(pickerProfile(), tokens(ORG_B, ORG_B), PROVIDER, CONFIRMS);

        assertThat(result.status()).isEqualTo(OneIdUaoService.ResolutionStatus.RESOLVED);
        assertThat(result.selectedUao().uaoUpi()).isEqualTo(ORG_B_BARE);
    }

    @Test
    @DisplayName("should still deny an organisation the user is not authorised for, in either notation")
    void shouldDeny_whenTokenOrganisationInOtherNotationIsNotAuthorised() {
        OneIdUaoService.ResolutionResult result =
                uaoService.resolveInitialUao(pickerProfile(), tokens(null, "100000000009"), PROVIDER, CONFIRMS);

        assertThat(result.status()).isEqualTo(OneIdUaoService.ResolutionStatus.DENIED);
        assertThat(result.reasonCode()).isEqualTo("UAO_NOT_AUTHORIZED");
    }

    @Test
    @DisplayName("should resolve a federation user when the entitlement and the token write one organisation in different notations")
    void shouldResolveFederationUser_whenEntitlementAndTokenDifferOnlyInNotation() {
        OneIdRegistrationProfile federation = pickerProfile();
        federation.setAuthorityMode(OneIdAuthorityMode.FEDERATION_ENTITLEMENT);
        String entitlements = Base64.getEncoder().encodeToString(("{\"UAO\":["
                + "{\"type\":\"Organization\",\"id\":\"" + ORG_A + "\",\"friendName\":\"Clinic A\"},"
                + "{\"type\":\"Organization\",\"id\":\"" + ORG_B + "\",\"friendName\":\"Clinic B\"}]}")
                .getBytes(StandardCharsets.UTF_8));

        OneIdUaoService.ResolutionResult resolved = uaoService.resolveInitialUao(
                federation, tokens(null, ORG_B_BARE, entitlements), PROVIDER, CONFIRMS);

        assertThat(resolved.status()).isEqualTo(OneIdUaoService.ResolutionStatus.RESOLVED);
        assertThat(resolved.selectedUao().uaoUpi()).isEqualTo(ORG_B);
    }

    @Test
    @DisplayName("should bind a picker choice that is the token's organisation in the other notation, and refuse another organisation")
    void shouldBindChoice_whenItIsTheTokenOrganisationInOtherNotation() {
        OneIdBrowserGrant matching = pendingGrant();
        matching.setTokenUaoUpi(ORG_B_BARE);
        OneIdBrowserGrant other = pendingGrant();
        other.setId(79L);
        other.setTokenUaoUpi("100000000009");

        uaoService.bindSelectedUao(matching, pickerProfile(), gatewayConfig(), ORG_B, PROVIDER, false, "127.0.0.1");

        assertThat(matching.getSelectedUaoUpi()).isEqualTo(ORG_B);
        // The token's own notation is left as it arrived.
        assertThat(matching.getTokenUaoUpi()).isEqualTo(ORG_B_BARE);
        assertThatThrownBy(() -> uaoService.bindSelectedUao(
                other, pickerProfile(), gatewayConfig(), ORG_B, PROVIDER, false, "127.0.0.1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("token was issued for");
        assertThat(other.getSelectedUaoUpi()).isNull();
    }

    // ---- fixtures ----

    private static OneIdRegistrationProfile pickerProfile() {
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        profile.setAuthorityMode(OneIdAuthorityMode.LOCAL_AUTHORIZATION);
        profile.setUaoSelectionSource(OneIdUaoSelectionSource.RP_PICKER);
        return profile;
    }

    private static OneIdProfileConfig gatewayConfig() {
        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setDeploymentIdFromString(DEPLOY_ID);
        config.setGatewayEnabled(true);
        return config;
    }

    private static OneIdBrowserGrant pendingGrant() {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(77L);
        grant.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOY_ID));
        grant.setSecurityNo(202);
        grant.setStatus(OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
        return grant;
    }

    private static OneIdUaoAuthority authority(String upi, String name) {
        OneIdUaoAuthority row = new OneIdUaoAuthority();
        row.setProviderNo(PROVIDER);
        row.setUaoUpiFromString(upi);
        row.setFriendlyName(name);
        row.setActive(true);
        return row;
    }

    private static String entitlements(String... organisations) {
        StringBuilder json = new StringBuilder("{\"UAO\":[");
        for (int i = 0; i < organisations.length; i++) {
            json.append(i == 0 ? "" : ",")
                    .append("{\"type\":\"Organization\",\"id\":\"").append(organisations[i])
                    .append("\",\"friendName\":\"Clinic ").append(i + 1).append("\"}");
        }
        return Base64.getEncoder().encodeToString(json.append("]}").toString().getBytes(StandardCharsets.UTF_8));
    }

    private static OneIdVerifiedTokens tokens(String idTokenUao, String accessTokenUao) {
        return tokens(idTokenUao, accessTokenUao, "Not Authorized");
    }

    /** A pair whose access token carries a {@code uao} claim that is not a non-blank text. */
    private static OneIdVerifiedTokens tokensWithUnreadableAccessTokenClaim(String idTokenUao) {
        return new OneIdVerifiedTokens(
                OneIdExactBytes.toUtf8Bytes("https://login.pst.oneidfederation.ehealthontario.ca/oidc"),
                OneIdExactBytes.toUtf8Bytes("sub-1"),
                "fp-1", null, "oneid", null, List.of(), NOW, NOW,
                NOW.plusSeconds(600), NOW.plusSeconds(600), NOW.plusSeconds(600),
                "jti-1", "Not Authorized", idTokenUao, "id-token", "access-token", null, Set.of("openid"),
                null, OneIdLaunchParameters.EMPTY, true);
    }

    private static OneIdVerifiedTokens tokens(String idTokenUao, String accessTokenUao, String entitlements) {
        return new OneIdVerifiedTokens(
                OneIdExactBytes.toUtf8Bytes("https://login.pst.oneidfederation.ehealthontario.ca/oidc"),
                OneIdExactBytes.toUtf8Bytes("sub-1"),
                "fp-1", null, "oneid", null, List.of(), NOW, NOW,
                NOW.plusSeconds(600), NOW.plusSeconds(600), NOW.plusSeconds(600),
                "jti-1", entitlements, idTokenUao, "id-token", "access-token", null, Set.of("openid"),
                accessTokenUao, OneIdLaunchParameters.EMPTY);
    }
}
