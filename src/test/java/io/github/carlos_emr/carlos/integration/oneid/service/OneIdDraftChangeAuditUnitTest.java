/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfileValidator;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdSchemaReadinessVerifier;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService.ConfigActionOutcome;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService.StrictAuditWriter;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.ProfileSecrets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * What the audit log keeps when an administrator saves the ONE ID configuration draft.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("oneid")
@Tag("security")
@DisplayName("ONE ID settings: a saved draft leaves the old and the new value of every changed field")
class OneIdDraftChangeAuditUnitTest {

    private static final String DEPLOYMENT = "FAKE-clinic";

    private final OneIdProfileConfigDao configDao = mock(OneIdProfileConfigDao.class);
    private final List<String> entries = new ArrayList<>();
    private final OneIdProfileConfig stored = new OneIdProfileConfig();
    private final OneIdDeploymentTrustRoots trustRoots = new OneIdDeploymentTrustRoots(
            DEPLOYMENT, Set.of(), Set.of(), Path.of("/FAKE-keys"), null, null, "https://emr.example.test/carlos", true);
    private final OneIdProfileRuntimeLoader loader = new OneIdProfileRuntimeLoader(
            configDao, trustRoots, mock(OneIdFeatureAvailability.class),
            new OneIdEnvelopeCipher(new OneIdKeyring(1, Map.of(1, new byte[32]))), null);

    @Test
    void shouldRecordOldAndNewValue_ofEachChangedField() {
        OneIdRegistrationProfile before = draft();
        before.setClientId("FAKE-client-1");
        store(before, new ProfileSecrets("FAKE-old-passphrase", null, null, null, null, null, "FAKE-kept"));

        OneIdRegistrationProfile after = draft();
        after.setClientId("FAKE-client-2");
        after.setTokenUrl("https://token.example.test/");
        after.setMaxIdleSeconds(600);
        after.setPermittedAcrValues(List.of("FAKE-acr"));
        save(after, new ProfileSecrets("FAKE-new-passphrase", "FAKE-first", null, null, null, null,
                OneIdProfileConfigService.MASKED_SECRET_SENTINEL));

        assertThat(entries).containsExactlyInAnyOrder(
                "999998 ONEID_CONFIG_DRAFT_CHANGED oneid_profile_config 192.0.2.7 clientId: FAKE-client-1 -> FAKE-client-2",
                "999998 ONEID_CONFIG_DRAFT_CHANGED oneid_profile_config 192.0.2.7 tokenUrl: "
                        + before.getTokenUrl() + " -> https://token.example.test/",
                "999998 ONEID_CONFIG_DRAFT_CHANGED oneid_profile_config 192.0.2.7 maxIdleSeconds: 900 -> 600",
                "999998 ONEID_CONFIG_DRAFT_CHANGED oneid_profile_config 192.0.2.7 permittedAcrValues: [] -> [\"FAKE-acr\"]",
                "999998 ONEID_CONFIG_DRAFT_CHANGED oneid_profile_config 192.0.2.7 signingKeystorePassword:"
                        + " replaced, the values are not recorded",
                "999998 ONEID_CONFIG_DRAFT_CHANGED oneid_profile_config 192.0.2.7 signingKeyPassword:"
                        + " entered, the value is not recorded");
    }

    @Test
    void shouldRecordWhatDiffersFromTheDefaults_onFirstSave() {
        when(configDao.findByDeploymentIdForUpdate(any())).thenReturn(Optional.empty());
        OneIdRegistrationProfile first = draft();
        first.setClientId("FAKE-client-1");

        assertThat(service(this::record).saveDraft(0L, first, ProfileSecrets.EMPTY, 1, "999998", "192.0.2.7").success())
                .isTrue();

        assertThat(entries).singleElement().asString().endsWith(" clientId: null -> FAKE-client-1");
    }

    @Test
    void shouldFailTheSave_whenTheChangeCannotBeRecorded() {
        store(draft(), ProfileSecrets.EMPTY);
        OneIdRegistrationProfile after = draft();
        after.setClientId("FAKE-client-2");
        OneIdProfileConfigService service = service((provider, action, content, id, ip, data) -> {
            throw new IllegalStateException("FAKE no audit");
        });

        assertThatThrownBy(() -> service.saveDraft(1L, after, ProfileSecrets.EMPTY, 1, "999998", "192.0.2.7"))
                .hasMessage("FAKE no audit");
    }

    private void save(OneIdRegistrationProfile profile, ProfileSecrets secrets) {
        ConfigActionOutcome outcome =
                service(this::record).saveDraft(1L, profile, secrets, 1, "999998", "192.0.2.7");
        assertThat(outcome.success()).isTrue();
    }

    private void record(String provider, String action, String content, String field, String ip, String data) {
        entries.add(String.join(" ", provider, action, content, ip, field + ":", data));
    }

    private OneIdProfileConfigService service(StrictAuditWriter audit) {
        return new OneIdProfileConfigService(
                configDao, mock(OneIdBrowserGrantDao.class), mock(OneIdTokenCleanupQueueDao.class),
                mock(OneIdAccountLinkDao.class), loader, new OneIdRegistrationProfileValidator(),
                mock(OneIdSchemaReadinessVerifier.class), mock(OneIdKeystoreAccess.class),
                mock(OneIdSecurityAuditService.class), audit, Clock.systemUTC());
    }

    private void store(OneIdRegistrationProfile profile, ProfileSecrets secrets) {
        stored.setDeploymentIdFromString(DEPLOYMENT);
        stored.setProfileStatus(OneIdProfileStatus.DRAFT.name());
        stored.setConfigVersion(1L);
        stored.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(profile));
        stored.setEncryptedSecretsJson(loader.encryptSecrets(DEPLOYMENT, secrets));
        when(configDao.findByDeploymentIdForUpdate(any())).thenReturn(Optional.of(stored));
    }

    private static OneIdRegistrationProfile draft() {
        return OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
    }
}
