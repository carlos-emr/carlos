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
 */
package io.github.carlos_emr.carlos.prescript.service;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.model.DrugReason;

/**
 * The reasons why a patient takes a drug. The caller has checked the right to the patient.
 *
 * @since 2026-12-31
 */
@Service
public class DrugReasonService {

    private final DrugDao drugs;
    private final DrugReasonDao reasons;
    private final Icd9Dao codes;

    public DrugReasonService(DrugDao drugs, DrugReasonDao reasons, Icd9Dao codes) {
        this.drugs = drugs;
        this.reasons = reasons;
        this.codes = codes;
    }

    @Transactional(readOnly = true)
    public Optional<DrugReason> find(int reasonId) {
        return Optional.ofNullable(reasons.find(reasonId));
    }

    /** The window offers codes of ICD-9 only. */
    @Transactional(readOnly = true)
    public boolean knowsCode(String code) {
        return !codes.getIcd9Code(code).isEmpty();
    }

    /**
     * Files a reason, unless the drug has one with this code already.
     *
     * @return the number of the new reason, or nothing if the code is there
     */
    @Transactional
    public Optional<Integer> add(DrugReason reason) {
        // A second click waits here until the first one is stored, and then finds its reason.
        drugs.findForUpdate(reason.getDrugId());
        if (Boolean.TRUE.equals(reasons.hasReason(reason.getDrugId(), reason.getCodingSystem(), reason.getCode(), true))) {
            return Optional.empty();
        }
        reasons.persist(reason);
        return Optional.of(reason.getId());
    }

    /**
     * Archives a reason. The explanation of an earlier archiving stays.
     *
     * @return whether the reason was active
     */
    @Transactional
    public boolean archive(int reasonId, String why) {
        return reasons.archiveIfActive(reasonId, why) == 1;
    }
}
