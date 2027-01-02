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
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.LogTeleplanTxDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanSubmissionLinkDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanSequenceDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Regression tests for the legacy billing-ID CSV embedded in submission diagnostics. */
@Tag("unit")
@Tag("billing")
class TeleplanSubmissionUnitTest {
    @Test
    void shouldKeepTheLegacyEmptySubmission_whenConstructedWithoutAFile() {
        var submission = new TeleplanSubmission();

        assertThat(submission.getMspFile()).isNull();
        assertThat(submission.getHtmlFile()).isNull();
        assertThat(submission.getNumClaims()).isZero();
    }

    @Test
    void shouldPreserveCsvRendering_withNullElementsAndLiteralNull() {
        ArrayList<String> ids = new ArrayList<>(Arrays.asList("one", null, "null", ""));
        TeleplanSubmission submission = submission(ids, ids);
        assertThat(submission.toString())
                .contains("billing to be marked\none,null,null,\nbillingmasterone,null,null,\n");
    }

    @Test
    void shouldRenderEmptyCsv_withNullOrEmptyLists() {
        assertThat(submission(null, null).toString())
                .contains("billing to be marked\n\nbillingmaster\n");
        assertThat(submission(new ArrayList<>(), new ArrayList<>()).toString())
                .contains("billing to be marked\n\nbillingmaster\n");
    }

    @Test
    void shouldRejectNonStringElements_withLegacyRawBillingmasterList() {
        for (Object value : List.of(123, new StringBuilder("text"))) {
            ArrayList<Object> rawIds = new ArrayList<>(List.of(value));
            assertThatThrownBy(() -> submission(null, rawIds).toString())
                    .isInstanceOf(ClassCastException.class);
        }
    }

    @Test
    void shouldPropagateAWriteFailure_whenTheOutputCannotBeFlushed(@TempDir java.nio.file.Path home) {
        var batch = submission(new ArrayList<>(), new ArrayList<>());
        var output = home.resolve("HL0001").toFile();
        try (var streams = mockConstruction(FileOutputStream.class, (stream, context) ->
                doThrow(new IOException("synthetic write failure")).when(stream)
                        .write(any(byte[].class), anyInt(), anyInt()))) {
            assertThatThrownBy(() -> batch.writeFile(output))
                    .isInstanceOf(IOException.class).hasMessage("synthetic write failure");
            assertThat(streams.constructed()).hasSize(1);
        }
    }

    @Test
    void shouldRecordEachFilesOwnPractitioners_whenCommittingTheBatch() {
        TeleplanSubmission.BatchDaos daos = new TeleplanSubmission.BatchDaos(
                org.mockito.Mockito.mock(BillActivityDao.class),
                org.mockito.Mockito.mock(BillingmasterDAO.class),
                org.mockito.Mockito.mock(LogTeleplanTxDao.class),
                org.mockito.Mockito.mock(TeleplanSubmissionLinkDao.class),
                org.mockito.Mockito.mock(PropertyDao.class));
        var claimLines = new java.util.LinkedHashSet<>(List.of("22222"));
        var reportSections = new java.util.LinkedHashSet<>(List.of("11111", "22222"));
        var submission = new TeleplanSubmission("msp", "html", 3, new ArrayList<>(), new ArrayList<>(),
                BigDecimal.TEN, new ArrayList<>(), 1, claimLines, reportSections);

        try (MockedConstruction<BillActivityDAO> activity = mockConstruction(BillActivityDAO.class);
             MockedConstruction<TeleplanLogDAO> logs = mockConstruction(TeleplanLogDAO.class);
             MockedConstruction<TeleplanSubmissionLinkDAO> links = mockConstruction(TeleplanSubmissionLinkDAO.class);
             MockedConstruction<TeleplanSequenceDAO> sequence = mockConstruction(TeleplanSequenceDAO.class)) {
            var batch = submission.prepareBatch("HL0001", "L", "1", "100001", daos);
            assertThat(batch.name()).isEqualTo("HL0001");
            assertThat(batch.claim()).isEqualTo("msp");
            assertThat(batch.report()).isEqualTo("html");
            batch.recordBatch().getAsInt();

            verify(activity.constructed().getFirst()).saveBillactivity(eq("L"), eq("1"), eq("HL0001.html"),
                    eq("HL0001"), eq("100001"), eq(java.util.Set.of("22222")), eq(java.util.Set.of("11111", "22222")),
                    eq("html"), eq("msp"), any(java.util.Date.class), anyInt(), anyString());
        }
    }

    private TeleplanSubmission submission(ArrayList<String> ids, ArrayList<?> masterIds) {
        return new TeleplanSubmission("msp", "html", 0, ids, masterIds,
                BigDecimal.ZERO, new ArrayList<>(), 0);
    }

    @Test
    void shouldWriteBothNamedFilesInsideTheOutputDirectory_whenUsingTheDirectoryOverloads(
            @TempDir java.nio.file.Path home) throws Exception {
        var batch = submission(new ArrayList<>(), new ArrayList<>());
        batch.writeFile("HL0001", home.toFile());
        batch.writeHtml("HL0001.html", home.toFile());
        assertThat(home.resolve("HL0001")).hasContent("msp");
        assertThat(home.resolve("HL0001.html")).hasContent("html");
    }

    @Test
    void shouldDeferMarkingBills_untilThePublisherAcceptsTheBatch() {
        BillingmasterDAO masters = org.mockito.Mockito.mock(BillingmasterDAO.class);
        TeleplanSubmission.BatchDaos daos = new TeleplanSubmission.BatchDaos(
                org.mockito.Mockito.mock(BillActivityDao.class),
                masters,
                org.mockito.Mockito.mock(LogTeleplanTxDao.class),
                org.mockito.Mockito.mock(TeleplanSubmissionLinkDao.class),
                org.mockito.Mockito.mock(PropertyDao.class));
        var batch = submission(new ArrayList<>(List.of("41")), new ArrayList<>(List.of("123")));
        batch.prepareBatch("HL0001", "L", "1", "100001", daos);
        verifyNoInteractions(masters);
    }

    @Test
    void shouldSaveOnlyTheProvidedLogEntries_whenCommittingTheLogSeparately() {
        var entries = new ArrayList<>();
        var batch = new TeleplanSubmission("msp", "html", 3, new ArrayList<>(), new ArrayList<>(),
                BigDecimal.TEN, entries, 1);
        try (var logs = mockConstruction(TeleplanLogDAO.class);
             var sequence = mockConstruction(TeleplanSequenceDAO.class)) {
            batch.commitLog(org.mockito.Mockito.mock(LogTeleplanTxDao.class));
            verify(logs.constructed().getFirst()).save(org.mockito.ArgumentMatchers.same(entries));
            assertThat(sequence.constructed()).isEmpty();
        }
    }
}
