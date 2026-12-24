/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.AppointmentSearch;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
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

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    void shouldReadProviderRulesFromStorage_whenBookingLocksConfiguration() {
        var rules = "<rules/>".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var config = new AppointmentSearch();
        config.setProviderNo("971392");
        config.setSearchType("provider");
        config.setSearchName("Booking");
        config.setUuid(java.util.UUID.randomUUID().toString());
        config.setFileContents(rules);
        searches.persist(config);
        entityManager.flush();
        entityManager.clear();

        var stored = searches.lockForBooking(config.getProviderNo());
        assertThat(stored.getId()).isEqualTo(config.getId());
        assertThat(stored.getUuid()).isEqualTo(config.getUuid());
        assertThat(stored.getSearchType()).isEqualTo(config.getSearchType());
        assertThat(stored.getSearchName()).isEqualTo(config.getSearchName());
        assertThat(stored.getFileContents()).isEqualTo(rules);
    }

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
