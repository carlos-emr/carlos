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
package io.github.carlos_emr.carlos.casemgmt.service.impl;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.casemgmt.common.EChartNoteEntry;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionCriteria;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionResult;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplay;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplayLocal;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplayNonNote;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.encounter.data.EctFormData.PatientForm;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Default implementation of the notes service
 */
@Component
public class DefaultNoteService implements NoteService {

    /** Says that saved forms could not be read. It passes every range of dates, because one of them could lie in it. */
    private static final String FORM_GAP = "form_gap";

    private static final int INVOICE_BATCH_SIZE = 500;

    private static Logger logger = MiscUtils.getLogger();

    @Autowired
    @Qualifier("caseManagementNoteDAO")
    private CaseManagementNoteDAO caseManagementNoteDao;

    @Autowired
    private GroupNoteDao groupNoteDao;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    @Autowired
    private RolesManager rolesManager;

    @Autowired
    private SecUserRoleDao secUserRoleDao;

    @Autowired
    private BillingONCHeader1Dao billingONCHeader1Dao;

    @Autowired
    private CaseManagementManager caseManagementManager;

    @Autowired
    private CaseManagementIssueNotesDao cmeIssueNotesDao;

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public NoteSelectionResult findNotes(LoggedInInfo loggedInInfo, NoteSelectionCriteria criteria) {
        logger.debug("LOOKING UP NOTES: " + criteria);

        List<EChartNoteEntry> entries = new ArrayList<EChartNoteEntry>();

        int demographicId = criteria.getDemographicId();
        String demoNo = "" + demographicId;
        long startTime = System.currentTimeMillis();
        long intTime = System.currentTimeMillis();

        // Gets some of the note data, no relationships, not the note/history..just
        // enough
        List<Map<String, Object>> notes = caseManagementNoteDao.getRawNoteInfoMapByDemographic(demoNo);
        Set<String> revisionUuids = new HashSet<>();

        // Rows are newest revision first. Each migrated row without a UUID is its own note.
        for (Map<String, Object> note : notes) {
            String uuid = (String) note.get("uuid");
            if (uuid != null && !uuid.isBlank() && !revisionUuids.add(uuid)) {
                continue;
            }

            EChartNoteEntry e = new EChartNoteEntry();
            e.setId(note.get("id"));
            e.setDate((Date) note.get("observation_date"));
            e.setProviderNo((String) note.get("providerNo"));
            e.setProgramId(ConversionUtils.fromIntString(note.get("program_no")));
            e.setRole((String) note.get("reporter_caisi_role"));
            e.setType("local_note");
            entries.add(e);
        }

        logger.debug("FETCHED " + notes.size() + " NOTE META IN " + (System.currentTimeMillis() - intTime) + "ms");
        intTime = System.currentTimeMillis();

        List<GroupNoteLink> groupNotesInfo = this.getGroupNoteIds(loggedInInfo, demographicId);
        Map<Long, CaseManagementNote> visibleGroups = visibleGroupNotes(loggedInInfo, criteria.getProgramId(), groupNotesInfo);
        if (groupNotesInfo != null) {
            for (GroupNoteLink note : groupNotesInfo) {
                if (note.getNoteId() == null || !visibleGroups.containsKey(note.getNoteId().longValue())) {
                    continue;
                }
                EChartNoteEntry e = new EChartNoteEntry();
                e.setId(note.getNoteId());
                e.setDate(note.getCreated());
                e.setRole(visibleGroups.get(note.getNoteId().longValue()).getReporter_caisi_role());
                e.setType("group_note");
                entries.add(e);
            }
        }

        if (groupNotesInfo != null) {
            logger.debug("FETCHED " + groupNotesInfo.size() + " GROUP NOTES META IN "
                    + (System.currentTimeMillis() - intTime) + "ms");
        }
        intTime = System.currentTimeMillis();

        ArrayList<HashMap<String, ? extends Object>> eForms =
                securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "r", demoNo)
                        ? EFormUtil.listPatientEFormsNoData(loggedInInfo, demoNo) : new ArrayList<>();
        for (HashMap<String, ? extends Object> eform : eForms) {
            EChartNoteEntry e = new EChartNoteEntry();
            e.setId(eform.get("fdid"));

            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            String date = (String) eform.get("formDate") + " " + (String) eform.get("formTime");
            try {
                e.setDate(sdf.parse(date));
            } catch (ParseException e1) {
                logger.error("Unable to parse date " + date, e1);
            }
            e.setProviderNo((String) eform.get("providerNo"));
            e.setType("eform");
            entries.add(e);
        }

        logger.debug("FETCHED " + eForms.size() + " EFORMS META IN " + (System.currentTimeMillis() - intTime) + "ms");
        intTime = System.currentTimeMillis();

        ArrayList<PatientForm> allPatientForms = FormAccess.mayOpenSome(securityInfoManager, loggedInInfo, demoNo)
                ? EctFormData.getGroupedPatientFormsFromAllTables(loggedInInfo, demographicId) : new ArrayList<>();
        for (PatientForm patientForm : allPatientForms) {
            EChartNoteEntry e = new EChartNoteEntry();
            e.setId(new String[]{patientForm.getFormName(), patientForm.getFormId()});
            e.setDate(patientForm.edited != null ? patientForm.edited : patientForm.created);
            e.setType(patientForm.isGap() ? FORM_GAP : "encounter_form");
            entries.add(e);
        }

        logger.debug(
                "FETCHED " + allPatientForms.size() + " FORMS IN " + (System.currentTimeMillis() - intTime) + "ms");
        intTime = System.currentTimeMillis();

        List<Map<String, Object>> bills = null;
        if (CarlosProperties.getInstance().getProperty("billregion", "").equalsIgnoreCase("ON")
                && securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", demoNo)) {
            bills = billingONCHeader1Dao.getInvoicesMeta(Integer.parseInt(demoNo));
            for (Map<String, Object> h1 : bills) {
                EChartNoteEntry e = new EChartNoteEntry();
                e.setId(h1.get("id"));
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
                String date = h1.get("billingDate") + " " + h1.get("billing_time");
                try {
                    e.setDate(sdf.parse(date));
                } catch (ParseException e1) {
                    logger.error("Unable to parse date " + date + " for note " + e.getId(), e1);
                }
                e.setProviderNo((String) h1.get("provider_no"));
                // e.setProgramId(Integer.parseInt((String)note[3]));
                // e.setRoleId(Integer.parseInt((String)note[4]));
                e.setType("invoice");
                entries.add(e);
            }

            logger.debug(
                    "FETCHED " + bills.size() + " INVIOCES META IN " + (System.currentTimeMillis() - intTime) + "ms");
            intTime = System.currentTimeMillis();

        }

        // we now have this huge list
        // sort it by date or whatever
        if (criteria.isNoteSortSpecified()) {
            String sort = criteria.getNoteSort();
            if ("observation_date_desc".equals(sort)) {
                Collections.sort(entries, EChartNoteEntry.getDateComparatorDesc());
            } else if ("observation_date_asc".equals(sort)) {
                Collections.sort(entries, EChartNoteEntry.getDateComparator());
            }
        } else {
            Collections.sort(entries, EChartNoteEntry.getDateComparator());
        }

        logger.debug("SORTED " + entries.size() + " IN " + (System.currentTimeMillis() - intTime) + "ms");
        intTime = System.currentTimeMillis();

        String programId = criteria.getProgramId();

        // apply CAISI permission filter - local notes
        entries = caseManagementManager.filterNotes1(loggedInInfo, entries, programId);
        logger.debug(
                "FILTER NOTES (CAISI) " + (System.currentTimeMillis() - intTime) + "ms entries size " + entries.size());
        intTime = System.currentTimeMillis();


        // apply providers filter
        entries = applyProviderFilter(entries, criteria.getProviders());
        logger.debug("FILTER NOTES PROVIDER " + (System.currentTimeMillis() - intTime) + "ms entries size "
                + entries.size());
        intTime = System.currentTimeMillis();

        // apply role filter
        entries = applyRoleFilter1(entries, criteria.getRoles());
        logger.debug(
                "FILTER NOTES ROLES " + (System.currentTimeMillis() - intTime) + "ms entries size " + entries.size());
        intTime = System.currentTimeMillis();

        // apply issues filter
        entries = applyIssueFilter1(entries, criteria.getIssues());
        logger.debug(
                "FILTER NOTES ISSUES " + (System.currentTimeMillis() - intTime) + "ms entries size " + entries.size());
        intTime = System.currentTimeMillis();

        // apply date range filter
        entries = applyDateRangeFilter1(entries, criteria.getStartDate(), criteria.getEndDate());
        logger.debug(
                "FILTER NOTES BY DATE " + (System.currentTimeMillis() - intTime) + "ms entries size " + entries.size());
        intTime = System.currentTimeMillis();

        NoteSelectionResult result = new NoteSelectionResult();

        List<EChartNoteEntry> slice = null;
        if (criteria.isSliceFromEndOfList()) {
            slice = sliceFromEndOfList(criteria, entries, result);
        } else {
            slice = sliceFromStartOfList(criteria, entries, result);
        }
        logger.debug("CREATED SLICE OF SIZE  " + slice.size() + " IN " + (System.currentTimeMillis() - intTime) + "ms");
        intTime = System.currentTimeMillis();

        // we now have the slice we want to return
        ArrayList<NoteDisplay> notesToDisplay = new ArrayList<NoteDisplay>();

        if (slice.size() > 0) {
            // figure out what we need to retrieve
            List<Long> localNoteIds = new ArrayList<Long>();
            List<Long> groupNoteIds = new ArrayList<Long>();
            List<Integer> invoiceIds = new ArrayList<Integer>();

            for (EChartNoteEntry entry : slice) {
                if (entry.getType().equals("local_note")) {
                    localNoteIds.add((Long) entry.getId());
                } else if (entry.getType().equals("invoice")) {
                    invoiceIds.add((Integer) entry.getId());
                } else if (entry.getType().equals("group_note")) {
                    groupNoteIds.add(((Integer) entry.getId()).longValue());
                }
            }

            List<CaseManagementNote> localNotes = caseManagementNoteDao.getNotes(localNoteIds);

            logger.debug("FETCHED " + localNotes.size() + " NOTES IN " + (System.currentTimeMillis() - intTime) + "ms");
            intTime = System.currentTimeMillis();

            var invoices = loadInvoices(demographicId, invoiceIds);

            logger.debug(
                    "FETCHED " + invoices.size() + " INVOICES IN " + (System.currentTimeMillis() - intTime) + "ms");
            intTime = System.currentTimeMillis();

            var localNotesById = indexNotes(localNotes);
            var editors = caseManagementNoteDao.getTimelineEditors(localNotes);
            for (CaseManagementNote note : localNotes) {
                note.setEditors(Objects.requireNonNull(editors.get(note.getId()), "Missing editor result for a selected note"));
            }
            List<Long> pageNoteIds = new ArrayList<>(localNoteIds);
            pageNoteIds.addAll(groupNoteIds);
            var pageIssues = caseManagementNoteDao.getTimelineIssues(pageNoteIds);
            Set<Long> supersededGroupNotes = groupNoteIds.isEmpty() ? Set.of()
                    : caseManagementNoteDao.getSupersededNoteIds(groupNoteIds);

            for (EChartNoteEntry entry : slice) {
                if (entry.getType().equals("local_note")) {
                    Long noteId = (Long) entry.getId();
                    notesToDisplay.add(new NoteDisplayLocal(loggedInInfo, takeNote(noteId, localNotesById),
                            pageIssues.getOrDefault(noteId, List.of())));
                } else if (entry.getType().equals("eform")) {
                    notesToDisplay.add(new NoteDisplayNonNote(findEform((String) entry.getId(), eForms)));
                } else if (entry.getType().equals("encounter_form") || entry.getType().equals(FORM_GAP)) {
                    notesToDisplay
                            .add(new NoteDisplayNonNote(findPatientForm((String[]) entry.getId(), allPatientForms)));
                } else if (entry.getType().equals("invoice")) {
                    notesToDisplay.add(invoices.get((Integer) entry.getId()));
                } else if (entry.getType().equals("group_note")) {
                    // Each selected link displays the same authorized body, including repeated links.
                    CaseManagementNote note = visibleGroups.get(((Integer) entry.getId()).longValue());
                    NoteDisplayLocal disp = new NoteDisplayLocal(loggedInInfo, note,
                            pageIssues.getOrDefault(note.getId(), List.of()));
                    disp.setReadOnly(true);
                    disp.setGroupNote(true);
                    disp.setNewerRevision(supersededGroupNotes.contains(note.getId()));
                    disp.setLocation(String.valueOf(note.getDemographic_no()));
                    notesToDisplay.add(disp);
                }
            }

        }
        logger.debug("Total Time to load the notes=" + (System.currentTimeMillis() - startTime) + "ms.");
        result.getNotes().addAll(notesToDisplay);
        return result;
    }

    private static List<EChartNoteEntry> sliceFromStartOfList(NoteSelectionCriteria criteria,
                                                              List<EChartNoteEntry> entries, NoteSelectionResult result) {
        List<EChartNoteEntry> slice = new ArrayList<EChartNoteEntry>();
        int numToReturn = criteria.getMaxResults();
        int offset = criteria.getFirstResult();
        int startingPoint = offset;
        int endingPoint = offset + numToReturn;

        if (offset < 0) {
            startingPoint = 0;
        }

        if (endingPoint > (entries.size())) {
            endingPoint = entries.size();
        }
        logger.debug("Timeline entries {} start {} end {} offset {} limit {}", entries.size(), startingPoint, endingPoint,
                offset, numToReturn);
        for (int x = startingPoint; x < endingPoint; x++) {
            slice.add(entries.get(x));
        }
        logger.debug("Timeline slice size {} limit {}", slice.size(), criteria.getMaxResults());
        if (slice.size() == criteria.getMaxResults()) {
            result.setMoreNotes(true);
        }
        return slice;
    }

    private static List<EChartNoteEntry> sliceFromEndOfList(NoteSelectionCriteria criteria,
                                                            List<EChartNoteEntry> entries, NoteSelectionResult result) {
        List<EChartNoteEntry> slice = new ArrayList<EChartNoteEntry>();
        int numToReturn = criteria.getMaxResults();
        int offset = criteria.getFirstResult();

        if (offset <= 0) {
            // this is the first fetch, we want the last items up to numToReturn
            int endOfTheList = entries.size();
            int startingPoint = endOfTheList - numToReturn;
            if (startingPoint < 0)
                startingPoint = 0;
            for (int x = startingPoint; x < endOfTheList; x++) {
                slice.add(entries.get(x));
            }
        } else {
            if (entries.size() >= offset) {
                int endingPoint = entries.size() - offset;
                int startingPoint = endingPoint - numToReturn;
                if (startingPoint < 0)
                    startingPoint = 0;
                for (int x = startingPoint; x < endingPoint; x++) {
                    slice.add(entries.get(x));
                }
            }
            result.setMoreNotes(true);
        }
        return slice;
    }

    private Map<Integer, NoteDisplay> loadInvoices(int demographicId, List<Integer> invoiceIds) {
        Map<Integer, NoteDisplay> displays = new HashMap<>();
        List<Integer> ids = invoiceIds.stream().distinct().toList();
        for (int start = 0; start < ids.size(); start += INVOICE_BATCH_SIZE) {
            var batch = ids.subList(start, Math.min(start + INVOICE_BATCH_SIZE, ids.size()));
            var invoices = billingONCHeader1Dao.getTimelineInvoices(demographicId, batch);
            // A short page signals the end of history. Let the client retry a stale slice
            // if a selected header was removed or reassigned since the metadata read.
            if (invoices.size() != batch.size()) {
                throw new IllegalStateException("Missing header for a selected invoice");
            }
            Map<Integer, List<BillingONItem>> items = new HashMap<>();
            // The DAO orders by invoice and item ID. Keep that order within each display.
            for (var item : billingONCHeader1Dao.findActiveItemsByInvoiceNos(batch)) {
                items.computeIfAbsent(item.getCh1Id(), ignored -> new ArrayList<>()).add(item);
            }
            for (var invoice : invoices) {
                Integer id = invoice.header().getId();
                displays.put(id, new NoteDisplayNonNote(invoice.header(), items.getOrDefault(id, List.of()),
                        invoice.biller(), invoice.creator()));
            }
        }
        return displays;
    }

    private PatientForm findPatientForm(String[] id, List<PatientForm> forms) {
        for (PatientForm form : forms) {
            if (id[0].equals(form.getFormName()) && id[1].equals(form.getFormId())) {
                forms.remove(form);
                return form;
            }
        }
        return null;
    }

    private Map<String, ? extends Object> findEform(String id, ArrayList<HashMap<String, ? extends Object>> eforms) {
        for (HashMap<String, ? extends Object> eform : eforms) {
            if (id.equals(eform.get("fdid"))) {
                eforms.remove(eform);
                return eform;
            }
        }
        return null;
    }

    private List<GroupNoteLink> getGroupNoteIds(LoggedInInfo loggedInInfo, int demographicNo) {
        if (loggedInInfo == null) {
            return new ArrayList<GroupNoteLink>();
        }
        io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao prefs = null;
        try {
            prefs = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                    io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao.class);
        } catch (RuntimeException ignored) {
            return new ArrayList<GroupNoteLink>();
        }
        if (prefs == null || !prefs.isReadBooleanPreference(
                io.github.carlos_emr.carlos.commn.model.SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)) {
            return new ArrayList<GroupNoteLink>();
        }

        return groupNoteDao.findLinksByDemographic(demographicNo).stream()
                .filter(link -> link.isActive() && Integer.valueOf(demographicNo).equals(link.getDemographicNo()))
                .toList();
    }

    /**
     * Apply the group reader's facility rule and, with programs on, live role before counting or paging entries.
     * While programs are off a note carries no reporter role, so whoever may open the chart reads its group notes.
     */
    private Map<Long, CaseManagementNote> visibleGroupNotes(LoggedInInfo login, String program, List<GroupNoteLink> links) {
        if (links == null || links.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = links.stream().map(GroupNoteLink::getNoteId).filter(java.util.Objects::nonNull)
                .map(Integer::longValue).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        boolean roleRequired = CarlosProperties.getInstance().isProgramsEnabled();
        List<SecUserRole> activeRoles = roleRequired ? secUserRoleDao.getUserRoles(login.getLoggedInProviderNo()) : List.of();
        if (roleRequired && (activeRoles == null || activeRoles.isEmpty())) {
            return Map.of();
        }
        Map<Long, CaseManagementNote> visible = new HashMap<>();
        int batchSize = 500;
        for (int start = 0; start < ids.size(); start += batchSize) {
            List<Long> batch = ids.subList(start, Math.min(start + batchSize, ids.size()));
            Set<Long> expected = new HashSet<>(batch);
            // A note removed since the link query simply drops out before pagination.
            List<CaseManagementNote> linked = caseManagementNoteDao.getNotes(batch).stream()
                    .filter(note -> note != null && expected.contains(note.getId()))
                    .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
            if (linked.isEmpty()) {
                continue;
            }
            for (CaseManagementNote note : caseManagementManager.filterNotes(login, login.getLoggedInProviderNo(), linked, program)) {
                if (!roleRequired || holdsReporterRole(activeRoles, note.getReporter_caisi_role())) {
                    visible.put(note.getId(), note);
                }
            }
        }
        return visible;
    }

    private boolean holdsReporterRole(List<SecUserRole> activeRoles, String reporterRole) {
        // 0 means that no role was recorded. The lookup throws for it, which would lose the whole chart for one link.
        if (reporterRole == null || !reporterRole.matches("[1-9][0-9]{0,8}")) {
            return false;
        }
        var reporter = rolesManager.getRole(reporterRole);
        return reporter != null && reporter.getRoleName() != null && activeRoles.stream()
                .anyMatch(role -> role.getActive() && reporter.getRoleName().equals(role.getRoleName()));
    }

    private List<EChartNoteEntry> applyProviderFilter(List<EChartNoteEntry> notes, List<String> providerNo) {
        boolean skipFilter = false;
        List<EChartNoteEntry> filteredNotes = new ArrayList<EChartNoteEntry>();

        if (providerNo != null && (providerNo.contains("a") || providerNo.isEmpty())) {
            skipFilter = true;
            Collections.sort(providerNo);
        }

        for (Iterator<EChartNoteEntry> iter = notes.iterator(); iter.hasNext(); ) {
            EChartNoteEntry note = iter.next();
            if (!note.getType().equals("local_note") && !note.getType().equals("eform")
                    && !note.getType().equals("encounter_form") && !note.getType().equals(FORM_GAP) && !note.getType().equals("invoice")) {
                filteredNotes.add(note);
                continue;
            }
            if (skipFilter) {
                filteredNotes.add(note);
            } else {
                if (note.getProviderNo() == null) {
                    continue;
                }

                if (providerNo.contains(note.getProviderNo())) {
                    filteredNotes.add(note);
                }
            }
        }

        return filteredNotes;
    }

    private List<EChartNoteEntry> applyRoleFilter1(List<EChartNoteEntry> notes, List<String> roleId) {
        // While programs are off a note is saved without a role (role 0), so any chosen role would
        // hide the notes written since. The choice can still arrive from an open page or the REST API.
        if (roleId.isEmpty() || roleId.contains("a") || !CarlosProperties.getInstance().isProgramsEnabled()) {
            return notes;
        }
        Collections.sort(roleId);

        List<EChartNoteEntry> filteredNotes = new ArrayList<EChartNoteEntry>();
        for (Iterator<EChartNoteEntry> iter = notes.listIterator(); iter.hasNext(); ) {
            EChartNoteEntry note = iter.next();
            if (!note.getType().equals("local_note")) {
                filteredNotes.add(note);
                continue;
            }

            if (roleId.contains(note.getRole())) {
                filteredNotes.add(note);
            }
        }

        return filteredNotes;
    }

    private List<EChartNoteEntry> applyDateRangeFilter1(List<EChartNoteEntry> notes, Date startDate, Date endDate) {
        if (startDate == null && endDate == null) {
            return notes;
        }

        List<EChartNoteEntry> filteredNotes = new ArrayList<>();
        for (EChartNoteEntry note : notes) {
            Date date = note.getDate();
            if (note.getType().equals(FORM_GAP)
                    || date != null && (startDate == null || date.after(startDate)) && (endDate == null || date.before(endDate))) {
                filteredNotes.add(note);
            }
        }
        return filteredNotes;
    }

    private List<EChartNoteEntry> applyIssueFilter1(List<EChartNoteEntry> notes, List<String> issueId) {
        if (issueId.isEmpty() || issueId.contains("a")) {
            return notes;
        }

        List<EChartNoteEntry> filteredNotes = new ArrayList<EChartNoteEntry>();

        if (issueId.contains("n")) {
            List<Integer> candidateIds = new ArrayList<>(notes.size());
            for (EChartNoteEntry e : notes) {
                Integer id = safeToInt(e.getId());
                if (id != null) {
                    candidateIds.add(id);
                }
            }
            Map<Integer, List<CaseManagementIssue>> issuesByNoteId = candidateIds.isEmpty()
                    ? Collections.emptyMap()
                    : cmeIssueNotesDao.getNoteIssuesByNoteIds(candidateIds);
            for (EChartNoteEntry e : notes) {
                Integer id = safeToInt(e.getId());
                if (id == null) continue;
                List<CaseManagementIssue> issues = issuesByNoteId != null ? issuesByNoteId.get(id) : null;
                if (issues == null || issues.isEmpty()) {
                    filteredNotes.add(e);
                }
            }
            return filteredNotes;
        }

        List<Integer> noteIds = cmeIssueNotesDao.getNoteIdsWhichHaveIssues(issueId.toArray(new String[]{}));

        // Integer
        if (noteIds != null) {
            Set<Integer> noteIdSet = new HashSet<>(noteIds);
            for (EChartNoteEntry note : notes) {
                if (!note.getType().equals("local_note")) {
                    filteredNotes.add(note);
                    continue;
                }
                Integer tmp = ((Long) note.getId()).intValue();
                if (noteIdSet.contains(tmp)) {
                    filteredNotes.add(note);
                }
            }
        }

        return filteredNotes;
    }

    public Integer safeToInt(Object obj) {
        if (obj instanceof Number) return ((Number) obj).intValue();
        if (obj instanceof String[]) {
            String[] arr = (String[]) obj;
            if (arr.length > 0) obj = arr[0];
            else return null;
        }
        try {
            return Integer.valueOf(String.valueOf(obj));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Retain DAO order within each ID so every selected occurrence consumes exactly one local body. */
    private static Map<Long, ArrayDeque<CaseManagementNote>> indexNotes(List<CaseManagementNote> notes) {
        Map<Long, ArrayDeque<CaseManagementNote>> byId = HashMap.newHashMap(notes.size());
        for (CaseManagementNote note : notes) {
            byId.computeIfAbsent(note.getId(), ignored -> new ArrayDeque<>(1)).addLast(note);
        }
        return byId;
    }

    private static CaseManagementNote takeNote(Long noteId, Map<Long, ArrayDeque<CaseManagementNote>> byId) {
        ArrayDeque<CaseManagementNote> matches = byId.get(noteId);
        if (matches == null || matches.isEmpty()) {
            throw new IllegalStateException("Missing body for a selected local note");
        }
        return matches.removeFirst();
    }
}
