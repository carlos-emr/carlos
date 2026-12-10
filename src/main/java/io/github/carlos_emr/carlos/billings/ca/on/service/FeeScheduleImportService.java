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
import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;
import io.github.carlos_emr.carlos.billings.ca.on.FeeCodeSuffixExceptions;
import io.github.carlos_emr.carlos.billings.ca.on.OhipScheduleDates;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleAppliedChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleApplyResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportRequest;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleSelectedChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleValidationError;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;
/**
 * Preview/apply service for Ontario Schedule of Benefits fee uploads.
 *
 * <p>The workflow is deliberately two-phase: preview parses the fixed-width
 * ministry file and computes deltas without writing, then apply persists only
 * the operator-approved changes back into {@code billing_service}.</p>
 *
 * <p><b>One row per code and effective date (#7154 D3).</b> A file line whose effective date
 * already has a stored row is compared with that row, not with the row in force today: the
 * same file uploaded again, or a future-dated file uploaded twice, proposes nothing, and a
 * same-date fee or termination correction updates that row in place instead of adding a
 * second row for the date (OSCAR 00d5ad70c4 added the date check to stop such duplicates).
 * A Ministry termination with an unchanged fee is written onto the stored row, so a
 * terminated code stops being billable.</p>
 */
@Service
public class FeeScheduleImportService {
    private static final String REGION_ON = "ON";
    /** How an open-ended row ({@code 99999999} in the file, NULL in legacy rows) is compared. */
    private static final String OPEN_ENDED = "9999-12-31";

    private final BillingServiceDao billingServiceDao;
    private final Clock clock;

    @Autowired
    public FeeScheduleImportService(BillingServiceDao billingServiceDao) {
        this(billingServiceDao, Clock.systemDefaultZone());
    }

    FeeScheduleImportService(BillingServiceDao billingServiceDao, Clock clock) {
        this.billingServiceDao = Objects.requireNonNull(billingServiceDao, "billingServiceDao");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Parse a fixed-width Schedule of Benefits file and compute the change set
     * the operator would apply, without writing to the database.
     */
    @Transactional(readOnly = true)
    public FeeScheduleImportResult preview(InputStream stream, FeeScheduleImportRequest request) {
        List<FeeScheduleChange> changes = new ArrayList<>();
        List<FeeScheduleValidationError> errors = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String rawLine;
            int lineNumber = 0;
            while ((rawLine = reader.readLine()) != null) {
                lineNumber++;
                FeeScheduleLine line = parseLine(rawLine, lineNumber, errors);
                if (line == null) {
                    continue;
                }
                changes.addAll(previewLine(line, request, errors));
            }
        } catch (IOException e) {
            MiscUtils.getLogger().error("SOB Upload error", e);
            errors.add(new FeeScheduleValidationError(0, "", "stream", e.getMessage()));
        }

        return new FeeScheduleImportResult(changes, errors, request.forceUpdate());
    }

    /** Persist every previewed change in order, returning the rows that were applied. */
    @Transactional
    public FeeScheduleApplyResult applyAll(List<FeeScheduleChange> changes) {
        List<FeeScheduleAppliedChange> applied = new ArrayList<>();
        for (FeeScheduleChange change : changes) {
            addApplied(applied, persistBillingCode(change.feeCode(), change.newPrice(), change.effectiveDate(),
                    change.terminationDate(), change.description()));
        }
        return new FeeScheduleApplyResult(applied, List.of());
    }

    /** Persist only the subset of preview rows the operator selected on the review page. */
    @Transactional
    public FeeScheduleApplyResult applySelected(List<FeeScheduleSelectedChange> changes) {
        List<FeeScheduleAppliedChange> applied = new ArrayList<>();
        for (FeeScheduleSelectedChange change : changes) {
            addApplied(applied, persistBillingCode(change.feeCode(), change.newPrice(), change.effectiveDate(),
                    change.terminationDate(), change.description()));
        }
        return new FeeScheduleApplyResult(applied, List.of());
    }

    private List<FeeScheduleChange> previewLine(FeeScheduleLine line, FeeScheduleImportRequest request,
                                                List<FeeScheduleValidationError> errors) {
        List<FeeScheduleChange> changes = new ArrayList<>();
        String morePrices = line.pricesSummary();
        String defaultDescription = billingServiceDao.searchDescBillingCode(line.feeCode(), REGION_ON);

        BigDecimal newPrice = firstNonZero(line.gpFee(), line.specialistFee(), line.assistantCompFee());
        addChange(changes, compareBillingCode(line, "A", newPrice, morePrices, defaultDescription, request, errors));

        BigDecimal technicalFee = suffixFee(line.feeCode(), 'B', line.assistantCompFee(),
                request.updateAssistantFeesValue());
        if (BillingMoney.isNonZero(technicalFee)) {
            addChange(changes, compareBillingCode(line, "B", technicalFee, morePrices,
                    defaultDescription, request, errors));
        }

        BigDecimal professionalFee = suffixFee(line.feeCode(), 'C', line.nonAnaesthetistFee(),
                request.updateAnaesthetistFeesValue());
        if (BillingMoney.isNonZero(professionalFee)) {
            addChange(changes, compareBillingCode(line, "C", professionalFee, morePrices,
                    defaultDescription, request, errors));
        }

        return changes;
    }

    /**
     * The fee a B or C row is proposed at (#7154 D2). A Schedule of Benefits section 4.11
     * exception ({@link FeeCodeSuffixExceptions}) takes the file's own amount, even when the
     * operator left the flat-fee box empty, and gets no row when the file gives none; the
     * operator's flat value never stands in for it. Every other code takes the flat value, as
     * before: its file columns hold base units priced at the unit fee, not one claim's fee.
     *
     * <p>The file amounts are positions 32-42 (B) and 65-75 (C). No published record layout was
     * available; both columns equal the Schedule of Facility Costs technical fee and the Schedule
     * of Benefits professional fee for every exception code sampled (see
     * {@code docs/billing-ontario-module.md}).</p>
     *
     * <p>{@code parseLine} reads every file amount already rounded HALF_UP to the stored two
     * decimals, so a sub-cent placeholder (X411C lists $0.0001) reads as 0.00 and gets no row,
     * never a row stored at 0.00.</p>
     */
    private static BigDecimal suffixFee(String feeCode, char suffix, BigDecimal fileFee, BigDecimal flatFee) {
        return FeeCodeSuffixExceptions.hasOwnFee(feeCode, suffix) ? fileFee : flatFee;
    }

    private FeeScheduleChange compareBillingCode(FeeScheduleLine line, String feeType, BigDecimal fee,
                                                 String morePrices, String defaultDescription,
                                                 FeeScheduleImportRequest request,
                                                 List<FeeScheduleValidationError> errors) {
        String serviceCode = line.feeCode() + feeType;
        List<BillingService> existingServices = billingServiceDao.findMostRecentByServiceCode(serviceCode);
        BillingService existing = latest(existingServices);
        // The row already stored for this line's effective date (a re-upload, a future-dated
        // file, or a same-date correction) is what the line is compared with, so it never
        // proposes a second row for that date.
        BillingService sameDate = sameDateRow(serviceCode, line.serviceDate(), existing);
        BillingService reference = sameDate != null ? sameDate : existing;
        boolean feeNonZero = fee.compareTo(BigDecimal.ZERO) != 0;

        if (reference == null && !request.forceUpdate() && !request.addNewCodes()) {
            return null;
        }
        if (reference == null && !feeNonZero) {
            return null;
        }
        if (isPercentageCode(existing) || isPercentageCode(sameDate)) {
            // The Ministry file lists percentage premiums (E409, E410) at a $0.01 placeholder;
            // their rate comes from the Schedule of Benefits text, not from this file.
            return null;
        }

        BigDecimal oldPrice = reference == null ? null : parseExistingPrice(reference, serviceCode, line, errors);
        if (reference != null) {
            if (oldPrice == null) {
                return null;
            }
            if (!listedForExistingCode(line, fee, oldPrice, sameDate, existing, request)) {
                return null;
            }
        }

        boolean newCode = reference == null;
        BigDecimal diff = newCode ? null : fee.subtract(oldPrice);
        String description = newCode || isEmptyDescription(reference.getDescription())
                ? nullToEmpty(defaultDescription)
                : reference.getDescription();

        return new FeeScheduleChange(serviceCode, oldPrice, fee, diff, morePrices, line.effectiveDate(),
                line.terminationDate(), description, existingServices.size(), newCode);
    }

    /**
     * Whether a line for a code that already has a row is proposed under the operator's options.
     *
     * <ul>
     *   <li>A termination with an unchanged fee is listed under every option ("new codes",
     *       "changed fees" and "force"; decision D3-1): leaving it out keeps a terminated code
     *       billable. Against a same-date row any different end date counts; against the row in
     *       force today only an earlier one does, since a later file date cannot reopen a code
     *       the stored row already ends.</li>
     *   <li>A changed fee is listed under "changed fees" or "force", as before.</li>
     *   <li>An unchanged fee and end date is listed only under "force" alone, and never when its
     *       date already has a row: rewriting that row would change nothing.</li>
     * </ul>
     */
    private boolean listedForExistingCode(FeeScheduleLine line, BigDecimal fee, BigDecimal oldPrice,
                                          BillingService sameDate, BillingService existing,
                                          FeeScheduleImportRequest request) {
        boolean feeChanged = oldPrice.compareTo(fee) != 0;
        boolean terminationChanged = !feeChanged && (sameDate != null
                ? !line.terminationIso().equals(storedTermination(sameDate))
                : line.terminationIso().compareTo(storedTermination(existing)) < 0);
        if (terminationChanged) {
            return request.addNewCodes() || request.addChangedCodes() || request.forceUpdate();
        }
        if (feeChanged) {
            return request.addChangedCodes() || request.forceUpdate();
        }
        return sameDate == null && request.forceUpdate() && !request.addChangedCodes();
    }

    /**
     * The stored row for {@code code} that starts on {@code isoDate}: the newest (highest id) of
     * the rows the date lookup finds, else {@code current} when it starts on that date, else
     * {@code null}. Rows created twice for one date by older imports are resolved to the newest,
     * the one a later lookup most likely reads.
     */
    private BillingService sameDateRow(String code, String isoDate, BillingService current) {
        List<BillingService> rows = billingServiceDao.findByServiceCodeAndDate(code, BillingDates.serviceDate(isoDate));
        if (!rows.isEmpty()) {
            return rows.stream()
                    .max(Comparator.comparing(BillingService::getId, Comparator.nullsFirst(Comparator.naturalOrder())))
                    .orElseThrow();
        }
        if (current != null && isoDate.equals(BillingDates.formatIsoDate(current.getBillingserviceDate()))) {
            return current;
        }
        return null;
    }

    /** A row's end date as ISO text; a NULL legacy termination is open-ended. */
    private static String storedTermination(BillingService row) {
        return row.getTerminationDate() == null ? OPEN_ENDED : BillingDates.formatIsoDate(row.getTerminationDate());
    }

    private BigDecimal parseExistingPrice(BillingService existing, String serviceCode, FeeScheduleLine line,
                                          List<FeeScheduleValidationError> errors) {
        try {
            return BillingMoney.parseNonNegativeAmount(existing.getValue(), "existingValue");
        } catch (io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException e) {
            errors.add(new FeeScheduleValidationError(line.lineNumber(), line.rawLine(), "existingValue",
                    "Existing billing_service value for " + serviceCode + " is malformed"));
            return null;
        }
    }

    /**
     * Writes one applied change to {@code billingservice}.
     *
     * <ul>
     *   <li>When a row already starts on the change's effective date (the newest, if several),
     *       that row takes the new price and end date in place; its description and settings are
     *       left alone. Posting the same change twice therefore writes one row.</li>
     *   <li>When only the end date changes (same price as the current row, ending earlier), the
     *       end date is written onto the current row instead of starting a new one.</li>
     *   <li>Otherwise a new row is inserted with the new price, effective from the effective
     *       date.</li>
     * </ul>
     *
     * <p>The Ministry file carries only prices and dates. Everything else about the code is
     * CARLOS's own setting and is carried forward from the code's current row: the percentage
     * (premium rate), whether a service location indicator is required (SLI), whether GST
     * applies, the anaesthesia, specialty and composite-code fields and the display style. The
     * bill form reads them from the latest row, so writing defaults here would quietly drop an
     * SLI requirement or a GST flag the day a new price takes effect. A code with no current row
     * gets the defaults.</p>
     *
     * <p>A percentage premium is never written: its rate is not in the Ministry file, which lists
     * it at a $0.01 placeholder, and a row with that price would turn it into a $0.01 flat-fee
     * code. The preview leaves such codes out; this also refuses one posted back by hand.</p>
     *
     * @return the applied change, or {@code null} when nothing was written
     */
    private FeeScheduleAppliedChange persistBillingCode(String code, BigDecimal value, String effectiveDate,
                                                        String terminationDate, String description) {
        BillingService current = latest(billingServiceDao.findMostRecentByServiceCode(code));
        LocalDate today = LocalDate.now(clock);
        String serviceDate = BillingDates.ohipEffectiveDate(effectiveDate, today);
        String termDate = OhipScheduleDates.terminationDate(terminationDate);
        BillingService sameDate = sameDateRow(code, serviceDate, current);
        if (isPercentageCode(current) || isPercentageCode(sameDate)) {
            MiscUtils.getLogger().warn("Schedule of Benefits update left percentage code {} unchanged",
                    LogSafe.sanitize(code));
            return null;
        }
        FeeScheduleAppliedChange applied =
                new FeeScheduleAppliedChange(code, value, OPEN_ENDED.equals(termDate) ? null : termDate);

        if (sameDate != null) {
            sameDate.setValue(BillingMoney.format(value));
            sameDate.setTerminationDate(BillingDates.serviceDate(termDate));
            billingServiceDao.merge(sameDate);
            return applied;
        }
        if (current != null
                && BillingMoney.amountOrZeroLegacyBigDecimal(current.getValue()).compareTo(value) == 0
                && termDate.compareTo(storedTermination(current)) < 0) {
            current.setTerminationDate(BillingDates.serviceDate(termDate));
            billingServiceDao.merge(current);
            return applied;
        }

        BillingService billingService = new BillingService();
        billingService.setServiceCode(code);
        billingService.setDescription(description);
        billingService.setValue(BillingMoney.format(value));
        billingService.setBillingserviceDate(BillingDates.serviceDate(serviceDate));
        billingService.setRegion(REGION_ON);
        billingService.setTerminationDate(BillingDates.serviceDate(termDate));
        if (current == null) {
            billingService.setServiceCompositecode("");
            billingService.setPercentage("");
            billingService.setSpecialty("");
            billingService.setAnaesthesia("00");
            billingService.setGstFlag(false);
            billingService.setSliFlag(false);
        } else {
            billingService.setServiceCompositecode(nullToEmpty(current.getServiceCompositecode()));
            billingService.setPercentage(nullToEmpty(current.getPercentage()));
            billingService.setSpecialty(nullToEmpty(current.getSpecialty()));
            billingService.setAnaesthesia(current.getAnaesthesia() == null ? "00" : current.getAnaesthesia());
            billingService.setDisplayStyle(current.getDisplayStyle());
            billingService.setGstFlag(Boolean.TRUE.equals(current.getGstFlag()));
            billingService.setSliFlag(Boolean.TRUE.equals(current.getSliFlag()));
        }
        billingServiceDao.persist(billingService);
        return applied;
    }

    /**
     * Whether a {@code billingservice} row is a percentage premium (E409A, E410A): stored with no
     * price, its rate in the percentage column. This is the test the bill review uses to price
     * such a code as a share of the other codes ({@code BillingReviewLoader}).
     */
    static boolean isPercentageCode(BillingService service) {
        if (service == null) {
            return false;
        }
        String value = service.getValue();
        return ".00".equals(value) || "".equals(value);
    }

    private FeeScheduleLine parseLine(String rawLine, int lineNumber, List<FeeScheduleValidationError> errors) {
        if (rawLine == null || rawLine.length() != 75) {
            errors.add(new FeeScheduleValidationError(lineNumber, rawLine, "line",
                    "Expected fixed-width fee schedule line with 75 characters"));
            return null;
        }

        try {
            String effectiveDate = rawLine.substring(4, 12);
            String terminationDate = rawLine.substring(12, 20);
            return new FeeScheduleLine(
                    lineNumber,
                    rawLine,
                    rawLine.substring(0, 4),
                    effectiveDate,
                    terminationDate,
                    // ISO forms of the two dates: a date that is not a date (20261301) fails
                    // here and is reported as a "line" error naming the column, never at
                    // apply time.
                    fileDate("effective date", effectiveDate,
                            raw -> BillingDates.ohipEffectiveDate(raw, LocalDate.now(clock))),
                    fileDate("termination date", terminationDate, OhipScheduleDates::terminationDate),
                    BillingMoney.ohipFeeAmountLegacyBigDecimal(rawLine.substring(20, 31)),
                    BillingMoney.ohipFeeAmountLegacyBigDecimal(rawLine.substring(31, 42)),
                    BillingMoney.ohipFeeAmountLegacyBigDecimal(rawLine.substring(42, 53)),
                    BillingMoney.ohipFeeAmountLegacyBigDecimal(rawLine.substring(53, 64)),
                    BillingMoney.ohipFeeAmountLegacyBigDecimal(rawLine.substring(64, 75)));
        } catch (RuntimeException e) {
            // The expected cases are NumberFormatException from BillingMoney.ohipFeeAmountLegacyBigDecimal
            // and IllegalArgumentException from a malformed effective or termination date;
            // the catch is intentionally broad in case either contract drifts.
            // Log the line number + exception type so unknown failure modes remain
            // debuggable instead of disappearing into the validation-error bag.
            MiscUtils.getLogger().warn("Schedule of Benefits line {} failed to parse ({})",
                    lineNumber, e.getClass().getSimpleName(), e);
            errors.add(new FeeScheduleValidationError(lineNumber, rawLine, "line", e.getMessage()));
            return null;
        }
    }

    /**
     * Parses one date column of a file line, restating a failure so the upload page can say
     * which column of which line is wrong (the parsers' own messages name neither).
     */
    private static String fileDate(String column, String raw, UnaryOperator<String> parser) {
        try {
            return parser.apply(raw);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("The " + column + " " + LogSafe.sanitizeForDisplay(raw)
                    + " is not a yyyyMMdd date", e);
        }
    }

    private BigDecimal firstNonZero(BigDecimal first, BigDecimal second, BigDecimal third) {
        if (first.compareTo(BigDecimal.ZERO) != 0) {
            return first;
        }
        if (second.compareTo(BigDecimal.ZERO) != 0) {
            return second;
        }
        return third;
    }

    private BillingService latest(List<BillingService> services) {
        return services == null || services.isEmpty() ? null : services.get(services.size() - 1);
    }

    private void addApplied(List<FeeScheduleAppliedChange> applied, FeeScheduleAppliedChange change) {
        if (change != null) {
            applied.add(change);
        }
    }

    private void addChange(List<FeeScheduleChange> changes, FeeScheduleChange change) {
        if (change != null) {
            changes.add(change);
        }
    }

    private boolean isEmptyDescription(String description) {
        return description == null || description.trim().isEmpty() || "----".equals(description.trim());
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private record FeeScheduleLine(
            int lineNumber,
            String rawLine,
            String feeCode,
            String effectiveDate,
            String terminationDate,
            String serviceDate,
            String terminationIso,
            BigDecimal gpFee,
            BigDecimal assistantCompFee,
            BigDecimal specialistFee,
            BigDecimal anaesthetistFee,
            BigDecimal nonAnaesthetistFee) {

        private String pricesSummary() {
            return "(gp.:" + gpFee +
                    ")  (asst.:" + assistantCompFee +
                    ")  (spec.:" + specialistFee +
                    ")  (anaes:" + anaesthetistFee +
                    ")  (non-a:" + nonAnaesthetistFee + ")";
        }
    }
}
