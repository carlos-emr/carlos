/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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


/*
 * DemographicMergedDAO.java
 *
 * Created on September 14, 2007, 1:13 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.demographic.data;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.RecycleBin;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.log.LogAction;

/**
 * @author wrighd
 */
public class DemographicMerged {
    private static final String MERGE_PRIVILEGE = "|or|";

    Logger logger = MiscUtils.getLogger();
    private DemographicMergedDao dao = SpringUtils.getBean(DemographicMergedDao.class);
    private SecObjPrivilegeDao secObjPrivilegeDao = SpringUtils.getBean(SecObjPrivilegeDao.class);
    private RecycleBinDao recycleBinDao = SpringUtils.getBean(RecycleBinDao.class);

    public DemographicMerged() {
    }

    /**
     * Records that {@code demographic_no} (or, when it was already merged, its current head) is merged into
     * {@code head}.
     *
     * <p>Callers that take ids from a request should reject merged-source records up front with
     * {@link #isMergedSource(int)}; this method additionally refuses any merge that would close a loop in the
     * {@code demographic_merged} chain, because {@link #getHead(Integer)} and every lab/appointment lookup that
     * follows the chain assumes it is acyclic.
     *
     * @throws IllegalArgumentException if the merge would link a record to itself or create a merge cycle
     */
    public void Merge(LoggedInInfo loggedInInfo, String demographic_no, String head) {

        io.github.carlos_emr.carlos.commn.model.DemographicMerged dm = new io.github.carlos_emr.carlos.commn.model.DemographicMerged();

        // always merge the head of records that have already been merged to the new head
        Integer sourceHead = getHead(Integer.parseInt(demographic_no));
        Integer target = Integer.valueOf(head);
        if (sourceHead.equals(target) || sourceHead.equals(getHead(target))) {
            throw new IllegalArgumentException("Refusing a demographic merge that would create a merge cycle");
        }
        if (hasMergedChildren(sourceHead)) {
            throw new IllegalArgumentException("A source with existing merged charts must remain a head record");
        }
        dm.setDemographicNo(sourceHead);

        dm.setMergedTo(Integer.parseInt(head));

        dm.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
        dm.setLastUpdateDate(new Date());
        dao.persist(dm);

        //only if it doesn't exist
        if (secObjPrivilegeDao.find(new SecObjPrivilegePrimaryKey("_all", "_eChart$" + demographic_no)) == null) {
            SecObjPrivilege sop = new SecObjPrivilege();
            SecObjPrivilegePrimaryKey pk = new SecObjPrivilegePrimaryKey();
            pk.setRoleUserGroup("_all");
            pk.setObjectName("_eChart$" + demographic_no);
            sop.setId(pk);
            sop.setPrivilege(MERGE_PRIVILEGE);
            sop.setPriority(0);
            sop.setProviderNo(Provider.SYSTEM_PROVIDER_NO);
            secObjPrivilegeDao.persist(sop);
        }

        // Join the caller's transaction: a failed batch must not leave audit rows for rolled-back merges.
        LogAction.addLogStrict(loggedInInfo, "DemographicMerged.Merge", "demographic", demographic_no, demographic_no, "merged_from=" + demographic_no + " merged_to=" + head);

        // Log for the target demographic receiving the merge
        LogAction.addLogStrict(loggedInInfo, "DemographicMerged.Merge", "demographic", head, head, "merged_from=" + demographic_no + " merged_to=" + head);


    }

    /**
     * Removes a patient's active merge links and any chart restriction owned by the merge,
     * and writes the audit record. The caller supplies a shared transaction for all changes to commit together.
     *
     * @param loggedInInfo authenticated actor used for the audit and merge history
     * @param demographic_no patient identifier as a decimal integer
     * @param curUser_no provider recorded in the recycle bin
     * @throws NumberFormatException if the patient identifier is not a valid integer
     * @throws jakarta.persistence.PersistenceException if a JPA operation fails
     * @throws org.springframework.dao.DataAccessException if Spring translates a persistence failure
     */
    public void UnMerge(LoggedInInfo loggedInInfo, String demographic_no, String curUser_no) {

        List<io.github.carlos_emr.carlos.commn.model.DemographicMerged> dms =
                dao.findCurrentByDemographicNo(Integer.parseInt(demographic_no));
        for (io.github.carlos_emr.carlos.commn.model.DemographicMerged dm : dms) {
            dm.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
            dm.setLastUpdateDate(new Date());
            dm.setDeleted(1);
            dao.merge(dm);
        }

        removeMergeRestriction(secObjPrivilegeDao, recycleBinDao, Integer.parseInt(demographic_no), curUser_no);

        // Log the unmerge operation for the demographic
        LogAction.addLogStrict(loggedInInfo, "DemographicMerged.UnMerge", "demographic", demographic_no, demographic_no, "unmerged_demographic_no=" + demographic_no);

    }

    /**
     * Removes only the automatic read-only rule the merge flow creates. Older rows with provider
     * "0" have no reliable provenance and are preserved. Privilege administration attributes any
     * edit to its authenticated provider, so the system author also distinguishes later edits.
     */
    public static void removeMergeRestriction(SecObjPrivilegeDao privileges, RecycleBinDao recycle, int patient, String actor) {
        String object = "_eChart$" + patient;
        SecObjPrivilegePrimaryKey key = new SecObjPrivilegePrimaryKey("_all", object);
        SecObjPrivilege rule = privileges.findForUpdate(key);
        if (rule == null || !Provider.SYSTEM_PROVIDER_NO.equals(rule.getProviderNo())
                || !MERGE_PRIVILEGE.equals(rule.getPrivilege()) || rule.getPriority() != 0) return;

        RecycleBin rb = new RecycleBin();
        rb.setProviderNo(actor);
        rb.setUpdateDateTime(new Date());
        rb.setTableName("secObjPrivilege");
        rb.setKeyword("_all|" + object);
        rb.setTableContent("<roleUserGroup>_all</roleUserGroup><objectName>" + object
                + "</objectName><privilege>" + MERGE_PRIVILEGE + "</privilege><priority>0</priority><provider_no>"
                + Provider.SYSTEM_PROVIDER_NO + "</provider_no>");
        recycle.persist(rb);
        privileges.remove(rule.getId());
    }

    /** Active link IDs and their parents, used to revalidate an unmerge after locking its patients. */
    public Map<Integer, Integer> activeMergeParents(int patient) {
        var parents = new HashMap<Integer, Integer>();
        for (var link : dao.findCurrentByDemographicNo(patient)) {
            parents.put(link.getId(), link.getMergedTo());
        }
        return parents;
    }

    public String getHead(String demographic_no) {
        Integer result = getHead(Integer.parseInt(demographic_no));
        if (result != null) {
            return result.toString();
        }
        return null;
    }


    /**
     * Whether the record is currently merged into another record, i.e. it is a non-head "source" of a merge.
     * Only head records may be merged or used as a merge target.
     */
    public boolean isMergedSource(int demographicNo) {
        return !dao.findCurrentByDemographicNo(demographicNo).isEmpty();
    }

    /**
     * Follows the active {@code demographic_merged} chain from {@code demographic_no} to its head record.
     *
     * <p>Iterative with a visited set: a corrupt chain that loops back on itself (for example from a crafted
     * merge request before the cycle checks existed) would otherwise recurse until the stack overflows. When a
     * cycle is found there is no real head, so the starting record is returned unchanged. Callers that must
     * not treat such a record as a head (lab routing) use {@link #findHead(Integer)} instead.
     */
    public Integer getHead(Integer demographic_no) {
        Integer head = findHead(demographic_no);
        return head != null ? head : demographic_no;
    }

    /**
     * Like {@link #getHead(Integer)}, but returns {@code null} when the chain is a cycle and therefore has no
     * head. A cyclic record is neither a head nor a record whose head is known, so a caller deciding where to
     * deliver data (an incoming lab) must leave it unresolved rather than attach it to an arbitrary member.
     */
    public Integer findHead(Integer demographic_no) {
        Set<Integer> visited = new HashSet<>();
        Integer current = demographic_no;
        while (visited.add(current)) {
            Integer next = null;
            for (io.github.carlos_emr.carlos.commn.model.DemographicMerged dm : dao.findCurrentByDemographicNo(current)) {
                next = dm.getMergedTo();
            }
            if (next == null) {
                return current;
            }
            current = next;
        }
        logger.warn("Merge cycle detected in demographic_merged chain starting at demographic {}",
                LogSafe.sanitizeObject(demographic_no));
        return null;
    }

    public boolean hasMergedChildren(int patient) {
        return !dao.findCurrentByMergedTo(patient).isEmpty();
    }

    public ArrayList<String> getTail(String demographic_no) {
        int head = Integer.parseInt(demographic_no);
        var records = new ArrayList<String>();
        var remaining = new ArrayDeque<Integer>();
        Set<Integer> seen = new HashSet<>();
        seen.add(head);
        remaining.add(head);
        while (!remaining.isEmpty()) {
            for (var link : dao.findCurrentByMergedTo(remaining.remove())) {
                int child = link.getDemographicNo();
                if (seen.add(child)) {
                    records.add(Integer.toString(child));
                    remaining.add(child);
                }
            }
        }
        return records;
    }
}
