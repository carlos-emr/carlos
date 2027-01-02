/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.PMmodule.utility;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.carlos_emr.carlos.PMmodule.dao.DefaultRoleAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.model.DefaultRoleAccess;
import io.github.carlos_emr.carlos.commn.dao.CaisiAccessTypeDao;
import io.github.carlos_emr.carlos.commn.model.CaisiAccessType;
import io.github.carlos_emr.carlos.daos.security.SecroleDao;
import io.github.carlos_emr.carlos.model.security.Secrole;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Tag("unit")
class RoleCacheReloadUnitTest {
    private final SecroleDao roles = mock(SecroleDao.class);
    private final CaisiAccessTypeDao types = mock(CaisiAccessTypeDao.class);
    private final DefaultRoleAccessDAO defaults = mock(DefaultRoleAccessDAO.class);
    private RoleCache cache;

    @BeforeEach
    void bindIsolatedDaos() {
        cache = new RoleCache(roles, defaults, types);
    }

    @Test
    void shouldRemainExplicitlyUnavailable_whenTheFirstDatabaseLoadIsBlocked() {
        var blocked = new IllegalStateException("synthetic maintenance barrier");
        when(types.findAll()).thenThrow(blocked);
        assertThatThrownBy(cache::reload).isSameAs(blocked);
        assertThatThrownBy(() -> cache.getRole(1L)).hasMessage("ROLE_CACHE_NOT_INITIALIZED");
        assertThatThrownBy(() -> cache.hasAccess("first", 1L))
                .hasMessage("ROLE_CACHE_NOT_INITIALIZED");
        verifyNoInteractions(roles, defaults);
    }

    @Test
    void shouldPreserveTheWholePriorPolicy_whenALaterReloadFails() {
        Secrole first = policy(1, "first", 11);
        cache.reload();
        policy(2, "second", 22);
        var failure = new IllegalStateException("synthetic final query failure");
        when(defaults.findAll()).thenThrow(failure);
        assertThatThrownBy(cache::reload).isSameAs(failure);
        assertThat(cache.getRole(1L)).isSameAs(first);
        assertThat(cache.getRole(2L)).isNull();
        assertThat(cache.hasAccess("first", 1L)).isTrue();
        assertThat(cache.hasAccess("second", 2L)).isFalse();
    }

    @Test
    void shouldPublishOnlyCompletePolicies_whenReloadAndReadsOverlap() throws Exception {
        Secrole first = policy(1, "first", 11);
        cache.reload();
        Secrole second = policy(2, "second", 22);
        var association = new DefaultRoleAccess();
        association.setRoleId(2);
        association.setAccessTypeId(22);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(defaults.findAll())
                .thenAnswer(
                        call -> {
                            entered.countDown();
                            if (!release.await(5, TimeUnit.SECONDS))
                                throw new AssertionError("reload release timed out");
                            return List.of(association);
                        });
        try (var worker = Executors.newSingleThreadExecutor()) {
            var reloaded = worker.submit(cache::reload);
            try {
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(cache.getRole(1L)).isSameAs(first);
                assertThat(cache.getRole(2L)).isNull();
                assertThat(cache.hasAccess("first", 1L)).isTrue();
                assertThat(cache.hasAccess("second", 2L)).isFalse();
            } finally {
                release.countDown();
            }
            reloaded.get(5, TimeUnit.SECONDS);
        }
        assertThat(cache.getRole(1L)).isNull();
        assertThat(cache.getRole(2L)).isSameAs(second);
        assertThat(cache.hasAccess("first", 1L)).isFalse();
        assertThat(cache.hasAccess("second", 2L)).isTrue();
    }

    @Test
    void shouldPreservePriorPolicy_whenAReloadFailsWithAnError() {
        Secrole first = policy(1, "first", 11);
        cache.reload();
        var failure = new AssertionError("synthetic load failure");
        when(defaults.findAll()).thenThrow(failure);
        assertThatThrownBy(cache::reload).isSameAs(failure);
        assertThat(cache.getRole(1L)).isSameAs(first);
        assertThat(cache.hasAccess("first", 1L)).isTrue();
    }

    @Test
    void shouldRetainPermissionPolicy_whenAnInitializedRoleIsUpdated() {
        policy(1, "first", 11);
        cache.reload();
        var replacement = new Secrole("replacement", "synthetic role");
        replacement.setId(1L);
        cache.setRole(1L, replacement);
        assertThat(cache.getRole(1L)).isSameAs(replacement);
        assertThat(cache.hasAccess("first", 1L)).isTrue();
    }

    @Test
    void shouldRepresentAnActuallyEmptyPolicy_whenAllQueriesSucceed() {
        when(types.findAll()).thenReturn(List.of());
        when(roles.getRoles()).thenReturn(List.of());
        when(defaults.findAll()).thenReturn(List.of());
        cache.reload();
        assertThat(cache.getRole(1L)).isNull();
        assertThat(cache.hasAccess("absent", 1L)).isFalse();
    }

    @Test
    void shouldUseInjectedContextDaos_whenANewCacheIsConstructedForTheNextContext() {
        policy(1, "first", 11);
        cache.reload();
        when(defaults.findAll()).thenThrow(new AssertionError("prior context must not be retained"));
        SecroleDao nextRoles = mock(SecroleDao.class);
        CaisiAccessTypeDao nextTypes = mock(CaisiAccessTypeDao.class);
        DefaultRoleAccessDAO nextDefaults = mock(DefaultRoleAccessDAO.class);
        when(nextRoles.getRoles()).thenReturn(List.of());
        when(nextTypes.findAll()).thenReturn(List.of());
        when(nextDefaults.findAll()).thenReturn(List.of());
        RoleCache nextCache = new RoleCache(nextRoles, nextDefaults, nextTypes);
        nextCache.reload();
        assertThat(nextCache.getRole(1L)).isNull();
        verify(defaults, times(1)).findAll();
        verify(nextRoles).getRoles();
        verify(nextTypes).findAll();
        verify(nextDefaults).findAll();
    }

    private Secrole policy(long role, String name, int type) {
        var accessType = new CaisiAccessType();
        accessType.setId(type);
        accessType.setName(name);
        var selected = new Secrole(name, "synthetic role");
        selected.setId(role);
        var access = new DefaultRoleAccess();
        access.setRoleId(role);
        access.setAccessTypeId(type);
        when(types.findAll()).thenReturn(List.of(accessType));
        when(roles.getRoles()).thenReturn(List.of(selected));
        when(defaults.findAll()).thenReturn(List.of(access));
        return selected;
    }
}
