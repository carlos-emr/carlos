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
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link ProviderScopeResolver} covering unrestricted, site-only, team-only,
 * combined (intersection) and fail-closed scopes (#6867, #6638, #6684).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("fast")
@DisplayName("ProviderScopeResolver Unit Tests")
class ProviderScopeResolverUnitTest {

    private static final Set<String> SITE_PEERS = Set.of("100001", "100002", "100003");
    private static final Set<String> TEAM_PEERS = Set.of("100002", "100003", "100004");

    private static Predicate<String> grants(String... objects) {
        Set<String> granted = Set.of(objects);
        return granted::contains;
    }

    @Test
    void shouldReturnEmptyOptional_whenNoPrivacyObjectGranted() {
        Optional<Set<String>> scope = ProviderScopeResolver.resolveAllowedProviderNos(
                "100001", grants(), () -> true, p -> SITE_PEERS, p -> TEAM_PEERS);

        assertThat(scope).isEmpty();
        assertThat(ProviderScopeResolver.isProviderInScope(scope, "999999")).isTrue();
    }

    @Test
    void shouldRestrictToSitePeers_whenSitePrivacyGrantedInMultisite() {
        Optional<Set<String>> scope = ProviderScopeResolver.resolveAllowedProviderNos(
                "100001", grants("_site_access_privacy"), () -> true, p -> SITE_PEERS, p -> TEAM_PEERS);

        assertThat(scope).contains(SITE_PEERS);
        assertThat(ProviderScopeResolver.isProviderInScope(scope, "100004")).isFalse();
    }

    @Test
    void shouldIgnoreSitePrivacy_whenMultisiteDisabled() {
        Optional<Set<String>> scope = ProviderScopeResolver.resolveAllowedProviderNos(
                "100001", grants("_site_access_privacy"), () -> false, p -> SITE_PEERS, p -> TEAM_PEERS);

        assertThat(scope).isEmpty();
    }

    @Test
    void shouldRestrictToTeamPeers_whenTeamPrivacyGranted() {
        Optional<Set<String>> scope = ProviderScopeResolver.resolveAllowedProviderNos(
                "100001", grants("_team_access_privacy"), () -> false, p -> SITE_PEERS, p -> TEAM_PEERS);

        assertThat(scope).contains(TEAM_PEERS);
    }

    @Test
    void shouldIntersectSiteAndTeamPeers_whenBothPrivacyObjectsGranted() {
        Optional<Set<String>> scope = ProviderScopeResolver.resolveAllowedProviderNos(
                "100001",
                grants("_site_access_privacy", "_team_access_privacy"),
                () -> true,
                p -> SITE_PEERS,
                p -> TEAM_PEERS);

        assertThat(scope).contains(Set.of("100002", "100003"));
        assertThat(ProviderScopeResolver.isProviderInScope(scope, "100001")).isFalse();
        assertThat(ProviderScopeResolver.isProviderInScope(scope, "100004")).isFalse();
        assertThat(ProviderScopeResolver.isProviderInScope(scope, " 100002 ")).isTrue();
    }

    @Test
    void shouldReturnEmptyRestrictedSet_whenActingProviderBlank() {
        Optional<Set<String>> scope = ProviderScopeResolver.resolveAllowedProviderNos(
                " ", grants("_team_access_privacy"), () -> true, p -> SITE_PEERS, p -> TEAM_PEERS);

        assertThat(scope).isPresent();
        assertThat(scope.get()).isEmpty();
    }

    @Test
    void shouldFailClosed_whenPrivilegePredicateMissing() {
        Optional<Set<String>> scope = ProviderScopeResolver.resolveAllowedProviderNos(
                "100001", (Predicate<String>) null, () -> true, p -> SITE_PEERS, p -> TEAM_PEERS);

        assertThat(scope).isPresent();
        assertThat(scope.get()).isEmpty();
    }

    @Test
    void shouldFailClosed_whenLoggedInInfoOrSecurityManagerMissing() {
        Optional<Set<String>> scope = ProviderScopeResolver.resolveAllowedProviderNos(
                null, (io.github.carlos_emr.carlos.commn.dao.ProviderDataDao) null, null);

        assertThat(scope).isPresent();
        assertThat(scope.get()).isEmpty();
    }

    @Test
    void shouldTreatNullOrBlankTargetAsOutOfScope_whenRestricted() {
        Optional<Set<String>> scope = Optional.of(Set.of("100001"));

        assertThat(ProviderScopeResolver.isProviderInScope(scope, null)).isFalse();
        assertThat(ProviderScopeResolver.isProviderInScope(scope, "")).isFalse();
        assertThat(ProviderScopeResolver.isProviderInScope(scope, "100001")).isTrue();
    }

    @Test
    void shouldReturnNoPeers_whenSiteLookupYieldsNothing() {
        Optional<Set<String>> scope = ProviderScopeResolver.resolveAllowedProviderNos(
                "100001", grants("_site_access_privacy"), () -> true, p -> Set.of(), p -> TEAM_PEERS);

        assertThat(scope).isPresent();
        assertThat(scope.get()).isEmpty();
        assertThat(ProviderScopeResolver.isProviderInScope(scope, "100001")).isFalse();
    }
}
