/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.web;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DxRegistryReportViewModelAssembler}, including DEF-052 coding system
 * filtering and {@code _team_schedule_only} group suppression.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("dxresearch")
@DisplayName("DxRegistryReportViewModelAssembler")
class DxRegistryReportViewModelAssemblerUnitTest {

    @Test
    void shouldRetainOnlySearchableCodingSystems_forAutocompleteDropdown() {
        List<String> filtered = DxRegistryReportViewModelAssembler.filterSearchableSystems(
                new String[]{"icd9", "ichppccode", "SnomedCore", " ICD10 ", "msp", ""});

        assertThat(filtered).containsExactly("icd9", "ICD10", "msp");
    }

    @Test
    void shouldSuppressGroups_whenCallerHasTeamScheduleOnlyPrivilege() {
        ProviderDao providerDao = mock(ProviderDao.class);
        MyGroupDao groupDao = mock(MyGroupDao.class);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        Provider provider = new Provider("101");
        provider.setFirstName("FAKE-Dana");
        provider.setLastName("FAKE-Doc");

        when(security.hasPrivilege(user, "_team_schedule_only", SecurityInfoManager.READ, null)).thenReturn(true);
        when(providerDao.getActiveProviders()).thenReturn(List.of(provider));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("provider_no", "101");
        DxRegistryReportViewModel model = new DxRegistryReportViewModelAssembler(providerDao, groupDao, security)
                .assemble(user, request);

        verifyNoInteractions(groupDao);
        assertThat(model.allProvidersSelected()).isFalse();
        assertThat(model.providerOptions()).singleElement().satisfies(choice -> {
            assertThat(choice.optionValue()).isEqualTo("101");
            assertThat(choice.selected()).isTrue();
        });
    }

    @Test
    void shouldIncludeGroupsAndSelectAll_whenNoProviderSelected() {
        ProviderDao providerDao = mock(ProviderDao.class);
        MyGroupDao groupDao = mock(MyGroupDao.class);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        MyGroup group = new MyGroup();
        group.setId(new MyGroupPrimaryKey("TEAM1", "101"));

        when(security.hasPrivilege(user, "_team_schedule_only", SecurityInfoManager.READ, null)).thenReturn(false);
        when(groupDao.searchmygroupno()).thenReturn(List.of(group));
        when(providerDao.getActiveProviders()).thenReturn(List.of());

        DxRegistryReportViewModel model = new DxRegistryReportViewModelAssembler(providerDao, groupDao, security)
                .assemble(user, new MockHttpServletRequest());

        assertThat(model.allProvidersSelected()).isTrue();
        assertThat(model.providerOptions()).singleElement().satisfies(choice -> {
            assertThat(choice.optionValue()).isEqualTo("_grp_TEAM1");
            assertThat(choice.selected()).isFalse();
        });
    }
}
