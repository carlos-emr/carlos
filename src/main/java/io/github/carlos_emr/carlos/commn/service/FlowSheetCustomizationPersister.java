/**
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
 * Modifications by CARLOS Contributors, 2026: rewritten from FlowSheetCustom2Action.java.
 */
package io.github.carlos_emr.carlos.commn.service;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService.CascadeCheckResult;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService.ScopeLevel;

/**
 * Stores what users change in a flowsheet: for the clinic, for all patients of a provider, or for one patient. Each change is
 * a row of its own, which is archived or removed when it is taken back.
 *
 * <p>The methods that answer with a {@link CascadeCheckResult} store nothing when a higher level refuses the change.
 *
 * @since 2026-12-31
 */
@Service
public class FlowSheetCustomizationPersister {

    private static final String CLINIC = "clinic";
    private static final String NO_PATIENT = "0";

    private final FlowSheetCustomizationDao customizations;
    private final FlowSheetCustomizationService rules;

    public FlowSheetCustomizationPersister(FlowSheetCustomizationDao customizations, FlowSheetCustomizationService rules) {
        this.customizations = customizations;
        this.rules = rules;
    }

    /**
     * The flowsheet as one user changes it.
     *
     * @param userNo the provider who makes the change, also for the clinic
     */
    public record Target(String flowsheet, ScopeLevel level, Integer patient, String userNo) {

        private String providerNo() {
            return level == ScopeLevel.CLINIC ? "" : userNo;
        }

        private String demographicNo() {
            return level == ScopeLevel.PATIENT ? patient.toString() : NO_PATIENT;
        }

        private String scope() {
            return level == ScopeLevel.CLINIC ? CLINIC : null;
        }
    }

    /**
     * @param item  the new measurement as XML
     * @param after the measurement that it follows, or {@code null}
     */
    @Transactional
    public CascadeCheckResult add(Target target, String measurement, String item, String after) {
        CascadeCheckResult check = checkAddedAbove(target, measurement);
        if (!check.isBlocked()) {
            FlowSheetCustomization added = change(target, FlowSheetCustomization.ADD, after, item);
            added.setCreateDate(Date.from(Instant.now()));
            customizations.persist(added);
        }
        return check;
    }

    /** A user may change a measurement whatever a higher level says, and can take that back with {@link #revert}. */
    @Transactional
    public void update(Target target, String measurement, String item) {
        customizations.persist(change(target, FlowSheetCustomization.UPDATE, measurement, item));
    }

    @Transactional
    public CascadeCheckResult hide(Target target, String measurement) {
        CascadeCheckResult check = checkHigherLevels(target, measurement, FlowSheetCustomization.DELETE);
        if (!check.isBlocked()) {
            customizations.persist(change(target, FlowSheetCustomization.DELETE, measurement, null));
        }
        return check;
    }

    /** Shows a hidden measurement again. */
    @Transactional
    public CascadeCheckResult restore(Target target, String measurement) {
        CascadeCheckResult check = checkHigherLevels(target, measurement, FlowSheetCustomization.DELETE);
        if (check.isBlocked()) {
            return check;
        }
        List<FlowSheetCustomization> hidden = own(target, measurement, FlowSheetCustomization.DELETE);
        CascadeCheckResult refusal = refusal(target, hidden);
        if (!refusal.isBlocked()) {
            hidden.forEach(row -> customizations.remove(row.getId()));
        }
        return refusal;
    }

    /** Takes back the updates of a measurement, which then has the settings of the next higher level. */
    @Transactional
    public CascadeCheckResult revert(Target target, String measurement) {
        List<FlowSheetCustomization> updates = own(target, measurement, FlowSheetCustomization.UPDATE);
        CascadeCheckResult refusal = refusal(target, updates);
        if (!refusal.isBlocked()) {
            updates.forEach(this::archive);
        }
        return refusal;
    }

    /**
     * Takes back one change. A change that no longer exists needs nothing.
     *
     * @throws SecurityException when the change belongs to another flowsheet
     */
    @Transactional
    public CascadeCheckResult takeBack(Target target, int id) {
        FlowSheetCustomization stored = customizations.getFlowSheetCustomization(id);
        if (stored == null) {
            return CascadeCheckResult.allowed();
        }
        if (target.flowsheet() == null || !target.flowsheet().equals(stored.getFlowsheet())) {
            throw new SecurityException("Customization does not belong to this flowsheet");
        }
        CascadeCheckResult refusal = refusal(target, List.of(stored));
        if (!refusal.isBlocked()) {
            archive(stored);
        }
        return refusal;
    }

    /** The row of an added measurement names the one that it follows. The added one stands in its XML. */
    private CascadeCheckResult checkAddedAbove(Target target, String measurement) {
        List<FlowSheetCustomization> above = switch (target.level()) {
            case CLINIC -> List.of();
            case PROVIDER -> customizations.getFlowSheetCustomizations(target.flowsheet());
            case PATIENT -> customizations.getFlowSheetCustomizations(target.flowsheet(), target.providerNo());
        };
        return above.stream().filter(row -> FlowSheetCustomization.ADD.equals(row.getAction()) && adds(row, measurement)).findFirst()
                .map(row -> CascadeCheckResult.blocked(rules.getScopeLevel(row), row)).orElseGet(CascadeCheckResult::allowed);
    }

    private static boolean adds(FlowSheetCustomization row, String measurement) {
        FlowSheetItem added = MeasurementTemplateFlowSheetConfig.getInstance().getItemFromString(row.getPayload());
        return added != null && measurement.equals(added.getItemName());
    }

    private CascadeCheckResult checkHigherLevels(Target target, String measurement, String action) {
        return rules.checkCascadingBlocked(target.flowsheet(), measurement, action, target.providerNo(), target.demographicNo());
    }

    /** All rows are checked before the first one changes: a page must not report as undone what still applies. */
    private CascadeCheckResult refusal(Target target, List<FlowSheetCustomization> rows) {
        Optional<CascadeCheckResult> refused = rows.stream()
                .map(row -> rules.checkCanArchive(row, target.scope(), target.providerNo(), target.demographicNo()))
                .filter(CascadeCheckResult::isBlocked).findFirst();
        return refused.orElseGet(CascadeCheckResult::allowed);
    }

    private List<FlowSheetCustomization> own(Target target, String measurement, String action) {
        List<FlowSheetCustomization> rows = switch (target.level()) {
            case CLINIC -> customizations.getClinicLevelCustomizations(target.flowsheet());
            case PROVIDER -> customizations.getProviderLevelCustomizations(target.flowsheet(), target.providerNo());
            case PATIENT -> customizations.getPatientLevelCustomizations(target.flowsheet(), target.demographicNo());
        };
        return rows.stream().filter(row -> action.equals(row.getAction()) && measurement.equals(row.getMeasurement())).toList();
    }

    private void archive(FlowSheetCustomization row) {
        row.setArchived(true);
        row.setArchivedDate(Date.from(Instant.now()));
        customizations.merge(row);
    }

    private static FlowSheetCustomization change(Target target, String action, String measurement, String item) {
        FlowSheetCustomization row = new FlowSheetCustomization();
        row.setFlowsheet(target.flowsheet());
        row.setAction(action);
        row.setMeasurement(measurement);
        row.setPayload(item);
        row.setProviderNo(target.providerNo());
        row.setDemographicNo(target.demographicNo());
        return row;
    }
}
