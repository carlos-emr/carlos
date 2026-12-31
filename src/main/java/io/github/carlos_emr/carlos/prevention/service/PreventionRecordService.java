/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.prevention.service;

import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.CVCMedication;
import io.github.carlos_emr.carlos.commn.model.CVCMedicationLotNumber;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.prevention.PreventionDoseText;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.workflow.WorkFlowState;

/**
 * Stores, replaces and deletes the preventions of a patient. A change replaces the record: the old one is marked deleted
 * and the new one names it.
 *
 * <p>An injection belongs to the RH form of a pregnancy, whichever page writes it: it needs the right to change forms too.</p>
 */
@Service
public class PreventionRecordService {

    private static final String PREVENTION = "_prevention";
    private static final String FORM = "_form";
    /** State of a workflow that has ended. */
    private static final String CLOSED = "C";

    private final SecurityInfoManager rights;
    private final DemographicDao patients;
    private final PreventionDao preventions;
    private final WorkFlowDao workflows;
    private final CanadianVaccineCatalogueManager catalogue;

    public PreventionRecordService(SecurityInfoManager rights, DemographicDao patients, PreventionDao preventions,
            WorkFlowDao workflows, CanadianVaccineCatalogueManager catalogue) {
        this.rights = rights;
        this.patients = patients;
        this.preventions = preventions;
        this.workflows = workflows;
        this.catalogue = catalogue;
    }

    /** Asks for the rights that a change of this patient's preventions needs. */
    public void requireWriteAccess(LoggedInInfo user, PreventionCommand command) {
        requireWrite(user, command.patient(), command.isInjection());
    }

    private void requireWrite(LoggedInInfo user, String patient, boolean injection) {
        PatientRecordAccess.require(rights, user, patient, PREVENTION, SecurityInfoManager.WRITE);
        if (injection) {
            PatientRecordAccess.require(rights, user, patient, FORM, SecurityInfoManager.WRITE);
        }
    }

    /**
     * Checks the type, the patient and the record that is to be changed.
     *
     * @throws PreventionRefusedException if one of them does not exist or does not fit
     * @throws SecurityException          if the record stands in a chart that was merged into this one and the user may not
     *                                    change that chart
     */
    public void requireUsable(LoggedInInfo user, PreventionCommand command, boolean deleting) {
        requireKnownType(command, deleting);
        int patient = Integer.parseInt(command.patient());
        if (!patients.clientExists(patient)) {
            throw new PreventionRefusedException("Patient not found");
        }
        if (command.recordId() == null) {
            return;
        }
        int record;
        try {
            record = Integer.parseInt(command.recordId());
            PreventionData.requirePreventionInChart(record, patient);
            if (command.isInjection()) {
                // The type is accepted without being configured, so it must not reach a record of another type.
                PreventionData.requirePreventionType(record, PreventionCommand.INJECTION);
            }
        } catch (IllegalArgumentException unusable) {
            throw new PreventionRefusedException("Invalid prevention record");
        }
        // Only read now that the record is known to stand in this chart: the answer must not tell the types of others.
        boolean storedInjection = PreventionCommand.INJECTION.equals(PreventionData.storedPreventionType(record));
        Integer owner = PreventionData.storedPreventionDemographicId(record);
        if (owner != null && owner != patient) {
            String merged = PatientRecordAccess.canonicalizePositiveDemographicNo(String.valueOf(owner));
            if (merged == null) {
                throw new PreventionRefusedException("Invalid patient of the record");
            }
            requireWrite(user, merged, command.isInjection() || storedInjection);
        }
        if (storedInjection && !command.isInjection()) {
            PatientRecordAccess.require(rights, user, command.patient(), FORM, SecurityInfoManager.WRITE);
            throw new PreventionRefusedException("The record is an injection");
        }
    }

    private static void requireKnownType(PreventionCommand command, boolean deleting) {
        if (deleting) {
            if (command.recordId() == null) {
                throw new PreventionRefusedException("Missing prevention record");
            }
        } else if (!command.isInjection() && PreventionDisplayConfig.getInstance().getPrevention(command.type()) == null) {
            throw new PreventionRefusedException("Invalid prevention type");
        }
    }

    /**
     * Whether the user has to say what became of the prevention: the record comes from an import without a known status,
     * and an edit that names none must not turn it into a dose that was given.
     */
    public boolean lacksOutcome(PreventionCommand command) {
        return command.recordId() != null && outcome(command.given()) == null
                && PreventionData.hasUnknownStatus(Integer.parseInt(command.recordId()));
    }

    /**
     * Whether the catalogue says that the lot had expired on the day of the prevention. The lot itself is asked, also one
     * that was filled in: the catalogue can have changed since the window was opened, and its field for the expiry can be edited.
     */
    public boolean hasExpiredLot(PreventionCommand command) {
        String product = command.brand() == null ? command.snomedId() : command.brand();
        String lot = command.lot();
        if (product == null || product.isBlank() || lot == null || lot.isBlank()) {
            return false;
        }
        CVCMedication medication = catalogue.getMedicationBySnomedConceptId(product);
        if (medication == null || medication.getLotNumberList() == null) {
            return false;
        }
        // Without the time of the day. A month or a year is after the expiry only if all of it is.
        String day = command.date().substring(0, Math.min(10, command.date().length()));
        for (CVCMedicationLotNumber candidate : medication.getLotNumberList()) {
            if (lot.strip().equals(candidate.getLotNumber()) && candidate.getExpiryDate() != null
                    && day.compareTo(candidate.expiryDay().toString()) > 0) {
                // A correction of the catalogue must not prevent a change of something else.
                return command.recordId() == null || !PreventionData.matchesRecordedLot(command.recordId(),
                        command.snomedId(), command.brand(), lot, day);
            }
        }
        return false;
    }

    /**
     * Stores a new record, or replaces one.
     *
     * @param storageStarts called in the transaction before the first change
     * @return the number of the new record
     * @throws ConcurrentModificationException if the pregnancy of an injection is not open
     * @throws IllegalArgumentException        if a date cannot be read, or if somebody else has changed the record
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Integer save(LoggedInInfo user, PreventionCommand command, Runnable storageStarts) {
        String replaced = command.recordId();
        if (command.isInjection()) {
            lockOpenPregnancy(user, command);
        }
        lock(replaced);
        storageStarts.run();
        Map<String, String> details = new LinkedHashMap<>(command.details());
        Integer number;
        if (replaced == null) {
            number = PreventionData.insertPreventionData(user.getLoggedInProviderNo(), command.patient(), command.date(),
                    command.providerNo(), command.providerName(), command.type(), storedOutcome(command.given()),
                    command.nextDate(), storedReminder(command), rows(details), command.snomedId(), null);
        } else {
            details.computeIfPresent("dose", (name, dose) -> PreventionDoseText.preserveLineEndings(dose,
                    PreventionData.getPreventionKeyValues(replaced).get("dose")));
            details.put("previousId", replaced);
            number = PreventionData.updatetPreventionData(replaced, user.getLoggedInProviderNo(), command.patient(),
                    command.date(), command.providerNo(), command.providerName(), command.type(),
                    storedOutcome(command.given()), command.nextDate(), storedReminder(command), rows(details), command.snomedId());
        }
        if (number == null || number <= 0) {
            throw new IllegalStateException("Prevention was not persisted");
        }
        return number;
    }

    /**
     * Marks a record deleted. An injection that was recorded by mistake can be deleted at any time: a closed pregnancy
     * cannot be opened again, and no other page lists this type.
     *
     * @param storageStarts called in the transaction before the change
     * @return the number of the record
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Integer delete(LoggedInInfo user, PreventionCommand command, Runnable storageStarts) {
        if (command.isInjection()) {
            lockPregnancy(PreventionData.getPreventionKeyValues(command.recordId()).get("workflowId"));
        }
        lock(command.recordId());
        storageStarts.run();
        PreventionData.deletePreventionData(command.recordId(), command.patient());
        return Integer.valueOf(command.recordId());
    }

    /** Two changes of one record follow each other, so the second finds it deleted instead of replacing it once more. */
    private void lock(String record) {
        if (record != null) {
            preventions.findForUpdate(Integer.valueOf(record));
        }
    }

    /**
     * An injection is added or changed only while the pregnancy that it belongs to is open. This holds with and without an
     * installed RH package, and the pregnancy stays locked until the injection is stored, so it cannot be closed meanwhile.
     *
     * @throws ConcurrentModificationException if the pregnancy is closed, unknown, of another chart, or not the one that the
     *                                         stored injection belongs to
     */
    private void lockOpenPregnancy(LoggedInInfo user, PreventionCommand command) {
        String named = command.details().get("workflowId");
        String stored = command.recordId() == null ? named
                : PreventionData.getPreventionKeyValues(command.recordId()).get("workflowId");
        WorkFlow pregnancy = Objects.equals(named, stored) ? lockPregnancy(stored) : null;
        if (pregnancy == null || !WorkFlowState.RHWORKFLOW.equals(pregnancy.getWorkflowType())
                || pregnancy.getCurrentState() == null || CLOSED.equals(pregnancy.getCurrentState())
                || !isInChart(user, pregnancy.getDemographicNo(), command.patient())) {
            throw new ConcurrentModificationException();
        }
    }

    private WorkFlow lockPregnancy(String workflow) {
        return workflow == null || !workflow.matches("[1-9]\\d{0,8}") ? null : workflows.findForUpdate(Integer.parseInt(workflow));
    }

    /** The patient of this chart, or one whose chart was merged into it. */
    private boolean isInChart(LoggedInInfo user, String patient, String chart) {
        if (chart.equals(patient)) {
            return true;
        }
        String merged = PatientRecordAccess.canonicalizePositiveDemographicNo(patient);
        if (merged == null || patients.getMergedDemographics(Integer.parseInt(chart)).stream()
                .noneMatch(number -> String.valueOf(number).equals(merged))) {
            return false;
        }
        requireWrite(user, merged, true);
        return true;
    }

    /** How the outcome is stored. A form without a field for it records preventions that were given. */
    private static String storedOutcome(String given) {
        return Objects.requireNonNullElse(outcome(given), "0");
    }

    /** 0 given, 1 refused, 2 not eligible or done before, 3 done elsewhere, {@code null} if the form does not say. */
    private static String outcome(String given) {
        return switch (given) {
            case PreventionCommand.GIVEN, "yes" -> "0";
            case "refused", "never" -> "1";
            case "ineligible", "previous" -> "2";
            case PreventionCommand.GIVEN_ELSEWHERE -> "3";
            case null, default -> null;
        };
    }

    private static String storedReminder(PreventionCommand command) {
        return command.neverRemind() ? "1" : "0";
    }

    private static ArrayList<Map<String, String>> rows(Map<String, String> details) {
        ArrayList<Map<String, String>> rows = new ArrayList<>();
        details.forEach((name, value) -> rows.add(Map.of(name, value)));
        return rows;
    }
}
