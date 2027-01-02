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
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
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
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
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

    /** Date used for a blank Ministry effective date throughout one request. */
    public LocalDate importDate() {
        return LocalDate.now(clock);
    }

    /**
     * Parse a fixed-width Schedule of Benefits file and compute the change set
     * the operator would apply, without writing to the database.
     */
    @Transactional(readOnly = true)
    public FeeScheduleImportResult preview(InputStream stream, FeeScheduleImportRequest request) {
        List<FeeScheduleChange> changes = new ArrayList<>();
        List<FeeScheduleValidationError> errors = new ArrayList<>();
        LocalDate today = importDate();

        List<FeeScheduleLine> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String rawLine;
            int lineNumber = 0;
            while ((rawLine = reader.readLine()) != null) {
                lineNumber++;
                FeeScheduleLine line = parseLine(rawLine, lineNumber, errors, today);
                if (line == null) {
                    continue;
                }
                lines.add(line);
            }
        } catch (IOException e) {
            MiscUtils.getLogger().error("The Schedule of Benefits could not be read to its end: {}", LogSafe.exceptionTrace(e));
            errors.add(new FeeScheduleValidationError(0, "", "stream", e.getMessage()));
        }

        lines.sort(Comparator.comparing(FeeScheduleLine::serviceDate));
        Map<String, FeeTimeline> timeline = new HashMap<>();
        for (FeeScheduleLine line : lines) {
            changes.addAll(previewLine(line, request, errors, today, timeline));
        }
        return new FeeScheduleImportResult(changes, errors, request.forceUpdate());
    }

    /** Persist every previewed change in order, returning the rows that were applied. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FeeScheduleApplyResult applyAll(List<FeeScheduleChange> changes) {
        LocalDate today = importDate();
        if (!changes.isEmpty()) {
            billingServiceDao.lockForDatedFeeWrite();
        }
        List<FeeScheduleAppliedChange> applied = new ArrayList<>();
        List<FeeScheduleValidationError> errors = new ArrayList<>();
        for (FeeScheduleChange change : changes) {
            addApplied(applied, persistBillingCode(change.feeCode(), change.newPrice(), change.effectiveDate(),
                    change.terminationDate(), change.description(), today, errors));
        }
        return new FeeScheduleApplyResult(applied, errors);
    }

    /** Persist only the subset of preview rows the operator selected on the review page. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FeeScheduleApplyResult applySelected(List<FeeScheduleSelectedChange> changes) {
        LocalDate today = importDate();
        if (!changes.isEmpty()) {
            billingServiceDao.lockForDatedFeeWrite();
        }
        List<FeeScheduleAppliedChange> applied = new ArrayList<>();
        List<FeeScheduleValidationError> errors = new ArrayList<>();
        for (FeeScheduleSelectedChange change : changes) {
            addApplied(applied, persistBillingCode(change.feeCode(), change.newPrice(), change.effectiveDate(),
                    change.terminationDate(), change.description(), today, errors));
        }
        return new FeeScheduleApplyResult(applied, errors);
    }

    private List<FeeScheduleChange> previewLine(FeeScheduleLine line, FeeScheduleImportRequest request,
                                                List<FeeScheduleValidationError> errors, LocalDate today,
                                                Map<String, FeeTimeline> timeline) {
        List<FeeScheduleChange> changes = new ArrayList<>();
        String morePrices = line.pricesSummary();
        String defaultDescription = billingServiceDao.searchDescBillingCode(line.feeCode(), REGION_ON);

        BigDecimal price = primaryFee(line);
        if (price != null) {
            addChange(changes, compareBillingCode(line, "A", price, morePrices,
                    defaultDescription, request, errors, today, timeline));
        }

        BigDecimal technicalFee = suffixFee(line.feeCode(), 'B', line.assistantCompFee(),
                request.updateAssistantFeesValue());
        if (BillingMoney.isNonZero(technicalFee)) {
            addChange(changes, compareBillingCode(line, "B", technicalFee, morePrices,
                    defaultDescription, request, errors, today, timeline));
        }

        BigDecimal professionalFee = suffixFee(line.feeCode(), 'C', line.nonAnaesthetistFee(),
                request.updateAnaesthetistFeesValue());
        if (BillingMoney.isNonZero(professionalFee)) {
            addChange(changes, compareBillingCode(line, "C", professionalFee, morePrices,
                    defaultDescription, request, errors, today, timeline));
        }

        return changes;
    }

    /**
     * An unpriced A on a §4.11 exception gets no proposal, even on a forced import.
     * Its assistant column cannot price A, and zero would overwrite a local fee (#7168).
     */
    private static BigDecimal primaryFee(FeeScheduleLine line) {
        if (BillingMoney.isNonZero(line.gpFee())) {
            return line.gpFee();
        }
        if (BillingMoney.isNonZero(line.specialistFee())) {
            return line.specialistFee();
        }
        if (FeeCodeSuffixExceptions.hasOwnFee(line.feeCode(), 'B')
                || FeeCodeSuffixExceptions.hasOwnFee(line.feeCode(), 'C')) {
            return null;
        }
        return line.assistantCompFee();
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
                                                 List<FeeScheduleValidationError> errors, LocalDate today,
                                                 Map<String, FeeTimeline> timeline) {
        String serviceCode = line.feeCode() + feeType;
        FeeTimeline periods = timeline.computeIfAbsent(serviceCode, this::loadTimeline);
        String effective = line.serviceDate();
        BillingService settings = settingsForDate(periods.projected(), effective);
        BillingService projected = effectiveRow(settings, effective, line.terminationIso());
        int errorsBeforeComparison = errors.size();
        FeeScheduleChange change = comparePeriod(line, serviceCode, fee, morePrices, defaultDescription,
                request, errors, today, periods.projected(), settings, projected);
        if (change != null) {
            updatePeriod(serviceCode, fee, change.description(), effective, line.terminationIso(), settings, projected,
                    ignored -> { }, periods.projected()::add);
        } else if (!request.forceUpdate() && !startsOn(projected, effective) && errors.size() == errorsBeforeComparison) {
            // Earlier proposed rows may be deselected. A different period that still changes the
            // stored schedule needs its own checkbox even when the projected fee already matches.
            BillingService storedSettings = settingsForDate(periods.stored(), effective);
            BillingService stored = effectiveRow(storedSettings, effective, line.terminationIso());
            change = comparePeriod(line, serviceCode, fee, morePrices, defaultDescription,
                    request, errors, today, periods.stored(), storedSettings, stored);
        }
        return change;
    }

    private record FeeTimeline(List<BillingService> stored, List<BillingService> projected) {
    }

    private FeeTimeline loadTimeline(String serviceCode) {
        List<BillingService> stored = ontarioVersions(serviceCode);
        List<BillingService> projected = new ArrayList<>();
        for (BillingService row : stored) {
            BillingService copy = new BillingService();
            org.springframework.beans.BeanUtils.copyProperties(row, copy, "billingserviceNo");
            if (row.getId() != null) {
                copy.setBillingserviceNo(row.getId());
            }
            projected.add(copy);
        }
        return new FeeTimeline(stored, projected);
    }

    private FeeScheduleChange comparePeriod(FeeScheduleLine line, String serviceCode, BigDecimal fee, String morePrices,
                                            String defaultDescription, FeeScheduleImportRequest request,
                                            List<FeeScheduleValidationError> errors, LocalDate today,
                                            List<BillingService> existingServices, BillingService existing,
                                            BillingService reference) {
        // The row already stored for this line's effective date (a re-upload, a future-dated
        // file, or a same-date correction) is what the line is compared with, so it never
        // proposes a second row for that date.
        boolean sameDate = startsOn(reference, line.serviceDate());
        boolean feeNonZero = fee.compareTo(BigDecimal.ZERO) != 0;

        boolean includeMissingPeriod = request.forceUpdate() || request.addNewCodes()
                || (existing != null && request.addChangedCodes());
        if (reference == null && !includeMissingPeriod) {
            return null;
        }
        if (reference == null && !feeNonZero) {
            return null;
        }
        if (protectsPercentageFee(existingServices, existing, today)) {
            // The Ministry file lists percentage premiums (E409, E410) at a $0.01 placeholder;
            // their rate comes from the Schedule of Benefits text, not from this file.
            return null;
        }

        BigDecimal oldPrice = reference == null ? null : parseExistingPrice(reference, serviceCode, line, errors);
        if (reference != null) {
            if (oldPrice == null) {
                return null;
            }
            if (!listedForExistingCode(line, fee, oldPrice, sameDate, reference, request)) {
                return null;
            }
        }

        boolean newCode = reference == null;
        BigDecimal diff = newCode ? null : fee.subtract(oldPrice);
        String description = existing == null || isEmptyDescription(existing.getDescription())
                ? nullToEmpty(defaultDescription)
                : existing.getDescription();

        return new FeeScheduleChange(serviceCode, oldPrice, fee, diff, morePrices, line.effectiveDate(),
                line.terminationDate(), description, existingServices.size(), newCode);
    }

    /**
     * Whether a line for a code that already has a row is proposed under the operator's options.
     *
     * <ul>
     *   <li>A termination with an unchanged fee is listed under every option ("new codes",
     *       "changed fees" and "force"; decision D3-1): leaving it out keeps a terminated code
     *       billable. Against a same-date row any different end date counts; against the predecessor on
     *       the file effective date only an earlier one does, since a later file date cannot reopen a code
     *       the stored row already ends.</li>
     *   <li>A changed fee is listed under "changed fees" or "force", as before.</li>
     *   <li>An unchanged fee and end date is listed only under "force" alone, and never when its
     *       date already has a row: rewriting that row would change nothing.</li>
     * </ul>
     */
    private boolean listedForExistingCode(FeeScheduleLine line, BigDecimal fee, BigDecimal oldPrice,
                                          boolean sameDate, BillingService existing,
                                          FeeScheduleImportRequest request) {
        boolean feeChanged = oldPrice.compareTo(fee) != 0;
        boolean terminationChanged = !feeChanged && (sameDate
                ? !line.terminationIso().equals(storedTermination(existing))
                : line.terminationIso().compareTo(storedTermination(existing)) < 0);
        if (terminationChanged) {
            return request.addNewCodes() || request.addChangedCodes() || request.forceUpdate();
        }
        if (feeChanged) {
            return request.addChangedCodes() || request.forceUpdate();
        }
        if (!OPEN_ENDED.equals(line.terminationIso()) && line.terminationIso().equals(storedTermination(existing))) {
            return false;
        }
        return !sameDate && request.forceUpdate() && !request.addChangedCodes();
    }

    /** Latest start on or before the Ministry date. Duplicate starts resolve to the highest ID. */
    private static BillingService effectiveRow(BillingService period, String effective, String termination) {
        if (period == null || period.getBillingserviceDate() == null) {
            return null;
        }
        String start = BillingDates.formatIsoDate(period.getBillingserviceDate());
        // Retain an exact start for an in-place correction, even if its old end date was wrong.
        // A same-day termination can be a replay of a predecessor already ended at this boundary.
        // A later end date starts a new period here because the predecessor is no longer billable.
        int priorEnd = storedTermination(period).compareTo(effective);
        if (start.compareTo(effective) > 0 || (!start.equals(effective)
                && (priorEnd < 0 || priorEnd == 0 && !effective.equals(termination)))) {
            return null;
        }
        return period;
    }

    private static boolean startsOn(BillingService row, String effective) {
        return row != null && effective.equals(BillingDates.formatIsoDate(row.getBillingserviceDate()));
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
     *   <li>When only the end date changes (same price as the effective predecessor, ending earlier), the
     *       end date is written onto that predecessor instead of starting a new one.</li>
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
                                                        String terminationDate, String description, LocalDate today,
                                                        List<FeeScheduleValidationError> errors) {
        String serviceDate = BillingDates.ohipEffectiveDate(effectiveDate, today);
        String termDate = OhipScheduleDates.terminationDate(terminationDate);
        OhipScheduleDates.validatePeriod(serviceDate, termDate);
        List<BillingService> versions = ontarioVersions(code);
        BillingService settings = settingsForDate(versions, serviceDate);
        BillingService period = effectiveRow(settings, serviceDate, termDate);
        if (protectsPercentageFee(versions, settings, today)) {
            MiscUtils.getLogger().warn("Schedule of Benefits update left percentage code {} unchanged",
                    () -> LogSafe.sanitize(code));
            errors.add(new FeeScheduleValidationError(0, code, "percentage", "The fee is now percentage-based."));
            return null;
        }
        return updatePeriod(code, value, description, serviceDate, termDate, settings, period,
                billingServiceDao::merge, billingServiceDao::persist);
    }

    private FeeScheduleAppliedChange updatePeriod(String code, BigDecimal value, String description,
                                                  String serviceDate, String termDate, BillingService settings,
                                                  BillingService period, Consumer<BillingService> update,
                                                  Consumer<BillingService> insert) {
        FeeScheduleAppliedChange applied =
                new FeeScheduleAppliedChange(code, value, OPEN_ENDED.equals(termDate) ? null : termDate);

        if (startsOn(period, serviceDate)) {
            period.setValue(BillingMoney.format(value));
            period.setTerminationDate(BillingDates.serviceDate(termDate));
            update.accept(period);
            return applied;
        }
        if (period != null && period.getBillingserviceDate() != null && !OPEN_ENDED.equals(termDate)
                && BillingMoney.amountOrZeroLegacyBigDecimal(period.getValue()).compareTo(value) == 0) {
            int endComparison = termDate.compareTo(storedTermination(period));
            if (endComparison == 0) {
                return null;
            }
            if (endComparison < 0) {
                period.setTerminationDate(BillingDates.serviceDate(termDate));
                update.accept(period);
                return applied;
            }
        }

        BillingService billingService = new BillingService();
        billingService.setServiceCode(code);
        billingService.setDescription(description);
        billingService.setValue(BillingMoney.format(value));
        billingService.setBillingserviceDate(BillingDates.serviceDate(serviceDate));
        billingService.setRegion(REGION_ON);
        billingService.setTerminationDate(BillingDates.serviceDate(termDate));
        if (settings == null) {
            billingService.setServiceCompositecode("");
            billingService.setPercentage("");
            billingService.setSpecialty("");
            billingService.setAnaesthesia("00");
            billingService.setGstFlag(false);
            billingService.setSliFlag(false);
        } else {
            billingService.setServiceCompositecode(nullToEmpty(settings.getServiceCompositecode()));
            billingService.setPercentage(nullToEmpty(settings.getPercentage()));
            billingService.setSpecialty(nullToEmpty(settings.getSpecialty()));
            billingService.setAnaesthesia(settings.getAnaesthesia() == null ? "00" : settings.getAnaesthesia());
            billingService.setDisplayStyle(settings.getDisplayStyle());
            billingService.setGstFlag(Boolean.TRUE.equals(settings.getGstFlag()));
            billingService.setSliFlag(Boolean.TRUE.equals(settings.getSliFlag()));
        }
        insert.accept(billingService);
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

    private FeeScheduleLine parseLine(String rawLine, int lineNumber, List<FeeScheduleValidationError> errors, LocalDate today) {
        if (rawLine == null || rawLine.length() != 75) {
            errors.add(new FeeScheduleValidationError(lineNumber, rawLine, "line",
                    "Expected fixed-width fee schedule line with 75 characters"));
            return null;
        }

        try {
            String feeCode = rawLine.substring(0, 4);
            if (!feeCode.matches("[A-Za-z0-9_]{4}")) {
                throw new IllegalArgumentException("Invalid fee code in the first four columns");
            }
            String effectiveDate = rawLine.substring(4, 12);
            String terminationDate = rawLine.substring(12, 20);
            String start = fileDate("effective date", effectiveDate,
                    raw -> BillingDates.ohipEffectiveDate(raw, today));
            String end = fileDate("termination date", terminationDate, OhipScheduleDates::terminationDate);
            OhipScheduleDates.validatePeriod(start, end);
            return new FeeScheduleLine(
                    lineNumber,
                    rawLine,
                    feeCode,
                    start.replace("-", ""),
                    terminationDate,
                    start, end,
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

    private List<BillingService> ontarioVersions(String code) {
        return billingServiceDao.findByServiceCode(code).stream()
                .filter(row -> BillingOnConstants.isOntarioRegion(row.getRegion()))
                .toList();
    }

    /** The file cannot price an exact code that is percentage-based now or on the file date. */
    private static boolean protectsPercentageFee(List<BillingService> versions, BillingService settings, LocalDate today) {
        return isPercentageCode(settings) || isPercentageCode(latest(versions, BillingDates.serviceDate(today.toString())));
    }

    /** Carry settings from the latest exact version through the file date, even across a billing gap.
     * If every version starts later, the latest exact version supplies settings only. */
    private static BillingService settingsForDate(List<BillingService> versions, String effective) {
        BillingService previous = latest(versions, BillingDates.serviceDate(effective));
        return previous != null ? previous : latest(versions, null);
    }

    private static BillingService latest(List<BillingService> versions, Date asOf) {
        return versions.stream()
                .filter(row -> asOf == null || (row.getBillingserviceDate() != null && !row.getBillingserviceDate().after(asOf)))
                .max(Comparator.comparing(BillingService::getBillingserviceDate, Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(BillingService::getId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .orElse(null);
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
