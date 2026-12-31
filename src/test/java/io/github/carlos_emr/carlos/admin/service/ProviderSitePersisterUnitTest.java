/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.ProviderSitePK;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@DisplayName("The sites of a provider")
class ProviderSitePersisterUnitTest {

    private static final String PROVIDER = "200";

    private final ProviderSiteDao stored = mock(ProviderSiteDao.class);
    private final UserAdminTargetValidator targets = mock(UserAdminTargetValidator.class);
    private final LoggedInInfo administrator = mock(LoggedInInfo.class);
    private final ProviderSitePersister sites = new ProviderSitePersister(stored, targets);
    private MockedStatic<IsPropertiesOn> settings;

    @BeforeEach
    void turnTheSitesOn() {
        settings = mockStatic(IsPropertiesOn.class, CALLS_REAL_METHODS);
        settings.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
        when(administrator.getLoggedInProviderNo()).thenReturn("999998");
        when(targets.mayAssignSites(any(), any())).thenReturn(true);
    }

    @AfterEach
    void forgetTheSettings() {
        settings.close();
    }

    private void worksAt(int... numbers) {
        List<ProviderSite> rows = IntStream.of(numbers).mapToObj(number -> {
            ProviderSite row = new ProviderSite();
            row.setId(new ProviderSitePK(PROVIDER, number));
            return row;
        }).toList();
        when(stored.findByProviderNo(PROVIDER)).thenReturn(rows);
    }

    private List<Integer> added(int count) {
        ArgumentCaptor<ProviderSite> rows = ArgumentCaptor.forClass(ProviderSite.class);
        verify(stored, times(count)).persist(rows.capture());
        assertThat(rows.getAllValues()).allMatch(row -> row.getId().getProviderNo().equals(PROVIDER));
        return rows.getAllValues().stream().map(row -> row.getId().getSiteId()).toList();
    }

    @Test
    void shouldWriteOnlyWhatChanges_betweenTheStoredAndTheTickedSites() {
        worksAt(1, 2);

        sites.replace(administrator, PROVIDER, List.of(2, 3, 3, 4));

        assertThat(added(2)).containsExactly(3, 4);
        verify(stored).remove(new ProviderSitePK(PROVIDER, 1));
        verify(stored).findByProviderNo(PROVIDER);
        verifyNoMoreInteractions(stored);
    }

    /** The boxes of the other sites are greyed out, so the browser does not send them. */
    @Test
    void shouldKeepTheOtherSites_forAnAdministratorWhoIsBoundToSites() {
        worksAt(1, 9);
        when(targets.isSiteScoped(administrator)).thenReturn(true);
        when(targets.assignedActiveSiteIds("999998")).thenReturn(Set.of(1, 2));

        assertThat(sites.keptSites(administrator, PROVIDER)).containsExactly(9);
        sites.replace(administrator, PROVIDER, List.of(2));

        assertThat(added(1)).containsExactly(2);
        verify(stored).remove(new ProviderSitePK(PROVIDER, 1));
        verify(stored, times(1)).remove(any(Object.class));
    }

    @Test
    void shouldRefuseASiteOfOthers_beforeAnythingIsWritten() {
        when(targets.mayAssignSites(administrator, List.of(9))).thenReturn(false);

        assertThatThrownBy(() -> sites.replace(administrator, PROVIDER, List.of(9)))
                .isInstanceOf(SecurityException.class).hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);

        verifyNoInteractions(stored);
    }

    @Test
    void shouldStoreNothing_whereTheInstallationHasNoSites() {
        settings.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

        sites.replace(administrator, PROVIDER, List.of(1));

        assertThat(sites.keptSites(administrator, PROVIDER)).isEmpty();
        verifyNoInteractions(stored);
    }
}
