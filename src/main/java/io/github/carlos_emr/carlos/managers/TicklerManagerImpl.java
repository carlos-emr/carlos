/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.managers;

import java.io.IOException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramAccess;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CustomFilterDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerCategoryDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerCommentDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDocsDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerUpdateDao;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerCategory;
import io.github.carlos_emr.carlos.commn.model.TicklerComment;
import io.github.carlos_emr.carlos.commn.model.TicklerDocs;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.commn.model.TicklerTextSuggest;
import io.github.carlos_emr.carlos.commn.model.TicklerUpdate;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.log.LogAction;

import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.tickler.dto.TicklerListDTO;
import io.github.carlos_emr.carlos.utility.LogSafe;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Service
public class TicklerManagerImpl implements TicklerManager {

    private static final String TICKLER_EMAIL_TEMPLATE_FILE = "/tickler_email_notification_template.txt";
    private static final String PRIVILEGE_READ = "r";
    private static final String PRIVILEGE_WRITE = "w";
    private static final String PRIVILEGE_UPDATE = "u";

    @Autowired
    private ProgramAccessDAO programAccessDAO;

    @Autowired
    private ProgramProviderDAO programProviderDAO;

    @Autowired
    private TicklerDao ticklerDao;

    @Autowired
    private TicklerDocsDao ticklerDocsDao;

    @Autowired
    private TicklerCommentDao ticklerCommentDao;

    @Autowired
    private TicklerUpdateDao ticklerUpdateDao;

    @Autowired
    private ProviderDao providerDao;

    @Autowired
    private ProgramManager programManager;

    @Autowired
    private CaseManagementManager caseManagementManager;

    @Autowired
    private CustomFilterDao customFilterDao;

    @Autowired
    private TicklerTextSuggestDao ticklerTextSuggestDao;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    @Autowired
    private TicklerCategoryDao ticklerCategoryDao;

    @Override
    public List<TicklerCategory> getActiveTicklerCategories(LoggedInInfo loggedInInfo) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);

        LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.getActiveTicklerCategories", "All active categories");

        return ticklerCategoryDao.getActiveCategories();
    }

    @Override
    public boolean validateTicklerIsValid(Tickler tickler) {
        if (tickler == null)
            return false;
        if (StringUtils.isEmpty(tickler.getCreator()))
            return false;
        if (StringUtils.isEmpty(tickler.getTaskAssignedTo()))
            return false;
        if (tickler.getDemographicNo() == null || tickler.getDemographicNo().intValue() == 0)
            return false;
        return true;
    }

    @Override
    @Transactional
    public boolean addTickler(LoggedInInfo loggedInInfo, Tickler tickler) {
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);

        if (!validateTicklerIsValid(tickler)) {
            return false;
        }

        requirePatientWrite(loggedInInfo, tickler.getDemographicNo(), PRIVILEGE_WRITE);
        ticklerDao.persist(tickler);

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.addtickler", "ticklerId=" + tickler.getId());

        return true;
    }

    @Override
    @Transactional
    public boolean updateTickler(LoggedInInfo loggedInInfo, Tickler tickler) {
        checkPrivilege(loggedInInfo, PRIVILEGE_UPDATE);

        if (!validateTicklerIsValid(tickler)) {
            return false;
        }
        Integer storedPatient = getTicklerDemographicNoForUpdate(loggedInInfo, tickler.getId());
        if (!Objects.equals(storedPatient, tickler.getDemographicNo())) {
            requirePatientWrite(loggedInInfo, tickler.getDemographicNo(), PRIVILEGE_UPDATE);
        }
        for (TicklerUpdate tu : tickler.getUpdates()) {
            if (tu.getId() == null || tu.getId().intValue() == 0) {
                ticklerUpdateDao.persist(tu);
            }
        }
        for (TicklerComment tc : tickler.getComments()) {
            if (tc.getId() == null || tc.getId().intValue() == 0) {
                ticklerCommentDao.persist(tc);
            }
        }
        ticklerDao.merge(tickler);

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.updatetickler", "ticklerId=" + tickler.getId());

        return true;
    }

    @Override
    public List<Tickler> getTicklers(LoggedInInfo loggedInInfo, CustomFilter filter, String providerNo,
                                     String programId) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);

        List<Tickler> results = ticklerDao.getTicklers(filter);

        if (isFacilityFilteringEnabled()) {
            // filter based on facility
            results = ticklerFacilityFiltering(loggedInInfo, results);

            // filter based on caisi role access
            results = filterTicklersByAccess(results, providerNo, programId);
        }
        return (results);
    }

    @Override
    public List<Tickler> getTicklers(LoggedInInfo loggedInInfo, CustomFilter filter) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);

        return ticklerDao.getTicklers(withFacilityProgramScope(loggedInInfo, filter));
    }

    @Override
    public List<Tickler> getTicklers(LoggedInInfo loggedInInfo, CustomFilter filter, int offset, int limit) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);

        return ticklerDao.getTicklers(withFacilityProgramScope(loggedInInfo, filter), offset, limit);
    }

    @Override
    public List<Tickler> getTicklers(LoggedInInfo loggedInInfo, CustomFilter filter, int offset, int limit,
                                     boolean includeComments, boolean includeUpdates, boolean includeProvider,
                                     boolean includeAssignee) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);

        return ticklerDao.getTicklers(withFacilityProgramScope(loggedInInfo, filter), offset, limit,
                includeComments, includeUpdates, includeProvider, includeAssignee);
    }

    @Override
    public List<Tickler> getTicklerByLabId(LoggedInInfo loggedInInfo, int labId, Integer demoNo) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        ArrayList<Integer> ticklerNos = ticklerNosForHl7Lab(labId);

        ArrayList<Tickler> results = readableForPatient(loggedInInfo,
                ticklerDao.findByTicklerNosAssignedTo(ticklerNos, providerNo, demoNo));
        Collections.sort(results, Tickler.StatusAscComparator);
        return results;
    }

    @Override
    public List<Tickler> getTicklerByLabIdAnyProvider(LoggedInInfo loggedInInfo, int labId, Integer demoNo) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);
        ArrayList<Integer> ticklerNos = ticklerNosForHl7Lab(labId);

        ArrayList<Tickler> results = readableForPatient(loggedInInfo, ticklerDao.findByTicklerNosDemo(ticklerNos, demoNo));
        Collections.sort(results, Tickler.StatusAscComparator);
        return results;
    }

    /**
     * Keeps the ticklers whose patient the caller may read ticklers for. The entry check only
     * proves the global {@code _tickler} right, and a patient-specific denial takes precedence
     * over it; the lab pages reach these lookups from an {@code _lab}-gated path, so the
     * patient-scoped right is enforced here before a tickler message leaves the manager.
     */
    private ArrayList<Tickler> readableForPatient(LoggedInInfo loggedInInfo, List<Tickler> ticklers) {
        ArrayList<Tickler> readable = new ArrayList<Tickler>(ticklers.size());
        java.util.Map<Integer, Boolean> readableByPatient = new java.util.HashMap<Integer, Boolean>();
        for (Tickler tickler : ticklers) {
            Integer demographicNo = tickler.getDemographicNo();
            Boolean allowed = readableByPatient.get(demographicNo);
            if (allowed == null) {
                allowed = securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", PRIVILEGE_READ,
                        demographicNo == null ? null : String.valueOf(demographicNo));
                readableByPatient.put(demographicNo, allowed);
            }
            if (allowed) {
                readable.add(tickler);
            }
        }
        return readable;
    }

    /**
     * Ticklers that carry the given HL7 lab as an attachment. Reads the {@code ticklerdocs}
     * store (live rows only); the lab source is part of the key because lab numbers are only
     * unique within one source.
     */
    private ArrayList<Integer> ticklerNosForHl7Lab(int labId) {
        List<TicklerDocs> attachments = ticklerDocsDao.findByLab(labId, LabResultData.HL7TEXT);
        ArrayList<Integer> ticklerNos = new ArrayList<Integer>(attachments.size());
        for (TicklerDocs attachment : attachments) {
            ticklerNos.add(attachment.getTicklerId());
        }
        return ticklerNos;
    }

    @Override
    public List<Tickler> ticklerFacilityFiltering(LoggedInInfo loggedInInfo, List<Tickler> ticklers) {
        ArrayList<Tickler> results = new ArrayList<Tickler>();

        for (Tickler tickler : ticklers) {
            Integer programId = tickler.getProgramId();

            if (programId == null || programId <= 0) {
                results.add(tickler);
            } else if (loggedInInfo != null && loggedInInfo.getCurrentFacility() != null
                    && loggedInInfo.getCurrentFacility().getId() != null
                    && programManager != null
                    && programManager.hasAccessBasedOnCurrentFacility(loggedInInfo, programId)) {
                results.add(tickler);
            }
        }

        return results;
    }

    @Override
    public List<Tickler> filterTicklersByAccess(List<Tickler> ticklers, String providerNo, String programNo) {
        List<Tickler> filteredTicklers = new ArrayList<Tickler>();

        if (ticklers.isEmpty()) {
            return ticklers;
        }

        Map<Integer, Map<String, ProgramAccess>> accessMapsByProgram = new LinkedHashMap<>();

        // iterate through the tickler list
        for (Iterator<Tickler> iter = ticklers.iterator(); iter.hasNext(); ) {
            Tickler t = iter.next();
            boolean add = false;

            Integer progIdObj = t.getProgramId();
            // If the ticklers are not in any program (old/unscoped ticklers), show them.
            // They will not be filtered by the role access.
            if (progIdObj == null || progIdObj <= 0) {
                filteredTicklers.add(t);
                continue;
            }
            if (providerNo == null || programProviderDAO == null || programAccessDAO == null
                    || caseManagementManager == null) {
                continue;
            }

            // load up the program_provider entry to get the role for this provider in the
            // tickler's program
            List<ProgramProvider> ppList = programProviderDAO.getProgramProviderByProviderProgramId(
                    providerNo, Long.valueOf(progIdObj));
            if (ppList == null || ppList.isEmpty()) {
                continue;
            }
            ProgramProvider pp = ppList.get(0);
            Secrole role = pp.getRole();

            // if this provider wrote the tickler (and is a member of the program), they should see it
            if (Objects.equals(t.getCreator(), providerNo)) {
                add = true;
            } else if (role != null) {
                // Get the tickler assigned-to provider's role in the tickler's program
                String ticklerRole = null;
                List<ProgramProvider> ppList2 = this.programProviderDAO.getProgramProviderByProviderProgramId(
                        t.getTaskAssignedTo(), Long.valueOf(progIdObj));
                if (ppList2 != null && !ppList2.isEmpty() && ppList2.get(0).getRole() != null) {
                    ticklerRole = asciiLower(ppList2.get(0).getRole().getRoleName());
                }

                if (ticklerRole != null) {
                    Map<String, ProgramAccess> programAccessMap = accessMapsByProgram.computeIfAbsent(
                            progIdObj, this::loadNormalizedProgramAccessMap);
                    add = isRoleAllowedToReadAssigneeRole(programAccessMap, role, ticklerRole);
                }
            }

            // did it pass the test?
            if (add) {
                filteredTicklers.add(t);
            }
        }
        return filteredTicklers;
    }

    @Override
    public boolean isProgramAccessible(LoggedInInfo loggedInInfo, Integer programId) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);
        if (programId == null || programId <= 0) {
            return false;
        }
        if (!isFacilityFilteringEnabled()) {
            return true;
        }
        if (loggedInInfo.getCurrentFacility() == null || loggedInInfo.getCurrentFacility().getId() == null
                || programManager == null || programProviderDAO == null) {
            return false;
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        if (providerNo == null || providerNo.isEmpty()) {
            return false;
        }
        if (!programManager.hasAccessBasedOnCurrentFacility(loggedInInfo, programId)) {
            return false;
        }
        List<ProgramProvider> memberships = programProviderDAO.getProgramProviderByProviderProgramId(
                providerNo, Long.valueOf(programId));
        return memberships != null && !memberships.isEmpty();
    }

    @Override
    public int getActiveTicklerCount(LoggedInInfo loggedInInfo, String providerNo) {
        return ticklerDao.getActiveTicklerCount(providerNo);
    }

    @Override
    public int getActiveTicklerByDemoCount(LoggedInInfo loggedInInfo, Integer demographicNo) {
        return ticklerDao.getActiveTicklerByDemoCount(demographicNo);
    }

    @Override
    public int getNumTicklers(LoggedInInfo loggedInInfo, CustomFilter filter) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);
        return ticklerDao.getNumTicklers(withFacilityProgramScope(loggedInInfo, filter));
    }

    @Override
    public int getNumTicklersFiltered(LoggedInInfo loggedInInfo, CustomFilter filter) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);
        return ticklerDao.getNumFilteredTicklerDTOs(withFacilityProgramScope(loggedInInfo, filter));
    }

    @Override
    public Tickler getTickler(LoggedInInfo loggedInInfo, String tickler_no) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);

        Integer id = Integer.valueOf(tickler_no);
        Tickler tickler = ticklerDao.find(id);

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.getTickler",
                (tickler != null) ? "id=" + tickler.getId() : "");

        return tickler;
    }

    @Override
    public Tickler getTickler(LoggedInInfo loggedInInfo, Integer id) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);

        Tickler tickler = ticklerDao.find(id);

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.getTickler",
                (tickler != null) ? "id=" + tickler.getId() : "");

        return tickler;
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Integer getTicklerDemographicNoForUpdate(LoggedInInfo actor, Integer id) {
        checkPrivilege(actor, PRIVILEGE_UPDATE);
        if (id == null || id <= 0) throw new jakarta.ws.rs.BadRequestException("Invalid tickler identifier");
        List<Integer> patients = ticklerDao.lockPatientForUpdate(id);
        if (patients.isEmpty()) throw new jakarta.ws.rs.NotFoundException();
        if (patients.size() != 1) throw new IllegalStateException("Invalid tickler identity result");
        Integer patient = patients.getFirst();
        // A legacy tickler stored without a patient (demographic_no 0 or NULL) has no
        // patient-specific rule to consult: the global _tickler right checked above governs
        // it, as it did before patient scoping, so such a row can still be completed or
        // deleted. New patientless ticklers stay impossible (validateTicklerIsValid).
        if (isAssignedPatient(patient)) {
            requirePatientWrite(actor, patient, PRIVILEGE_UPDATE);
        }
        return patient;
    }

    private static boolean isAssignedPatient(Integer patient) {
        return patient != null && patient > 0;
    }

    private void requirePatientWrite(LoggedInInfo actor, Integer patient, String right) {
        if (patient == null || patient <= 0) throw new IllegalStateException("Stored tickler has no patient identity");
        if (!securityInfoManager.hasPrivilege(actor, "_tickler", right, patient.toString())
                || !securityInfoManager.isAllowedAccessToPatientRecord(actor, patient)) {
            throw new io.github.carlos_emr.carlos.commn.exception.AccessDeniedException("_tickler", right, patient.toString());
        }
    }

    @Override
    public Integer getTicklerDemographicNo(LoggedInInfo loggedInInfo, Integer id) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);
        List<Integer> patients = ticklerDao.findDemographicNos(id);
        // Keep the existing lookup audit, but never load a managed Demographic before authorization.
        LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.getTickler",
                !patients.isEmpty() ? "id=" + id : "");
        return patients.isEmpty() ? null : patients.get(0);
    }

    @Override
    public void addComment(LoggedInInfo loggedInInfo, Integer tickler_id, String provider, String message) {
        checkPrivilege(loggedInInfo, PRIVILEGE_UPDATE);

        Tickler tickler = ticklerDao.find(tickler_id);
        if (tickler != null) {
            if (isAssignedPatient(tickler.getDemographicNo())) {
                requirePatientWrite(loggedInInfo, tickler.getDemographicNo(), PRIVILEGE_UPDATE);
            }
            if (message != null && !"".equals(message)) {
                TicklerComment comment = new TicklerComment();
                comment.setTicklerNo(tickler_id.intValue());
                comment.setProviderNo(provider);
                comment.setMessage(message);
                ticklerCommentDao.persist(comment);

                // --- log action (omit clinical comment message PHI and sanitize identifiers) ---
                LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.addComment", "ticklerId=" + tickler_id
                        + ",providers=" + LogSafe.sanitize(provider) + ",id=" + comment.getId());
            }
        }
    }

    @Override
    @Transactional
    public void reassign(LoggedInInfo loggedInInfo, Integer tickler_id, String provider, String task_assigned_to) {
        checkPrivilege(loggedInInfo, PRIVILEGE_UPDATE);

        Tickler tickler = ticklerDao.find(tickler_id);
        if (tickler != null) {
            if (isAssignedPatient(tickler.getDemographicNo())) {
                requirePatientWrite(loggedInInfo, tickler.getDemographicNo(), PRIVILEGE_UPDATE);
            }
            if (!task_assigned_to.equals(tickler.getTaskAssignedTo())) {
                String message;
                String former_assignee = tickler.getAssignee().getFormattedName();
                String current_assignee;
                tickler.setTaskAssignedTo(task_assigned_to);

                TicklerComment comment = new TicklerComment();
                comment.setTicklerNo(tickler_id.intValue());
                comment.setProviderNo(provider);

                current_assignee = providerDao.getProvider(task_assigned_to).getFormattedName();

                message = "RE-ASSIGNMENT RECORD: [Tickler \"" + tickler.getDemographic().getFormattedName()
                        + "\" was reassigned from \"" + former_assignee + "\"  to \"" + current_assignee + "\"]";
                comment.setMessage(message);

                ticklerCommentDao.persist(comment);
                ticklerDao.merge(tickler);

                // --- log action ---
                LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.reassign",
                        "ticklerId=" + tickler_id + ",providers=" + LogSafe.sanitize(provider)
                                + ",task_assigned_to=" + LogSafe.sanitize(task_assigned_to));
            }
        }
    }

    @Override
    @Transactional
    public void updateStatus(LoggedInInfo loggedInInfo, Integer tickler_id, String provider, Tickler.STATUS status) {
        checkPrivilege(loggedInInfo, PRIVILEGE_UPDATE);

        Integer storedPatient = getTicklerDemographicNoForUpdate(loggedInInfo, tickler_id);
        Tickler tickler = ticklerDao.find(tickler_id);
        if (tickler == null || !Objects.equals(storedPatient, tickler.getDemographicNo())) {
            throw new IllegalStateException("Tickler patient changed during authorization");
        }
        if (tickler.getStatus() != null && !status.equals(tickler.getStatus())) {
            applyStatus(loggedInInfo, tickler, provider, status);
        }
    }

    private void applyStatus(LoggedInInfo loggedInInfo, Tickler tickler, String provider, Tickler.STATUS status) {
        tickler.setStatus(status);
        TicklerUpdate update = new TicklerUpdate();
        update.setProviderNo(provider);
        update.setStatus(status);
        update.setTicklerNo(tickler.getId());
        update.setUpdateDate(new Date());

        ticklerUpdateDao.persist(update);
        ticklerDao.merge(tickler);

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.updateStatus",
                "ticklerId=" + tickler.getId() + ",providers=" + LogSafe.sanitize(provider) + ",status=" + status);
    }

    /**
     * {@inheritDoc}
     *
     * <p>The row is read with a locking read, so the status compared here is the committed one
     * even when this transaction's snapshot predates a concurrent change, and it cannot change
     * again before this transaction ends.</p>
     */
    @Override
    @Transactional
    public StatusChange updateStatusIfCurrent(LoggedInInfo loggedInInfo, Integer ticklerId, String provider,
                                              Tickler.STATUS renderedStatus, Tickler.STATUS status) {
        checkPrivilege(loggedInInfo, PRIVILEGE_UPDATE);
        if (ticklerId == null || ticklerId <= 0) throw new jakarta.ws.rs.BadRequestException("Invalid tickler identifier");

        Tickler tickler = ticklerDao.findForUpdate(ticklerId);
        if (tickler == null) throw new jakarta.ws.rs.NotFoundException();
        if (isAssignedPatient(tickler.getDemographicNo())) {
            requirePatientWrite(loggedInInfo, tickler.getDemographicNo(), PRIVILEGE_UPDATE);
        }

        Tickler.STATUS current = tickler.getStatus();
        if (current == null || status.equals(current)) {
            // Nothing to change (updateStatus never wrote over a missing status either).
            return StatusChange.UNCHANGED;
        }
        if (renderedStatus != null ? renderedStatus != current
                : current == Tickler.STATUS.D && status == Tickler.STATUS.C) {
            // Someone changed the status after the caller's page was rendered. With no rendered
            // status to compare, the one transition no list offers is still refused: Complete
            // must not bring a Deleted task back as Completed.
            return StatusChange.STALE;
        }
        applyStatus(loggedInInfo, tickler, provider, status);
        return StatusChange.APPLIED;
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Tickler getTicklerForUpdate(LoggedInInfo loggedInInfo, Integer id) {
        checkPrivilege(loggedInInfo, PRIVILEGE_UPDATE);
        if (id == null || id <= 0) return null;

        Tickler locked = ticklerDao.findForUpdate(id);
        if (locked == null) return null;
        if (isAssignedPatient(locked.getDemographicNo())) {
            requirePatientWrite(loggedInInfo, locked.getDemographicNo(), PRIVILEGE_UPDATE);
        }
        // findForUpdate has loaded the comments and the history on the locked instance. The detail
        // query of getTickler() is deliberately not run here: after the locked load it fails for a
        // tickler stored with program_id 0 (see TicklerDaoImpl.findForUpdate).

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.getTickler", "id=" + id);

        return locked;
    }

    @Deprecated
    @Override
    public void sendNotification(LoggedInInfo loggedInInfo, Tickler t) throws IOException {
        throw new UnsupportedOperationException("This method is no longer supported.");

    }

    @Override
    @Transactional
    public void completeTickler(LoggedInInfo loggedInInfo, Integer tickler_id, String provider) {
        checkPrivilege(loggedInInfo, PRIVILEGE_UPDATE);

        updateStatus(loggedInInfo, tickler_id, provider, Tickler.STATUS.C);
    }

    @Override
    @Transactional
    public void deleteTickler(LoggedInInfo loggedInInfo, Integer tickler_id, String provider) {
        checkPrivilege(loggedInInfo, PRIVILEGE_UPDATE);

        updateStatus(loggedInInfo, tickler_id, provider, Tickler.STATUS.D);
    }

    @Override
    @Transactional
    public void resolveTicklersBySubstring(LoggedInInfo loggedInInfo, String providerNo, List<String> demographicIds,
                                           String remString) {
        checkPrivilege(loggedInInfo, PRIVILEGE_UPDATE);

        List<Integer> tmp = new ArrayList<Integer>();
        for (String str : demographicIds) {
            tmp.add(Integer.parseInt(str));
        }
        List<Tickler> ticklers = new ArrayList<>(ticklerDao.findActiveByMessageForPatients(tmp, remString));
        ticklers.sort(java.util.Comparator.comparing(Tickler::getId));
        for (Tickler t : ticklers) {
            deleteTickler(loggedInInfo, t.getId(), providerNo);
        }
    }

    @Override
    public List<CustomFilter> getCustomFilters() {
        return customFilterDao.getCustomFilters();
    }

    @Override
    public List<CustomFilter> getCustomFilters(String provider_no) {
        return customFilterDao.findByProviderNo(provider_no);
    }

    @Override
    public List<CustomFilter> getCustomFilterWithShortCut(String providerNo) {
        return customFilterDao.getCustomFilterWithShortCut(providerNo);
    }

    @Override
    public CustomFilter getCustomFilter(String name) {
        return customFilterDao.findByName(name);
    }

    @Override
    public CustomFilter getCustomFilter(String name, String providerNo) {
        return customFilterDao.findByNameAndProviderNo(name, providerNo);
    }

    @Override
    public CustomFilter getCustomFilterById(Integer id) {
        return customFilterDao.find(id);
    }

    @Override
    public void saveCustomFilter(CustomFilter filter) {
        if (filter.getId() == null || filter.getId().intValue() == 0) {
            customFilterDao.persist(filter);
        } else {
            customFilterDao.merge(filter);
        }
    }

    @Override
    public void deleteCustomFilter(String name) {
        customFilterDao.deleteCustomFilter(name);
    }

    @Override
    public void deleteCustomFilterById(Integer id) {
        customFilterDao.remove(id);
    }

    @Override
    public void addTickler(String demographic_no, String message, Tickler.STATUS status, String service_date,
                           String creator, Tickler.PRIORITY priority, String task_assigned_to) {

        String date = service_date;
        if (date != null && !date.equals("now()")) { // Just a hack for now.
            date = "'" + service_date + "'";
        }

        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
        Tickler t = new Tickler();
        t.setDemographicNo(Integer.parseInt(demographic_no));
        t.setMessage(message);
        t.setStatus(status);
        t.setUpdateDate(new Date());
        try {
            t.setServiceDate(formatter.parse(service_date));
        } catch (ParseException e) {
            MiscUtils.getLogger().error("Error", e);
            t.setServiceDate(new Date());
        }
        t.setCreator(creator);
        t.setPriority(priority);
        t.setTaskAssignedTo(task_assigned_to);

        ticklerDao.persist(t);
    }

    @Override
    public boolean hasTickler(String demographic, String task_assigned_to, String message) {
        List<Tickler> ticklers = ticklerDao.findByDemographicIdTaskAssignedToAndMessage(Integer.parseInt(demographic),
                task_assigned_to, message);
        return !ticklers.isEmpty();
    }

    @Override
    public void createTickler(String demoNo, String provNo, String message, String assignedTo) {
        Tickler t = new Tickler();
        t.setDemographicNo(Integer.parseInt(demoNo));
        t.setMessage(message);
        t.setCreator(provNo);
        t.setTaskAssignedTo(assignedTo);
        ticklerDao.persist(t);
    }

    @Override
    @Transactional
    public void resolveTicklers(LoggedInInfo loggedInInfo, String providerNo, List<String> cdmPatientNos,
                                String remString) {
        resolveTicklersBySubstring(loggedInInfo, providerNo, cdmPatientNos, remString);
    }

    @Override
    public List<Tickler> listTicklers(LoggedInInfo loggedInInfo, Integer demographicNo, Date beginDate, Date endDate) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);

        List<Tickler> result = ticklerDao.listTicklers(demographicNo, beginDate, endDate);

        for (Tickler tmp : result) {
            // --- log action ---
            LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.listTicklers", "ticklerId=" + tmp.getId());
        }

        return result;
    }

    @Override
    public List<Tickler> findActiveByDemographicNo(LoggedInInfo loggedInInfo, Integer demographicNo) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);

        List<Tickler> result = ticklerDao.findActiveByDemographicNo(demographicNo);

        for (Tickler tmp : result) {
            // --- log action ---
            LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.listTicklers", "ticklerId=" + tmp.getId());
        }

        return result;
    }

    @Override
    public List<Tickler> search_tickler_bydemo(LoggedInInfo loggedInInfo, Integer demographicNo, String status,
                                               Date beginDate, Date endDate) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);

        List<Tickler> result = ticklerDao.search_tickler_bydemo(demographicNo, status, beginDate, endDate);

        for (Tickler tmp : result) {
            // --- log action ---
            LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.search_tickler_bydemo",
                    "ticklerId=" + tmp.getId());
        }

        return result;
    }

    @Override
    public List<Tickler> search_tickler(LoggedInInfo loggedInInfo, Integer demographicNo, Date endDate) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);

        return ticklerDao.search_tickler(demographicNo, endDate);

        // for(Tickler tmp:result) {
        // //--- log action ---
        // LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.search_tickler",
        // "ticklerId="+tmp.getId());
        // }
        //
        // return result;
    }

    @Override
    public List<TicklerTextSuggest> getActiveTextSuggestions(LoggedInInfo loggedInInfo) {
        return this.ticklerTextSuggestDao.getActiveTicklerTextSuggests();
    }

    /**
     * Retrieves a paginated list of lightweight tickler DTOs optimized for
     * server-side DataTables display. Uses JPQL projection to avoid eager loading
     * of full entity graphs, then batch-loads comments and links.
     *
     * <p>Logs the access when filtering by a specific demographic number.</p>
     *
     * @param loggedInInfo LoggedInInfo the logged-in user context for authorization
     * @param filter CustomFilter the filter criteria (status, provider, assignee, dates, etc.)
     * @param offset int the zero-based starting row index for pagination
     * @param limit int the maximum number of ticklers to return
     * @return List&lt;TicklerListDTO&gt; list of tickler DTOs with comments and links populated
     * @throws SecurityException if the user lacks read privilege on _tickler
     * @since 2026-02-27
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public List<TicklerListDTO> getTicklerDTOs(LoggedInInfo loggedInInfo, CustomFilter filter, int offset, int limit) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);

        List<TicklerListDTO> result = ticklerDao.getTicklerDTOs(withFacilityProgramScope(loggedInInfo, filter), offset, limit);

        if (filter != null && filter.getDemographicNo() != null && !filter.getDemographicNo().isEmpty()
                && !"All Clients".equalsIgnoreCase(filter.getDemographicNo())) {
            LogAction.addLogSynchronous(loggedInInfo, "TicklerManager.getTicklerDTOs",
                    "demographicNo=" + LogSafe.sanitize(filter.getDemographicNo()));
        }

        return result;
    }

    /**
     * Retrieves all tickler DTOs matching the given filter without pagination.
     * Uses JPQL projection to avoid eager loading, then batch-loads comments
     * and links.
     *
     * @param loggedInInfo LoggedInInfo the logged-in user context for authorization
     * @param filter CustomFilter the filter criteria (status, provider, assignee, dates, etc.)
     * @return List&lt;TicklerListDTO&gt; list of all matching tickler DTOs with comments and links populated
     * @throws SecurityException if the user lacks read privilege on _tickler
     * @since 2026-02-27
     */
    @Override
    public List<TicklerListDTO> getTicklerDTOs(LoggedInInfo loggedInInfo, CustomFilter filter) {
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);

        return ticklerDao.getTicklerDTOs(withFacilityProgramScope(loggedInInfo, filter));
    }

    private boolean isFacilityFilteringEnabled() {
        return CarlosProperties.getInstance().getBooleanProperty("FILTER_ON_FACILITY", "true");
    }

    private CustomFilter withFacilityProgramScope(LoggedInInfo loggedInInfo, CustomFilter filter) {
        if (filter == null || !isFacilityFilteringEnabled()) {
            return filter;
        }
        String callerProviderNo = loggedInInfo == null ? null : loggedInInfo.getLoggedInProviderNo();
        Map<Integer, Set<String>> allowedByProgram = resolveAllowedAssigneesByProgram(loggedInInfo, callerProviderNo);

        String requestedProgramRaw = filter.getProgramId();
        boolean hasExplicitProgramFilter = requestedProgramRaw != null
                && !requestedProgramRaw.trim().isEmpty()
                && !"All Programs".equals(requestedProgramRaw.trim());

        CustomFilter.ProgramAccessScope scope;
        if (hasExplicitProgramFilter) {
            Integer requestedProgramId = parsePositiveInt(requestedProgramRaw.trim());
            if (requestedProgramId == null || !allowedByProgram.containsKey(requestedProgramId)) {
                scope = new CustomFilter.ProgramAccessScope(callerProviderNo, Collections.emptyMap(), false, true);
            } else {
                scope = new CustomFilter.ProgramAccessScope(
                        callerProviderNo,
                        Collections.singletonMap(requestedProgramId, allowedByProgram.get(requestedProgramId)),
                        false,
                        false);
            }
        } else {
            scope = new CustomFilter.ProgramAccessScope(callerProviderNo, allowedByProgram, true, false);
        }
        return filter.copyWithProgramAccessScope(scope);
    }

    private Map<Integer, Set<String>> resolveAllowedAssigneesByProgram(LoggedInInfo loggedInInfo, String callerProviderNo) {
        if (loggedInInfo == null || loggedInInfo.getCurrentFacility() == null
                || loggedInInfo.getCurrentFacility().getId() == null
                || callerProviderNo == null || callerProviderNo.isEmpty()
                || programManager == null || programProviderDAO == null
                || programAccessDAO == null || caseManagementManager == null) {
            return Collections.emptyMap();
        }
        List<ProgramProvider> callerDomain = programProviderDAO.getProgramDomain(callerProviderNo);
        if (callerDomain == null || callerDomain.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<Integer, List<Secrole>> callerRolesByProgram = new LinkedHashMap<>();
        for (ProgramProvider callerEntry : callerDomain) {
            if (callerEntry == null || callerEntry.getProgramId() == null || callerEntry.getProgramId() <= 0) {
                continue;
            }
            Integer progId = callerEntry.getProgramId().intValue();
            if (!programManager.hasAccessBasedOnCurrentFacility(loggedInInfo, progId)) {
                continue;
            }
            callerRolesByProgram.computeIfAbsent(progId, k -> new ArrayList<>());
            if (callerEntry.getRole() != null) {
                callerRolesByProgram.get(progId).add(callerEntry.getRole());
            }
        }

        Map<Integer, Set<String>> allowedAssigneesByProgram = new LinkedHashMap<>();
        for (Map.Entry<Integer, List<Secrole>> progEntry : callerRolesByProgram.entrySet()) {
            Integer progId = progEntry.getKey();
            List<Secrole> callerRoles = progEntry.getValue();
            Map<String, ProgramAccess> accessMap = loadNormalizedProgramAccessMap(progId);
            List<ProgramProvider> programMembers = programProviderDAO.getProgramProviders(Long.valueOf(progId));
            Set<String> allowedAssignees = new LinkedHashSet<>();
            if (programMembers != null) {
                for (ProgramProvider member : programMembers) {
                    if (member == null || member.getProviderNo() == null) {
                        continue;
                    }
                    if (Objects.equals(member.getProviderNo(), callerProviderNo)) {
                        allowedAssignees.add(member.getProviderNo());
                        continue;
                    }
                    if (member.getRole() == null || member.getRole().getRoleName() == null) {
                        continue;
                    }
                    String assigneeRoleLower = asciiLower(member.getRole().getRoleName());
                    for (Secrole callerRole : callerRoles) {
                        if (isRoleAllowedToReadAssigneeRole(accessMap, callerRole, assigneeRoleLower)) {
                            allowedAssignees.add(member.getProviderNo());
                            break;
                        }
                    }
                }
            }
            allowedAssigneesByProgram.put(progId, allowedAssignees);
        }
        return allowedAssigneesByProgram;
    }

    private Map<String, ProgramAccess> loadNormalizedProgramAccessMap(Integer programId) {
        List<ProgramAccess> accessList = programAccessDAO.getAccessListByProgramId(Long.valueOf(programId));
        Map<String, ProgramAccess> raw = caseManagementManager.convertProgramAccessListToMap(accessList);
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, ProgramAccess> normalized = new LinkedHashMap<>(raw.size());
        for (Map.Entry<String, ProgramAccess> entry : raw.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                normalized.put(asciiLower(entry.getKey()), entry.getValue());
            }
        }
        return normalized;
    }

    private boolean isRoleAllowedToReadAssigneeRole(Map<String, ProgramAccess> programAccessMap,
                                                    Secrole callerRole,
                                                    String assigneeRoleLower) {
        if (callerRole == null || assigneeRoleLower == null) {
            return false;
        }
        ProgramAccess pa = programAccessMap.get("read ticklers assigned to a " + assigneeRoleLower);
        if (pa != null) {
            return pa.isAllRoles() || caseManagementManager.isRoleIncludedInAccess(pa, callerRole);
        }
        return assigneeRoleLower.equals(asciiLower(callerRole.getRoleName()));
    }

    private static Integer parsePositiveInt(String value) {
        try {
            int parsed = Integer.parseInt(value);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Pure ASCII lowercasing for CAISI role/access comparisons without locale sensitivity. */
    private static String asciiLower(String value) {
        if (value == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            sb.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return sb.toString();
    }

    private void checkPrivilege(LoggedInInfo loggedInInfo, String privilege) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", privilege, null) || loggedInInfo == null) {
            throw new SecurityException("missing required sec object (_tickler)");
        }
    }
}
