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

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.Date;
import java.util.List;

/**
 * Data logic of the ChartSpace Allergies block.
 *
 * <p>Kept out of the action so the action stays a gate. Auditing is already
 * done by {@link AllergyManager#getActiveAllergies}, so nothing is logged here
 * (and no patient identifier or allergy text would be).</p>
 *
 * @since 2026-10-08
 */
@Service
public class AllergyBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "allergies";

    /**
     * The legacy box's order (NavBarDisplayDAO.ChronologicAsc on the entry date): allergies with no
     * entry date first, then the newest entered first. The sort is stable, so equal dates keep the
     * manager's order.
     */
    static final Comparator<Allergy> LEGACY_ORDER = Comparator.comparing(Allergy::getEntryDate,
            Comparator.nullsFirst(Comparator.<Date>reverseOrder()));

    private final SecurityInfoManager securityInfoManager;
    private final AllergyManager allergyManager;
    private final PartialDateDao partialDateDao;

    /**
     * @param securityInfoManager privilege checker
     * @param allergyManager source of active allergies
     * @param partialDateDao source of year-only / year-month onset precision
     */
    @Autowired
    public AllergyBlockLoader(SecurityInfoManager securityInfoManager, AllergyManager allergyManager,
                              PartialDateDao partialDateDao) {
        this.securityInfoManager = securityInfoManager;
        this.allergyManager = allergyManager;
        this.partialDateDao = partialDateDao;
    }

    /**
     * Loads the active allergies of a patient as a block response.
     *
     * <p>Contract: {@code NO_ACCESS} when {@code _allergy r} is missing for this
     * patient (the manager is not called), {@code EMPTY} when there are no active
     * allergies, {@code OK} with rows otherwise. "No access" is a state rather than
     * an exception so the page can show it distinctly from "no records".
     * Only {@link SecurityException} is converted (the manager re-checks the same
     * privilege); any other failure propagates so the client shows its error state.</p>
     *
     * @param info logged-in user
     * @param demographicNo patient id, already validated by the caller
     * @return block response, never null
     */
    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public AllergyBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_allergy", "r", String.valueOf(demographicNo))) {
            return new AllergyBlockDto(BlockStatus.NO_ACCESS, List.of());
        }

        List<Allergy> allergies;
        try {
            allergies = allergyManager.getActiveAllergies(info, demographicNo);
        } catch (SecurityException e) {
            return new AllergyBlockDto(BlockStatus.NO_ACCESS, List.of());
        }

        if (allergies == null || allergies.isEmpty()) {
            return new AllergyBlockDto(BlockStatus.EMPTY, List.of());
        }

        List<AllergyBlockDto.Item> items = allergies.stream()
                .sorted(LEGACY_ORDER)
                .map(a -> {
                    // One query per allergy, same as the existing Rx code (RxPatientData).
                    PartialDate pd = partialDateDao.getPartialDate(
                            PartialDate.ALLERGIES, a.getId(), PartialDate.ALLERGIES_STARTDATE);
                    if (pd != null) {
                        a.setStartDateFormat(pd.getFormat());
                    }
                    return a;
                })
                .map(a -> new AllergyBlockDto.Item(
                        a.getDescription(),
                        a.getSeverityOfReaction(),
                        a.getReaction(),
                        a.getStartDateFormatted()))
                .toList();
        return new AllergyBlockDto(BlockStatus.OK, items);
    }
}
