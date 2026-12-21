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
package io.github.carlos_emr.carlos.billings.ca.service;

import java.math.BigDecimal;
import java.util.List;

import io.github.carlos_emr.carlos.billing.CA.dao.GstControlDao;
import io.github.carlos_emr.carlos.billing.CA.model.GstControl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pins the typed BigDecimal API extracted in commit {@code e38d36813b} —
 * the prior {@code Properties}-bag surface forced every caller to
 * string-fumble a numeric setting; the new accessors are typed so a
 * regression that re-introduces the Properties bag fails this suite.
 */
@DisplayName("GstSettingsService")
@Tag("unit")
@Tag("billing")
class GstSettingsServiceUnitTest {

    private GstControlDao dao;
    private GstSettingsService service;

    @BeforeEach
    void setUp() {
        dao = mock(GstControlDao.class);
        service = new GstSettingsService(dao);
    }

    @Test
    void shouldReturnPercent_fromFirstRowWhenTableHasOneRow() {
        GstControl row = new GstControl();
        row.setGstPercent(new BigDecimal("5.00"));
        when(dao.findAll()).thenReturn(List.of(row));

        assertThat(service.getCurrentPercent()).isEqualByComparingTo("5.00");
    }

    @Test
    void shouldReturnNull_whenTableIsEmpty() {
        when(dao.findAll()).thenReturn(List.of());

        assertThat(service.getCurrentPercent()).isNull();
    }

    @Test
    void shouldReturnPercent_fromFirstRowWhenTableHasMultipleRows() {
        // The single-row table is the operational shape, but if the table
        // somehow holds multiple rows the read side returns the first.
        GstControl first = new GstControl();
        first.setGstPercent(new BigDecimal("5.00"));
        GstControl second = new GstControl();
        second.setGstPercent(new BigDecimal("13.00"));
        when(dao.findAll()).thenReturn(List.of(first, second));

        assertThat(service.getCurrentPercent()).isEqualByComparingTo("5.00");
    }

    @Test
    void shouldUpdateAllRows_whenSettingPercent() {
        GstControl row1 = new GstControl();
        row1.setGstPercent(new BigDecimal("5.00"));
        GstControl row2 = new GstControl();
        row2.setGstPercent(new BigDecimal("13.00"));
        when(dao.findAll()).thenReturn(List.of(row1, row2));

        service.setCurrentPercent(new BigDecimal("13"));

        assertThat(row1.getGstPercent()).isEqualByComparingTo("13");
        assertThat(row2.getGstPercent()).isEqualByComparingTo("13");
        verify(dao, times(2)).merge(any(GstControl.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"7.5", "-1", "101"})
    void shouldThrow_whenPercentIsNotWholeNumberFromZeroToHundred(String value) {
        GstControl row = new GstControl();
        row.setGstPercent(new BigDecimal("5.00"));
        when(dao.findAll()).thenReturn(List.of(row));

        assertThatThrownBy(() -> service.setCurrentPercent(new BigDecimal(value)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("GST percent must be a whole number from 0 to 100");

        verify(dao, never()).merge(any(GstControl.class));
    }

    @Test
    void shouldThrow_whenPercentIsNull() {
        assertThatThrownBy(() -> service.setCurrentPercent(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("GST percent must be a whole number from 0 to 100");

        verify(dao, never()).merge(any(GstControl.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "100", "7.00"})
    void shouldStorePercent_whenWholeNumberAtBoundaryOrWithZeroFraction(String value) {
        GstControl row = new GstControl();
        row.setGstPercent(new BigDecimal("5.00"));
        when(dao.findAll()).thenReturn(List.of(row));

        service.setCurrentPercent(new BigDecimal(value));

        assertThat(row.getGstPercent()).isEqualByComparingTo(value);
        verify(dao).merge(row);
    }

    @Test
    void shouldNotMerge_whenTableIsEmpty() {
        when(dao.findAll()).thenReturn(List.of());

        service.setCurrentPercent(new BigDecimal("5.00"));

        verify(dao, never()).merge(any(GstControl.class));
    }

    @Test
    void shouldDeclareTransactionalBoundary_forMultiRowWrites() {
        assertThat(GstSettingsService.class.getAnnotation(Transactional.class)).isNotNull();
    }
}
