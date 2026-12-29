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
package io.github.carlos_emr.carlos.integration.cms.dto;

import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * The CMS client's values: the call scope's time rule, the attempt policies, what a patient or
 * user lacks, and what each record prints.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("cms")
class CmsDtoUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");

    private static CmsCallScope scope(Instant budgetEndsAt, int callsMade) {
        OneIdLaunchContext context = new OneIdLaunchContext(7L, "UAO-FAKE", "FAKE Clinic", OneIdLaunchParameters.EMPTY,
                NOW.plusSeconds(600), NOW.plusSeconds(600));
        return new CmsCallScope(mock(HttpServletRequest.class), context, "client", Duration.ofSeconds(60), "999998",
                "_rx", "r", CmsEndpoint.of("https://cms.example.test", "/cms/hub"), budgetEndsAt, callsMade);
    }

    @Test
    @DisplayName("should always allow the request's first call and later ones only while they fit")
    void shouldAllowCalls_whileBudgetCoversThem() {
        CmsCallScope first = scope(NOW.plusSeconds(30), 0);
        assertThat(first.mayStartCall(NOW, 1)).isTrue();

        CmsCallScope later = scope(NOW.plusSeconds(150), 1);
        assertThat(later.mayStartCall(NOW, 1)).isTrue();
        assertThat(later.mayStartCall(NOW, 2)).isFalse();
        assertThat(later.mayStartCall(NOW.plusSeconds(31), 1)).isFalse();
        assertThat(later.mayStartCall(NOW.plusSeconds(31), 0)).isTrue();

        later.recordCall();
        assertThat(later.callsMade()).isEqualTo(2);
    }

    @Test
    @DisplayName("should refuse a scope without a usable address")
    void shouldRefuseScope_withoutUsableAddress() {
        OneIdLaunchContext context = new OneIdLaunchContext(7L, "UAO", null, OneIdLaunchParameters.EMPTY, NOW, NOW);
        assertThatThrownBy(() -> new CmsCallScope(mock(HttpServletRequest.class), context, null,
                Duration.ofSeconds(60), "1", "_rx", "r",
                CmsEndpoint.unusable(CmsEndpoint.Problem.ADDRESS_MISSING), NOW, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should reserve time for what follows each attempt")
    void shouldReserveCalls_perPolicy() {
        assertThat(CmsAttempts.STANDARD.maxAttempts()).isEqualTo(3);
        assertThat(CmsAttempts.STANDARD.reserveFor(1)).isEqualTo(1);
        assertThat(CmsAttempts.STANDARD.reserveFor(2)).isZero();
        assertThat(CmsAttempts.BEFORE_SEARCH.reserveFor(3)).isEqualTo(1);
        assertThat(CmsAttempts.once(0).maxAttempts()).isEqualTo(1);
        assertThatThrownBy(() -> new CmsAttempts(4, 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CmsAttempts(0, 0, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should name every missing patient item and print none of the values")
    void shouldNameMissingItems_forIncompletePatient() {
        CmsPatientContext empty = new CmsPatientContext("abc", "12345", List.of(" "), " ", null, null);
        assertThat(empty.missingItems()).containsExactly(CmsPatientContext.Item.HEALTH_CARD_NUMBER,
                CmsPatientContext.Item.GIVEN_NAME, CmsPatientContext.Item.FAMILY_NAME,
                CmsPatientContext.Item.GENDER, CmsPatientContext.Item.BIRTH_DATE);

        CmsPatientContext full = new CmsPatientContext("abc", "1234567890", List.of("FAKE-Ann"), "FAKE-Doe",
                "female", LocalDate.of(1970, 1, 2));
        assertThat(full.missingItems()).isEmpty();
        assertThat(full.toString()).doesNotContain("1234567890").doesNotContain("FAKE").doesNotContain("1970");
        assertThatThrownBy(() -> new CmsPatientContext("bad id!", null, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should name what the user lacks and accept only the two viewlet languages")
    void shouldNameMissingItems_forIncompleteUser() {
        CmsUserContext user = new CmsUserContext("999998", " ", null, null, null,
                CmsRealIdentity.without(CmsRealIdentity.Kind.ABSENT), null, "en");
        assertThat(user.missingItems()).containsExactly(CmsUserContext.Item.ORGANIZATION,
                CmsUserContext.Item.PRACTITIONER_GIVEN_NAME, CmsUserContext.Item.PRACTITIONER_FAMILY_NAME);
        assertThatThrownBy(() -> new CmsUserContext("999998", "UAO", null, List.of("A"), "B",
                CmsRealIdentity.without(CmsRealIdentity.Kind.ABSENT), null, "de"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should carry an identifier only for a licence or registry id and never print its number")
    void shouldCarryIdentifier_onlyForLicenceOrRegistryId() {
        CmsRealIdentity licence = new CmsRealIdentity(CmsRealIdentity.Kind.LICENCE, "https://x.test/ns/a", "12345");
        assertThat(licence.hasIdentifier()).isTrue();
        assertThat(licence.typeCode()).isEqualTo("LN");
        assertThat(licence.toString()).doesNotContain("12345");
        assertThat(new CmsRealIdentity(CmsRealIdentity.Kind.REGISTRY_ID, "https://x.test/ns/u", "9").typeCode())
                .isEqualTo("RRI");
        CmsRealIdentity notRegulated = new CmsRealIdentity(CmsRealIdentity.Kind.NOT_REGULATED, "s", "v");
        assertThat(notRegulated.system()).isNull();
        assertThat(notRegulated.typeCode()).isNull();
        assertThatThrownBy(() -> new CmsRealIdentity(CmsRealIdentity.Kind.LICENCE, null, "1"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should build the topic and event paths from the base path")
    void shouldBuildPaths_fromBasePath() {
        CmsEndpoint endpoint = CmsEndpoint.of("https://cms.example.test", "/api/cms");
        assertThat(endpoint.topicPath()).isEqualTo("/api/cms/createHubTopic");
        assertThat(endpoint.eventPath()).isEqualTo("/api/cms");
        CmsEndpoint root = CmsEndpoint.of("https://cms.example.test", "");
        assertThat(root.eventPath()).isEqualTo("/");
        assertThat(root.topicPath()).isEqualTo("/createHubTopic");
        assertThat(CmsEndpoint.unusable(CmsEndpoint.Problem.ORIGIN_NOT_ALLOWED).isUsable()).isFalse();
    }

    @Test
    @DisplayName("should treat acknowledged and not needed alike and count attempts")
    void shouldReportAcknowledgement_forResults() {
        assertThat(CmsEventResult.notNeeded("e", "T").isAcknowledged()).isTrue();
        assertThat(CmsEventResult.notNeeded("e", "T").wasSent()).isFalse();
        CmsEventResult refused = new CmsEventResult("e", CmsEventResult.Outcome.REFUSED, 400, "400", "r",
                List.of("CMS_ERROR_PARSE"), "T", 1, "id", "GW", null);
        assertThat(refused.isAcknowledged()).isFalse();
        assertThat(refused.isAnsweredWithError()).isTrue();
        assertThat(refused.withAttempts(2, "id").attempts()).isEqualTo(2);
        assertThat(CmsEventResult.missingData("e", null, List.of("GENDER")).missingItems()).containsExactly("GENDER");
    }

    @Test
    @DisplayName("should tell CMS's own error body from a success body")
    void shouldTellServiceError_fromSuccessBody() {
        assertThat(new CmsReply(true, true, Boolean.TRUE, "T", "Success", "200", null, null).isServiceError())
                .isFalse();
        assertThat(new CmsReply(true, true, null, null, "Error", "500", null, null).isServiceError()).isTrue();
        assertThat(new CmsReply(true, true, null, null, null, null, "boom", null).isServiceError()).isTrue();
        assertThat(CmsReply.EMPTY.isServiceError()).isFalse();
        assertThat(CmsReply.UNREADABLE.isServiceError()).isFalse();
    }
}
