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

import io.github.carlos_emr.carlos.billings.ca.on.BillingDates;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleApplyResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportRequest;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleSelectedChange;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code FeeScheduleImportService} preview/apply parsing and validation rules. */
@DisplayName("Fee schedule import service")
@Tag("unit")
@Tag("billing")
class FeeScheduleImportServiceUnitTest {

    @Test
    void shouldPreviewNewCode_withTypedChangeAndExactMoneyParsing() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(Collections.emptyList());
        when(billingServiceDao.searchDescBillingCode("A001", "ON")).thenReturn("Minor assessment");

        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(stream(line("A001", "00000010050")),
                new FeeScheduleImportRequest(true, false, false, null, null));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(result.changes()).singleElement().satisfies(change -> {
            assertThat(change.feeCode()).isEqualTo("A001A");
            assertThat(change.oldPrice()).isNull();
            assertThat(change.newPrice()).isEqualByComparingTo("1.01");
            assertThat(change.description()).isEqualTo("Minor assessment");
        });
        assertThat(result.warningMaps()).singleElement().satisfies(warning -> {
            assertThat(warning).containsEntry("feeCode", "A001A");
            assertThat(warning).containsEntry("oldprice", "--");
            assertThat(warning).containsEntry("newprice", new BigDecimal("1.01"));
        });
    }

    @Test
    void shouldPreviewChangedCode_withStoredDecimalHalfUpRounding() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService existing = new BillingService();
        existing.setServiceCode("A001A");
        existing.setRegion("ON");
        existing.setValue("1.005");
        existing.setDescription("Existing description");
        existing.setBillingserviceDate(Date.from(Instant.parse("2026-04-27T00:00:00Z")));
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(existing));

        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(stream(line("A001", "00000020000")),
                new FeeScheduleImportRequest(false, true, false, null, null));

        assertThat(result.changes()).singleElement().satisfies(change -> {
            assertThat(change.oldPrice()).isEqualByComparingTo("1.01");
            assertThat(change.newPrice()).isEqualByComparingTo("2.00");
            assertThat(change.diff()).isEqualByComparingTo("0.99");
            assertThat(change.numCodes()).isEqualTo(1);
        });
    }

    @Test
    void shouldReportMalformedExistingValue_insteadOfPreviewingFictionalDelta() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService existing = new BillingService();
        existing.setServiceCode("A001A");
        existing.setRegion("ON");
        existing.setValue("not-money");
        existing.setDescription("Existing description");
        existing.setBillingserviceDate(Date.from(Instant.parse("2026-04-27T00:00:00Z")));
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(existing));

        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(stream(line("A001", "00000020000")),
                new FeeScheduleImportRequest(false, true, false, null, null));

        assertThat(result.changes()).isEmpty();
        assertThat(result.validationErrors()).singleElement().satisfies(error -> {
            assertThat(error.lineNumber()).isEqualTo(1);
            assertThat(error.field()).isEqualTo("existingValue");
            assertThat(error.message()).contains("A001A");
        });
    }

    @Test
    void shouldPreviewExistingCode_withMissingStoredServiceDate() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService existing = new BillingService();
        existing.setServiceCode("A001A");
        existing.setRegion("ON");
        existing.setValue("1.00");
        existing.setDescription("Existing description");
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(existing));

        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(stream(line("A001", "00000020000")),
                new FeeScheduleImportRequest(false, true, false, null, null));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(result.changes()).singleElement()
                .satisfies(change -> assertThat(change.newPrice()).isEqualByComparingTo("2.00"));
    }

    @Test
    void shouldReportInvalidFeeCode_whenForcePreviewReadsMalformedCode() {
        FeeScheduleImportResult result = newService(mock(BillingServiceDao.class)).preview(
                stream(line("A-01", "00000010050")),
                new FeeScheduleImportRequest(true, true, true, null, null));

        assertThat(result.changes()).isEmpty();
        assertThat(result.validationErrors()).singleElement().satisfies(error -> {
            assertThat(error.lineNumber()).isEqualTo(1);
            assertThat(error.message()).contains("Invalid fee code");
        });
    }

    @Test
    void shouldReportMalformedLines_asValidationErrors() {
        FeeScheduleImportService service = newService(mock(BillingServiceDao.class));

        FeeScheduleImportResult result = service.preview(stream("bad-line\n"),
                new FeeScheduleImportRequest(true, true, false, null, null));

        assertThat(result.changes()).isEmpty();
        assertThat(result.validationErrors()).singleElement().satisfies(error -> {
            assertThat(error.lineNumber()).isEqualTo(1);
            assertThat(error.field()).isEqualTo("line");
        });
    }

    @Test
    void shouldPersistSelectedChanges_withNormalizedDates() throws Exception {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleSelectedChange selectedChange =
                FeeScheduleSelectedChange.fromSubmittedValue("A001A|33.70|20260428|99999999|Minor assessment");
        FeeScheduleApplyResult result = service.applySelected(List.of(selectedChange));

        ArgumentCaptor<BillingService> captor = ArgumentCaptor.forClass(BillingService.class);
        verify(billingServiceDao).persist(captor.capture());

        BillingService persisted = captor.getValue();
        assertThat(persisted.getServiceCode()).isEqualTo("A001A");
        assertThat(persisted.getValue()).isEqualTo("33.70");
        assertThat(persisted.getDescription()).isEqualTo("Minor assessment");
        assertThat(persisted.getRegion()).isEqualTo("ON");
        assertThat(result.changes()).singleElement()
                .satisfies(change -> assertThat(change.toViewMap()).containsEntry("code", "A001A"));

        Method method = FeeScheduleImportService.class.getMethod("applySelected", List.class);
        assertThat(method.getAnnotation(Transactional.class)).isNotNull();
    }

    @Test
    void shouldAvoidDaoAccess_whenAnApplyBatchIsEmpty() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        FeeScheduleImportService service = newService(billingServiceDao);

        assertThat(service.applyAll(List.of())).isEqualTo(new FeeScheduleApplyResult(List.of(), List.of()));
        assertThat(service.applySelected(List.of())).isEqualTo(new FeeScheduleApplyResult(List.of(), List.of()));
        verifyNoInteractions(billingServiceDao);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldAcquireOneWriteLockBeforeAnyFeeRead_whenApplyingNonemptyBatch(boolean force) {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        FeeScheduleImportService service = newService(billingServiceDao);
        List<FeeScheduleSelectedChange> selected = List.of(
                new FeeScheduleSelectedChange("W998A", new BigDecimal("21.25"), "20260428", "99999999", "FAKE fee 1"),
                new FeeScheduleSelectedChange("W999A", new BigDecimal("33.75"), "20260428", "99999999", "FAKE fee 2"));

        FeeScheduleApplyResult result;
        if (force) {
            result = service.applyAll(selected.stream().map(change -> new FeeScheduleChange(
                    change.feeCode(), null, change.newPrice(), null, "", change.effectiveDate(),
                    change.terminationDate(), change.description(), 1, true)).toList());
        } else {
            result = service.applySelected(selected);
        }

        var ordered = inOrder(billingServiceDao);
        ordered.verify(billingServiceDao).lockForDatedFeeWrite();
        ordered.verify(billingServiceDao).findByServiceCode("W998A");
        ordered.verify(billingServiceDao).findByServiceCode("W999A");
        verify(billingServiceDao, times(1)).lockForDatedFeeWrite();
        assertThat(result.changes()).hasSize(2);
        assertThat(result.validationErrors()).isEmpty();
    }

    @Test
    void shouldLeavePercentagePremiumOutOfThePreview_whenTheFileListsItsPlaceholderPrice() {
        // The Ministry file lists E409 (+50%) at $0.01; the rate is in the Schedule of Benefits text.
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("E409A")).thenReturn(List.of(percentagePremium()));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(stream(line("E409", "00000000001")),
                new FeeScheduleImportRequest(true, true, true, null, null));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldWriteNoRowForAPercentagePremium_whenOneIsPostedBackByHand() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("E409A")).thenReturn(List.of(percentagePremium()));

        FeeScheduleApplyResult result;
        List<String> warnings;
        try (LogCapture log = LogCapture.forLogger(FeeScheduleImportService.class)) {
            result = newService(billingServiceDao).applySelected(List.of(
                    FeeScheduleSelectedChange.fromSubmittedValue("E409A|0.01|20260428|99999999|Evening premium")));
            warnings = log.messages();
        }

        assertThat(result.changes()).isEmpty();
        assertThat(result.validationErrors()).singleElement().satisfies(error -> assertThat(error.rawLine()).isEqualTo("E409A"));
        verify(billingServiceDao, never()).persist(any(BillingService.class));
        // The code is a fee code, not patient data; it is logged so the skipped row can be found.
        assertThat(warnings).containsExactly("Schedule of Benefits update left percentage code E409A unchanged");
    }

    @Test
    void shouldCarryTheCodeSettingsForward_whenANewPriceIsApplied() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService current = new BillingService();
        current.setServiceCode("G104A");
        current.setRegion("ON");
        current.setServiceCompositecode("C1");
        current.setValue("19.05");
        current.setPercentage("1.20");
        current.setSpecialty("00");
        current.setAnaesthesia("05");
        current.setDisplayStyle(3);
        current.setGstFlag(true);
        current.setSliFlag(true);
        when(billingServiceDao.findByServiceCode("G104A")).thenReturn(List.of(current));

        newService(billingServiceDao).applySelected(List.of(
                FeeScheduleSelectedChange.fromSubmittedValue("G104A|21.55|20260428|99999999|Pap smear")));

        ArgumentCaptor<BillingService> captor = ArgumentCaptor.forClass(BillingService.class);
        verify(billingServiceDao).persist(captor.capture());
        BillingService persisted = captor.getValue();
        assertThat(persisted.getValue()).isEqualTo("21.55");
        assertThat(persisted.getSliFlag()).isTrue();
        assertThat(persisted.getGstFlag()).isTrue();
        assertThat(persisted.getPercentage()).isEqualTo("1.20");
        assertThat(persisted.getAnaesthesia()).isEqualTo("05");
        assertThat(persisted.getSpecialty()).isEqualTo("00");
        assertThat(persisted.getServiceCompositecode()).isEqualTo("C1");
        assertThat(persisted.getDisplayStyle()).isEqualTo(3);
    }

    @Test
    void shouldWriteTheDefaultSettings_whenTheCodeIsNew() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(Collections.emptyList());

        newService(billingServiceDao).applySelected(List.of(
                FeeScheduleSelectedChange.fromSubmittedValue("A001A|33.70|20260428|99999999|Minor assessment")));

        ArgumentCaptor<BillingService> captor = ArgumentCaptor.forClass(BillingService.class);
        verify(billingServiceDao).persist(captor.capture());
        BillingService persisted = captor.getValue();
        assertThat(persisted.getSliFlag()).isFalse();
        assertThat(persisted.getGstFlag()).isFalse();
        assertThat(persisted.getPercentage()).isEmpty();
        assertThat(persisted.getAnaesthesia()).isEqualTo("00");
    }

    // --- #7154 D3: same-date corrections, terminations and future-dated re-uploads ---

    @Test
    void shouldProposeNoChange_whenTheSameFileIsUploadedAgain() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService stored = row("A001A", 1, "2026-04-28", "1.01", "9999-12-31");
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(stored));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A001", "20260428", "99999999", "00000010050")),
                new FeeScheduleImportRequest(true, true, true, null, null));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldNotProposeASecondRow_whenAFutureDatedFileIsUploadedAgain() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(
                row("A001A", 1, "2026-04-01", "1.01", null),
                row("A001A", 2, "2027-04-01", "2.00", null)));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A001", "20270401", "99999999", "00000020000")),
                new FeeScheduleImportRequest(true, true, false, null, null));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldLeaveOutAnUnchangedFee_whenShowingOnlyChangedFees() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("A001A"))
                .thenReturn(List.of(row("A001A", 1, "2026-04-01", "1.01", null)));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A001", "20260428", "99999999", "00000010050")),
                new FeeScheduleImportRequest(false, true, false, null, null));

        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldProposeAForcedRewrite_whenOnlyForceIsChosen() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("A001A"))
                .thenReturn(List.of(row("A001A", 1, "2026-04-01", "1.01", null)));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A001", "20260428", "99999999", "00000010050")),
                new FeeScheduleImportRequest(false, false, true, null, null));

        assertThat(result.changes()).singleElement().satisfies(change -> {
            assertThat(change.oldPrice()).isEqualByComparingTo("1.01");
            assertThat(change.newPrice()).isEqualByComparingTo("1.01");
            assertThat(change.diff()).isEqualByComparingTo("0.00");
        });
    }

    static Stream<FeeScheduleImportRequest> everySingleOption() {
        return Stream.of(
                new FeeScheduleImportRequest(true, false, false, null, null),
                new FeeScheduleImportRequest(false, true, false, null, null),
                new FeeScheduleImportRequest(false, false, true, null, null));
    }

    @ParameterizedTest
    @MethodSource("everySingleOption")
    void shouldProposeTermination_whenTheFileEndsACodeWithTheSameEffectiveDate(FeeScheduleImportRequest request) {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService stored = row("A765A", 1, "2025-06-01", "16.55", null);
        when(billingServiceDao.findByServiceCode("A765A")).thenReturn(List.of(stored));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A765", "20250601", "20260400", "00000165500")), request);

        assertThat(result.validationErrors()).isEmpty();
        assertThat(result.changes()).singleElement().satisfies(change -> {
            assertThat(change.feeCode()).isEqualTo("A765A");
            assertThat(change.terminationDate()).isEqualTo("20260400");
            assertThat(change.oldPrice()).isEqualByComparingTo("16.55");
            assertThat(change.diff()).isEqualByComparingTo("0.00");
        });
    }

    @Test
    void shouldLeaveOutATermination_whenNoOptionIsChosen() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("A765A"))
                .thenReturn(List.of(row("A765A", 1, "2025-06-01", "16.55", null)));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A765", "20250601", "20260400", "00000165500")),
                new FeeScheduleImportRequest(false, false, false, null, null));

        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldProposeTermination_whenTheCurrentRowHasAnEarlierDate() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("A765A"))
                .thenReturn(List.of(row("A765A", 1, "2024-04-01", "16.55", null)));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A765", "20250601", "20260400", "00000165500")),
                new FeeScheduleImportRequest(false, true, false, null, null));

        assertThat(result.changes()).singleElement().satisfies(change -> {
            assertThat(change.diff()).isEqualByComparingTo("0.00");
            assertThat(change.terminationDate()).isEqualTo("20260400");
        });
    }

    @Test
    void shouldLeaveOutALaterTermination_whenTheStoredRowAlreadyEndsEarlier() {
        // A file that ends the code later than the current row already does is not a new
        // termination; the stored end date stands.
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("A765A"))
                .thenReturn(List.of(row("A765A", 1, "2024-04-01", "16.55", "2026-01-01")));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A765", "20250601", "20260400", "00000165500")),
                new FeeScheduleImportRequest(true, true, false, null, null));

        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldProposeCorrection_whenTheSameEffectiveDateCarriesANewFee() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService stored = row("A001A", 1, "2026-04-28", "1.01", null);
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(stored));
        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult changed = service.preview(
                stream(datedLine("A001", "20260428", "99999999", "00000020000")),
                new FeeScheduleImportRequest(false, true, false, null, null));
        FeeScheduleImportResult newOnly = service.preview(
                stream(datedLine("A001", "20260428", "99999999", "00000020000")),
                new FeeScheduleImportRequest(true, false, false, null, null));

        assertThat(changed.changes()).singleElement().satisfies(change -> {
            assertThat(change.oldPrice()).isEqualByComparingTo("1.01");
            assertThat(change.newPrice()).isEqualByComparingTo("2.00");
            assertThat(change.diff()).isEqualByComparingTo("0.99");
            assertThat(change.newCode()).isFalse();
        });
        assertThat(newOnly.changes()).isEmpty();
    }

    @Test
    void shouldRecognizeTheSameDateRow_whenItIsTheOnlyExactVersion() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService current = row("A001A", 1, "2026-04-28", "1.01", null);
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(current));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A001", "20260428", "99999999", "00000010050")),
                new FeeScheduleImportRequest(false, false, true, null, null));

        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldLeaveOutAPercentagePremium_whenOnlyItsSameDateRowIsAPremium() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService premium = percentagePremium();
        premium.setBillingserviceDate(BillingDates.serviceDate("2027-04-01"));
        when(billingServiceDao.findByServiceCode("E409A")).thenReturn(List.of(premium));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("E409", "20270401", "99999999", "00000000001")),
                new FeeScheduleImportRequest(true, true, true, null, null));

        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldLeaveOutANewCode_whenOnlyChangedFeesAreShown() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A001", "20260428", "99999999", "00000010050")),
                new FeeScheduleImportRequest(false, true, false, null, null));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldLeaveOutANewCode_whenTheFileGivesItNoFee() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A001", "20260428", "99999999", "00000000000")),
                new FeeScheduleImportRequest(true, false, true, null, null));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldReportALineError_whenTheTerminationDateIsNotADate() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A001", "20260428", "20261301", "00000010050")),
                new FeeScheduleImportRequest(true, true, true, null, null));

        assertThat(result.changes()).isEmpty();
        assertThat(result.validationErrors()).singleElement().satisfies(error -> {
            assertThat(error.lineNumber()).isEqualTo(1);
            assertThat(error.field()).isEqualTo("line");
            assertThat(error.message()).isEqualTo("The termination date 20261301 is not a yyyyMMdd date");
        });
    }

    @Test
    void shouldReportALineError_whenTheEffectiveDateHasDayZero() {
        // Terminations may end on a month (yyyyMM00), but an effective date must be a real day:
        // a file that ever starts a fee on day 00 is named line by line, not imported.
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(Collections.emptyList());

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A001", "20260428", "99999999", "00000010050")
                        + datedLine("A002", "20260400", "99999999", "00000010050")),
                new FeeScheduleImportRequest(true, false, false, null, null));

        assertThat(result.validationErrors()).singleElement().satisfies(error -> {
            assertThat(error.lineNumber()).isEqualTo(2);
            assertThat(error.field()).isEqualTo("line");
            assertThat(error.message()).isEqualTo("The effective date 20260400 is not a yyyyMMdd date");
        });
        assertThat(result.changes()).extracting(change -> change.feeCode()).containsExactly("A001A");
    }

    @Test
    void shouldUpdateTheStoredRowInPlace_whenTheAppliedChangeHasTheSameEffectiveDate() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService stored = row("A765A", 4, "2025-06-01", "16.55", null);
        stored.setDescription("Stored description");
        when(billingServiceDao.findByServiceCode("A765A")).thenReturn(List.of(stored));

        FeeScheduleApplyResult result = newService(billingServiceDao).applySelected(List.of(
                FeeScheduleSelectedChange.fromSubmittedValue("A765A|16.55|20250601|20260400|Desc")));

        verify(billingServiceDao).merge(stored);
        verify(billingServiceDao, never()).persist(any(BillingService.class));
        assertThat(BillingDates.formatIsoDate(stored.getTerminationDate())).isEqualTo("2026-04-01");
        assertThat(stored.getValue()).isEqualTo("16.55");
        assertThat(stored.getDescription()).isEqualTo("Stored description");
        assertThat(result.changes()).singleElement()
                .satisfies(change -> assertThat(change.toViewMap()).containsEntry("terminationDate", "2026-04-01"));
    }

    @Test
    void shouldUpdateTheNewestRow_whenTwoRowsShareTheEffectiveDate() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService older = row("A001A", 5, "2026-04-28", "1.01", null);
        BillingService newer = row("A001A", 9, "2026-04-28", "1.01", null);
        BillingService middle = row("A001A", 7, "2026-04-28", "1.01", null);
        // The newest row sits neither first nor last, so neither end of the list passes by chance.
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(older, newer, middle));

        FeeScheduleApplyResult result = newService(billingServiceDao).applySelected(List.of(
                FeeScheduleSelectedChange.fromSubmittedValue("A001A|2.00|20260428|99999999|Minor")));

        verify(billingServiceDao).merge(newer);
        verify(billingServiceDao, never()).merge(older);
        verify(billingServiceDao, never()).merge(middle);
        verify(billingServiceDao, never()).persist(any(BillingService.class));
        assertThat(newer.getValue()).isEqualTo("2.00");
        assertThat(older.getValue()).isEqualTo("1.01");
        assertThat(result.changes()).singleElement()
                .satisfies(change -> assertThat(change.toViewMap()).containsEntry("terminationDate", null));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPreserveJulyRate_whenApplyingHistoricalTermination(boolean selected) {
        BillingServiceDao dao = mock(BillingServiceDao.class);
        BillingService july = row("A765A", 20, "2026-07-01", "16.55", null);
        when(dao.findByServiceCode("A765A")).thenReturn(List.of(july));
        var service = new FeeScheduleImportService(dao,
                Clock.fixed(Instant.parse("2026-08-01T12:00:00Z"), ZoneOffset.UTC));
        String line = datedLine("A765", "20250601", "20260400", "00000165500");
        var options = new FeeScheduleImportRequest(false, true, false, null, null);
        var preview = service.preview(stream(line), options);
        assertThat(preview.changes()).hasSize(1);
        if (selected) {
            service.applySelected(List.of(FeeScheduleSelectedChange.fromSubmittedValue(
                    "A765A|16.55|20250601|20260400|Historical fee")));
        } else {
            service.applyAll(preview.changes());
        }
        assertThat(july.getTerminationDate()).isNull();
        assertThat(july.getValue()).isEqualTo("16.55");
        var inserted = ArgumentCaptor.forClass(BillingService.class);
        verify(dao).persist(inserted.capture());
        BillingService historical = inserted.getValue();
        assertThat(BillingDates.formatIsoDate(historical.getBillingserviceDate())).isEqualTo("2025-06-01");
        assertThat(BillingDates.formatIsoDate(historical.getTerminationDate())).isEqualTo("2026-04-01");
        when(dao.findByServiceCode("A765A")).thenReturn(List.of(historical, july));
        assertThat(service.preview(stream(line), options).changes()).isEmpty();
        verify(dao, never()).merge(july);
    }

    @Test
    void shouldShortenOnlyEffectivePredecessor_whenLaterRowHasTheSameFee() {
        BillingServiceDao dao = mock(BillingServiceDao.class);
        BillingService prior = row("A765A", 11, "2025-01-01", "16.55", null);
        BillingService july = row("A765A", 20, "2026-07-01", "16.55", null);
        when(dao.findByServiceCode("A765A")).thenReturn(List.of(july, prior));
        var service = newService(dao);
        var options = new FeeScheduleImportRequest(false, true, false, null, null);
        String line = datedLine("A765", "20250601", "20260400", "00000165500");
        var changes = service.preview(stream(line), options).changes();
        service.applyAll(changes);
        service.applyAll(changes);
        assertThat(service.preview(stream(line), new FeeScheduleImportRequest(false, false, true, null, null)).changes()).isEmpty();
        assertThat(BillingDates.formatIsoDate(prior.getTerminationDate())).isEqualTo("2026-04-01");
        assertThat(july.getTerminationDate()).isNull();
        assertThat(service.preview(stream(line), options).changes()).isEmpty();
        verify(dao, never()).persist(any(BillingService.class));
    }

    @Test
    void shouldStartANewPeriod_whenThePredecessorTerminatesOnTheIncomingStart() {
        BillingServiceDao dao = mock(BillingServiceDao.class);
        BillingService prior = row("A765A", 11, "2025-01-01", "16.55", "2025-06-01");
        when(dao.findByServiceCode("A765A")).thenReturn(List.of(prior));
        var service = newService(dao);
        var preview = service.preview(stream(datedLine("A765", "20250601", "20260400", "00000165500")),
                new FeeScheduleImportRequest(false, true, false, null, null));
        assertThat(preview.changes()).hasSize(1);
        service.applyAll(preview.changes());
        verify(dao).persist(any(BillingService.class));
        verify(dao, never()).merge(prior);
        assertThat(BillingDates.formatIsoDate(prior.getTerminationDate())).isEqualTo("2025-06-01");
    }

    @Test
    void shouldEndTheOriginalRow_whenTheFileTerminatesOnItsEffectiveDay() {
        BillingServiceDao dao = mock(BillingServiceDao.class);
        BillingService prior = row("A765A", 11, "2025-01-01", "10.00", null);
        BillingService future = row("A765A", 30, "2027-01-01", "10.00", null);
        when(dao.findByServiceCode("A765A")).thenReturn(List.of(future, prior));
        var service = newService(dao);
        var options = new FeeScheduleImportRequest(false, true, false, null, null);
        String line = datedLine("A765", "20260401", "20260400", "00000100000");
        var changes = service.preview(stream(line), options).changes();
        assertThat(changes).hasSize(1);
        service.applyAll(changes);
        service.applyAll(changes);
        assertThat(BillingDates.formatIsoDate(prior.getTerminationDate())).isEqualTo("2026-04-01");
        assertThat(future.getTerminationDate()).isNull();
        assertThat(service.preview(stream(line), new FeeScheduleImportRequest(false, false, true, null, null)).changes()).isEmpty();
        verify(dao, times(1)).merge(prior);
        verify(dao, never()).persist(any(BillingService.class));

        // The same boundary with a different fee is a distinct Ministry change.
        var changed = service.preview(stream(datedLine("A765", "20260401", "20260400", "00000110000")), options);
        assertThat(changed.changes()).singleElement()
                .satisfies(change -> assertThat(change.newPrice()).isEqualByComparingTo("11.00"));
    }

    @Test
    void shouldUseSettingsFromTheExactFutureCode_whenAnExistingCodeSharesItsPrefix() {
        BillingServiceDao dao = mock(BillingServiceDao.class);
        BillingService decoy = row("A765AX", 90, "2020-01-01", ".00", null);
        BillingService olderId = row("A765A", 7, "2099-01-01", "8.00", null);
        BillingService future = row("A765A", 10, "2099-01-01", "10.00", null);
        future.setDescription("Future exact settings");
        future.setSliFlag(true);
        future.setGstFlag(true);
        when(dao.findMostRecentByServiceCode("A765A")).thenReturn(List.of(decoy));
        when(dao.findByServiceCode("A765A")).thenReturn(List.of(future, olderId));
        var service = newService(dao);
        var preview = service.preview(stream(datedLine("A765", "20250101", "20260400", "00000100000")),
                new FeeScheduleImportRequest(false, true, false, null, null));
        assertThat(preview.changes()).hasSize(1);
        service.applyAll(preview.changes());
        var inserted = ArgumentCaptor.forClass(BillingService.class);
        verify(dao).persist(inserted.capture());
        assertThat(inserted.getValue().getSliFlag()).isTrue();
        assertThat(inserted.getValue().getGstFlag()).isTrue();
        assertThat(inserted.getValue().getDescription()).isEqualTo("Future exact settings");
        assertThat(future.getTerminationDate()).isNull();
        assertThat(decoy.getTerminationDate()).isNull();
    }

    @Test
    void shouldProposeADatedRate_whenOnlyAnUndatedRowAndAFutureVersionExist() {
        BillingServiceDao dao = mock(BillingServiceDao.class);
        BillingService undated = row("A765A", 1, "2020-01-01", "10.00", null);
        undated.setBillingserviceDate(null);
        BillingService future = row("A765A", 2, "2099-07-01", "12.00", null);
        future.setDescription("Future exact settings");
        future.setSliFlag(true);
        future.setGstFlag(true);
        when(dao.findByServiceCode("A765A")).thenReturn(List.of(undated, future));
        var service = newService(dao);
        String line = datedLine("A765", "20260401", "99999999", "00000100000");
        var options = new FeeScheduleImportRequest(false, true, false, null, null);
        var changes = service.preview(stream(line), options).changes();
        assertThat(changes).hasSize(1);
        service.applyAll(changes);
        var inserted = ArgumentCaptor.forClass(BillingService.class);
        verify(dao).persist(inserted.capture());
        var dated = inserted.getValue();
        assertThat(BillingDates.formatIsoDate(dated.getBillingserviceDate())).isEqualTo("2026-04-01");
        assertThat(dated.getValue()).isEqualTo("10.00");
        assertThat(dated.getSliFlag()).isTrue();
        assertThat(dated.getGstFlag()).isTrue();
        assertThat(dated.getDescription()).isEqualTo("Future exact settings");
        assertThat(undated.getBillingserviceDate()).isNull();
        assertThat(undated.getTerminationDate()).isNull();
        assertThat(future.getTerminationDate()).isNull();
        when(dao.findByServiceCode("A765A")).thenReturn(List.of(undated, future, dated));
        assertThat(service.preview(stream(line), options).changes()).isEmpty();
        verify(dao, never()).merge(any());
    }

    @Test
    void shouldPreserveCurrentPercentageCodes_whenTheFileTargetsAnOlderFlatFee() {
        BillingServiceDao dao = mock(BillingServiceDao.class);
        BillingService ordinary = row("E409A", 1, "2024-01-01", "10.00", null);
        BillingService premium = row("E409A", 2, "2026-01-01", ".00", null);
        premium.setPercentage("0.10");
        when(dao.findByServiceCode("E409A")).thenReturn(List.of(ordinary, premium));
        BillingService control = row("A001A", 3, "2024-01-01", "10.00", null);
        when(dao.findByServiceCode("A001A")).thenReturn(List.of(control));
        when(dao.findMostRecentByServiceCode("A001A")).thenReturn(List.of(
                row("A001AX", 4, "2026-01-01", ".00", null)));
        var service = newService(dao);
        var force = new FeeScheduleImportRequest(false, false, true, null, null);
        var preview = service.preview(stream(datedLine("E409", "20250101", "99999999", "00000000100")
                + "\n" + datedLine("A001", "20250101", "99999999", "00000000100")), force);
        assertThat(preview.changes()).extracting(FeeScheduleChange::feeCode).containsExactly("A001A");
        service.applyAll(preview.changes());
        var historical = new FeeScheduleSelectedChange("E409A", new BigDecimal("0.01"), "20250101", "99999999", "Desc");
        assertThat(service.applySelected(List.of(historical)).changes()).isEmpty();
        var inserted = ArgumentCaptor.forClass(BillingService.class);
        verify(dao).persist(inserted.capture());
        assertThat(inserted.getValue().getServiceCode()).isEqualTo("A001A");
        assertThat(ordinary.getValue()).isEqualTo("10.00");
        assertThat(premium.getValue()).isEqualTo(".00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ON", "on", "oN"})
    void shouldOnlyEndTheOntarioPredecessor_whenAnotherRegionHasTheExactIncomingStart(String region) {
        var dao = mock(BillingServiceDao.class);
        var ontario = row("A765A", 1, "2023-01-01", "10.00", null);
        ontario.setRegion(region);
        var bc = row("A765A", 2, "2025-01-01", "10.00", null);
        bc.setRegion("BC");
        var unknown = row("A765A", 3, "2025-01-01", "10.00", null);
        unknown.setRegion(null);
        var paddedRegion = row("A765A", 4, "2025-01-01", "10.00", null);
        paddedRegion.setRegion(" ON ");
        when(dao.findByServiceCode("A765A")).thenReturn(List.of(ontario, bc, unknown, paddedRegion));
        var service = newService(dao);
        var input = FeeScheduleSelectedChange.fromSubmittedValue("A765A|10.00|20250101|20260400|Fee");
        assertThat(service.applySelected(List.of(input)).changes()).hasSize(1);
        assertThat(service.applySelected(List.of(input)).changes()).isEmpty();
        assertThat(BillingDates.formatIsoDate(ontario.getTerminationDate())).isEqualTo("2026-04-01");
        assertThat(bc.getTerminationDate()).isNull();
        assertThat(unknown.getTerminationDate()).isNull();
        assertThat(paddedRegion.getTerminationDate()).isNull();
        verify(dao, times(1)).merge(ontario);
        verify(dao, never()).merge(bc);
        verify(dao, never()).merge(unknown);
        verify(dao, never()).merge(paddedRegion);
        verify(dao, never()).persist(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "null", " NuLl "})
    void shouldKeepTheLegacyEffectiveDateFallback_whenTheSelectedStartIsAbsent(String effectiveDate) {
        String submitted = "W998A|10.00|" + effectiveDate + "|99999999|FAKE dated fee";
        assertThat(FeeScheduleSelectedChange.fromSubmittedValue(submitted).effectiveDate()).isEqualTo(effectiveDate);
        assertThat(FeeScheduleSelectedChange.fromSubmittedValue(submitted, LocalDate.of(2026, 6, 15)).effectiveDate())
                .isEqualTo("20260615");
    }

    @Test
    void shouldPreserveTheSelectedFeeCode_whenItUsesLegacyAsciiCasing() {
        var change = FeeScheduleSelectedChange.fromSubmittedValue("_fAke007|10.00|20260615|99999999|FAKE fee");
        assertThat(change.feeCode()).isEqualTo("_fAke007");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Ａ007A", "A 007A", "A%007A", "A123456789012"})
    void shouldRefuseAnInvalidFeeCode_whenConstructingASelectedChange(String code) {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new FeeScheduleSelectedChange(code, new BigDecimal("10.00"), "20260615", "99999999", "FAKE fee"))
                .withMessageContaining("ASCII fee code");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ＮＵＬＬ", "nuⅼⅼ"})
    void shouldRefuseANonAsciiDateToken_whenParsingASelectedChange(String token) {
        assertThatIllegalArgumentException().isThrownBy(() -> FeeScheduleSelectedChange.fromSubmittedValue(
                "A007A|10.00|" + token + "|99999999|FAKE fee", LocalDate.of(2026, 6, 15)));
    }

    @Test
    void shouldKeepThePreviewDate_whenABlankEffectiveDateIsAppliedAfterMidnight() {
        BillingServiceDao dao = mock(BillingServiceDao.class);
        var previewDay = new FeeScheduleImportService(dao,
                Clock.fixed(Instant.parse("2026-04-01T23:59:59Z"), ZoneOffset.UTC));
        var applyDay = new FeeScheduleImportService(dao,
                Clock.fixed(Instant.parse("2026-04-02T00:00:01Z"), ZoneOffset.UTC));
        var changes = previewDay.preview(stream(datedLine("A765", "        ", "20260400", "00000100000")),
                new FeeScheduleImportRequest(true, false, false, null, null)).changes();
        assertThat(changes).singleElement().satisfies(change -> assertThat(change.effectiveDate()).isEqualTo("20260401"));
        applyDay.applyAll(changes);
        var inserted = ArgumentCaptor.forClass(BillingService.class);
        verify(dao).persist(inserted.capture());
        assertThat(BillingDates.formatIsoDate(inserted.getValue().getBillingserviceDate())).isEqualTo("2026-04-01");
    }

    @Test
    void shouldPreviewBothFeeChanges_whenALaterPeriodRestoresAnEarlierRate() {
        BillingServiceDao dao = mock(BillingServiceDao.class);
        BillingService january = row("A765A", 11, "2026-01-01", "10.00", null);
        when(dao.findByServiceCode("A765A")).thenReturn(List.of(january));
        var result = newService(dao).preview(stream(datedLine("A765", "20260301", "99999999", "00000100000")
                + datedLine("A765", "20260201", "99999999", "00000120000")),
                new FeeScheduleImportRequest(false, true, false, null, null));
        assertThat(result.changes()).extracting(change -> change.effectiveDate()).containsExactly("20260201", "20260301");
        assertThat(result.changes().get(1).oldPrice()).isEqualByComparingTo("12");
        assertThat(january.getValue()).isEqualTo("10.00");
    }

    @Test
    void shouldKeepALaterPeriodSelectable_whenAnUnselectedEarlierPeriodProposesTheSameRate() {
        BillingServiceDao dao = mock(BillingServiceDao.class);
        BillingService january = row("A765A", 11, "2026-01-01", "10.00", null);
        when(dao.findByServiceCode("A765A")).thenReturn(List.of(january));
        FeeScheduleImportService service = newService(dao);
        var result = service.preview(stream(datedLine("A765", "20260201", "99999999", "00000120000")
                        + datedLine("A765", "20260301", "99999999", "00000120000")),
                new FeeScheduleImportRequest(false, true, false, null, null));
        assertThat(result.changes()).extracting(FeeScheduleChange::effectiveDate)
                .containsExactly("20260201", "20260301");
        assertThat(result.changes().get(1).oldPrice()).isEqualByComparingTo("10.00");

        var applied = service.applySelected(List.of(
                FeeScheduleSelectedChange.fromSubmittedValue("A765A|12.00|20260301|99999999|FAKE March fee")));
        assertThat(applied.changes()).hasSize(1);
        var inserted = ArgumentCaptor.forClass(BillingService.class);
        verify(dao).persist(inserted.capture());
        assertThat(BillingDates.formatIsoDate(inserted.getValue().getBillingserviceDate())).isEqualTo("2026-03-01");
        assertThat(inserted.getValue().getValue()).isEqualTo("12.00");
        assertThat(january.getValue()).isEqualTo("10.00");
    }

    @Test
    void shouldRefuseReversedPeriod_whenMinistryDayZeroNormalizesBeforeStart() {
        BillingServiceDao dao = mock(BillingServiceDao.class);
        var result = newService(dao).preview(stream(datedLine("A765", "20260402", "20260400", "00000165500")),
                new FeeScheduleImportRequest(true, true, true, null, null));
        assertThat(result.changes()).isEmpty();
        assertThat(result.validationErrors()).singleElement()
                .satisfies(error -> assertThat(error.message()).contains("precedes the effective date"));
        assertThatIllegalArgumentException().isThrownBy(() ->
                FeeScheduleSelectedChange.fromSubmittedValue("A765A|16.55|20260402|20260400|Desc"));
        assertThat(newService(dao).preview(stream(datedLine("A765", "20260401", "20260400", "00000165500")),
                new FeeScheduleImportRequest(true, true, true, null, null)).validationErrors()).isEmpty();
    }

    @Test
    void shouldWriteTerminationOntoCurrentRow_whenOnlyTheTerminationChanges() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService current = row("A765A", 3, "2024-04-01", "16.55", null);
        when(billingServiceDao.findByServiceCode("A765A")).thenReturn(List.of(current));

        newService(billingServiceDao).applySelected(List.of(
                FeeScheduleSelectedChange.fromSubmittedValue("A765A|16.55|20250601|20260400|Desc")));

        verify(billingServiceDao).merge(current);
        verify(billingServiceDao, never()).persist(any(BillingService.class));
        assertThat(BillingDates.formatIsoDate(current.getTerminationDate())).isEqualTo("2026-04-01");
        assertThat(BillingDates.formatIsoDate(current.getBillingserviceDate())).isEqualTo("2024-04-01");
    }

    @Test
    void shouldInsertANewRow_whenTheSamePriceStartsWithoutATermination() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService current = row("A765A", 3, "2024-04-01", "16.55", null);
        when(billingServiceDao.findByServiceCode("A765A")).thenReturn(List.of(current));

        newService(billingServiceDao).applySelected(List.of(
                FeeScheduleSelectedChange.fromSubmittedValue("A765A|16.55|20250601|99999999|Desc")));

        verify(billingServiceDao).persist(any(BillingService.class));
        verify(billingServiceDao, never()).merge(any(BillingService.class));
    }

    @Test
    void shouldInsertANewRow_whenTheNewPriceAlsoCarriesATermination() {
        // A price change is a new dated row even when the file also ends the code.
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService current = row("A765A", 3, "2024-04-01", "16.55", null);
        when(billingServiceDao.findByServiceCode("A765A")).thenReturn(List.of(current));

        FeeScheduleApplyResult result = newService(billingServiceDao).applySelected(List.of(
                FeeScheduleSelectedChange.fromSubmittedValue("A765A|17.00|20250601|20260400|Desc")));

        ArgumentCaptor<BillingService> captor = ArgumentCaptor.forClass(BillingService.class);
        verify(billingServiceDao).persist(captor.capture());
        verify(billingServiceDao, never()).merge(any(BillingService.class));
        assertThat(BillingDates.formatIsoDate(captor.getValue().getTerminationDate())).isEqualTo("2026-04-01");
        assertThat(current.getTerminationDate()).isNull();
        assertThat(result.changes()).singleElement()
                .satisfies(change -> assertThat(change.toViewMap()).containsEntry("terminationDate", "2026-04-01"));
    }

    @Test
    void shouldWriteNoRowForAPercentagePremium_whenOnlyItsSameDateRowIsAPremium() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService premium = percentagePremium();
        premium.setBillingserviceDate(BillingDates.serviceDate("2026-04-28"));
        when(billingServiceDao.findByServiceCode("E409A")).thenReturn(List.of(premium));

        FeeScheduleApplyResult result = newService(billingServiceDao).applySelected(List.of(
                FeeScheduleSelectedChange.fromSubmittedValue("E409A|0.01|20260428|99999999|Evening premium")));

        assertThat(result.changes()).isEmpty();
        assertThat(premium.getValue()).isEqualTo(".00");
        verify(billingServiceDao, never()).persist(any(BillingService.class));
        verify(billingServiceDao, never()).merge(any(BillingService.class));
    }

    @Test
    void shouldWriteOneRow_whenTheSameAppliedChangeIsPostedTwice() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("A765A"))
                .thenReturn(List.of(row("A765A", 3, "2024-04-01", "16.55", null)));
        ArgumentCaptor<BillingService> captor = ArgumentCaptor.forClass(BillingService.class);
        doAnswer(invocation -> {
            ((BillingService) invocation.getArgument(0)).setBillingserviceNo(10);
            return null;
        }).when(billingServiceDao).persist(captor.capture());
        FeeScheduleImportService service = newService(billingServiceDao);
        String posted = "A765A|17.00|20250601|99999999|Desc";

        service.applySelected(List.of(FeeScheduleSelectedChange.fromSubmittedValue(posted)));
        BillingService inserted = captor.getValue();
        when(billingServiceDao.findByServiceCode("A765A")).thenReturn(List.of(inserted));
        FeeScheduleApplyResult second = service.applySelected(
                List.of(FeeScheduleSelectedChange.fromSubmittedValue(posted)));

        verify(billingServiceDao, times(1)).persist(any(BillingService.class));
        verify(billingServiceDao).merge(inserted);
        assertThat(inserted.getId()).isEqualTo(10);
        assertThat(inserted.getValue()).isEqualTo("17.00");
        assertThat(second.changes()).hasSize(1);
    }

    @Test
    void shouldReturnEveryAppliedRow_whenApplyingAllPreviewedChanges() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService stored = row("A765A", 4, "2025-06-01", "16.55", null);
        when(billingServiceDao.findByServiceCode("A765A")).thenReturn(List.of(stored));
        when(billingServiceDao.findByServiceCode("E409A")).thenReturn(List.of(percentagePremium()));
        FeeScheduleImportService service = newService(billingServiceDao);
        FeeScheduleImportResult preview = service.preview(
                stream(datedLine("A765", "20250601", "20260400", "00000165500")),
                new FeeScheduleImportRequest(false, false, true, null, null));
        List<FeeScheduleChange> changes = new ArrayList<>(preview.changes());
        changes.add(new FeeScheduleChange("E409A", null,
                new BigDecimal("0.01"), null, "", "20260428", "99999999", "Evening premium", 1, false));

        FeeScheduleApplyResult result = service.applyAll(changes);

        verify(billingServiceDao).merge(stored);
        assertThat(result.changes()).singleElement().satisfies(change -> {
            assertThat(change.code()).isEqualTo("A765A");
            assertThat(change.terminationDate()).isEqualTo("2026-04-01");
        });
    }

    @Test
    void shouldTakeTechnicalAndProfessionalFeesFromTheFile_forASuffixExceptionCode() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(
                stream(feeLine("J102", "00000000000", "00000260000", "00000000000", "00000285000", "00000285000")),
                new FeeScheduleImportRequest(true, false, false, new BigDecimal("5.00"), new BigDecimal("7.00")));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(prices(result)).containsExactly(
                Map.entry("J102B", "26.00"), Map.entry("J102C", "28.50"));
    }

    @Test
    void shouldKeepTheOperatorsFlatValue_forAnOrdinaryAssistantCode() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(
                stream(feeLine("R441", "00006811500", "00001032800", "00000000000", "00001276800", "00001276800")),
                new FeeScheduleImportRequest(true, false, false, new BigDecimal("12.00"), new BigDecimal("15.00")));

        assertThat(prices(result)).containsExactly(
                Map.entry("R441A", "681.15"), Map.entry("R441B", "12.00"), Map.entry("R441C", "15.00"));
    }

    @Test
    void shouldProposeNoTechnicalRow_whenTheFileHasNoAmountForAnExceptionCode() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(
                stream(feeLine("J151", "00000000000", "00000000000", "00000000000", "00000000000", "00000300000")),
                new FeeScheduleImportRequest(true, false, false, new BigDecimal("12.00"), null));

        assertThat(prices(result)).containsExactly(Map.entry("J151C", "30.00"));
    }

    @Test
    void shouldProposeOwnFeeRows_withoutTheFlatFeeBoxesTicked() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(
                stream(feeLine("J102", "00000000000", "00000260000", "00000000000", "00000285000", "00000285000")),
                new FeeScheduleImportRequest(true, false, false, null, null));

        assertThat(prices(result)).containsExactly(
                Map.entry("J102B", "26.00"), Map.entry("J102C", "28.50"));
    }

    @Test
    void shouldTakeTheProfessionalFeeFromTheNonAnaesthetistColumn_forARadiologyCode() {
        // X001 as the 2026-04-01 Fee Schedule Master lists it: the anaesthetist column is empty and
        // the SOB professional fee (14.45) sits only in the non-anaesthetist column.
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(
                stream(feeLine("X001", "00000000000", "00000374000", "00000000000", "00000000000", "00000144500")),
                new FeeScheduleImportRequest(true, false, false, new BigDecimal("5.00"), new BigDecimal("7.00")));

        assertThat(prices(result)).containsExactly(
                Map.entry("X001B", "37.40"), Map.entry("X001C", "14.45"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"X001", "G176", "P015"})
    void shouldLeaveExistingAFeesAlone_whenAnExceptionLacksGpAndSpecialistFees(String code) {
        // Both suffixes, B only and C only respectively. In particular, CARLOS seeds X001A
        // at 33.01. Force must neither overwrite that with X001B nor reset the fee to zero.
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode(code + "A"))
                .thenReturn(List.of(row(code + "A", 7, "2009-10-24", "33.01", null)));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(feeLine(code, "00000000000", "00000374000", "00000000000", "00000000000", "00000144500")),
                new FeeScheduleImportRequest(false, false, true, null, null));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(prices(result)).doesNotContainKey(code + "A");
    }

    @Test
    void shouldPreferSpecialistForA_whenAnExceptionHasNoGpFee() {
        FeeScheduleImportResult result = newService(mock(BillingServiceDao.class)).preview(
                stream(feeLine("J102", "00000000000", "00000260000", "00000310000", "00000000000", "00000000000")),
                new FeeScheduleImportRequest(true, false, false, null, null));

        assertThat(prices(result)).containsExactly(Map.entry("J102A", "31.00"), Map.entry("J102B", "26.00"));
    }

    @Test
    void shouldKeepTheAssistantFallbackForA_whenCodeIsNotAnException() {
        FeeScheduleImportResult result = newService(mock(BillingServiceDao.class)).preview(
                stream(feeLine("R441", "00000000000", "00001032800", "00000000000", "00000000000", "00000000000")),
                new FeeScheduleImportRequest(true, false, false, null, null));

        assertThat(prices(result)).containsExactly(Map.entry("R441A", "103.28"));
    }

    @Test
    void shouldTakeOnlyTheListedSuffixFromTheFile_forACodeExemptForBOnly() {
        // G176 is a section 4.11 exception for B only: its C claim still counts anaesthetist units.
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(
                stream(feeLine("G176", "00003342500", "00001671300", "00000000000", "00000000000", "00000000000")),
                new FeeScheduleImportRequest(true, false, false, new BigDecimal("12.00"), new BigDecimal("15.00")));

        assertThat(prices(result)).containsExactly(
                Map.entry("G176A", "334.25"), Map.entry("G176B", "167.13"), Map.entry("G176C", "15.00"));
    }

    @Test
    void shouldProposeTheFilesFee_whenAnExceptionCodeWasStoredAtTheFlatValue() {
        // A clinic that imported before #7154 D2 holds J102B at the operator's flat value; the
        // next "changed fees" upload corrects it to the file's technical fee.
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("J102B"))
                .thenReturn(List.of(row("J102B", 7, "2026-04-01", "5.00", null)));
        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(
                stream(feeLine("J102", "00000000000", "00000260000", "00000000000", "00000285000", "00000285000")),
                new FeeScheduleImportRequest(false, true, false, new BigDecimal("5.00"), null));

        assertThat(result.changes()).singleElement().satisfies(change -> {
            assertThat(change.feeCode()).isEqualTo("J102B");
            assertThat(change.oldPrice()).isEqualByComparingTo("5.00");
            assertThat(change.newPrice()).isEqualByComparingTo("26.00");
            assertThat(change.diff()).isEqualByComparingTo("21.00");
            assertThat(change.newCode()).isFalse();
        });
    }

    @Test
    void shouldProposeTheFilesProfessionalFee_whenAnExceptionCodeWasStoredAtTheFlatValue() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findByServiceCode("J102C"))
                .thenReturn(List.of(row("J102C", 8, "2026-04-01", "7.00", null)));
        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(
                stream(feeLine("J102", "00000000000", "00000260000", "00000000000", "00000285000", "00000285000")),
                new FeeScheduleImportRequest(false, true, false, null, new BigDecimal("7.00")));

        assertThat(result.changes()).singleElement().satisfies(change -> {
            assertThat(change.feeCode()).isEqualTo("J102C");
            assertThat(change.oldPrice()).isEqualByComparingTo("7.00");
            assertThat(change.newPrice()).isEqualByComparingTo("28.50");
            assertThat(change.diff()).isEqualByComparingTo("21.50");
            assertThat(change.newCode()).isFalse();
        });
    }

    @Test
    void shouldProposeNoRow_whenAnExceptionCodesFileAmountIsASubCentPlaceholder() {
        // X411 exactly as the 2026-11-09 Fee Schedule Master lists it: both C columns hold the
        // $0.0001 placeholder, which would be stored as 0.00. The file amount is read at the stored
        // money scale, so it counts as no amount and no X411C row at 0.00 is proposed.
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(
                stream("X41120200401999999990000000000000000000000000000000000000000000100000000001\n"),
                new FeeScheduleImportRequest(true, false, true, new BigDecimal("5.00"), new BigDecimal("7.00")));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(result.changes()).isEmpty();
    }

    /** E409A as CARLOS seeds it: no price, a 50% rate. */
    private static BillingService percentagePremium() {
        BillingService premium = new BillingService();
        premium.setServiceCode("E409A");
        premium.setRegion("ON");
        premium.setValue(".00");
        premium.setPercentage("0.50");
        premium.setDescription("Eve(18h-24h)/Sat/Sun/Hol - add 50%");
        premium.setBillingserviceDate(Date.from(Instant.parse("2002-04-01T00:00:00Z")));
        return premium;
    }

    private FeeScheduleImportService newService(BillingServiceDao billingServiceDao) {
        return new FeeScheduleImportService(billingServiceDao,
                Clock.fixed(Instant.parse("2026-04-28T00:00:00Z"), ZoneOffset.UTC));
    }

    private ByteArrayInputStream stream(String contents) {
        return new ByteArrayInputStream(contents.getBytes(StandardCharsets.UTF_8));
    }

    /** A stored {@code billingservice} row; {@code termination} null leaves the column empty. */
    private static BillingService row(String code, int id, String date, String value, String termination) {
        BillingService row = new BillingService();
        row.setBillingserviceNo(id);
        row.setServiceCode(code);
        row.setRegion("ON");
        row.setValue(value);
        row.setDescription("Stored description");
        row.setBillingserviceDate(BillingDates.serviceDate(date));
        if (termination != null) {
            row.setTerminationDate(BillingDates.serviceDate(termination));
        }
        return row;
    }

    private String datedLine(String code, String effective, String termination, String gpFee) {
        return code + effective + termination
                + gpFee + "00000000000" + "00000000000"
                + "00000000000" + "00000000000" + "\n";
    }

    /** One file line with every fee column given (11 digits, 4 implied decimals). */
    private String feeLine(String code, String gp, String assistantComp, String specialist,
                           String anaesthetist, String nonAnaesthetist) {
        return code + "20260428" + "99999999"
                + gp + assistantComp + specialist + anaesthetist + nonAnaesthetist + "\n";
    }

    /** The proposed rows as code to new price at two decimals, in preview order. */
    private static Map<String, String> prices(FeeScheduleImportResult result) {
        Map<String, String> prices = new LinkedHashMap<>();
        for (FeeScheduleChange change : result.changes()) {
            prices.put(change.feeCode(), change.newPrice().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        }
        return prices;
    }

    private String line(String code, String gpFee) {
        return code + "20260428" + "99999999"
                + gpFee + "00000000000" + "00000000000"
                + "00000000000" + "00000000000" + "\n";
    }
}
