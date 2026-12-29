/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * {@link MSPReconcile#updateStat(String, String)}: the status a remittance record gives a BC claim.
 *
 * <p>An uploaded MSP remittance calls it once per claim record: an S01 paid line with SETTLED, an S03
 * refusal with REFUSED (genTA.jsp, GenTaController). The status chain had no REFUSED branch, so a refused
 * claim was saved with an empty status (issue #4933).</p>
 *
 * <p>MSPReconcile builds its own {@code new BillingHistoryDAO()}, which archives through plain JDBC, so
 * that construction is mocked: the test needs no database, and the archive call is asserted.</p>
 */
@Tag("unit")
@Tag("billing")
@DisplayName("MSPReconcile.updateStat")
class MSPReconcileUpdateStatUnitTest extends CarlosUnitTestBase {

    private static final int CLAIM = 55;

    private BillingmasterDAO billingmasterDao;
    private MockedConstruction<BillingHistoryDAO> histories;

    @BeforeEach
    void registerDaos() {
        billingmasterDao = createAndRegisterMock(BillingmasterDAO.class);
        createAndRegisterMock(BillRecipientsDao.class);
        createAndRegisterMock(BillingDao.class);
        histories = mockConstruction(BillingHistoryDAO.class);
    }

    @AfterEach
    void closeHistories() {
        histories.close();
    }

    /** The archive MSPReconcile made for itself. */
    private BillingHistoryDAO history() {
        assertThat(histories.constructed()).hasSize(1);
        return histories.constructed().get(0);
    }

    private Billingmaster submittedClaim() {
        Billingmaster claim = new Billingmaster();
        claim.setBillingstatus(MSPReconcile.SUBMITTED);
        when(billingmasterDao.getBillingmaster(CLAIM)).thenReturn(claim);
        return claim;
    }

    @Test
    @DisplayName("should mark a submitted claim refused (F) when its remittance refuses it")
    void shouldMarkClaimRefused_whenRemittanceRefusesIt() {
        Billingmaster claim = submittedClaim();

        boolean updated = new MSPReconcile().updateStat(MSPReconcile.REFUSED, String.valueOf(CLAIM));

        assertThat(updated).isTrue();
        assertThat(claim.getBillingstatus()).isEqualTo(MSPReconcile.REFUSED);
        verify(billingmasterDao).update(claim);
        verify(history()).createBillingHistoryArchive(String.valueOf(CLAIM));
    }

    @Test
    @DisplayName("should mark a submitted claim settled (S) when its remittance pays it")
    void shouldMarkClaimSettled_whenRemittancePaysIt() {
        Billingmaster claim = submittedClaim();

        boolean updated = new MSPReconcile().updateStat(MSPReconcile.SETTLED, String.valueOf(CLAIM));

        assertThat(updated).isTrue();
        assertThat(claim.getBillingstatus()).isEqualTo(MSPReconcile.SETTLED);
        verify(billingmasterDao).update(claim);
        verify(history()).createBillingHistoryArchive(String.valueOf(CLAIM));
    }

    @Test
    @DisplayName("should leave a settled claim unchanged when a later record refuses it")
    void shouldLeaveSettledClaimUnchanged_whenRefusedLater() {
        Billingmaster claim = submittedClaim();
        claim.setBillingstatus(MSPReconcile.SETTLED);

        boolean updated = new MSPReconcile().updateStat(MSPReconcile.REFUSED, String.valueOf(CLAIM));

        assertThat(updated).isFalse();
        assertThat(claim.getBillingstatus()).isEqualTo(MSPReconcile.SETTLED);
        verify(billingmasterDao, never()).update(claim);
        verify(history(), never()).createBillingHistoryArchive(anyString());
    }

    @Test
    void shouldReportBrokenInvoiceAndContinue_whenSettlingBgClaims() {
        histories.close();
        histories = mockConstruction(BillingHistoryDAO.class, (archive, context) ->
                doThrow(new BillingHistoryDAO.MissingBillingLineException()).when(archive)
                        .createBillingHistoryArchive("55", 2.0, MSPReconcile.PAYTYPE_IA));
        var remittances = createAndRegisterMock(TeleplanS00Dao.class);
        var batch = java.util.List.of(bgClaim(53), bgClaim(54), bgClaim(55), bgClaim(56));
        when(billingmasterDao.getBillingmaster(53)).thenReturn(null);
        billingmasterDao.getBillingmaster(54).setBillingstatus(MSPReconcile.SETTLED);
        when(remittances.findBgs()).thenReturn(batch);
        var reconcile = spy(new MSPReconcile());
        doReturn(2.0).when(reconcile).getAmountOwing(anyString(), anyString(), anyString());
        doNothing().when(reconcile).settleIfBalanced(anyString());

        assertThat(reconcile.settleBGBillsWithReport()).containsExactly(53, 55);
        verify(reconcile, never()).settleIfBalanced("53");
        verify(reconcile, never()).settleIfBalanced("54");
        verify(reconcile, never()).settleIfBalanced("55");
        verify(history()).createBillingHistoryArchive("56", 2.0, MSPReconcile.PAYTYPE_IA);
        verify(reconcile).settleIfBalanced("56");
    }

    @Test
    void shouldWarnOnlyWithTheCount_whenLegacySettlementCannotFindBillingLines() {
        var remittances = createAndRegisterMock(TeleplanS00Dao.class);
        var first = new TeleplanS00();
        first.setOfficeNo("73519");
        var second = new TeleplanS00();
        second.setOfficeNo("84526");
        when(remittances.findBgs()).thenReturn(java.util.List.of(first, second));

        try (LogCapture capture = LogCapture.forLogger(MSPReconcile.class)) {
            new MSPReconcile().settleBGBills();

            assertThat(capture.messages()).contains("Skipped 2 BG adjustments with missing billing records");
            assertThat(capture.messages()).allSatisfy(message -> assertThat(message).doesNotContain("73519", "84526"));
        }
        verifyNoInteractions(history());
    }

    @Test
    void shouldIgnoreZeroOfficeNumbers_withoutAttemptingALegacySettlement() {
        var remittances = createAndRegisterMock(TeleplanS00Dao.class);
        var corrupt = bgClaim(0);
        when(remittances.findBgs()).thenReturn(java.util.List.of(corrupt));

        try (LogCapture capture = LogCapture.forLogger(MSPReconcile.class)) {
            new MSPReconcile().settleBGBills();

            assertThat(capture.messages()).noneMatch(message -> message.contains("BG adjustments"));
        }
        verifyNoInteractions(history());
    }

    private TeleplanS00 bgClaim(int number) {
        TeleplanS00 claim = new TeleplanS00();
        claim.setOfficeNo(String.valueOf(number));
        claim.setBillAmount("1000");
        Billingmaster line = new Billingmaster();
        line.setBillingstatus("E");
        when(billingmasterDao.getBillingmaster(number)).thenReturn(line);
        return claim;
    }
}
