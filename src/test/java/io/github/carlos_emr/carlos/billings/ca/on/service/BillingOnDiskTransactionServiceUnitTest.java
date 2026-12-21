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

import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONDiskName;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONFilename;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit coverage for the DB-only disk-finalization transaction boundary. */
@DisplayName("BillingOnDiskTransactionService")
@Tag("unit")
@Tag("billing")
class BillingOnDiskTransactionServiceUnitTest {

    private final BillingOnDiskTransactionService service = new BillingOnDiskTransactionService();

    @Test
    void shouldFinalizeSingleWriterInOrder_whenDiskIsGenerated() {
        OhipClaimFileService writer = mock(OhipClaimFileService.class);

        service.finalizeGeneratedDisk(writer, 42);

        var ordered = inOrder(writer);
        ordered.verify(writer).finalizeGeneratedDisk();
        ordered.verify(writer).updateDisknameSum(42);
    }

    @Test
    void shouldFinalizeAllWritersInOrder_whenGroupDiskIsGenerated() {
        OhipClaimFileService first = mock(OhipClaimFileService.class);
        OhipClaimFileService second = mock(OhipClaimFileService.class);

        service.finalizeGeneratedDisks(List.of(first, second), 43);

        var firstOrder = inOrder(first);
        firstOrder.verify(first).finalizeGeneratedDisk();
        firstOrder.verify(first).updateDisknameSum(43);
        var secondOrder = inOrder(second);
        secondOrder.verify(second).finalizeGeneratedDisk();
        secondOrder.verify(second).updateDisknameSum(43);
    }

    @Test
    void shouldExposeTransactionalBoundary_onFinalizeMethods() throws Exception {
        assertThat(BillingOnDiskTransactionService.class
                .getMethod("finalizeGeneratedDisk", OhipClaimFileService.class, int.class)
                .getAnnotation(Transactional.class))
                .isNotNull();
        assertThat(BillingOnDiskTransactionService.class
                .getMethod("finalizeGeneratedDisks", List.class, int.class)
                .getAnnotation(Transactional.class))
                .isNotNull();
    }

    @Test
    void shouldRefuseRetirement_whenDiskAllocationIsMissingOrFinalized() {
        EntityManager em = mock(EntityManager.class);
        var txService = new BillingOnDiskTransactionService();
        ReflectionTestUtils.setField(txService, "entityManager", em);

        when(em.find(BillingONDiskName.class, 10, LockModeType.PESSIMISTIC_WRITE)).thenReturn(null);
        assertThatThrownBy(() -> txService.retireUnpublishedDisk(10))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unverified");

        BillingONDiskName finalizedDisk = unpublishedDisk();
        finalizedDisk.setStatus("O");
        when(em.find(BillingONDiskName.class, 11, LockModeType.PESSIMISTIC_WRITE)).thenReturn(finalizedDisk);
        assertThatThrownBy(() -> txService.retireUnpublishedDisk(11))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unverified");

        BillingONDiskName nonEmptyTotal = unpublishedDisk();
        nonEmptyTotal.setTotal("12.50");
        when(em.find(BillingONDiskName.class, 12, LockModeType.PESSIMISTIC_WRITE)).thenReturn(nonEmptyTotal);
        assertThatThrownBy(() -> txService.retireUnpublishedDisk(12))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unverified");
    }

    @Test
    void shouldRefuseRetirement_whenFilenamesAreEmptyOrFinalized() {
        EntityManager em = mock(EntityManager.class);
        var txService = new BillingOnDiskTransactionService();
        ReflectionTestUtils.setField(txService, "entityManager", em);

        BillingONDiskName disk = unpublishedDisk();
        when(em.find(BillingONDiskName.class, 20, LockModeType.PESSIMISTIC_WRITE)).thenReturn(disk);
        stubQueries(em, 20, List.of(), List.of(unpublishedHeader()), List.of());

        assertThatThrownBy(() -> txService.retireUnpublishedDisk(20))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("finalized");

        BillingONFilename finalizedFile = unpublishedFilename();
        finalizedFile.setClaimRecord("3");
        stubQueries(em, 20, List.of(finalizedFile), List.of(unpublishedHeader()), List.of());
        assertThatThrownBy(() -> txService.retireUnpublishedDisk(20))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("finalized");
    }

    @Test
    void shouldRefuseRetirement_whenHeaderMetadataIsFinalized() {
        EntityManager em = mock(EntityManager.class);
        var txService = new BillingOnDiskTransactionService();
        ReflectionTestUtils.setField(txService, "entityManager", em);

        BillingONDiskName disk = unpublishedDisk();
        when(em.find(BillingONDiskName.class, 30, LockModeType.PESSIMISTIC_WRITE)).thenReturn(disk);

        BillingONHeader modifiedAction = unpublishedHeader();
        modifiedAction.setAction("U");
        stubQueries(em, 30, List.of(unpublishedFilename()), List.of(modifiedAction), List.of());
        assertThatThrownBy(() -> txService.retireUnpublishedDisk(30))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("finalized");

        BillingONHeader withCounts = unpublishedHeader();
        withCounts.sethCount("1");
        stubQueries(em, 30, List.of(unpublishedFilename()), List.of(withCounts), List.of());
        assertThatThrownBy(() -> txService.retireUnpublishedDisk(30))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("finalized");

        BillingONHeader withRCount = unpublishedHeader();
        withRCount.setrCount("2");
        stubQueries(em, 30, List.of(unpublishedFilename()), List.of(withRCount), List.of());
        assertThatThrownBy(() -> txService.retireUnpublishedDisk(30))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("finalized");

        BillingONHeader withTCount = unpublishedHeader();
        withTCount.settCount("3");
        stubQueries(em, 30, List.of(unpublishedFilename()), List.of(withTCount), List.of());
        assertThatThrownBy(() -> txService.retireUnpublishedDisk(30))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("finalized");
    }

    @Test
    void shouldRefuseRetirement_whenClinicalClaimIsAttachedToDisk() {
        EntityManager em = mock(EntityManager.class);
        var txService = new BillingOnDiskTransactionService();
        ReflectionTestUtils.setField(txService, "entityManager", em);

        BillingONDiskName disk = unpublishedDisk();
        when(em.find(BillingONDiskName.class, 40, LockModeType.PESSIMISTIC_WRITE)).thenReturn(disk);
        stubQueries(em, 40, List.of(unpublishedFilename()), List.of(unpublishedHeader()), List.of(999));

        assertThatThrownBy(() -> txService.retireUnpublishedDisk(40))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("attached claim");
        verify(em, never()).remove(disk);
    }

    @Test
    void shouldRemoveHeadersFilenamesAndDisk_whenAllocationIsUnpublished() {
        EntityManager em = mock(EntityManager.class);
        var txService = new BillingOnDiskTransactionService();
        ReflectionTestUtils.setField(txService, "entityManager", em);

        BillingONDiskName disk = unpublishedDisk();
        BillingONFilename filename = unpublishedFilename();
        BillingONHeader header = unpublishedHeader();
        when(em.find(BillingONDiskName.class, 50, LockModeType.PESSIMISTIC_WRITE)).thenReturn(disk);
        stubQueries(em, 50, List.of(filename), List.of(header), List.of());

        txService.retireUnpublishedDisk(50);

        var ordered = inOrder(em);
        ordered.verify(em).remove(header);
        ordered.verify(em).remove(filename);
        ordered.verify(em).remove(disk);
    }

    private static BillingONDiskName unpublishedDisk() {
        BillingONDiskName disk = new BillingONDiskName();
        disk.setStatus(BillingOnConstants.BILLINGFILE_STATUS_UNCERT);
        disk.setClaimRecord("");
        disk.setTotal("");
        return disk;
    }

    private static BillingONFilename unpublishedFilename() {
        BillingONFilename file = new BillingONFilename();
        file.setStatus(BillingOnConstants.BILLINGFILE_STATUS_UNCERT);
        file.setClaimRecord("");
        file.setTotal("");
        return file;
    }

    private static BillingONHeader unpublishedHeader() {
        BillingONHeader header = new BillingONHeader();
        header.setAction(BillingOnConstants.BILLINGACTION_CREATE);
        header.sethCount("");
        header.setrCount("");
        header.settCount("");
        return header;
    }

    @SuppressWarnings("unchecked")
    private static void stubQueries(EntityManager em, int diskId, List<BillingONFilename> filenames,
                                    List<BillingONHeader> headers, List<Integer> claimIds) {
        TypedQuery<BillingONFilename> fileQuery = mock(TypedQuery.class);
        when(em.createQuery(anyString(), eq(BillingONFilename.class))).thenReturn(fileQuery);
        when(fileQuery.setParameter("disk", diskId)).thenReturn(fileQuery);
        when(fileQuery.getResultList()).thenReturn(filenames);

        TypedQuery<BillingONHeader> headerQuery = mock(TypedQuery.class);
        when(em.createQuery(anyString(), eq(BillingONHeader.class))).thenReturn(headerQuery);
        when(headerQuery.setParameter("disk", diskId)).thenReturn(headerQuery);
        when(headerQuery.getResultList()).thenReturn(headers);

        TypedQuery<Integer> claimQuery = mock(TypedQuery.class);
        when(em.createQuery(anyString(), eq(Integer.class))).thenReturn(claimQuery);
        when(claimQuery.setParameter("disk", diskId)).thenReturn(claimQuery);
        when(claimQuery.setMaxResults(1)).thenReturn(claimQuery);
        when(claimQuery.getResultList()).thenReturn(claimIds);
    }
}
