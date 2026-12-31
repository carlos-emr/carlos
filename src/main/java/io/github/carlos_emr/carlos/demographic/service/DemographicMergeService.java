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
package io.github.carlos_emr.carlos.demographic.service;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicMerged;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * Merges selected patient records into one and separates merged records again, a selection as a whole or not at all.
 *
 * @since 2007-09-11
 */
@Service
public class DemographicMergeService {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final DemographicDao demographicDao;
    private final TransactionTemplate transactions;

    public DemographicMergeService(SecurityInfoManager securityInfoManager, DemographicDao demographicDao,
            PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.demographicDao = demographicDao;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * Merges the records into {@code head}.
     *
     * @param user the signed-in user, who needs the right to change every record
     * @param records the numbers of the selected patients, {@code head} among them
     * @param head the number of the patient whose record stays
     * @return false, and nothing is stored, if the selection cannot be merged
     * @throws SecurityException if the user may not change one of the records
     */
    public boolean merge(LoggedInInfo user, List<String> records, String head) {
        if (records.isEmpty()) {
            return false;
        }
        boolean merged = Boolean.TRUE.equals(transactions.execute(_ -> mergeRecords(new DemographicMerged(), user, records, head)));
        if (!merged) {
            logger.warn("Rejected demographic merge: a selected record is not an existing mergeable head record");
        }
        return merged;
    }

    /**
     * Separates the records from the ones that they are merged into.
     *
     * @param user the signed-in user, who needs the right to change every record
     * @param records the numbers of the selected patients
     * @return false, and nothing is stored, if one of the records is not merged
     * @throws SecurityException if the user may not change one of the records
     */
    public boolean unmerge(LoggedInInfo user, List<String> records) {
        boolean separated = !records.isEmpty() && unmergeRecords(new DemographicMerged(), user, records);
        if (!separated) {
            logger.warn("Rejected demographic unmerge: selection is empty or a selected patient is missing or has no active merge");
        }
        return separated;
    }

    /** Validates and locks the whole selection before any unmerge, privilege, recycle or audit write. */
    private boolean unmergeRecords(DemographicMerged dmDAO, LoggedInInfo loggedInInfo, List<String> records) {
        Set<Integer> recordIds = new LinkedHashSet<>();
        try {
            for (String record : records) {
                recordIds.add(Integer.valueOf(record));
            }
        } catch (NumberFormatException _) {
            return false;
        }
        if (recordIds.stream().anyMatch(id -> id <= 0)) {
            return false;
        }
        Map<Integer, Map<Integer, Integer>> selectedLinks = new HashMap<>();
        Set<Integer> participants = new TreeSet<>(recordIds);
        for (Integer id : recordIds) {
            requirePatientWrite(loggedInInfo, id);
            // Discover the full set of patients to lock before the mutation transaction.
            Map<Integer, Integer> links = dmDAO.activeMergeParents(id);
            if (links.isEmpty() || links.values().stream().anyMatch(parent -> parent <= 0)) return false;
            selectedLinks.put(id, links);
            participants.addAll(links.values());
        }
        return Boolean.TRUE.equals(transactions.execute(status -> {
            for (Integer patient : participants) {
                if (!demographicDao.lockForMerge(patient)) return false;
            }
            for (Integer patient : participants) requirePatientWrite(loggedInInfo, patient);
            for (Integer id : recordIds) {
                if (!selectedLinks.get(id).equals(dmDAO.activeMergeParents(id))) return false;
            }
            for (Integer id : recordIds) {
                dmDAO.UnMerge(loggedInInfo, id.toString(), loggedInInfo.getLoggedInProviderNo());
            }
            return true;
        }));
    }

    /**
     * Validates the complete selection before merging any records. IDs are deduplicated and compared by
     * numeric identity, so alternate spellings cannot cause a self-merge or a repeated merge after an earlier
     * write. The target must be selected alongside at least one other record, and none may already be a
     * merged source. Every selected ID must name an existing patient before the first write, so a missing
     * source or target cannot leave orphan merge/privilege rows or a partially merged selection.
     * Patient locks are acquired in numeric order before reading merge state, and retained through every
     * merge, privilege and audit write. Canonical IDs are also used for the privilege and audit records.
     */
    private boolean mergeRecords(DemographicMerged dmDAO, LoggedInInfo loggedInInfo,
                                        List<String> records, String head) {
        try {
            Integer headId = Integer.valueOf(head);
            Set<Integer> recordIds = new LinkedHashSet<>();
            for (String recordId : records) {
                recordIds.add(Integer.valueOf(recordId));
            }
            if (recordIds.size() < 2 || !recordIds.contains(headId) || recordIds.stream().anyMatch(id -> id <= 0)) {
                return false;
            }
            // Serialize merge and unmerge changes for the affected patients.
            for (Integer id : recordIds.stream().sorted().toList()) {
                if (!demographicDao.lockForMerge(id)) {
                    return false;
                }
            }
            for (Integer id : recordIds) requirePatientWrite(loggedInInfo, id);
            // Check the entire batch before adding a link or a chart privilege.
            if (recordIds.stream().anyMatch(id -> dmDAO.isMergedSource(id)
                    || (!id.equals(headId) && dmDAO.hasMergedChildren(id)))) {
                return false;
            }
            for (Integer recordId : recordIds) {
                if (!recordId.equals(headId)) {
                    dmDAO.Merge(loggedInInfo, recordId.toString(), headId.toString());
                }
            }
            return true;
        } catch (NumberFormatException _) {
            return false;
        }
    }

    private void requirePatientWrite(LoggedInInfo login, Integer patient) {
        PatientRecordAccess.require(securityInfoManager, login, patient.toString(), "_demographic", "w");
    }
}
