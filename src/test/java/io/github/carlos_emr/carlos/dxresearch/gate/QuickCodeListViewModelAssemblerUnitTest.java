/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;

/**
 * Unit tests for {@link QuickCodeListViewModelAssembler}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
class QuickCodeListViewModelAssemblerUnitTest {

    @Test
    void shouldSortListsAndDescriptionsCaseInsensitivelyAndExcludePatientDx() {
        QuickListDao quickListDao = mock(QuickListDao.class);
        DxresearchDAO dxresearchDao = mock(DxresearchDAO.class);
        when(quickListDao.findDistinct()).thenReturn(List.of("zebra", "Empty", "Alpha"));
        when(quickListDao.findResearchCodeAndCodingSystemDescriptionByCodingSystem(anyString(), anyString()))
                .thenReturn(List.of());
        when(quickListDao.findResearchCodeAndCodingSystemDescriptionByCodingSystem(eq("icd9"), eq("Alpha")))
                .thenReturn(List.of(
                        new Object[] {"250", "beta condition"},
                        new Object[] {"401", "Alpha condition"},
                        new Object[] {"999", "Existing Dx"}));
        when(quickListDao.findResearchCodeAndCodingSystemDescriptionByCodingSystem(eq("icd9"), eq("zebra")))
                .thenReturn(List.<Object[]>of(new Object[] {"999", "Existing Dx"}));
        when(dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem(anyString(), eq("42")))
                .thenReturn(List.of());
        when(dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem("icd9", "42"))
                .thenReturn(List.<Object[]>of(new Object[] {"2026-01-01", "2026-01-01", "Existing Dx", "999", 1, "A", "101"}));

        QuickCodeListViewModelAssembler assembler = new QuickCodeListViewModelAssembler(quickListDao, dxresearchDao);
        QuickCodeListViewModel result = assembler.assemble("42");

        assertThat(result.quickLists()).hasSize(2);
        QuickCodeListViewModel.QuickList first = result.quickLists().get(0);
        assertThat(first.name()).isEqualTo("Alpha");
        assertThat(first.allInPatientDx()).isFalse();
        assertThat(first.items()).containsExactly(
                new QuickCodeListViewModel.CodeItem("icd9", "401", "Alpha condition"),
                new QuickCodeListViewModel.CodeItem("icd9", "250", "beta condition"));

        QuickCodeListViewModel.QuickList second = result.quickLists().get(1);
        assertThat(second.name()).isEqualTo("zebra");
        assertThat(second.allInPatientDx()).isTrue();
        assertThat(second.items()).isEmpty();
    }

    @Test
    void shouldReturnEmpty_whenNoQuickListsExist() {
        QuickListDao quickListDao = mock(QuickListDao.class);
        DxresearchDAO dxresearchDao = mock(DxresearchDAO.class);
        when(quickListDao.findDistinct()).thenReturn(List.of());

        QuickCodeListViewModelAssembler assembler = new QuickCodeListViewModelAssembler(quickListDao, dxresearchDao);

        assertThat(assembler.assemble("42").quickLists()).isEmpty();
    }
}
