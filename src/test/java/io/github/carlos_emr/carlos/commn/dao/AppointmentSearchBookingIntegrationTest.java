/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.AppointmentSearch;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Tag("dao")
@Tag("create")
@Tag("read")
class AppointmentSearchBookingIntegrationTest extends CarlosTestBase {
    @Autowired private AppointmentSearchDao searches;

    @Test
    void shouldLockTheSameActiveConfiguration_whenTimestampsTie() {
        String provider = "971391";
        assertThat(searches.lockForBooking(provider)).isNull();
        var date = new java.util.Date();
        var original = new AppointmentSearch();
        original.setProviderNo(provider);
        original.setUpdateDate(date);
        searches.persist(original);
        var updated = new AppointmentSearch();
        updated.setProviderNo(provider);
        updated.setUpdateDate(date);
        searches.persist(updated);
        assertThat(searches.findForProvider(provider).getId()).isEqualTo(updated.getId());
        assertThat(searches.lockForBooking(provider).getId()).isEqualTo(updated.getId());
        updated.setActive(false);
        searches.merge(updated);
        assertThat(searches.lockForBooking(provider).getId()).isEqualTo(original.getId());
    }
}
