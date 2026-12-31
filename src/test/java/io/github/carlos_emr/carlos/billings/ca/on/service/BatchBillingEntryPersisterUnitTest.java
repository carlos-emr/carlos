/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** One entry for a patient and a fee code, however often it is added. */
@Tag("unit")
@Tag("billing")
class BatchBillingEntryPersisterUnitTest {

    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 4, 26, 10, 0, 5);

    private final BatchBillingDAO entries = mock(BatchBillingDAO.class);
    private final BatchBillingEntryPersister persister = new BatchBillingEntryPersister(entries);

    @Test
    void shouldMakeAnEntry_forAPatientWithoutOne() {
        when(entries.findForUpdate(41, "A007A")).thenReturn(List.of());

        persister.save(41, "A007A", "250", "100001", CREATED, "999998");

        ArgumentCaptor<BatchBilling> saved = ArgumentCaptor.forClass(BatchBilling.class);
        verify(entries).saveEntity(saved.capture());
        assertThat(saved.getValue()).satisfies(entry -> {
            assertThat(entry.getId()).isNull();
            assertThat(entry.getDemographicNo()).isEqualTo(41);
            assertThat(entry.getServiceCode()).isEqualTo("A007A");
            assertThat(entry.getDxcode()).isEqualTo("250");
            assertThat(entry.getBillingProviderNo()).isEqualTo("100001");
            assertThat(entry.getCreateDate()).isEqualTo(Timestamp.valueOf(CREATED));
            assertThat(entry.getCreator()).isEqualTo("999998");
        });
    }

    /** What was billed before stays: the date in it is what refuses a second bill for the same day. */
    @Test
    void shouldChangeTheEntry_whichThePatientHasForTheCode() {
        BatchBilling existing = new BatchBilling();
        existing.setId(78);
        existing.setServiceCode("A007A");
        existing.setCreator("111111");
        existing.setBillingAmount("12.34");
        existing.setLastBilledDate(java.sql.Date.valueOf("2026-04-07"));
        when(entries.findForUpdate(41, "A007A")).thenReturn(List.of(existing));

        persister.save(41, "A007A", "401", "100001", CREATED, "999998");

        verify(entries).saveEntity(existing);
        assertThat(existing.getDxcode()).isEqualTo("401");
        assertThat(existing.getBillingProviderNo()).isEqualTo("100001");
        assertThat(existing.getCreator()).isEqualTo("999998");
        assertThat(existing.getCreateDate()).isEqualTo(Timestamp.valueOf(CREATED));
        assertThat(existing.getBillingAmount()).isEqualTo("12.34");
        assertThat(existing.getLastBilledDate()).isEqualTo(java.sql.Date.valueOf("2026-04-07"));
    }
}
