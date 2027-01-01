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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;

/**
 * Unit tests for {@link CurrentCodeListViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("dxresearch")
class CurrentCodeListViewModelAssemblerUnitTest {

    @Test
    void shouldSortDescriptionsCaseInsensitively_acrossCodingSystems() {
        DxresearchDAO dxresearchDao = mock(DxresearchDAO.class);
        when(dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem(anyString(), eq("42")))
                .thenReturn(List.of());
        when(dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem("icd9", "42"))
                .thenReturn(List.of(
                        new Object[] {"2026-01-01", "2026-01-01", "zeta condition", "999", 1, "A", "101"},
                        new Object[] {"2026-01-01", "2026-01-01", "Alpha condition", "250", 2, "A", "101"}));
        when(dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem("ichppccode", "42"))
                .thenReturn(List.<Object[]>of(
                        new Object[] {"2026-01-01", "2026-01-01", "beta condition", "K86", 3, "A", "101"}));

        CurrentCodeListViewModelAssembler assembler = new CurrentCodeListViewModelAssembler(dxresearchDao);
        CurrentCodeListViewModel result = assembler.assemble("42", null);

        assertThat(result.descriptions()).containsExactly("Alpha condition", "beta condition", "zeta condition");
    }

    @Test
    void shouldAbbreviateDescriptions_whenMaxLengthIsProvided() {
        DxresearchDAO dxresearchDao = mock(DxresearchDAO.class);
        when(dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem(anyString(), eq("42")))
                .thenReturn(List.of());
        when(dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem("icd9", "42"))
                .thenReturn(List.<Object[]>of(
                        new Object[] {"2026-01-01", "2026-01-01", "FAKE VERY LONG DESCRIPTION", "250", 1, "A", "101"}));

        CurrentCodeListViewModelAssembler assembler = new CurrentCodeListViewModelAssembler(dxresearchDao);
        CurrentCodeListViewModel result = assembler.assemble("42", "10");

        assertThat(result.descriptions()).containsExactly("FAKE VE...");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"abc", "-1"})
    void shouldNotAbbreviateDescriptions_whenMaxLengthIsAbsentOrInvalid(String maxlen) {
        DxresearchDAO dxresearchDao = mock(DxresearchDAO.class);
        when(dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem(anyString(), eq("42")))
                .thenReturn(List.of());
        when(dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem("icd9", "42"))
                .thenReturn(List.<Object[]>of(
                        new Object[] {"2026-01-01", "2026-01-01", "FAKE LONG DESCRIPTION", "250", 1, "A", "101"}));

        CurrentCodeListViewModelAssembler assembler = new CurrentCodeListViewModelAssembler(dxresearchDao);
        CurrentCodeListViewModel result = assembler.assemble("42", maxlen);

        assertThat(result.descriptions()).containsExactly("FAKE LONG DESCRIPTION");
    }
}
