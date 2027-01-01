/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ProviderSearchViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("admin")
@DisplayName("ProviderSearchViewModelAssembler")
class ProviderSearchViewModelAssemblerUnitTest {

    private final ProviderDataDao providerDao = mock(ProviderDataDao.class);
    private final UserAdminTargetValidator targetValidator = mock(UserAdminTargetValidator.class);
    private final ProviderSearchViewModelAssembler assembler =
            new ProviderSearchViewModelAssembler(providerDao, targetValidator);

    @Test
    void shouldFilterHiddenProvidersAndAdvanceOffset_forDelegatedAdmin() {
        ProviderData hidden = provider("101", "FAKE-Hidden", "Ann", "1");
        ProviderData visible = provider("102", "FAKE-Visible", "Bob", "0");
        when(targetValidator.isSuperAdmin(any())).thenReturn(false);
        when(providerDao.findByProviderName("fake", null, 1, 0, "last_name")).thenReturn(List.of(hidden));
        when(providerDao.findByProviderName("fake", null, 1, 1, "last_name")).thenReturn(List.of(visible));
        when(targetValidator.filterAdministrableProviderNos(any(), anyList()))
                .thenAnswer(call -> call.<List<String>>getArgument(1).contains("102") ? Set.of("102") : Set.of());

        ProviderSearchResultsViewModel model = assembler.assemble(
                new LoggedInInfo(), "fake", "search_name", "All", "last_name", "0", "1", null);

        assertThat(model.searchStatus()).isNull();
        assertThat(model.failed()).isFalse();
        assertThat(model.rows()).extracting(
                ProviderSearchResultsViewModel.ProviderRow::providerNo,
                ProviderSearchResultsViewModel.ProviderRow::fullName,
                ProviderSearchResultsViewModel.ProviderRow::status)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("102", "FAKE-Visible, Bob", "0"));
        assertThat(model.nextOffset()).isEqualTo(2);
        assertThat(model.hasNext()).isTrue();
        assertThat(model.hasPrevious()).isFalse();
    }

    @Test
    void shouldFallBackToDefaults_whenPaginationParametersAreInvalid() {
        when(targetValidator.isSuperAdmin(any())).thenReturn(true);
        when(providerDao.findByProviderNo("10", "1", 10_000, 0, "last_name")).thenReturn(null);

        ProviderSearchResultsViewModel model = assembler.assemble(
                new LoggedInInfo(), "10", "search_providerno", "1", null, "bad", "-5", null);

        assertThat(model.offset()).isZero();
        assertThat(model.limit()).isEqualTo(10_000);
        assertThat(model.orderBy()).isEqualTo("last_name");
        assertThat(model.failed()).isTrue();
        assertThat(model.rows()).isEmpty();
    }

    private static ProviderData provider(String id, String lastName, String firstName, String status) {
        ProviderData data = new ProviderData();
        data.set(id);
        data.setLastName(lastName);
        data.setFirstName(firstName);
        data.setStatus(status);
        return data;
    }
}
