/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.provider.web.ScheduleGroupListViewModel.MemberRow;
import io.github.carlos_emr.carlos.provider.web.ScheduleNewGroupViewModel.ProviderRow;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ScheduleGroupViewModelAssembler}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("provider")
@Tag("security")
@DisplayName("Schedule group view model assembler")
class ScheduleGroupViewModelAssemblerUnitTest {

    private final MyGroupDao myGroupDao = mock(MyGroupDao.class);
    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final UserAdminTargetValidator scope = mock(UserAdminTargetValidator.class);
    private final ScheduleGroupViewModelAssembler assembler =
            new ScheduleGroupViewModelAssembler(myGroupDao, providerDao, scope);

    @Test
    void shouldSortAndAlternateHighlighting_byGroupNumber() {
        MyGroup groupB = member("grpB", "102", "FAKE-Beta", "Two");
        MyGroup groupA1 = member("grpA", "101", "FAKE-Alpha", "One");
        MyGroup groupA2 = member("grpA", "103", "FAKE-Gamma", "Three");
        when(myGroupDao.findAll()).thenReturn(List.of(groupB, groupA1, groupA2));

        ScheduleGroupListViewModel model = assembler.assembleList();

        assertThat(model.members()).containsExactly(
                new MemberRow("grpA", "101", "grpA101", "FAKE-Alpha, One", true),
                new MemberRow("grpA", "103", "grpA103", "FAKE-Gamma, Three", true),
                new MemberRow("grpB", "102", "grpB102", "FAKE-Beta, Two", false));
    }

    @Test
    void shouldReturnEmptyMembers_whenNoGroupsExist() {
        when(myGroupDao.findAll()).thenReturn(List.of());

        assertThat(assembler.assembleList().members()).isEmpty();
    }

    @Test
    void shouldFilterProvidersToSharedActiveSites_whenAdministratorIsSiteScoped() {
        LoggedInInfo user = new LoggedInInfo();
        Provider sameSite = provider("200", "FAKE-Same", "Doc");
        Provider otherSite = provider("300", "FAKE-Other", "Doc");
        when(providerDao.getActiveProviders()).thenReturn(List.of(sameSite, otherSite));
        when(scope.isSiteScoped(user)).thenReturn(true);
        when(scope.sharesActiveSiteWith(user, "200")).thenReturn(true);
        when(scope.sharesActiveSiteWith(user, "300")).thenReturn(false);

        ScheduleNewGroupViewModel model = assembler.assembleNewGroup(user);

        assertThat(model.providers()).containsExactly(new ProviderRow("200", "FAKE-Same", "Doc"));
        verify(scope).sharesActiveSiteWith(user, "300");
    }

    @Test
    void shouldIncludeAllActiveProvidersWithNullSafeNames_whenNotSiteScoped() {
        LoggedInInfo user = new LoggedInInfo();
        Provider p1 = provider("200", null, "First");
        when(providerDao.getActiveProviders()).thenReturn(List.of(p1));
        when(scope.isSiteScoped(user)).thenReturn(false);

        ScheduleNewGroupViewModel model = assembler.assembleNewGroup(user);

        assertThat(model.providers()).containsExactly(new ProviderRow("200", "", "First"));
    }

    private static MyGroup member(String groupNo, String providerNo, String lastName, String firstName) {
        MyGroupPrimaryKey key = new MyGroupPrimaryKey(groupNo, providerNo);
        return new MyGroup(key, lastName, firstName);
    }

    private static Provider provider(String providerNo, String lastName, String firstName) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setLastName(lastName);
        provider.setFirstName(firstName);
        return provider;
    }
}
