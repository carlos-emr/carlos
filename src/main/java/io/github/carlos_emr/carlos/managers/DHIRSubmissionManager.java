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
package io.github.carlos_emr.carlos.managers;

import com.google.common.base.Ascii;
import java.util.List;
import java.util.Map;
import java.util.Comparator;

import io.github.carlos_emr.carlos.commn.dao.ConsentDao;
import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import org.apache.commons.lang3.StringUtils;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.DHIRSubmissionLogDao;
import io.github.carlos_emr.carlos.commn.model.DHIRSubmissionLog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class DHIRSubmissionManager {

    private final DHIRSubmissionLogDao dhirSubmissionDao;
    private final ConsentDao consents;
    private final CVCImmunizationDao immunizations;

    /**
     * Creates a DHIR submission manager with its required audit, consent, and immunization DAOs.
     *
     * @param dhirSubmissionDao DHIRSubmissionLogDao audit log and lock DAO
     * @param consents ConsentDao patient DHIR consent DAO
     * @param immunizations CVCImmunizationDao vaccine catalog DAO
     */
    @Autowired
    public DHIRSubmissionManager(
            DHIRSubmissionLogDao dhirSubmissionDao,
            ConsentDao consents,
            CVCImmunizationDao immunizations) {
        this.dhirSubmissionDao = dhirSubmissionDao;
        this.consents = consents;
        this.immunizations = immunizations;
    }

    /**
     * Serialize competing submissions in prevention ID order, then check the current record and consent.
     * A committed pending row means the remote outcome is unknown. Never send it again automatically.
     *
     * @param submissions one audit record per immunization in this bundle
     * @return whether the entire bundle was eligible and claimed
     */
    @Transactional
    public boolean claim(List<DHIRSubmissionLog> submissions) {
        if (submissions.isEmpty()) return false;
        var ordered = submissions.stream().sorted(Comparator.comparing(DHIRSubmissionLog::getPreventionId)).toList();
        var records = ordered.stream().map(row -> dhirSubmissionDao.lockPrevention(row.getPreventionId())).toList();
        Integer previous = null;
        for (int i = 0; i < ordered.size(); i++) {
            var row = ordered.get(i);
            var record = records.get(i);
            if (row.getPreventionId().equals(previous) || record == null || record.isDeleted() || !record.isComplete()
                    || !record.isImmunization() || !row.getDemographicNo().equals(record.getDemographicId())) return false;
            previous = row.getPreventionId();
            var vaccine = immunizations.findBySnomedConceptId(record.getSnomedId());
            if (vaccine == null) return false;
            String type = vaccine.isIspa() ? "dhir_ispa_consent" : "dhir_non_ispa_consent";
            var consent = consents.findByDemographicAndConsentType(row.getDemographicNo(), type);
            if (consent == null || !consent.getPatientConsented()) return false;
            for (var prior : dhirSubmissionDao.findByPreventionId(row.getPreventionId())) {
                // Older imports may predate the normalization of the live status column.
                String status = StringUtils.trimToEmpty(prior.getStatus());
                if (Ascii.equalsIgnoreCase("pending", status) || Ascii.equalsIgnoreCase("Submitted", status)) {
                    return false;
                }
            }
        }
        for (var row : ordered) {
            row.setStatus("pending");
            dhirSubmissionDao.persist(row);
        }
        return true;
    }

    /** Release the whole bundle for a corrected review only after a definitive registry refusal. */
    @Transactional
    public void reject(List<DHIRSubmissionLog> submissions) {
        for (var row : submissions) {
            row.setStatus("error");
            dhirSubmissionDao.merge(row);
        }
    }

    /**
     * Release the whole bundle after the registry certainly never received it (the gateway was
     * unreachable or refused the caller), so the same immunizations can be sent again. Never call
     * this for an ambiguous outcome: a bundle that may have arrived stays pending for reconciliation.
     */
    @Transactional
    public void release(List<DHIRSubmissionLog> submissions) {
        for (var row : submissions) {
            row.setStatus("not sent");
            dhirSubmissionDao.merge(row);
        }
    }

    /** Commit acknowledgement of every immunization together, leaving pending rows on rollback. */
    @Transactional
    public void acknowledge(List<DHIRSubmissionLog> submissions, String transaction, String responseId) {
        for (var row : submissions) {
            row.setStatus("Submitted");
            row.setTransactionId(transaction);
            row.setClientResponseId(responseId);
            dhirSubmissionDao.merge(row);
        }
    }

    public void save(DHIRSubmissionLog submission) {
        dhirSubmissionDao.persist(submission);
    }

    public void update(DHIRSubmissionLog submission) {
        dhirSubmissionDao.merge(submission);
    }

    public DHIRSubmissionLog findLatestPendingByPreventionId(Integer preventionId) {
        return dhirSubmissionDao.findLatestPendingByPreventionId(preventionId);
    }

    public List<DHIRSubmissionLog> findByPreventionId(Integer preventionId) {
        return dhirSubmissionDao.findByPreventionId(preventionId);
    }

    /** Returns just the latest badge text for each listed prevention with a submission. */
    public Map<Integer, String> findLatestStatuses(List<Integer> preventionIds) {
        return dhirSubmissionDao.findLatestStatuses(preventionIds);
    }
}
