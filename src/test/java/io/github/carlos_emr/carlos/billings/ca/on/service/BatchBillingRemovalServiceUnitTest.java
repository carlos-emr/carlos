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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.billings.ca.on.dto.BatchBillingRow;
import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A selected entry that is no longer in the list stops the removal and is named by its place, so the page can say what
 * happened. That the entries before it stay in the list is the work of the transaction, which no plain object has.
 *
 * @since 2026-04-30
 */
@DisplayName("BatchBillingRemovalService")
@Tag("unit")
@Tag("billing")
class BatchBillingRemovalServiceUnitTest {

    private BatchBillingDAO dao;
    private BatchBillingRemovalService service;

    @BeforeEach
    void setUp() {
        dao = mock(BatchBillingDAO.class);
        service = new BatchBillingRemovalService(dao);
    }

    private static BatchBillingRow row(int demographicNo, String serviceCode) {
        return new BatchBillingRow(serviceCode, "250", demographicNo, "999998");
    }

    private static BatchBilling entry(int id) {
        BatchBilling bb = new BatchBilling();
        bb.setId(id);
        return bb;
    }

    @Test
    void shouldRemoveEachMatchedRow_withMatchedRows() {
        when(dao.find(1, "A007")).thenReturn(List.of(entry(11)));
        when(dao.find(2, "A008")).thenReturn(List.of(entry(22)));

        service.removeAll(List.of(
                row(1, "A007"),
                row(2, "A008")));

        verify(dao).remove(eq(11));
        verify(dao).remove(eq(22));
        verify(dao, times(2)).remove(any(Integer.class));
    }

    @Test
    void shouldThrowTyped_whenLookupReturnsEmpty() {
        when(dao.find(1, "A007")).thenReturn(List.of(entry(11)));
        when(dao.find(2, "MISSING")).thenReturn(List.of());

        assertThatThrownBy(() -> service.removeAll(List.of(row(1, "A007"), row(2, "MISSING"))))
                .isInstanceOf(BatchBillingRemovalService.RemovalRowMissingException.class)
                .hasMessage("Nothing removed: row 2 of 2 is no longer in the batch billing list")
                .as("the message goes into the log, so it names neither the patient nor the code")
                .satisfies(missing -> assertThat(missing.getMessage()).doesNotContain("MISSING"));

        // The transaction, which does not exist here, takes this one back.
        verify(dao).remove(eq(11));
    }

    @Test
    void shouldThrowTyped_whenLookupReturnsNull() {
        when(dao.find(7, "X")).thenReturn(null);

        assertThatThrownBy(() -> service.removeAll(List.of(
                row(7, "X"))))
                .isInstanceOf(BatchBillingRemovalService.RemovalRowMissingException.class);

        verify(dao, never()).remove(any(Integer.class));
    }

    @Test
    void shouldHandleEmptyInput_asNoOp() {
        service.removeAll(List.of());
        verify(dao, never()).find(any(Integer.class), any(String.class));
        verify(dao, never()).remove(any(Integer.class));
    }
}
