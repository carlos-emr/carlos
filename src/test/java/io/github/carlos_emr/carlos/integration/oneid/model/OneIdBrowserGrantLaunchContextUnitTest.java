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
package io.github.carlos_emr.carlos.integration.oneid.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The launch context of a grant never outlives the access token it describes.
 *
 * @since 2026-12-08
 */
@Tag("unit")
class OneIdBrowserGrantLaunchContextUnitTest {

    @Test
    @DisplayName("should clear the launch context when the access token is cleared")
    void shouldClearLaunchContext_whenAccessTokenCleared() {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setEncryptedAccessToken("{ONEID1}sealed-token");
        grant.setEncryptedLaunchContext("{ONEID1}sealed-context");

        grant.setEncryptedAccessToken(null);

        assertThat(grant.getEncryptedAccessToken()).isNull();
        assertThat(grant.getEncryptedLaunchContext()).isNull();
    }

    @Test
    @DisplayName("should clear the launch context when another access token takes the token's place")
    void shouldClearLaunchContext_whenAccessTokenReplaced() {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setEncryptedAccessToken("{ONEID1}sealed-token");
        grant.setEncryptedLaunchContext("{ONEID1}sealed-context");

        grant.setEncryptedAccessToken("{ONEID1}another-token");

        assertThat(grant.getEncryptedAccessToken()).isEqualTo("{ONEID1}another-token");
        assertThat(grant.getEncryptedLaunchContext()).isNull();
    }

    @Test
    @DisplayName("should keep the launch context when the same access token is set again")
    void shouldKeepLaunchContext_whenSameAccessTokenSetAgain() {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setEncryptedAccessToken("{ONEID1}sealed-token");
        grant.setEncryptedLaunchContext("{ONEID1}sealed-context");

        grant.setEncryptedAccessToken("{ONEID1}sealed-token");

        assertThat(grant.getEncryptedLaunchContext()).isEqualTo("{ONEID1}sealed-context");
    }

    @Test
    @DisplayName("should refuse a launch context for a grant that holds no access token")
    void shouldRefuseLaunchContext_whenNoAccessToken() {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();

        assertThatThrownBy(() -> grant.setEncryptedLaunchContext("{ONEID1}sealed-context"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(grant.getEncryptedLaunchContext()).isNull();
    }

    @Test
    @DisplayName("should accept clearing the launch context of a grant that holds no access token")
    void shouldAcceptClearingLaunchContext_whenNoAccessToken() {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();

        grant.setEncryptedLaunchContext(null);

        assertThat(grant.getEncryptedLaunchContext()).isNull();
    }

    @Test
    @DisplayName("should let the launch context be cleared while the access token stays")
    void shouldClearLaunchContextAlone_whenAccessTokenStays() {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setEncryptedAccessToken("{ONEID1}sealed-token");
        grant.setEncryptedLaunchContext("{ONEID1}sealed-context");

        grant.setEncryptedLaunchContext(null);

        assertThat(grant.getEncryptedAccessToken()).isEqualTo("{ONEID1}sealed-token");
        assertThat(grant.getEncryptedLaunchContext()).isNull();
    }
}
