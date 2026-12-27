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
package io.github.carlos_emr.carlos.carlosrx;

import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/** Both Rx interfaces share the patient record and must check NKDA under the same lock. */
public final class CarlosRxAllergyWrite {
    private CarlosRxAllergyWrite() {}

    /**
     * A window can remain open across changes to the patient's allergy list. Serialize by
     * patient even if there is no allergy row yet. For a replacement, compare against the
     * entries that will remain active if the conditional amendment succeeds.
     */
    public static boolean apply(LoggedInInfo caller, RxPatientData.Patient patient,
                                Allergy incoming, Integer replacing, BooleanSupplier write) {
        int owner = patient.getDemographicNo();
        var merges = SpringUtils.getBean(DemographicMergeResolver.class);
        // Resolve before starting the transaction so a waiting writer does not establish
        // a repeatable-read snapshot until it holds the same lock as the primary chart.
        Integer primary = merges.findHead(owner);
        if (primary == null) return false;
        var transaction = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        return Boolean.TRUE.equals(transaction.execute(status -> {
            if (SpringUtils.getBean(DemographicDao.class).findForUpdate(primary) == null
                    || !primary.equals(merges.findHead(owner))) {
                return false;
            }
            Stream<Allergy> active = Arrays.stream(patient.getActiveAllergies());
            if (primary != owner) {
                // A child's list omits the primary and siblings. Check their merged view
                // without changing the write target or permitting cross-chart amendments.
                RxRequestedPatientAccess.requirePatient(SpringUtils.getBean(SecurityInfoManager.class),
                        caller, primary, "_allergy", "r");
                active = Stream.concat(active, SpringUtils.getBean(AllergyDao.class)
                        .findActiveAllergies(primary).stream().filter(entry -> entry.getDemographicNo() != owner));
            }
            Allergy[] remaining = active
                    .filter(entry -> replacing == null || !replacing.equals(entry.getId()))
                    .toArray(Allergy[]::new);
            return CarlosRxAllergyStatus.from(remaining).canReactivate(incoming) && write.getAsBoolean();
        }));
    }
}
