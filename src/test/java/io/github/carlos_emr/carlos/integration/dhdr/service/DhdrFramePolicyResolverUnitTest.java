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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The origins the DHDR page may frame: the server's viewlet allowlist, sorted, and the active ONE
 * ID profile's authorisation origin only when the server's own ONE ID allowlist also holds it.
 * The trust roots are real and built from synthetic origins; the profile loader is a mock.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DHDR frame policy origins")
class DhdrFramePolicyResolverUnitTest {

    private static final String AUTH_ORIGIN = "https://auth.fake.example";
    private static final String AUTHORIZE_URL = AUTH_ORIGIN + "/oidc/authorize?client_id=fake-client";
    private static final String VIEWLET_A = "https://viewlet-a.fake.example";
    private static final String VIEWLET_B = "https://viewlet-b.fake.example";

    private final OneIdProfileRuntimeLoader profileLoader = mock(OneIdProfileRuntimeLoader.class);

    /** Origins in the order given, so the test can tell sorting from insertion order. */
    private static Set<String> inOrder(String... origins) {
        return new LinkedHashSet<>(List.of(origins));
    }

    private static OneIdDeploymentTrustRoots trustRoots(Set<String> oidcOrigins, Set<String> viewletOrigins) {
        return new OneIdDeploymentTrustRoots("fake-deployment", oidcOrigins, Set.of(), viewletOrigins,
                null, null, null, null, false);
    }

    private DhdrFramePolicyResolver resolver(Set<String> oidcOrigins, Set<String> viewletOrigins) {
        return new DhdrFramePolicyResolver(trustRoots(oidcOrigins, viewletOrigins), profileLoader);
    }

    private void authorizeUrl(String url) {
        OneIdRegistrationProfile profile = new OneIdRegistrationProfile();
        profile.setAuthorizeUrl(url);
        when(profileLoader.loadActiveProfile()).thenReturn(
                Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(new OneIdProfileConfig(), profile)));
    }

    @Nested
    @DisplayName("the viewlet allowlist")
    class ViewletOrigins {

        @Test
        @DisplayName("should list the viewlet origins sorted when no ONE ID profile is active")
        void shouldListViewletOriginsSorted_withoutProfile() {
            when(profileLoader.loadActiveProfile()).thenReturn(Optional.empty());

            List<String> origins = resolver(Set.of(AUTH_ORIGIN), inOrder(VIEWLET_B, VIEWLET_A)).frameOrigins();

            assertThat(origins).containsExactly(VIEWLET_A, VIEWLET_B);
        }

        @Test
        @DisplayName("should list nothing when no origin is allowed")
        void shouldReturnEmptyList_whenNothingAllowed() {
            assertThat(resolver(Set.of(AUTH_ORIGIN), Set.of()).frameOrigins()).isEmpty();
        }

        @Test
        @DisplayName("should hand callers a list they cannot change")
        void shouldReturnUnmodifiableList_forCallers() {
            List<String> origins = resolver(Set.of(AUTH_ORIGIN), inOrder(VIEWLET_A)).frameOrigins();

            assertThatThrownBy(() -> origins.add("https://added.fake.example"))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Nested
    @DisplayName("the ONE ID authorisation origin")
    class AuthorisationOrigin {

        @Test
        @DisplayName("should add the authorisation origin, without its path, when the ONE ID allowlist holds it")
        void shouldAddAuthorisationOrigin_whenTrustRootsAllowIt() {
            authorizeUrl(AUTHORIZE_URL);

            List<String> origins = resolver(Set.of(AUTH_ORIGIN), inOrder(VIEWLET_B, VIEWLET_A)).frameOrigins();

            assertThat(origins).containsExactly(AUTH_ORIGIN, VIEWLET_A, VIEWLET_B);
        }

        @Test
        @DisplayName("should add the authorisation origin in its canonical form")
        void shouldCanonicaliseAuthorisationOrigin_beforeAdding() {
            authorizeUrl("https://AUTH.Fake.Example:443/oidc/authorize");

            List<String> origins = resolver(Set.of(AUTH_ORIGIN), inOrder(VIEWLET_A)).frameOrigins();

            assertThat(origins).containsExactly(AUTH_ORIGIN, VIEWLET_A);
        }

        @Test
        @DisplayName("should leave the authorisation origin out when the ONE ID allowlist does not hold it")
        void shouldLeaveOutAuthorisationOrigin_whenNotInOidcAllowlist() {
            authorizeUrl(AUTHORIZE_URL);

            List<String> origins = resolver(Set.of("https://other-auth.fake.example"), inOrder(VIEWLET_A))
                    .frameOrigins();

            assertThat(origins).containsExactly(VIEWLET_A);
        }

        @Test
        @DisplayName("should leave an authorisation address that is not HTTPS out")
        void shouldLeaveOutAuthorisationOrigin_whenNotHttps() {
            authorizeUrl("http://auth.fake.example/oidc/authorize");

            List<String> origins = resolver(Set.of(AUTH_ORIGIN), inOrder(VIEWLET_A)).frameOrigins();

            assertThat(origins).containsExactly(VIEWLET_A);
        }

        @Test
        @DisplayName("should leave the authorisation origin out when the profile has no authorisation address")
        void shouldLeaveOutAuthorisationOrigin_whenProfileHasNone() {
            authorizeUrl(null);

            List<String> origins = resolver(Set.of(AUTH_ORIGIN), inOrder(VIEWLET_A)).frameOrigins();

            assertThat(origins).containsExactly(VIEWLET_A);
        }

        @Test
        @DisplayName("should list an origin once when it is both a viewlet and the authorisation origin")
        void shouldListOriginOnce_whenAlsoViewletOrigin() {
            authorizeUrl(AUTHORIZE_URL);

            List<String> origins = resolver(Set.of(AUTH_ORIGIN), inOrder(VIEWLET_A, AUTH_ORIGIN)).frameOrigins();

            assertThat(origins).containsExactly(AUTH_ORIGIN, VIEWLET_A);
        }

        @Test
        @DisplayName("should list the authorisation origin alone when no viewlet origin is listed")
        void shouldListAuthorisationOriginAlone_withoutViewletOrigins() {
            authorizeUrl(AUTHORIZE_URL);

            assertThat(resolver(Set.of(AUTH_ORIGIN), Set.of()).frameOrigins()).containsExactly(AUTH_ORIGIN);
        }

        @Test
        @DisplayName("should keep just the viewlet origins and log only the kind of failure when the profile cannot be read")
        void shouldListViewletOriginsOnly_whenProfileLoaderThrows() {
            when(profileLoader.loadActiveProfile()).thenThrow(new IllegalStateException("FAKE unreadable profile"));

            try (LogCapture capture = LogCapture.forLogger(DhdrFramePolicyResolver.class)) {
                List<String> origins = resolver(Set.of(AUTH_ORIGIN), inOrder(VIEWLET_B, VIEWLET_A)).frameOrigins();

                assertThat(origins).containsExactly(VIEWLET_A, VIEWLET_B);
                assertThat(capture.events()).singleElement()
                        .extracting(event -> event.getLevel()).isEqualTo(Level.WARN);
                assertThat(capture.messages()).singleElement().asString()
                        .contains(IllegalStateException.class.getName())
                        .doesNotContain("FAKE unreadable profile");
            }
        }
    }
}
