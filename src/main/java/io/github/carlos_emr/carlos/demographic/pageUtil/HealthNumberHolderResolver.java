/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;

/**
 * Finds the other patient who has a health number already.
 *
 * <p>Only version 66 of British Columbia marks a number that a newborn shares with a parent. A patient without a version
 * code counts like any other, because some cards have none, and a chart that was merged into another one does not count.</p>
 *
 * @since 2026-12-31
 */
@Component
class HealthNumberHolderResolver {

    private static final String SHARED_WITH_NEWBORN = "66";
    /** Shorter entries are no health number. */
    private static final int SHORTEST = 6;

    private final DemographicDao patients;
    private final DemographicMergeResolver merges;

    HealthNumberHolderResolver(DemographicDao patients, DemographicMergeResolver merges) {
        this.patients = patients;
        this.merges = merges;
    }

    /**
     * @param fields what was entered for a patient
     * @param self   the number of this patient, {@code null} for a new one
     */
    Optional<Demographic> otherHolder(PatientFormFields fields, Integer self) {
        String number = StringUtils.trimToNull(fields.text("hin"));
        boolean isShared = "BC".equals(fields.text("hc_type")) && SHARED_WITH_NEWBORN.equals(fields.text("ver"));
        if (number == null || number.length() < SHORTEST || isShared) {
            return Optional.empty();
        }
        return patients.searchByHealthCard(number).stream()
                .filter(holder -> self == null || !self.equals(holder.getDemographicNo()))
                .filter(holder -> !SHARED_WITH_NEWBORN.equals(holder.getVer()) && !merges.isMergedAway(holder))
                .findFirst();
    }
}
