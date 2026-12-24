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
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdErrorCatalog;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which message the ONE ID status page shows for a reason code ({@link OneIdStatus2Action}).
 *
 * <p>The page never echoes what it was sent: a code is turned into a message key from a fixed
 * table, and a support reference is shown only in its exact format. A refusal the user can do
 * nothing about by trying again must not fall through to the generic "try again" message.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID status page message")
class OneIdStatus2ActionUnitTest extends CarlosUnitTestBase {

    private static final String TOKEN_MISMATCH = "oneid.status.uaoTokenMismatch";
    private static final String NOT_AUTHORIZED = "oneid.status.uaoNotAuthorized";

    @Test
    @DisplayName("should say ONE ID did not confirm the organisation when the tokens name another, none or two")
    void shouldNameTokenMismatch_whenTokensDoNotConfirmTheOrganisation() {
        assertThat(OneIdStatus2Action.resolveMessageKey(OneIdUaoService.REASON_TOKEN_CLAIMS_DISAGREE))
                .isEqualTo(TOKEN_MISMATCH);
        assertThat(OneIdStatus2Action.resolveMessageKey(OneIdUaoService.REASON_TOKEN_NAMES_NO_ORGANISATION))
                .isEqualTo(TOKEN_MISMATCH);
        assertThat(OneIdStatus2Action.resolveMessageKey("UAO_SWITCH_MISMATCH")).isEqualTo(TOKEN_MISMATCH);
        assertThat(OneIdStatus2Action.resolveMessageKey("  UAO_TOKEN_CLAIMS_DISAGREE ")).isEqualTo(TOKEN_MISMATCH);
    }

    @Test
    @DisplayName("should say the organisation is not authorised for the account when CARLOS or the entitlements refuse it")
    void shouldNameNotAuthorized_whenOrganisationIsNotTheUsers() {
        for (String code : List.of(
                "UAO_NOT_AUTHORIZED", "FEDERATION_ENTITLEMENT_DENIED", "UAO_OUTSIDE_FEDERATION_ENTITLEMENTS")) {
            assertThat(OneIdStatus2Action.resolveMessageKey(code)).as(code).isEqualTo(NOT_AUTHORIZED);
        }
        assertThat(OneIdStatus2Action.resolveMessageKey("NO_ACTIVE_UAO")).isEqualTo("oneid.status.noActiveUao");
    }

    @Test
    @DisplayName("should say that another person must confirm the link, or that its time is over, instead of try again")
    void shouldSayWhatTheLinkStillNeeds_whenLinkingIsRefused() {
        for (String code : List.of("AMBIENT_SSO_VERIFICATION_REQUIRED", "VERIFIED_CONTACT_REQUIRED")) {
            assertThat(OneIdStatus2Action.resolveMessageKey(code)).as(code)
                    .isEqualTo("oneid.status.linkNeedsOperator");
        }
        assertThat(OneIdStatus2Action.resolveMessageKey("RECENT_LOCAL_REAUTH_REQUIRED"))
                .isEqualTo("oneid.status.linkExpired");
    }

    @Test
    @DisplayName("should ask for a new sign-in after a forced password reset, as native sign-in does")
    void shouldAskForNewSignIn_whenForcedPasswordResetWasSaved() {
        assertThat(OneIdStatus2Action.resolveMessageKey("PASSWORD_UPDATED"))
                .isEqualTo("login.passwordUpdatedLoginAgain");
    }

    @Test
    @DisplayName("should fall back to the generic message for a missing, unknown or hostile code")
    void shouldFallBackToGenericMessage_forUnknownCode() {
        for (String code : new String[] {null, "", "   ", "NOT_A_CODE", "<script>alert(1)</script>",
                "uao_token_claims_disagree"}) {
            assertThat(OneIdStatus2Action.resolveMessageKey(code)).as(String.valueOf(code))
                    .isEqualTo(OneIdErrorCatalog.GENERIC_ERROR_KEY);
        }
    }

    @Test
    @DisplayName("should publish the message key and a well-formed support reference, and drop any other reference")
    void shouldPublishMessageKeyAndReference_forGetRequest() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            OneIdStatus2Action action = new OneIdStatus2Action(OneIdActionScenario.ontario());
            action.setCode("UAO_TOKEN_CLAIMS_DISAGREE");
            action.setRef("ONEID-0123456789ABCDEF");

            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

            assertThat(scenario.request.getAttribute("oneIdStatusMessageKey")).isEqualTo(TOKEN_MISMATCH);
            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isEqualTo("ONEID-0123456789ABCDEF");
            assertThat(scenario.response.getHeader("Cache-Control")).contains("no-store");
        }
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            OneIdStatus2Action action = new OneIdStatus2Action(OneIdActionScenario.ontario());
            action.setCode("UAO_TOKEN_CLAIMS_DISAGREE");
            action.setRef("ONEID-<b>injected</b>");

            action.execute();

            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isNull();
        }
    }

    @Test
    @DisplayName("should refuse a POST with 405 and publish nothing")
    void shouldRefusePost_withMethodNotAllowed() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            OneIdStatus2Action action = new OneIdStatus2Action(OneIdActionScenario.ontario());
            action.setCode("UAO_TOKEN_CLAIMS_DISAGREE");

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("GET, HEAD");
            assertThat(scenario.request.getAttribute("oneIdStatusMessageKey")).isNull();
        }
    }

    @Test
    @DisplayName("should answer as unavailable and publish nothing outside Ontario")
    void shouldAnswerUnavailable_whenDeploymentIsNotOntario() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            OneIdStatus2Action action = new OneIdStatus2Action(OneIdActionScenario.notOntario());
            action.setCode("UAO_TOKEN_CLAIMS_DISAGREE");

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            assertThat(scenario.request.getAttribute("oneIdStatusMessageKey")).isNull();
        }
    }
}
