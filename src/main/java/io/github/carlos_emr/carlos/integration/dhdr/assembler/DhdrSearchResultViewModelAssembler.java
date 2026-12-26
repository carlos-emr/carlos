/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.assembler;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAmount;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrDispenseEvent;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrDosage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrFrequency;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrOutcomeIssue;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPharmacy;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPrescriber;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchPeriod;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import io.github.carlos_emr.carlos.integration.dhdr.dto.EmrMedicationRecord;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrEmrMedicationLoader;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrPatientIdentityLoader;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrDisplayDates;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrMessages;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrRegulatoryBodies;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrEventPatient;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrEventRow;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrFilterOptions;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrNotice;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrSearchResultViewModel;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.EmrMedicationRow;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Turns the result of a DHDR search into what the page's results region shows (plan sections 5.2
 * and 12): the notices, the identity comparison, the drug and service events with their group
 * keys and filter values, and the patient's CARLOS prescriptions for the comparative views.
 *
 * <p>Presentation only: it reads the CARLOS patient and prescriptions through their loaders and
 * writes nothing. The wording OntarioMD mandates is taken from {@link DhdrMessages} as it is;
 * every other text comes from the language bundle.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrSearchResultViewModelAssembler {

    /** Offered by a notice: search the same period again. */
    public static final String TRY_AGAIN = "TRY_AGAIN";
    /** Offered by a notice: connect ONE ID and search again. */
    public static final String CONNECT = "CONNECT";
    /** Offered by a notice: open CARLOS's ONE ID organisation picker. */
    public static final String PICK_ORGANISATION = "PICK_ORGANISATION";

    private static final String KEY = "dhdr.history.";
    private static final String DRUG_CATEGORY = "drug";
    private static final String SERVICE_CATEGORY = "service";
    private static final String JOINER = "; ";
    /** Holds the place of a value one of several dosage instructions lacks. */
    private static final String NO_VALUE = "\u2014";

    private final DhdrPatientIdentityLoader identityLoader;
    private final DhdrEmrMedicationLoader medicationLoader;

    /**
     * @param identityLoader   DhdrPatientIdentityLoader reads the CARLOS patient
     * @param medicationLoader DhdrEmrMedicationLoader reads the CARLOS prescriptions
     */
    public DhdrSearchResultViewModelAssembler(
            DhdrPatientIdentityLoader identityLoader, DhdrEmrMedicationLoader medicationLoader) {
        this.identityLoader = Objects.requireNonNull(identityLoader, "identityLoader");
        this.medicationLoader = Objects.requireNonNull(medicationLoader, "medicationLoader");
    }

    /**
     * @param result        DhdrSearchResult how the search ended
     * @param demographicNo int the patient searched for
     * @param bundle        ResourceBundle the page's language bundle
     * @param zone          ZoneId the clinic's time zone
     * @param today         LocalDate today's date at the clinic
     * @return DhdrSearchResultViewModel the reply for the page
     */
    public DhdrSearchResultViewModel assemble(
            DhdrSearchResult result, int demographicNo, ResourceBundle bundle, ZoneId zone, LocalDate today) {
        Objects.requireNonNull(result, "result");
        DhdrSearchOutcome outcome = result.outcome();
        String at = DhdrDisplayDates.dateTime(result.completedAt(), zone);
        // A consent block may withhold only some records: the others are listed too.
        boolean listed = outcome == DhdrSearchOutcome.RESULTS || outcome == DhdrSearchOutcome.NO_RECORDS
                || !result.events().isEmpty();

        // The CARLOS identity is read for every outcome: the page replaces its identity table with the
        // reply's, and a reply without it would blank the CARLOS row the page showed before the search.
        // The CARLOS medicines are read only when there is a DHDR list to show them beside.
        DhdrPatientIdentity emrPatient = identityLoader.load(demographicNo).orElse(null);
        List<EmrMedicationRecord> medications = listed ? medicationLoader.load(demographicNo) : List.of();

        List<DhdrEventRow> drugs = new ArrayList<>();
        List<DhdrEventRow> services = new ArrayList<>();
        int index = 0;
        for (DhdrDispenseEvent event : result.events()) {
            DhdrEventRow row = row("e" + index++, event,
                    DhdrIdentityComparisons.eventPatient(emrPatient, event.patient(), bundle, today), bundle);
            (event.pharmacyService() ? services : drugs).add(row);
        }

        DhdrSearchPeriod period = result.period();
        String periodFrom = DhdrDisplayDates.date(result.from());
        String periodTo = result.from() == null ? "" : DhdrDisplayDates.date(result.to() != null ? result.to() : today);
        return new DhdrSearchResultViewModel(
                outcome.name(),
                outcome.status().name(),
                period == null ? "" : period.mode().name(),
                period == null ? null : period.days(),
                periodFrom,
                periodTo,
                periodText(period, periodFrom, periodTo, bundle),
                at,
                Objects.toString(result.organisationName(), ""),
                notices(result, Stream.concat(drugs.stream(), services.stream()).toList(), at, bundle),
                DhdrIdentityComparisons.compare(emrPatient, result.dhdrPatient(), !result.events().isEmpty(),
                        bundle, today),
                drugs,
                services,
                filters(drugs),
                filters(services),
                medications.stream().map(record -> medicationRow(record, bundle)).toList(),
                counted(drugs),
                counted(services),
                result.isTruncated(),
                outcome == DhdrSearchOutcome.CONSENT_BLOCKED,
                outcome.isReconnect(),
                outcome.isReconnect() && result.connectUnasked(),
                Objects.toString(result.printToken(), ""),
                outcome == DhdrSearchOutcome.CONSENT_BLOCKED && result.transactionId() != null
                        ? result.transactionId().toString() : "",
                result.invalidFields());
    }

    // ------------------------------------------------------------------ notices

    private List<DhdrNotice> notices(
            DhdrSearchResult result, List<DhdrEventRow> rows, String at, ResourceBundle bundle) {
        List<DhdrNotice> notices = new ArrayList<>();
        DhdrNotice main = outcomeNotice(result, at, bundle);
        if (main != null) {
            notices.add(main);
        }
        if (result.outcome() == DhdrSearchOutcome.CONSENT_BLOCKED && !result.events().isEmpty()) {
            // The mandated message alone reads as if nothing had been returned.
            notices.add(new DhdrNotice("BLOCKED_PARTIAL", DhdrNotice.WARNING,
                    text(bundle, "msg.blockedPartial", String.valueOf(result.events().size())),
                    "", "", "", at, List.of(), List.of()));
        }
        if (result.isTruncated()) {
            List<String> why = new ArrayList<>();
            why.add(text(bundle, "msg.partial." + result.truncation().name()));
            if (!result.newestFirst()) {
                // The query profile names no sort, so the part not read may be the recent part.
                why.add(text(bundle, "msg.partial.unordered"));
            }
            notices.add(new DhdrNotice("PARTIAL", DhdrNotice.WARNING,
                    text(bundle, "msg.partial", String.valueOf(result.events().size())),
                    "", "", Objects.toString(result.supportRef(), ""), at, why, List.of()));
        }
        if (result.unreadEntries() > 0 && result.outcome() != DhdrSearchOutcome.UNREADABLE_RESPONSE) {
            notices.add(new DhdrNotice("UNREAD_RECORDS", DhdrNotice.WARNING,
                    text(bundle, "msg.unreadRecords", String.valueOf(result.unreadEntries())),
                    "", "", Objects.toString(result.supportRef(), ""), at, List.of(), List.of()));
        }
        List<DhdrEventPatient> patients = rows.stream().map(DhdrEventRow::patient).filter(Objects::nonNull).toList();
        long others = patients.stream().filter(patient -> DhdrNotice.DANGER.equals(patient.level())).count();
        long notGiven = patients.stream().filter(patient -> patient.items().isEmpty()).count();
        addPatientNotice(notices, "PATIENTS_DIFFER", DhdrNotice.DANGER, "msg.patientsDiffer", others, at, bundle);
        addPatientNotice(notices, "PATIENT_DETAILS_DIFFER", DhdrNotice.WARNING, "msg.patientDetailsDiffer",
                patients.size() - others - notGiven, at, bundle);
        addPatientNotice(notices, "PATIENT_NOT_GIVEN", DhdrNotice.WARNING, "msg.patientNotGiven", notGiven, at, bundle);
        long notCompleted = result.events().stream().filter(DhdrDispenseEvent::notCompleted).count();
        if (notCompleted > 0) {
            notices.add(new DhdrNotice("NOT_COMPLETED", DhdrNotice.WARNING,
                    text(bundle, "msg.notCompleted", String.valueOf(notCompleted)),
                    "", "", "", at, List.of(), List.of()));
        }
        for (DhdrOutcomeIssue issue : result.issues()) {
            // A consent block is carried by the consent notice. One that came with another outcome,
            // such as an error status, has no such notice and is shown as an ordinary issue.
            if (issue.kind() == DhdrOutcomeIssue.Kind.CONSENT_BLOCK
                    && result.outcome() == DhdrSearchOutcome.CONSENT_BLOCKED) {
                continue;
            }
            boolean unblock = issue.kind() == DhdrOutcomeIssue.Kind.TEMPORARY_UNBLOCK;
            String description = blank(issue.description())
                    ? text(bundle, unblock ? "msg.temporaryUnblock" : "msg.issueWithoutDescription")
                    : issue.description().trim();
            notices.add(new DhdrNotice(unblock ? "TEMPORARY_UNBLOCK" : "ISSUE",
                    unblock ? DhdrNotice.INFO : levelOf(issue.severity()),
                    description, issueCode(issue), Objects.toString(issue.severity(), ""), "", at,
                    List.of(), List.of()));
        }
        return notices;
    }

    /** Says how many events are marked for one reason. Each is marked in the list and stays in it (DHDR03.01). */
    private static void addPatientNotice(List<DhdrNotice> notices, String kind, String level, String key, long events,
            String at, ResourceBundle bundle) {
        if (events > 0) {
            notices.add(new DhdrNotice(kind, level, text(bundle, key, String.valueOf(events)), "", "", "", at,
                    List.of(), List.of()));
        }
    }

    /** The notice that says how the search ended (plan section 12), or none for results. */
    private DhdrNotice outcomeNotice(DhdrSearchResult result, String at, ResourceBundle bundle) {
        DhdrSearchOutcome outcome = result.outcome();
        String ref = Objects.toString(result.supportRef(), "");
        String status = result.httpStatus() == null ? "" : result.httpStatus().toString();
        return switch (outcome) {
            case RESULTS -> null;
            case NO_RECORDS -> notice(outcome, DhdrNotice.INFO, DhdrMessages.NO_RECORDS, "", at, List.of());
            case CONSENT_BLOCKED -> new DhdrNotice(outcome.name(), DhdrNotice.WARNING, DhdrMessages.CONSENT_BLOCKED,
                    consentCode(result), "", ref, at, List.of(), List.of());
            case SERVICE_REPORTED_ERROR, UNREADABLE_RESPONSE, NOT_RESPONDING, SERVICE_ERROR, REFUSED_LOCALLY ->
                    notice(outcome, DhdrNotice.DANGER, message(outcome, bundle), ref, at, List.of(TRY_AGAIN));
            case UNEXPECTED_STATUS -> notice(outcome, DhdrNotice.DANGER,
                    text(bundle, "msg.UNEXPECTED_STATUS", status), ref, at, List.of(TRY_AGAIN));
            case RESPONSE_TOO_LARGE -> notice(outcome, DhdrNotice.DANGER, message(outcome, bundle), ref, at, List.of());
            case REQUEST_REJECTED -> notice(outcome, DhdrNotice.DANGER, message(outcome, bundle), ref, at,
                    List.of(TRY_AGAIN, CONNECT));
            case NOT_AVAILABLE -> notice(outcome, DhdrNotice.DANGER,
                    text(bundle, "msg.NOT_AVAILABLE", status), ref, at, List.of());
            case UNAUTHORIZED, CONNECT_REQUIRED ->
                    notice(outcome, DhdrNotice.WARNING, message(outcome, bundle), ref, at, List.of(CONNECT));
            case AUTHORITY_PENDING -> notice(outcome, DhdrNotice.WARNING, message(outcome, bundle), ref, at,
                    List.of(PICK_ORGANISATION));
            case PATIENT_NOT_FOUND, CONNECTION_CHANGED, BUSY, OUT_OF_TIME ->
                    notice(outcome, DhdrNotice.WARNING, message(outcome, bundle), ref, at, List.of(TRY_AGAIN));
            case MISSING_PATIENT_DATA -> new DhdrNotice(outcome.name(), DhdrNotice.WARNING, message(outcome, bundle),
                    "", "", ref, at,
                    result.missingPatientItems().stream().map(item -> text(bundle, "label.item." + item.name())).toList(),
                    List.of());
            case NOT_SET_UP -> new DhdrNotice(outcome.name(), DhdrNotice.WARNING, message(outcome, bundle),
                    "", "", ref, at, setUpItems(result, bundle), List.of());
            case INVALID_REQUEST -> new DhdrNotice(outcome.name(), DhdrNotice.DANGER, message(outcome, bundle),
                    "", "", "", at,
                    result.invalidFields().stream().map(code -> text(bundle, "label.invalid." + code)).toList(),
                    List.of());
        };
    }

    private static DhdrNotice notice(
            DhdrSearchOutcome outcome, String level, String text, String ref, String at, List<String> actions) {
        return new DhdrNotice(outcome.name(), level, text, "", "", ref, at, List.of(), actions);
    }

    private static String message(DhdrSearchOutcome outcome, ResourceBundle bundle) {
        return text(bundle, "msg." + outcome.name());
    }

    /** What an administrator must set up; for a refusal by the gateway, its reason. */
    private static List<String> setUpItems(DhdrSearchResult result, ResourceBundle bundle) {
        Set<String> names = new LinkedHashSet<>(result.missingSetup());
        if (names.isEmpty() && !blank(result.reasonCode())) {
            names.add(result.reasonCode());
        }
        return names.stream().map(name -> text(bundle, "label.setup." + name)).toList();
    }

    private static String consentCode(DhdrSearchResult result) {
        return result.issues().stream()
                .filter(issue -> issue.kind() == DhdrOutcomeIssue.Kind.CONSENT_BLOCK)
                .map(DhdrSearchResultViewModelAssembler::issueCode)
                .filter(code -> !code.isEmpty())
                .findFirst().orElse("");
    }

    private static String issueCode(DhdrOutcomeIssue issue) {
        return !blank(issue.detailCode()) ? issue.detailCode().trim() : Objects.toString(issue.code(), "").trim();
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static String levelOf(String severity) {
        String value = severity == null ? "" : severity.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "fatal", "error" -> DhdrNotice.DANGER;
            case "warning" -> DhdrNotice.WARNING;
            default -> DhdrNotice.INFO;
        };
    }

    private static String periodText(DhdrSearchPeriod period, String from, String to, ResourceBundle bundle) {
        if (period == null || from.isEmpty()) {
            return "";
        }
        return switch (period.mode()) {
            case DAYS_BACK -> text(bundle, "label.period.daysBack", String.valueOf(period.days()), from, to);
            case DATE_RANGE -> text(bundle, "label.period.range", from, to);
            case ALL_EVENTS -> text(bundle, "label.period.allEvents", from);
        };
    }

    // ------------------------------------------------------------------ events

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static DhdrEventRow row(
            String id, DhdrDispenseEvent event, DhdrEventPatient patient, ResourceBundle bundle) {
        DhdrPrescriber prescriber = event.prescriber();
        DhdrPharmacy pharmacy = event.pharmacy();
        List<DhdrDosage> dosages = event.dosages();
        String genericName = clean(event.genericName());
        String genericSort = !genericName.isEmpty() ? genericName
                : (event.pharmacyService() ? clean(event.serviceDescription()) : "");
        String category = clean(event.category());
        if (category.equalsIgnoreCase(DRUG_CATEGORY) || category.equalsIgnoreCase(SERVICE_CATEGORY)) {
            category = "";
        }
        String first = prescriber == null ? "" : clean(prescriber.firstName());
        String last = prescriber == null ? "" : clean(prescriber.lastName());
        List<String> rxNumbers = event.rxNumbers();
        List<List<String>> dosageLines = dosageLines(dosages, bundle);
        return new DhdrEventRow(
                id,
                Objects.toString(event.groupKey(), id),
                event.pharmacyService(),
                category,
                statusText(event.status(), bundle),
                event.notCompleted(),
                event.dispensed() == null ? "" : clean(event.dispensed().display()),
                event.dispensed() == null ? "" : DhdrDisplayDates.date(event.dispensed().date()),
                event.dispensedSortKey(),
                event.pickedUp() == null ? "" : clean(event.pickedUp().display()),
                genericName,
                genericSort.toLowerCase(Locale.ROOT),
                clean(event.productName()),
                joined(event.ingredients()),
                clean(event.strength()),
                event.strengthIsProductDescription(),
                clean(event.dosageForm()),
                dosageColumn(dosageLines, 0),
                dosageColumn(dosageLines, 1),
                dosageColumn(dosageLines, 2),
                dosageColumn(dosageLines, 3),
                dosageColumn(dosageLines, 4),
                daysSupply(event.daysSupply(), bundle),
                amount(event.quantity()),
                clean(event.refillsRemaining()),
                amount(event.quantityRemaining()),
                first,
                last,
                personName(last, first),
                prescriber == null ? "" : clean(prescriber.phone()),
                pharmacy == null ? "" : clean(pharmacy.name()),
                pharmacy == null ? "" : clean(pharmacy.fax()),
                clean(event.drugIdentifier()),
                event.drugIdentifierType() == null || blank(event.drugIdentifier())
                        ? "" : event.drugIdentifierType().name(),
                joined(event.reasonsForUse()),
                rxNumbers.isEmpty() ? "" : clean(rxNumbers.get(0)),
                rxNumbers.size() > 1 ? clean(rxNumbers.get(1)) : "",
                prescriber == null ? "" : clean(prescriber.identifier()),
                prescriber == null ? "" : clean(DhdrRegulatoryBodies.name(prescriber.identifierSystem())),
                clean(event.pharmacistName()),
                pharmacy == null ? "" : clean(pharmacy.phone()),
                clean(event.serviceType()),
                clean(event.serviceDescription()),
                patient);
    }

    /** How an event is marked; a completed dispense is not marked. */
    private static String statusText(DhdrDispenseEvent.DispenseStatus status, ResourceBundle bundle) {
        if (status == DhdrDispenseEvent.DispenseStatus.COMPLETED) {
            return "";
        }
        return text(bundle, "label.status." + (status == null ? "NOT_GIVEN" : status.name()));
    }

    /** The events that count: a reversed or uncompleted one is listed, but not as something the patient received. */
    private static int counted(List<DhdrEventRow> rows) {
        return (int) rows.stream().filter(row -> !row.notCompleted()).count();
    }

    /**
     * Words a structured frequency as "N times per period" (DHDR04.01 g). With no structure, the
     * timing code is shown as it came.
     */
    static String frequencyText(DhdrFrequency frequency, ResourceBundle bundle) {
        if (frequency == null || frequency.isEmpty()) {
            return "";
        }
        if (frequency.count() == null || frequency.period() == null || blank(frequency.periodUnit())) {
            return clean(frequency.code());
        }
        String times = frequency.countMax() != null && frequency.countMax() > frequency.count()
                ? frequency.count() + "-" + frequency.countMax() : frequency.count().toString();
        boolean onePeriod = frequency.period().compareTo(BigDecimal.ONE) == 0 && frequency.periodMax() == null;
        String unit = frequency.periodUnit().trim();
        String unitKey = "label.unit." + unit + (onePeriod ? ".one" : ".other");
        String unitText = DhdrText.has(bundle, KEY + unitKey) ? text(bundle, unitKey) : unit;
        String periodText;
        if (onePeriod) {
            periodText = unitText;
        } else {
            String length = plain(frequency.period());
            if (frequency.periodMax() != null && frequency.periodMax().compareTo(frequency.period()) > 0) {
                length = length + "-" + plain(frequency.periodMax());
            }
            periodText = length + " " + unitText;
        }
        boolean once = frequency.count() == 1 && (frequency.countMax() == null || frequency.countMax() <= 1);
        String worded = text(bundle, once ? "label.frequency.once" : "label.frequency.times", times, periodText);
        String code = clean(frequency.code());
        return code.isEmpty() ? worded : worded + " (" + code + ")";
    }

    private static String daysSupply(DhdrAmount amount, ResourceBundle bundle) {
        if (amount == null || amount.value() == null) {
            return amount == null ? "" : amount.display();
        }
        return blank(amount.unit()) ? text(bundle, "label.days", plain(amount.value())) : amount.display();
    }

    private static String amount(DhdrAmount amount) {
        return amount == null ? "" : amount.display();
    }

    private static DhdrFilterOptions filters(List<DhdrEventRow> rows) {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> prescribers = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> days = new TreeSet<>(Comparator.reverseOrder());
        boolean nameMissing = false;
        boolean prescriberMissing = false;
        boolean dayMissing = false;
        for (DhdrEventRow row : rows) {
            if (row.genericName().isEmpty()) {
                nameMissing = true;
            } else {
                names.add(row.genericName());
            }
            if (row.prescriber().isEmpty()) {
                prescriberMissing = true;
            } else {
                prescribers.add(row.prescriber());
            }
            if (row.dispensedDay().isEmpty()) {
                dayMissing = true;
            } else {
                days.add(row.dispensedDay());
            }
        }
        return new DhdrFilterOptions(withNone(names, nameMissing), withNone(prescribers, prescriberMissing),
                withNone(days, dayMissing));
    }

    private static List<String> withNone(Set<String> values, boolean none) {
        List<String> list = new ArrayList<>(values);
        if (none) {
            list.add("");
        }
        return list;
    }

    // ------------------------------------------------------------------ CARLOS prescriptions

    private static EmrMedicationRow medicationRow(EmrMedicationRecord record, ResourceBundle bundle) {
        String name = Objects.toString(record.name(), "");
        String generic = Objects.toString(record.genericName(), "");
        return new EmrMedicationRow(
                DhdrDisplayDates.date(record.prescribedDate()),
                record.prescribedDate() == null ? Long.MIN_VALUE : record.prescribedDate().toEpochDay(),
                Objects.toString(record.din(), ""),
                name,
                (generic.isEmpty() ? name : generic).toLowerCase(Locale.ROOT),
                Objects.toString(record.strength(), ""),
                Objects.toString(record.dose(), ""),
                Objects.toString(record.frequency(), ""),
                Objects.toString(record.duration(), ""),
                Objects.toString(record.quantity(), ""),
                record.repeats() == null ? "" : record.repeats().toString(),
                record.refillDuration() == null || record.refillDuration() <= 0
                        ? "" : text(bundle, "label.days", record.refillDuration().toString()),
                Objects.toString(record.refillQuantity(), ""),
                Objects.toString(record.prescriber(), ""),
                record.current(),
                record.archived());
    }

    // ------------------------------------------------------------------ text

    private static String text(ResourceBundle bundle, String key, String... values) {
        return DhdrText.get(bundle, KEY + key, values);
    }

    private static String personName(String last, String first) {
        if (!last.isEmpty() && !first.isEmpty()) {
            return last + ", " + first;
        }
        return last.isEmpty() ? first : last;
    }

    /**
     * Each dosage instruction as its dose, frequency, directions, route and instruction for the
     * patient, in that order. An instruction with none of them is left out, and so is an exact
     * repeat of an earlier one.
     */
    private static List<List<String>> dosageLines(List<DhdrDosage> dosages, ResourceBundle bundle) {
        Set<List<String>> lines = new LinkedHashSet<>();
        for (DhdrDosage dosage : dosages) {
            List<String> line = List.of(doseText(dosage, bundle), timing(dosage, bundle), directions(dosage),
                    clean(dosage.route()), patientInstruction(dosage));
            if (line.stream().anyMatch(value -> !value.isEmpty())) {
                lines.add(line);
            }
        }
        return List.copyOf(lines);
    }

    /** The dose, a single limit worded as one ("up to 4 tablet"), then the maximum dose. */
    private static String doseText(DhdrDosage dosage, ResourceBundle bundle) {
        String dose = clean(dosage.dose());
        if (!dose.isEmpty() && dosage.doseLimit() != null) {
            dose = text(bundle, "label.dose." + dosage.doseLimit().name(), dose);
        }
        String maximum = clean(dosage.maximumDose());
        if (maximum.isEmpty()) {
            return dose;
        }
        String worded = text(bundle, "label.dose.maximum", maximum);
        return dose.isEmpty() ? worded : dose + ", " + worded;
    }

    /** The frequency, then "as needed" for an instruction so marked: without it a fixed schedule is read. */
    private static String timing(DhdrDosage dosage, ResourceBundle bundle) {
        String frequency = clean(frequencyText(dosage.frequency(), bundle));
        if (!dosage.asNeeded()) {
            return frequency;
        }
        String asNeeded = text(bundle, "label.frequency.asNeeded");
        return frequency.isEmpty() ? asNeeded : frequency + ", " + asNeeded;
    }

    /** The instruction for the patient, unless it only repeats the pharmacy's wording, as it often does. */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static String patientInstruction(DhdrDosage dosage) {
        String instruction = clean(dosage.patientInstruction());
        String text = clean(dosage.text());
        return instruction.replaceAll("\\s+", " ").equalsIgnoreCase(text.replaceAll("\\s+", " ")) ? "" : instruction;
    }

    /** The pharmacy's wording, then in brackets the additional instructions it does not already contain. */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static String directions(DhdrDosage dosage) {
        String text = clean(dosage.text());
        String folded = text.toLowerCase(Locale.ROOT);
        String more = dosage.additionalInstructions().stream()
                .map(DhdrSearchResultViewModelAssembler::clean)
                .filter(value -> !value.isEmpty() && !folded.contains(value.toLowerCase(Locale.ROOT)))
                .distinct().collect(Collectors.joining(", "));
        if (text.isEmpty() || more.isEmpty()) {
            return text + more;
        }
        return text + " (" + more + ")";
    }

    /**
     * One column of the dosage instructions. With several instructions the values keep their
     * positions, so the n-th dose, frequency and directions belong to one instruction: a value an
     * instruction lacks is shown as a dash, and nothing is merged. A column no instruction fills
     * is empty.
     */
    private static String dosageColumn(List<List<String>> lines, int field) {
        if (lines.stream().allMatch(line -> line.get(field).isEmpty())) {
            return "";
        }
        return lines.stream().map(line -> line.get(field).isEmpty() ? NO_VALUE : line.get(field))
                .collect(Collectors.joining(JOINER));
    }

    private static String joined(List<String> values) {
        if (values == null) {
            return "";
        }
        return values.stream().map(DhdrSearchResultViewModelAssembler::clean).filter(value -> !value.isEmpty())
                .distinct().collect(Collectors.joining(JOINER));
    }

    private static String plain(BigDecimal value) {
        return DhdrAmount.plainText(value);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
