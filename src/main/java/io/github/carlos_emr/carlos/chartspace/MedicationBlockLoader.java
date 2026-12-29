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
package io.github.carlos_emr.carlos.chartspace;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayRxController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Data logic of the ChartSpace Medications block (#4349).
 *
 * <p>Lists what the legacy eChart's Medications box lists ({@link EctDisplayRxController}): the
 * patient's unique prescriptions, active ones first, without archived ones or ones hidden from the
 * chart summary. The colour rules of that box become flags on each item, so the page can style them
 * and still say them in text.</p>
 *
 * <p>The legacy box reads through {@link RxPrescriptionData} without an audit entry, and so does
 * this block. The only log line is a warning, by exception type, when the optional preference
 * dates cannot be read; no patient identifier or drug text is logged.</p>
 *
 * @since 2026-11-30
 */
@Service
public class MedicationBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "medications";

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** The legacy box's "expiring soon" window: 30 days. */
    static final long EXPIRING_SOON_MILLIS = 1000L * 60L * 60L * 24L * 30L;

    private final SecurityInfoManager securityInfoManager;
    private final IntFunction<List<Prescription>> uniquePrescriptions;
    private final CdsTemporalReadService medicationDates;
    private final ChartSpaceCppPreferences preferences;

    @Autowired
    public MedicationBlockLoader(SecurityInfoManager securityInfoManager, CdsTemporalReadService medicationDates) {
        this(securityInfoManager,
                demographicNo -> Arrays.asList(new RxPrescriptionData().getUniquePrescriptionsByPatient(demographicNo)),
                medicationDates, ChartSpaceCppPreferences.LEGACY);
    }

    /** Test seam: {@code uniquePrescriptions} replaces the prescription-list read; no preference dates. */
    MedicationBlockLoader(SecurityInfoManager securityInfoManager,
                          IntFunction<List<Prescription>> uniquePrescriptions) {
        this(securityInfoManager, uniquePrescriptions, null, providerNo -> null);
    }

    /** Test seam: the prescription read, the start-date reader and the provider's CPP preferences. */
    MedicationBlockLoader(SecurityInfoManager securityInfoManager, IntFunction<List<Prescription>> uniquePrescriptions,
                          CdsTemporalReadService medicationDates, ChartSpaceCppPreferences preferences) {
        this.securityInfoManager = securityInfoManager;
        this.uniquePrescriptions = uniquePrescriptions;
        this.medicationDates = medicationDates;
        this.preferences = preferences;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public MedicationBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_rx", "r", String.valueOf(demographicNo))) {
            return new MedicationBlockDto(BlockStatus.NO_ACCESS, List.of());
        }

        List<Prescription> drugs = new ArrayList<>(uniquePrescriptions.apply(demographicNo));
        // The legacy box's order: active first, each group as listed.
        EctDisplayRxController.stablePartitionActiveFirst(drugs);

        long now = System.currentTimeMillis();
        List<Prescription> listed = new ArrayList<>();
        for (Prescription drug : drugs) {
            if (!drug.isArchived() && !drug.isHideCpp()) {
                listed.add(drug);
            }
        }
        List<String> dates = dates(info, listed);
        List<MedicationBlockDto.Item> items = new ArrayList<>();
        for (int i = 0; i < listed.size(); i++) {
            items.add(toItem(listed.get(i), now, dates.get(i)));
        }
        return items.isEmpty()
                ? new MedicationBlockDto(BlockStatus.EMPTY, List.of())
                : new MedicationBlockDto(BlockStatus.OK, items);
    }

    /**
     * As the legacy box: a provider whose CPP preferences are on sees the dates they chose after
     * each medication's name ({@link EctDisplayRxController#preferenceDates}). Those dates are optional:
     * if the preferences or an imported medication's dates cannot be read, the list is still shown,
     * without dates, rather than the whole box failing.
     *
     * @return one entry per medication, in order; empty strings when no dates are shown
     */
    private List<String> dates(LoggedInInfo info, List<Prescription> drugs) {
        List<String> none = Collections.nCopies(drugs.size(), "");
        if (drugs.isEmpty()) {
            return none;
        }
        try {
            CppPreferencesUIBean prefs = preferences.enabledFor(info.getLoggedInProviderNo());
            if (prefs == null) {
                return none;
            }
            Locale locale = info.getLocale() != null ? info.getLocale() : Locale.getDefault();
            List<String> dates = new ArrayList<>(drugs.size());
            for (Prescription drug : drugs) {
                dates.add(EctDisplayRxController.preferenceDates(medicationDates, drug, locale, prefs).strip());
            }
            return dates;
        } catch (RuntimeException failure) {
            // All or none: a list where only some medications show dates would mislead. Logged by
            // exception type only; the message could carry drug text or identifiers.
            LOGGER.warn("ChartSpace box {}: medication preference dates could not be read; listing medications without them: {}",
                    BLOCK_ID, failure.getClass().getSimpleName());
            return none;
        }
    }

    /** The legacy box's colour rules ({@code EctDisplayRxController.getClassColour}) as flags. */
    static MedicationBlockDto.Item toItem(Prescription drug, long now) {
        return toItem(drug, now, "");
    }

    static MedicationBlockDto.Item toItem(Prescription drug, long now, String dates) {
        String name = drug.getCustomName() != null && !drug.getCustomName().isEmpty()
                ? drug.getCustomName() : drug.getBrandName();
        String outline = drug.getFullOutLine() == null ? "" : drug.getFullOutLine().replace(';', ' ').trim();
        if (drug.getCdsCurrentness() == null) {
            // As the legacy box: the refill quantity and repeats are not part of the summary line.
            outline = io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.stripSummaryFooter(outline);
        }
        boolean longTerm = drug.isLongTerm();
        boolean current = drug.isCurrent();
        Date end = drug.getEndDate();
        boolean expiringSoon = !longTerm && current && end != null
                && end.getTime() - now <= EXPIRING_SOON_MILLIS;
        boolean external = drug.getOutsideProviderName() != null && !drug.getOutsideProviderName().isEmpty();
        return new MedicationBlockDto.Item(name, outline, longTerm, current, expiringSoon, external,
                drug.isDiscontinued(), dates);
    }
}
