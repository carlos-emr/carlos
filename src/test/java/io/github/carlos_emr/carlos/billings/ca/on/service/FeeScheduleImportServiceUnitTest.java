/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import io.github.carlos_emr.carlos.billings.ca.on.BillingDates;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleApplyResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportRequest;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleSelectedChange;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code FeeScheduleImportService} preview/apply parsing and validation rules. */
@DisplayName("Fee schedule import service")
@Tag("unit")
@Tag("billing")
class FeeScheduleImportServiceUnitTest {

    @Test
    void shouldPreviewNewCode_withTypedChangeAndExactMoneyParsing() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findMostRecentByServiceCode("A001A")).thenReturn(Collections.emptyList());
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
        existing.setValue("1.005");
        existing.setDescription("Existing description");
        existing.setBillingserviceDate(Date.from(Instant.parse("2026-04-27T00:00:00Z")));
        when(billingServiceDao.findMostRecentByServiceCode("A001A")).thenReturn(List.of(existing));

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
        existing.setValue("not-money");
        existing.setDescription("Existing description");
        existing.setBillingserviceDate(Date.from(Instant.parse("2026-04-27T00:00:00Z")));
        when(billingServiceDao.findMostRecentByServiceCode("A001A")).thenReturn(List.of(existing));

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
        existing.setValue("1.00");
        existing.setDescription("Existing description");
        when(billingServiceDao.findMostRecentByServiceCode("A001A")).thenReturn(List.of(existing));

        FeeScheduleImportService service = newService(billingServiceDao);

        FeeScheduleImportResult result = service.preview(stream(line("A001", "00000020000")),
                new FeeScheduleImportRequest(false, true, false, null, null));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(result.changes()).singleElement()
                .satisfies(change -> assertThat(change.newPrice()).isEqualByComparingTo("2.00"));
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
    void shouldLeavePercentagePremiumOutOfThePreview_whenTheFileListsItsPlaceholderPrice() {
        // The Ministry file lists E409 (+50%) at $0.01; the rate is in the Schedule of Benefits text.
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findMostRecentByServiceCode("E409A")).thenReturn(List.of(percentagePremium()));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(stream(line("E409", "00000000001")),
                new FeeScheduleImportRequest(true, true, true, null, null));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldWriteNoRowForAPercentagePremium_whenOneIsPostedBackByHand() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findMostRecentByServiceCode("E409A")).thenReturn(List.of(percentagePremium()));

        FeeScheduleApplyResult result = newService(billingServiceDao).applySelected(List.of(
                FeeScheduleSelectedChange.fromSubmittedValue("E409A|0.01|20260428|99999999|Evening premium")));

        assertThat(result.changes()).isEmpty();
        verify(billingServiceDao, never()).persist(any(BillingService.class));
    }

    @Test
    void shouldCarryTheCodeSettingsForward_whenANewPriceIsApplied() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService current = new BillingService();
        current.setServiceCode("G104A");
        current.setServiceCompositecode("C1");
        current.setValue("19.05");
        current.setPercentage("1.20");
        current.setSpecialty("00");
        current.setAnaesthesia("05");
        current.setDisplayStyle(3);
        current.setGstFlag(true);
        current.setSliFlag(true);
        when(billingServiceDao.findMostRecentByServiceCode("G104A")).thenReturn(List.of(current));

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
        when(billingServiceDao.findMostRecentByServiceCode("A001A")).thenReturn(Collections.emptyList());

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
        BillingService stored = row(1, "2026-04-28", "1.01", "9999-12-31");
        when(billingServiceDao.findMostRecentByServiceCode("A001A")).thenReturn(List.of(stored));
        when(billingServiceDao.findByServiceCodeAndDate("A001A", BillingDates.serviceDate("2026-04-28")))
                .thenReturn(List.of(stored));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A001", "20260428", "99999999", "00000010050")),
                new FeeScheduleImportRequest(true, true, true, null, null));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldNotProposeASecondRow_whenAFutureDatedFileIsUploadedAgain() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findMostRecentByServiceCode("A001A"))
                .thenReturn(List.of(row(1, "2026-04-01", "1.01", null)));
        when(billingServiceDao.findByServiceCodeAndDate("A001A", BillingDates.serviceDate("2027-04-01")))
                .thenReturn(List.of(row(2, "2027-04-01", "2.00", null)));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A001", "20270401", "99999999", "00000020000")),
                new FeeScheduleImportRequest(true, true, false, null, null));

        assertThat(result.validationErrors()).isEmpty();
        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldLeaveOutAnUnchangedFee_whenShowingOnlyChangedFees() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findMostRecentByServiceCode("A001A"))
                .thenReturn(List.of(row(1, "2026-04-01", "1.01", null)));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A001", "20260428", "99999999", "00000010050")),
                new FeeScheduleImportRequest(false, true, false, null, null));

        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldProposeAForcedRewrite_whenOnlyForceIsChosen() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findMostRecentByServiceCode("A001A"))
                .thenReturn(List.of(row(1, "2026-04-01", "1.01", null)));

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
        BillingService stored = row(1, "2025-06-01", "16.55", null);
        when(billingServiceDao.findMostRecentByServiceCode("A765A")).thenReturn(List.of(stored));
        when(billingServiceDao.findByServiceCodeAndDate("A765A", BillingDates.serviceDate("2025-06-01")))
                .thenReturn(List.of(stored));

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
        when(billingServiceDao.findMostRecentByServiceCode("A765A"))
                .thenReturn(List.of(row(1, "2025-06-01", "16.55", null)));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A765", "20250601", "20260400", "00000165500")),
                new FeeScheduleImportRequest(false, false, false, null, null));

        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldProposeTermination_whenTheCurrentRowHasAnEarlierDate() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findMostRecentByServiceCode("A765A"))
                .thenReturn(List.of(row(1, "2024-04-01", "16.55", null)));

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
        when(billingServiceDao.findMostRecentByServiceCode("A765A"))
                .thenReturn(List.of(row(1, "2024-04-01", "16.55", "2026-01-01")));

        FeeScheduleImportResult result = newService(billingServiceDao).preview(
                stream(datedLine("A765", "20250601", "20260400", "00000165500")),
                new FeeScheduleImportRequest(true, true, false, null, null));

        assertThat(result.changes()).isEmpty();
    }

    @Test
    void shouldProposeCorrection_whenTheSameEffectiveDateCarriesANewFee() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService stored = row(1, "2026-04-28", "1.01", null);
        when(billingServiceDao.findMostRecentByServiceCode("A001A")).thenReturn(List.of(stored));
        when(billingServiceDao.findByServiceCodeAndDate("A001A", BillingDates.serviceDate("2026-04-28")))
                .thenReturn(List.of(stored));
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
    void shouldFindTheSameDateRow_throughTheCurrentRowWhenTheDateLookupIsEmpty() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        when(billingServiceDao.findMostRecentByServiceCode("A001A"))
                .thenReturn(List.of(row(1, "2026-04-28", "1.01", null)));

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
        when(billingServiceDao.findMostRecentByServiceCode("E409A")).thenReturn(Collections.emptyList());
        when(billingServiceDao.findByServiceCodeAndDate("E409A", BillingDates.serviceDate("2027-04-01")))
                .thenReturn(List.of(premium));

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
        when(billingServiceDao.findMostRecentByServiceCode("A001A")).thenReturn(Collections.emptyList());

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
        BillingService stored = row(4, "2025-06-01", "16.55", null);
        stored.setDescription("Stored description");
        when(billingServiceDao.findByServiceCodeAndDate("A765A", BillingDates.serviceDate("2025-06-01")))
                .thenReturn(List.of(stored));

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
        BillingService older = row(5, "2026-04-28", "1.01", null);
        BillingService newer = row(9, "2026-04-28", "1.01", null);
        BillingService middle = row(7, "2026-04-28", "1.01", null);
        // The newest row sits neither first nor last, so neither end of the list passes by chance.
        when(billingServiceDao.findByServiceCodeAndDate("A001A", BillingDates.serviceDate("2026-04-28")))
                .thenReturn(List.of(older, newer, middle));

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

    @Test
    void shouldWriteTerminationOntoCurrentRow_whenOnlyTheTerminationChanges() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService current = row(3, "2024-04-01", "16.55", null);
        when(billingServiceDao.findMostRecentByServiceCode("A765A")).thenReturn(List.of(current));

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
        BillingService current = row(3, "2024-04-01", "16.55", null);
        when(billingServiceDao.findMostRecentByServiceCode("A765A")).thenReturn(List.of(current));

        newService(billingServiceDao).applySelected(List.of(
                FeeScheduleSelectedChange.fromSubmittedValue("A765A|16.55|20250601|99999999|Desc")));

        verify(billingServiceDao).persist(any(BillingService.class));
        verify(billingServiceDao, never()).merge(any(BillingService.class));
    }

    @Test
    void shouldInsertANewRow_whenTheNewPriceAlsoCarriesATermination() {
        // A price change is a new dated row even when the file also ends the code.
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        BillingService current = row(3, "2024-04-01", "16.55", null);
        when(billingServiceDao.findMostRecentByServiceCode("A765A")).thenReturn(List.of(current));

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
        when(billingServiceDao.findByServiceCodeAndDate("E409A", BillingDates.serviceDate("2026-04-28")))
                .thenReturn(List.of(premium));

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
        when(billingServiceDao.findMostRecentByServiceCode("A765A"))
                .thenReturn(List.of(row(3, "2024-04-01", "16.55", null)));
        ArgumentCaptor<BillingService> captor = ArgumentCaptor.forClass(BillingService.class);
        doAnswer(invocation -> {
            ((BillingService) invocation.getArgument(0)).setBillingserviceNo(10);
            return null;
        }).when(billingServiceDao).persist(captor.capture());
        FeeScheduleImportService service = newService(billingServiceDao);
        String posted = "A765A|17.00|20250601|99999999|Desc";

        service.applySelected(List.of(FeeScheduleSelectedChange.fromSubmittedValue(posted)));
        BillingService inserted = captor.getValue();
        when(billingServiceDao.findByServiceCodeAndDate("A765A", BillingDates.serviceDate("2025-06-01")))
                .thenReturn(List.of(inserted));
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
        BillingService stored = row(4, "2025-06-01", "16.55", null);
        when(billingServiceDao.findMostRecentByServiceCode("A765A")).thenReturn(List.of(stored));
        when(billingServiceDao.findByServiceCodeAndDate("A765A", BillingDates.serviceDate("2025-06-01")))
                .thenReturn(List.of(stored));
        when(billingServiceDao.findMostRecentByServiceCode("E409A")).thenReturn(List.of(percentagePremium()));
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
                Map.entry("J102A", "26.00"), Map.entry("J102B", "26.00"), Map.entry("J102C", "28.50"));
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
                Map.entry("J102A", "26.00"), Map.entry("J102B", "26.00"), Map.entry("J102C", "28.50"));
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
                Map.entry("X001A", "37.40"), Map.entry("X001B", "37.40"), Map.entry("X001C", "14.45"));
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
        when(billingServiceDao.findMostRecentByServiceCode("J102B"))
                .thenReturn(List.of(row(7, "2026-04-01", "5.00", null)));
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
        when(billingServiceDao.findMostRecentByServiceCode("J102C"))
                .thenReturn(List.of(row(8, "2026-04-01", "7.00", null)));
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
    private static BillingService row(int id, String date, String value, String termination) {
        BillingService row = new BillingService();
        row.setBillingserviceNo(id);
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
