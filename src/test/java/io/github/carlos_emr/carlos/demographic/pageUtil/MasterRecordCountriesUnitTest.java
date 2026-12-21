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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.CountryCodeDao;
import io.github.carlos_emr.carlos.commn.model.CountryCode;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class MasterRecordCountriesUnitTest extends CarlosUnitTestBase {
    private final CountryCodeDao dao = mock(CountryCodeDao.class);
    private final AtomicLong nanos = new AtomicLong();
    private final MasterRecordCountries directory = new MasterRecordCountries(dao, nanos::get);

    @Test
    void immutableReferenceDataIsSharedUntilExpiryOrInvalidation() {
        CountryCode row = new CountryCode();
        row.setCountryId("CA");
        row.setCountryName("Canada");
        when(dao.getAllCountryCodes()).thenReturn(List.of(row));
        var options = directory.options();
        assertThatThrownBy(options::clear).isInstanceOf(UnsupportedOperationException.class);
        row.setCountryName("Refreshed");
        assertThat(directory.options()).isSameAs(options);
        verify(dao).getAllCountryCodes();
        assertThat(MasterRecordCountries.selected(options, "ca").countryName()).isEqualTo("Canada");
        assertThat(MasterRecordCountries.selected(List.of(new MasterRecordCountries.Option(null, "Unassigned")), "CA")).isNull();
        assertThat(MasterRecordCountries.selected(List.of(new MasterRecordCountries.Option("KI", "Kiribati")), "K\u0131")).isNull();
        for (String missing : new String[]{null, "", "-1", "US"}) {
            assertThat(MasterRecordCountries.selected(options, missing)).isNull();
        }
        nanos.addAndGet(Duration.ofMinutes(5).toNanos());
        assertThat(directory.options().getFirst().countryName()).isEqualTo("Refreshed");
        directory.invalidate();
        assertThat(directory.options()).hasSize(1);
        verify(dao, times(3)).getAllCountryCodes();
    }

    @Test
    void failedAttemptIsRetriedAndApplicationsDoNotShareASnapshot() {
        when(dao.getAllCountryCodes()).thenThrow(new IllegalStateException("unavailable")).thenReturn(List.of());
        assertThatThrownBy(directory::options).isInstanceOf(IllegalStateException.class);
        assertThat(directory.options()).isEmpty();
        assertThat(new MasterRecordCountries(dao).options()).isEmpty();
        verify(dao, times(3)).getAllCountryCodes();
    }
}
