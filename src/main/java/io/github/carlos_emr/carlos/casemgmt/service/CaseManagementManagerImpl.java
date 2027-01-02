/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.carlos.casemgmt.dto.CaseManagementNoteSaveResult;

import io.github.carlos_emr.carlos.PMmodule.model.*;
import io.github.carlos_emr.carlos.appt.ApptStatusData;
import io.github.carlos_emr.carlos.casemgmt.dao.*;
import io.github.carlos_emr.carlos.casemgmt.dto.CaseManagementIssueListDTO;
import io.github.carlos_emr.carlos.casemgmt.dto.CaseManagementNoteListDTO;
import io.github.carlos_emr.carlos.casemgmt.model.*;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.utility.ProgramAccessCache;
import io.github.carlos_emr.carlos.PMmodule.utility.RoleCache;
import io.github.carlos_emr.carlos.casemgmt.common.EChartNoteEntry;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.LabelValueBean;

import java.nio.file.ProviderNotFoundException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Transactional
public class CaseManagementManagerImpl implements CaseManagementManager {

    public final int SIGNATURE_SIGNED = 1;
    public final int SIGNATURE_VERIFY = 2;

    private static final String LOCAL_NOTE = "local_note";
    private static final String WRITE_PREFIX = "write ";
    private static final String ISSUES_SUFFIX = " issues";

    private String issueAccessType = "access";
    private CaseManagementNoteDAO caseManagementNoteDAO;
    private CaseManagementNoteExtDAO caseManagementNoteExtDAO;
    private CaseManagementNoteLinkDAO caseManagementNoteLinkDAO;
    private CaseManagementIssueDAO caseManagementIssueDAO;
    private IssueDAO issueDAO;
    private CaseManagementCPPDAO caseManagementCPPDAO;
    private DemographicDao demographicDao;
    
    @Autowired
    private ProviderExtDao providerExtDao;
    private RoleProgramAccessDAO roleProgramAccessDAO;
    private RolesManager roleManager;
    private CaseManagementTmpSaveDao caseManagementTmpSaveDao;
    @Autowired
    private CasemgmtNoteLockDao casemgmtNoteLockDao;
    private AdmissionManager admissionManager;

    @Autowired
    private HashAuditDao hashAuditDao;

    private UserPropertyDAO userPropertyDAO;
    private DxresearchDAO dxresearchDAO;
    @Autowired
    private io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao secUserRoleDao;
    private ProgramProviderDAO programProviderDao;
    private ProgramAccessDAO programAccessDAO;
    private SecRoleDao secRoleDao;

    private AppointmentArchiveDao appointmentArchiveDao;
    private DxDao dxDao;
    private ProgramManager programManager;
    @Autowired
    @Qualifier("allergyDao")
    private AllergyDao allergyDao;
    @Autowired
    @Qualifier("drugDao")
    private DrugDao drugDao;
    @Autowired
    private MsgDemoMapDao msgDemoMapDao;
    @Autowired
    private MessageTblDao messageTblDao;
    @Autowired
    private OscarAppointmentDao oscarAppointmentDao;

    @Autowired
    private ProgramAccessCache programAccessCache;

    @Autowired
    private RoleCache roleCache;

    private SecurityInfoManager securityInfoManager;

    @Autowired
    void injectSecurityInfoManager(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    private static final Logger logger = MiscUtils.getLogger();

    private EChartDao eChartDao = null;
    private EncounterWindowDao encounterWindowDao;

    @Override
    public void setAppointmentArchiveDao(AppointmentArchiveDao appointmentArchiveDao) {
        this.appointmentArchiveDao = appointmentArchiveDao;
    }

    @Override
    public void setDxDao(DxDao dxDao) {
        this.dxDao = dxDao;
    }

    @Override
    public CaseManagementIssue getIssueByIssueCode(String demo, String issue_code) {
        return this.caseManagementIssueDAO.getIssuebyIssueCode(demo, issue_code);
    }

    /*
     * check to see if issue has been saved for this demo beforeif it has return
     * issue; else return null
     */
    @Override
    public CaseManagementIssue getIssueById(String demo, String issue_id) {
        return this.caseManagementIssueDAO.getIssuebyId(demo, issue_id);
    }

    @Override
    public void setProgramManager(ProgramManager programManager) {
        this.programManager = programManager;
    }

    /**
     * Sets the allergy DAO used to load patient allergies.
     *
     * @param allergyDao AllergyDao allergy persistence access
     */
    public void setAllergyDao(AllergyDao allergyDao) {
        this.allergyDao = allergyDao;
    }

    /**
     * Sets the drug DAO used to load patient prescriptions.
     *
     * @param drugDao DrugDao drug persistence access
     */
    public void setDrugDao(DrugDao drugDao) {
        this.drugDao = drugDao;
    }

    /**
     * Sets the message-demographic link DAO.
     *
     * @param msgDemoMapDao MsgDemoMapDao message link persistence access
     */
    public void setMsgDemoMapDao(MsgDemoMapDao msgDemoMapDao) {
        this.msgDemoMapDao = msgDemoMapDao;
    }

    /**
     * Sets the message table DAO.
     *
     * @param messageTblDao MessageTblDao message persistence access
     */
    public void setMessageTblDao(MessageTblDao messageTblDao) {
        this.messageTblDao = messageTblDao;
    }

    /**
     * Sets the appointment DAO used when creating and locking note appointments.
     *
     * @param oscarAppointmentDao OscarAppointmentDao appointment persistence access
     */
    public void setOscarAppointmentDao(OscarAppointmentDao oscarAppointmentDao) {
        this.oscarAppointmentDao = oscarAppointmentDao;
    }

    // retrieve list of providers who have edited specific note
    @Override
    public void getEditors(CaseManagementNote note) {
        List<Provider> providers = this.caseManagementNoteDAO.getEditors(note);
        if (providers == null)
            providers = new ArrayList<Provider>();
        note.setEditors(providers);
    }

    // retrieves a list of providers that have been associated with each note
    // and stores this list in the corresponding note.
    @Override
    public void getEditors(Collection<CaseManagementNote> notes) {
        if (notes == null || notes.isEmpty()) {
            return;
        }
        List<CaseManagementNote> persisted = new ArrayList<>();
        for (CaseManagementNote note : notes) {
            if (note == null) {
                continue;
            }
            if (note.getId() != null) {
                persisted.add(note);
            } else {
                getEditors(note);
            }
        }
        if (persisted.isEmpty()) {
            return;
        }
        Map<Long, List<Provider>> editorsById = caseManagementNoteDAO.getTimelineEditors(persisted);
        for (CaseManagementNote note : persisted) {
            List<Provider> providers = editorsById.get(note.getId());
            note.setEditors(providers != null ? providers : new ArrayList<>());
        }
    }

    @Override
    public List<Provider> getAllEditors(String demographicNo) {
        List<Provider> providers = this.caseManagementNoteDAO.getAllEditors(demographicNo);
        if (providers == null)
            providers = new ArrayList<Provider>();
        return providers;
    }

    @Override
    public UserProperty getUserProperty(String provider_no, String name) {
        return this.userPropertyDAO.getProp(provider_no, name);
    }

    @Override
    public EncounterWindow getEctWin(String provider) {
        return this.encounterWindowDao.find(provider);
    }

    @Override
    public SecRole getSecRoleByRoleName(String roleName) {
        return secRoleDao.findByName(roleName);
    }

    @Override
    public void saveNoteExt(CaseManagementNoteExt cExt) {
        caseManagementNoteExtDAO.save(cExt);
    }

    @Override
    public void updateNoteExt(CaseManagementNoteExt cExt) {
        caseManagementNoteExtDAO.update(cExt);
    }

    @Override
    public void saveNoteLink(CaseManagementNoteLink cLink) {
        caseManagementNoteLinkDAO.save(cLink);
    }

    @Override
    public String saveNote(CaseManagementCPP cpp, CaseManagementNote note, String cproviderNo, String userName,
                           String lastStr, String roleName) {
        if (note == null || note.getNote() == null) return "Note is null";
        return persistNote(cpp, note, userName, lastStr);
    }

    private String persistNote(CaseManagementCPP cpp, CaseManagementNote note,
            String userName, String lastStr) {
        if (note == null) {
            throw new NullPointerException("Note is null");
        }

        String noteStr = note.getNote();
        String noteHistory = note.getHistory();

        if (noteStr == null) {
            throw new NullPointerException("Note string is null");
        }

        noteStr = noteStr.replaceAll("\r\n", "\n");
        noteStr = noteStr.replaceAll("\r", "\n");

        if (noteHistory == null) {
            noteHistory = noteStr;
        } else {
            noteHistory = noteStr + "\n" + "   ----------------History Record----------------   \n" + noteHistory + "\n";
        }

        // note.setNote(noteStr);
        note.setHistory(noteHistory);

        if (caseManagementNoteDAO == null) {
            throw new NullPointerException("caseManagementNoteDAO is null");
        }

        caseManagementNoteDAO.saveNote(note);

        auditSignedNote(note);

        CarlosProperties properties = CarlosProperties.getInstance();
        if (properties == null) {
            throw new NullPointerException("CarlosProperties instance is null");
        }

        if (!Boolean.parseBoolean(properties.getProperty("AbandonOldChart", "false"))) {
            if (eChartDao == null) {
                throw new NullPointerException("eChartDao is null");
            }
            return eChartDao.saveEchart(note, cpp, userName, lastStr);
        }

        return "";
    }

    private void auditSignedNote(CaseManagementNote note) {
        // if note is signed we hash it and save hash
        if (note.isSigned()) {
            if (note.getId() == null) {
                throw new NullPointerException("Note ID is null");
            }
            HashAudit hashAudit = new HashAudit();
            hashAudit.setType(HashAudit.NOTE);
            hashAudit.setId2(note.getId().toString());

            if (note.getNote() == null) {
                throw new NullPointerException("Note string for hashing is null");
            }
            hashAudit.makeHash(note.getNote().getBytes());

            if (hashAuditDao == null) {
                throw new NullPointerException("hashAuditDao is null");
            }
            hashAuditDao.persist(hashAudit);
        }

    }

    /*
     * fetch notes for demographicif date is set, fetch notes after specified date
     */
    @Override
    public List getNotes(String demographic_no, UserProperty prop) {
        if (prop == null)
            return getNotes(demographic_no);

        String staleDate = prop.getValue();
        return caseManagementNoteDAO.getNotesByDemographic(demographic_no, staleDate);
    }

    /*
     * fetch notes linked to particular issue codeused for retrieving notes attached
     * to cpp
     */
    @Override
    public List<CaseManagementNote> getCPP(String demoNo, long issueId, UserProperty prop) {
        String staleDate = null;
        if (prop != null)
            staleDate = prop.getValue();

        return caseManagementNoteDAO.getCPPNotes(demoNo, issueId, staleDate);

    }

    /**
     * @deprecated Use authenticated method getNotes( LoggedInInfo loggedInInfo,
     * String demographic_no, String[] issues, UserProperty prop)
     */
    @Deprecated
    @Override
    public List<CaseManagementNote> getNotes(String demographic_no, String[] issues, UserProperty prop) {
        if (prop == null)
            return getNotes(demographic_no, issues);

        String staleDate = prop.getValue();
        return caseManagementNoteDAO.getNotesByDemographic(demographic_no, issues, staleDate);
    }

    /*
     * fetch notes for demographic linked with specified issues if date is set,
     * fetch notes after specified date
     */
    @Override
    public List<CaseManagementNote> getNotes(LoggedInInfo loggedInInfo, String demographic_no, String[] issues,
                                             UserProperty prop) {
        if (prop == null) {
            return getNotes(loggedInInfo, demographic_no, issues);
        }

        String staleDate = prop.getValue();
        return caseManagementNoteDAO.getNotesByDemographic(demographic_no, issues, staleDate);
    }

    @Override
    public List<CaseManagementNote> getNotes(String demographic_no) {
        return caseManagementNoteDAO.getNotesByDemographic(demographic_no);
    }

    @Override
    public List<CaseManagementNote> getNotes(String demographic_no, Integer maxNotes) {
        return caseManagementNoteDAO.getNotesByDemographic(demographic_no, maxNotes);
    }

    /**
     * @deprecated Use the authenticated method: getNotes(LoggedInInfo loggedInInfo,
     * String demographic_no, String[] issues)
     */
    @Deprecated
    @Override
    public List<CaseManagementNote> getNotes(String demographic_no, String[] issues) {
        List<CaseManagementNote> notes = caseManagementNoteDAO.getNotesByDemographic(demographic_no, issues);
        return notes;
    }

    private void requireDemographicRead(LoggedInInfo loggedInInfo, String demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, demographicNo)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }

    @Override
    public List<CaseManagementNote> getNotes(LoggedInInfo loggedInInfo, String demographic_no, String[] issues) {

        requireDemographicRead(loggedInInfo, demographic_no);

        List<CaseManagementNote> notes = caseManagementNoteDAO.getNotesByDemographic(demographic_no, issues);

        LogAction.addLog(loggedInInfo, "CaseManagementManager.getNotes", "Issues", Arrays.toString(issues),
                demographic_no, CaseManagementNote.class.toString());

        return notes;
    }

    /**
     * @deprecated Use the authenticated method: getNotes(LoggedInInfo loggedInInfo,
     * String demographic_no, String[] issues)
     */
    @Deprecated
    @Override
    public List<CaseManagementNote> getNotes(String demographic_no, String[] issues, Integer maxNotes) {
        List<CaseManagementNote> notes = caseManagementNoteDAO.getNotesByDemographic(demographic_no, issues, maxNotes);
        return notes;
    }

    @Override
    public List<CaseManagementNote> getNotesWithLimit(String demographic_no, Integer offset, Integer numToReturn) {
        return caseManagementNoteDAO.getNotesByDemographicLimit(demographic_no, offset, numToReturn);
    }

    @Override
    public List<CaseManagementNote> getNotesInDateRange(String demographic_no, Date startDate, Date endDate) {
        return caseManagementNoteDAO.getNotesByDemographicDateRange(demographic_no, startDate, endDate);
    }

    /**
     * @deprecated Use the authenticated method: getActiveNotes(LoggedInInfo
     * loggedInInfo, String demographic_no, String[] issues)
     * Return only those notes with archived set to zero
     */
    @Deprecated
    @Override
    public List<CaseManagementNote> getActiveNotes(String demographic_no, String[] issues) {
        List<CaseManagementNote> notes = caseManagementNoteDAO.getActiveNotesByDemographic(demographic_no, issues);
        return notes;
    }

    /* Return only those notes with archived set to zero */
    @Override
    public List<CaseManagementNote> getActiveNotes(LoggedInInfo loggedInInfo, String demographic_no, String[] issues) {

        requireDemographicRead(loggedInInfo, demographic_no);

        List<CaseManagementNote> notes = caseManagementNoteDAO.getActiveNotesByDemographic(demographic_no, issues);

        LogAction.addLog(loggedInInfo, "CaseManagementManager.getActiveNotes", "Issues", Arrays.toString(issues),
                demographic_no, CaseManagementNote.class.toString());

        return notes;
    }

    @Override
    public List<CaseManagementIssue> getIssues(int demographic_no) {
        return caseManagementIssueDAO.getIssuesByDemographicOrderActive(demographic_no, null);
    }

    @Override
    public Issue getIssueIByCmnIssueId(int cmnIssueId) {
        return caseManagementIssueDAO.getIssueByCmnId(cmnIssueId);
    }

    @Override
    public List<CaseManagementIssue> getIssuesByNote(int noteId) {
        return caseManagementIssueDAO.getIssuesByNote(noteId, null);
    }

    @Override
    public List<CaseManagementIssue> getIssues(int demographic_no, Boolean resolved) {
        return caseManagementIssueDAO.getIssuesByDemographicOrderActive(demographic_no, resolved);
    }

    @Override
    public List<CaseManagementIssue> getIssues(String demographic_no, List accessRight) {
        return filterIssueList(getIssues(Integer.parseInt(demographic_no)), accessRight);
    }

    /* return true if have the right to access issues */
    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    @Override
    public boolean inAccessRight(String right, String issueAccessType, List accessRight) {
        boolean rt = false;
        if (accessRight == null)
            return rt;
        Iterator itr = accessRight.iterator();
        while (itr.hasNext()) {
            AccessType par = (AccessType) itr.next();
            if (right.equalsIgnoreCase(par.getName()) && issueAccessType.equalsIgnoreCase(par.getType()))
                return true;
        }
        return rt;
    }

    /* filter the issues by caisi role */
    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    private List<CaseManagementIssue> filterIssueList(List<CaseManagementIssue> allIssue, List accessRight) {
        List<String> role = secRoleDao.findAllNames();
        List<CaseManagementIssue> filteredIssue = new ArrayList<CaseManagementIssue>();

        for (int i = 0; i < role.size(); i++) {
            Iterator<CaseManagementIssue> itr = allIssue.iterator();
            String rl = role.get(i);
            String right = rl.trim() + "issues";
            boolean inaccessRight = inAccessRight(right, issueAccessType, accessRight);
            if (inaccessRight) {

                String iRole = rl;
                while (itr.hasNext()) {
                    CaseManagementIssue iss = itr.next();

                    if (iss.getIssue().getRole().trim().equalsIgnoreCase(iRole.trim())) {
                        filteredIssue.add(iss);

                    }
                }
            }
        }
        return filteredIssue;
    }

    @Override
    public Issue getIssue(String issue_id) {
        return this.issueDAO.getIssue(Long.valueOf(issue_id));
    }

    @Override
    public Issue getIssueByCode(IssueType issueCode) {
        return getIssueByCode(issueCode.name());
    }

    @Override
    public Issue getIssueByCode(String issueCode) {
        return this.issueDAO.findIssueByCode(issueCode);
    }

    @Override
    public CaseManagementNote getNote(String note_id) {
        return this.caseManagementNoteDAO.getNote(Long.valueOf(note_id));
    }

    /**
     * Gets the note content with XML tags stripped for display purposes.
     * This is used for imported CDS data that may contain raw XML elements
     * which should be displayed as plain text.
     *
     * @param noteContent the raw note content
     * @return the note content with XML tags stripped, or the original content if no XML tags present
     */
    @Override
    public String getNoteContentForDisplay(String noteContent) {
        if (noteContent == null || noteContent.isEmpty()) {
            return noteContent;
        }
        // Strip XML tags, extracting only the text content between tags
        // This handles imported CDS data that contains raw XML like:
        // <cdsd:resultNormalAbnormalFlagAsPlainText>No</cdsd:resultNormalAbnormalFlagAsPlainText>
        return noteContent.replaceAll("</?[a-zA-Z][^>]*>", "").trim();
    }

    @Override
    public List<CaseManagementNote> getNotesByUUID(String uuid) {
        return this.caseManagementNoteDAO.getNotesByUUID(uuid);
    }

    @Override
    public CaseManagementNote getMostRecentNote(String uuid) {
        return this.caseManagementNoteDAO.getMostRecentNote(uuid);
    }

    @Override
    public CaseManagementNoteExt getNoteExt(Long id) {
        return this.caseManagementNoteExtDAO.getNoteExt(id);
    }

    @Override
    public List<CaseManagementNoteExt> getExtByNote(Long noteId) {
        return this.caseManagementNoteExtDAO.getExtByNote(noteId);
    }

    @Override
    public List getExtByKeyVal(String keyVal) {
        return this.caseManagementNoteExtDAO.getExtByKeyVal(keyVal);
    }

    @Override
    public List getExtByValue(String keyVal, String value) {
        return this.caseManagementNoteExtDAO.getExtByValue(keyVal, value);
    }

    @Override
    public List getExtBeforeDate(String keyVal, Date dateValue) {
        return this.caseManagementNoteExtDAO.getExtBeforeDate(keyVal, dateValue);
    }

    @Override
    public List getExtAfterDate(String keyVal, Date dateValue) {
        return this.caseManagementNoteExtDAO.getExtAfterDate(keyVal, dateValue);
    }

    @Override
    public CaseManagementNoteLink getNoteLink(Long id) {
        return this.caseManagementNoteLinkDAO.getNoteLink(id);
    }

    @Override
    public List getLinkByNote(Long noteId) {
        return this.caseManagementNoteLinkDAO.getLinkByNote(noteId);
    }

    @Override
    public CaseManagementNoteLink getLatestLinkByNote(Long noteId) {
        return this.caseManagementNoteLinkDAO.getLastLinkByNote(noteId);
    }

    @Override
    public List getLinkByTableId(Integer tableName, Long tableId) {
        return this.caseManagementNoteLinkDAO.getLinkByTableId(tableName, tableId);
    }

    @Override
    public List<CaseManagementNoteLink> getLinkByTableId(Integer tableName, Long tableId, String otherId) {
        return this.caseManagementNoteLinkDAO.getLinkByTableId(tableName, tableId, otherId);
    }

    @Override
    public List<CaseManagementNoteLink> getLinkByTableIdDesc(Integer tableName, Long tableId) {
        return this.caseManagementNoteLinkDAO.getLinkByTableIdDesc(tableName, tableId);
    }

    @Override
    public List<CaseManagementNoteLink> getLinkByTableIdDesc(Integer tableName, Long tableId, String otherId) {
        return this.caseManagementNoteLinkDAO.getLinkByTableIdDesc(tableName, tableId, otherId);
    }

    @Override
    public CaseManagementNoteLink getLatestLinkByTableId(Integer tableName, Long tableId, String otherId) {
        return this.caseManagementNoteLinkDAO.getLastLinkByTableId(tableName, tableId, otherId);
    }

    @Override
    public CaseManagementNoteLink getLatestLinkByTableId(Integer tableName, Long tableId) {
        return this.caseManagementNoteLinkDAO.getLastLinkByTableId(tableName, tableId);
    }

    @Override
    public CaseManagementCPP getCPP(String demographic_no) {
        return this.caseManagementCPPDAO.getCPP(demographic_no);
    }

    @Override
    public List<Allergy> getAllergies(String demographic_no) {
        return allergyDao.findAllergies(Integer.parseInt(demographic_no));
    }

    @Override
    public List<Drug> getPrescriptions(String demographic_no, boolean all) {
        if (all) {
            return (drugDao.findByDemographicIdOrderByPosition(Integer.valueOf(demographic_no), null));
        }
        return (drugDao.getUniquePrescriptions(demographic_no));
    }

    @Override
    public List<Drug> getCurrentPrescriptions(int demographic_no) {
        return (drugDao.findByDemographicIdOrderByPosition(Integer.valueOf(demographic_no), false));
    }

    /**
     * Gets all prescriptions for the given demographic.
     */
    @Override
    public List<Drug> getPrescriptions(LoggedInInfo loggedInInfo, int demographicId, boolean all) {
        List<Drug> results = null;

        results = getPrescriptions(String.valueOf(demographicId), all);

        return (results);
    }

    @Override
    public List<LabelValueBean> getMsgBeans(Integer demographicNo) {
        List<MsgDemoMap> mdms = msgDemoMapDao.findByDemographicNo(demographicNo);

        List<MessageTbl> items = messageTblDao.findByMaps(mdms);

        Iterator<MessageTbl> iter = items.iterator();
        ArrayList<LabelValueBean> al = new ArrayList<LabelValueBean>();
        int i = 0;
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        while (iter.hasNext()) {
            MessageTbl mtbl = iter.next();
            al.add(new LabelValueBean(Integer.valueOf(i).toString(), mtbl.getSubject() + "-" + sdf.format(mtbl.getDate())));
            i++;
        }
        return al;
    }

    @Override
    public void deleteIssueById(CaseManagementIssue issue) {
        caseManagementIssueDAO.deleteIssueById(issue);
    }

    @Override
    public void saveAndUpdateCaseIssues(List issuelist) {
        /*
         * We're having a problem where duplicate CaseManagementIssue objects being
         * created (as in points to same issue).
         */
        caseManagementIssueDAO.saveAndUpdateCaseIssues(issuelist);
    }

    @Override
    public void saveCaseIssue(CaseManagementIssue issue) {
        caseManagementIssueDAO.saveIssue(issue);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public List<CaseManagementIssue> addCaseIssues(Integer demographicNo, List<CaseManagementIssue> added) {
        lockIssuesOf(demographicNo);
        List<CaseManagementIssue> stored = new ArrayList<>();
        for (CaseManagementIssue issue : added) {
            List<CaseManagementIssue> existing =
                    caseManagementIssueDAO.findCandidatesByDemographicAndIssue(demographicNo, issue.getIssue_id());
            if (!existing.isEmpty()) {
                stored.add(caseManagementIssueDAO.findById(existing.getFirst().getId()));
                continue;
            }
            if (issueDAO.getIssue(issue.getIssue_id()) == null) throw new PatientIssuesChangedException();
            caseManagementIssueDAO.saveIssue(issue);
            stored.add(issue);
        }
        return stored;
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CaseManagementIssue changeDiagnosis(CaseManagementIssue shown, Long newIssueId) {
        Integer patient = shown.getDemographic_no();
        CaseManagementIssue stored = lockShownIssue(shown);
        Issue replacement = issueDAO.getIssue(newIssueId);
        if (replacement == null
                || caseManagementIssueDAO.findCandidatesByDemographicAndIssue(patient, newIssueId).stream()
                        .anyMatch(other -> !other.getId().equals(stored.getId()))) {
            throw new PatientIssuesChangedException();
        }
        Issue replaced = stored.getIssue();
        stored.setIssue(replacement);
        stored.setIssue_id(newIssueId);
        stored.setType(replacement.getType());
        caseManagementIssueDAO.saveIssue(stored);
        if (replaced.getDescription() != null) {
            changeIssueInCPP(patient.toString(), replaced.getDescription(), replacement.getDescription());
        }
        return stored;
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void saveIssueStatus(CaseManagementIssue issue) {
        lockShownIssue(issue);
        saveAndUpdateCaseIssues(List.of(issue));
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void deleteUnusedIssue(CaseManagementIssue shown) {
        CaseManagementIssue stored = lockShownIssue(shown);
        if (!stored.getNotes().isEmpty()) throw new PatientIssuesChangedException();
        deleteIssueById(stored);
    }

    /** The row of an issue, which nobody can replace until the transaction ends. */
    private CaseManagementIssue lockShownIssue(CaseManagementIssue shown) {
        lockIssuesOf(shown.getDemographic_no());
        CaseManagementIssue stored = caseManagementIssueDAO.findById(shown.getId());
        if (stored == null || !shown.getDemographic_no().equals(stored.getDemographic_no())
                || stored.getIssue_id() != shown.getIssue_id()) {
            throw new PatientIssuesChangedException();
        }
        return stored;
    }

    /** No constraint keeps a diagnosis unique for a patient, so whoever adds or replaces one does it while holding the patient's row. */
    private void lockIssuesOf(Integer patient) {
        if (!demographicDao.lockForMerge(patient)) throw new PatientIssuesChangedException();
    }

    @Override
    public Issue getIssueInfo(Long l) {
        return issueDAO.getIssue(l);
    }

    @Override
    public List getAllIssueInfo() {
        return issueDAO.getIssues();
    }

    @Override
    public void saveCPP(CaseManagementCPP cpp, String providerNo) {
        cpp.setProviderNo(providerNo); // added because nothing else was setting providerNo; not sure this is the right
        // place to do this -- rwd
        caseManagementCPPDAO.saveCPP(cpp);

        CarlosProperties properties = CarlosProperties.getInstance();
        if (!Boolean.parseBoolean(properties.getProperty("AbandonOldChart", "false"))) {
            eChartDao.saveCPPIntoEchart(cpp, providerNo);
        }
    }

    @Override
    public List<Issue> getIssueInfoByCode(String providerNo, String[] codes) {
        return issueDAO.findIssueByCode(codes);
    }

    @Override
    public List<Issue> getIssueInfoByCode(String providerNo, String code) {
        String[] codes = {code};
        return issueDAO.findIssueByCode(codes);
    }

    @Override
    public Issue getIssueInfoByCode(String code) {
        return issueDAO.findIssueByCode(code);
    }

    @Override
    public Issue getIssueInfoByTypeAndCode(String type, String code) {
        return issueDAO.findIssueByTypeAndCode(type, code);
    }

    @Override
    public void saveIssue(Issue issue) {
        issueDAO.saveIssue(issue);
    }

    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    @Override
    public List<Issue> getIssueInfoBySearch(String providerNo, String search, List accessRight) {
        List<Issue> issList = issueDAO.findIssueBySearch(search);
        // filter the issue list by role
        List<String> role = secRoleDao.findAllNames();
        List<Issue> filteredIssue = new ArrayList<Issue>();

        for (int i = 0; i < role.size(); i++) {
            Iterator<Issue> itr = issList.iterator();
            String rl = role.get(i);
            String right = rl.trim() + "issues";
            boolean inaccessRight = inAccessRight(right, issueAccessType, accessRight);
            if (inaccessRight) {

                String iRole = rl;
                while (itr.hasNext()) {
                    Issue iss = itr.next();

                    if (iss.getRole().trim().equalsIgnoreCase(iRole.trim())) {
                        filteredIssue.add(iss);

                    }
                }
            }
        }
        return filteredIssue;

    }

    /**
     * substitute function for updateCurrentIssueToCPP We don't want to clobber
     * existing text in ongoing concerns all we want to do is remove the issue
     * description
     **/
    @Override
    public void removeIssueFromCPP(String demoNo, CaseManagementIssue issue) {
        CaseManagementCPP cpp = caseManagementCPPDAO.getCPP(demoNo);
        if (cpp == null) {
            logger.error("Cannot remove issue: No CPP found for demographic: " + demoNo);
            return;
        }

        String ongoing = cpp.getOngoingConcerns();
        String newOngoing;
        String description;

        description = issue.getIssue().getDescription();
        // Escape user input to prevent regex injection attacks
        Pattern pattern = Pattern.compile("^" + Pattern.quote(description) + "$", Pattern.MULTILINE);
        Matcher matcher = pattern.matcher(ongoing);

        if (matcher.find()) {
            newOngoing = matcher.replaceFirst("");

            cpp.setOngoingConcerns(newOngoing);
            caseManagementCPPDAO.saveCPP(cpp);

            CarlosProperties properties = CarlosProperties.getInstance();
            if (!Boolean.parseBoolean(properties.getProperty("AbandonOldChart", "false"))) {
                eChartDao.updateEchartOngoing(cpp);
            }
        }
    }

    /**
     * Substitute for updateCurrentIssueToCPP we replace old issue with new without
     * clobbering existing text
     **/
    @Override
    public void changeIssueInCPP(String demoNo, String origIssueDesc, String newIssueDesc) {
        CaseManagementCPP cpp = caseManagementCPPDAO.getCPP(demoNo);
        if (cpp == null) {
            logger.error("Cannot change issue: No CPP found for demographic: " + demoNo);
            return;
        }
        String ongoing = Objects.toString(cpp.getOngoingConcerns(), "");
        String newOngoing;

        // Escape user input to prevent regex injection attacks
        Pattern pattern = Pattern.compile("^" + Pattern.quote(origIssueDesc) + "$", Pattern.MULTILINE);
        Matcher matcher = pattern.matcher(ongoing);

        if (matcher.find()) {
            // Use Matcher.quoteReplacement to escape special characters in replacement string
            newOngoing = matcher.replaceFirst(Matcher.quoteReplacement(newIssueDesc));
            cpp.setOngoingConcerns(newOngoing);
            caseManagementCPPDAO.saveCPP(cpp);

            CarlosProperties properties = CarlosProperties.getInstance();
            if (!Boolean.parseBoolean(properties.getProperty("AbandonOldChart", "false"))) {
                eChartDao.updateEchartOngoing(cpp);
            }
        }

    }

    /* get the filtered Notes by caisi role */
    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    @Override
    public List<CaseManagementIssue> getFilteredNotes(String providerNo, String demographic_no) {
        List<CaseManagementNote> allNotes = caseManagementNoteDAO.getNotesByDemographic(demographic_no);
        List<String> role = secRoleDao.findAllNames();
        List<CaseManagementIssue> filteredNotes = new ArrayList<CaseManagementIssue>();
        Iterator<CaseManagementNote> itr = allNotes.iterator();
        boolean added = false;
        while (itr.hasNext()) {
            CaseManagementNote note = itr.next();
            added = false;
            Set<CaseManagementIssue> se = note.getIssues();
            if (se == null || se.size() == 0) {
                Iterator<CaseManagementIssue> isit = se.iterator();
                while (isit.hasNext()) {
                    CaseManagementIssue iss = isit.next();
                    for (int i = 0; i < role.size(); i++) {
                        String rl = role.get(i);
                        if (iss.getIssue().getRole().trim().equalsIgnoreCase(rl.trim())) {
                            filteredNotes.add(iss);
                            added = true;
                            break;
                        }

                    }
                    if (added)
                        break;
                }
            }
        }
        return filteredNotes;
    }

    @Override
    public boolean haveIssue(Long issid, Long noteId, String demoNo) {
        return caseManagementNoteDAO.haveIssue(issid, demoNo);
    }

    /**
     * Analyzes the issues attached to each note belonging to the supplied
     * Demographic, searching for the supplied issue ID. This method searches local
     * issues only.
     *
     * @param issid  the desired issue ID to find
     * @param demoNo the desired demographic ID to find issues for
     * @return true if some note for this demographic is attached to this issue,
     * false otherwise
     */
    @Override
    public boolean haveIssue(Long issid, String demoNo) {
        List allNotes = caseManagementNoteDAO.getNotesByDemographic(demoNo);
        Iterator itr = allNotes.iterator();
        while (itr.hasNext()) {
            CaseManagementNote note = (CaseManagementNote) itr.next();
            Set issues = note.getIssues();
            Iterator its = issues.iterator();
            while (its.hasNext()) {
                CaseManagementIssue iss = (CaseManagementIssue) its.next();
                if (iss.getId().intValue() == issid.intValue())
                    return true;
            }
        }
        return false;
    }

    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    @Override
    public boolean greaterEqualLevel(int level, String providerNo) {
        if (level < 1 || level > 4)
            return false;
        List pcrList = secRoleDao.findAllNames();
        if (pcrList.size() == 0)
            return false;
        Iterator itr = pcrList.iterator();
        while (itr.hasNext()) {
            String pcr = (String) itr.next();
            String role = pcr;
            int secuL = 0, rtSecul = 0;
            if (role.equalsIgnoreCase("doctor"))
                secuL = 4;
            if (role.equalsIgnoreCase("nurse"))
                secuL = 3;
            if (role.equalsIgnoreCase("counsellor"))
                secuL = 2;
            if (role.equalsIgnoreCase("CSW"))
                secuL = 1;
            /* get providers's highest level */
            if (secuL > rtSecul)
                rtSecul = secuL;
            if (rtSecul >= level)
                return true;
        }
        return false;
    }

    // TODO terrible performance here. TERRIBLE. at LEAST cache this - rwd
    @Override
    public List<AccessType> getAccessRight(String providerNo, String demoNo, String programId) {
        if (!CarlosProperties.getInstance().isProgramsEnabled()) return List.of();
        List<Integer> progList = new ArrayList<Integer>();

        if (programId == null) {
            for (Object o : demographicDao.getProgramIdByDemoNo(Integer.parseInt(demoNo))) {
                progList.add((Integer) o);
            }
        } else {
            progList.add(Integer.valueOf(programId));
        }

        if (progList.isEmpty()) {
            return Collections.emptyList();
        }

        List<AccessType> rt = new ArrayList<AccessType>();
        Iterator<Integer> itr = progList.iterator();

        while (itr.hasNext()) {
            Integer pId = itr.next();

            List<ProgramProvider> ppList = programProviderDao.getProgramProviderByProviderProgramId(providerNo,
                    pId.longValue());
            List<ProgramAccess> paList = programAccessDAO.getAccessListByProgramId(pId.longValue());

            for (int i = 0; i < ppList.size(); i++) {
                ProgramProvider pp = ppList.get(i);
                // add default role access
                List<DefaultRoleAccess> arList = roleProgramAccessDAO.getDefaultAccessRightByRole(pp.getRoleId());
                for (int j = 0; j < arList.size(); j++) {
                    DefaultRoleAccess ar = arList.get(j);
                    addrt(rt, ar.getAccess_type());
                }
                for (int k = 0; k < paList.size(); k++) {
                    ProgramAccess pa = paList.get(k);
                    if (pa.isAllRoles()) {
                        addrt(rt, pa.getAccessType());
                    } else if (roleInAccess(pp.getRoleId(), pa)) {
                        addrt(rt, pa.getAccessType());
                    }
                }
            }
        }

        return rt;
    }

    @Override
    public boolean roleInAccess(Long roleId, ProgramAccess pa) {
        boolean rt = false;
        Set roleset = pa.getRoles();
        Iterator itr = roleset.iterator();
        while (itr.hasNext()) {
            Secrole rl = (Secrole) itr.next();
            if (roleId.compareTo(rl.getId()) == 0)
                return true;
        }
        return rt;
    }

    @Override
    public void addrt(List<AccessType> rt, AccessType at) {
        if (at == null)
            return;

        boolean hasIt = false;
        for (int i = 0; i < rt.size(); i++) {
            AccessType ac = rt.get(i);
            if (ac.getId().compareTo(at.getId()) == 0)
                hasIt = true;
        }
        if (!hasIt)
            rt.add(at);
    }

    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    @Override
    public boolean hasAccessRight(String accessName, String accessType, String providerNo, String demoNo, String pId) {
        if (accessName == null || accessType == null || !filled(pId))
            return false;
        if (Long.valueOf(pId).intValue() == 0)
            pId = null;
        List arList = getAccessRight(providerNo, demoNo, pId);
        for (int i = 0; i < arList.size(); i++) {
            AccessType at = (AccessType) arList.get(i);
            if (accessName.equalsIgnoreCase(at.getName()) && accessType.equalsIgnoreCase(at.getType()))
                return true;
        }
        return false;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public String getRoleName(String providerNo, String program_id) {
        String rt = "";
        List ppList = null;
        if (program_id == null || "".equalsIgnoreCase(program_id) || "null".equalsIgnoreCase(program_id))
            ppList = programProviderDao.getProgramProviderByProviderNo(providerNo);
        else {
            Long pid = Long.valueOf(program_id);
            ppList = programProviderDao.getProgramProviderByProviderProgramId(providerNo, pid);
        }
        if (ppList != null && ppList.size() > 0)
            rt = ((ProgramProvider) ppList.get(0)).getRole().getRoleName();
        return rt;
    }

    @Override
    public String getDemoName(String demoNo) {

        Demographic dg = demographicDao.getClientByDemographicNo(Integer.valueOf(demoNo));
        if (dg == null)
            return "";
        // A missing part is left out rather than printed as "null" on the chart print header.
        return (StringUtils.defaultString(dg.getFirstName()) + " " + StringUtils.defaultString(dg.getLastName())).trim();
    }

    @Override
    public String getDemoGender(String demoNo) {
        String gender = "";

        Demographic demo = demographicDao.getClientByDemographicNo(Integer.valueOf(demoNo));
        if (demo != null) {
            gender = StringUtils.defaultString(demo.getSex());
        }

        return gender;
    }

    @Override
    public String getDemoAge(String demoNo) {
        String age = "";

        Demographic demo = demographicDao.getClientByDemographicNo(Integer.valueOf(demoNo));
        if (demo != null) {
            age = demo.getAge();
        }

        return age;
    }

    @Override
    public String getDemoPhn(String demoNo) {
        Demographic dg = demographicDao.getClientByDemographicNo(Integer.valueOf(demoNo));
        if (dg == null) return "";
        // A patient without a health number prints an empty value, never "null".
        return StringUtils.defaultString(dg.getHin());
    }

    @Override
    public String getDemoDOB(String demoNo) {
        Demographic dg = demographicDao.getClientByDemographicNo(Integer.valueOf(demoNo));
        if (dg == null)
            return "";
        else
            return dg.getFormattedDob();
    }

    @Override
    public String getDemoProviderNo(String demoNo) {
        Demographic dg = demographicDao.getClientByDemographicNo(Integer.valueOf(demoNo));
        if (dg == null || dg.getProviderNo() == null) return "";
        return dg.getProviderNo();
    }

    @Override
    public List<CaseManagementNote> search(CaseManagementSearchBean searchBean) {
        return this.caseManagementNoteDAO.search(searchBean);
    }

    @Override
    public void tmpSave(String providerNo, String demographicNo, String programId, String noteId, String note) {
        persistDraft(providerNo, demographicNo, programId, noteId, note);
    }

    private Integer persistDraft(String providerNo, String demographicNo, String programId, String noteId, String note) {
        CaseManagementTmpSave tmp = new CaseManagementTmpSave();
        tmp.setProviderNo(providerNo);
        tmp.setDemographicNo(Integer.valueOf(demographicNo).intValue());
        tmp.setProgramId(Integer.valueOf(programId).intValue());
        if (noteId == null || "".equals(noteId)) {
            noteId = "0";
        }
        tmp.setNoteId(Integer.parseInt(noteId));
        tmp.setNote(note);
        tmp.setUpdateDate(new Date());
        caseManagementTmpSaveDao.persist(tmp);
        return tmp.getId();
    }

    @Override
    public void replaceTmpSave(String providerNo, String demographicNo, String programId, String noteId, String note) {
        replaceDraft(providerNo, demographicNo, programId, noteId, note, null);
    }

    private Integer replaceDraft(String providerNo, String demographicNo, String programId, String noteId, String note,
                                 Integer openedDraftId) {
        // The public manager transaction owns both operations. Separate calls of the delete and
        // the insert would commit the deletion even when the replacement failed.
        int patient = Integer.parseInt(demographicNo);
        int reference = StringUtils.isEmpty(noteId) ? 0 : Integer.parseInt(noteId);
        removeDrafts(draftsToRemove(providerNo, patient, programId, reference, openedDraftId));
        return persistDraft(providerNo, demographicNo, programId, noteId, note);
    }

    @Override
    public Integer replaceTmpSaveWithOwnedLock(CasemgmtNoteLock observed, String programId, String noteId, String note) {
        return replaceTmpSaveWithOwnedLock(observed, programId, noteId, note, null);
    }

    @Override
    public Integer replaceTmpSaveWithOwnedLock(CasemgmtNoteLock observed, String programId, String noteId, String note,
                                                Integer openedDraftId) {
        String provider = observed.getProviderNo();
        Integer patient = observed.getDemographicNo();
        if (!casemgmtNoteLockDao.lockOwnedNote(observed.getId(), provider, patient,
                observed.getNoteId(), observed.getSessionId())) {
            return null;
        }
        return replaceDraft(provider, patient.toString(), programId, noteId, note, openedDraftId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public <T> T saveWithOwnedNoteLock(CasemgmtNoteLock observed, java.util.concurrent.Callable<T> save,
                                       java.util.function.Function<T, Long> savedNoteId) throws Exception {
        // Read for update: from here to the commit nobody can be handed this lock, and a lock
        // that already went to another editor ends the save before it writes anything.
        if (!casemgmtNoteLockDao.lockOwnedNote(observed.getId(), observed.getProviderNo(),
                observed.getDemographicNo(), observed.getNoteId(), observed.getSessionId())) {
            throw new NoteLockLostException();
        }
        T saved = save.call();
        casemgmtNoteLockDao.pointAtRevision(observed.getId(), observed.getProviderNo(), observed.getSessionId(),
                savedNoteId.apply(saved));
        return saved;
    }

    @Override
    public void deleteTmpSave(String providerNo, String demographicNo, String programId) {
        if (usesClinicDraft(programId)) return;
        removeDrafts(draftsToRemove(providerNo, ConversionUtils.fromIntString(demographicNo), programId, 0, null));
    }

    @Override
    public void discardTmpSave(String providerNo, String demographicNo, String programId, int draftId) {
        caseManagementTmpSaveDao.removeOwnedDraft(draftId, providerNo, Integer.parseInt(demographicNo),
                usesClinicDraft(programId) ? null : Integer.valueOf(programId));
    }

    private static boolean usesClinicDraft(String programId) {
        CarlosProperties properties = CarlosProperties.getInstance();
        return "0".equals(programId) && !properties.isProgramsEnabled() && !properties.isFacilityFilteringEnabled();
    }

    // Chosen before the revision is stored: afterwards the editor's own draft belongs to an older version, too.
    private List<Integer> captureDraftsForSave(CaseManagementNote submitted, String programId, Integer openedDraftId) {
        if (programId == null) return List.of();
        long reference = submitted.getId() == null ? 0 : submitted.getId();
        return draftsToRemove(submitted.getProviderNo(), ConversionUtils.fromIntString(submitted.getDemographic_no()),
                programId, reference, openedDraftId);
    }

    /**
     * The drafts an editor leaves behind when it stores this note or a new draft of it. In a program,
     * or with facility filtering, those are all the provider's drafts for the patient, except another
     * editor's text for an older version of a note. It can no longer be saved there, so the chart
     * shows it for copying until the provider discards it.
     */
    private List<Integer> draftsToRemove(String provider, int patient, String programId, long reference,
                                         Integer openedDraftId) {
        if (usesClinicDraft(programId)) {
            Integer draft = clinicDraftId(provider, patient, reference, openedDraftId);
            return draft == null ? List.of() : List.of(draft);
        }
        return caseManagementTmpSaveDao.findInProgram(provider, patient, ConversionUtils.fromIntString(programId)).stream()
                .filter(draft -> isDraftOfEditor(draft, reference, openedDraftId) || getNewerRevision(draft) == null)
                .map(CaseManagementTmpSave::getId).toList();
    }

    // The editor can itself stand on an older version. An older client does not say which draft is its own.
    private static boolean isDraftOfEditor(CaseManagementTmpSave draft, long reference, Integer openedDraftId) {
        return openedDraftId == null ? Objects.requireNonNullElse(draft.getNoteId(), 0) == reference
                : openedDraftId.equals(draft.getId());
    }

    private void removeDrafts(List<Integer> drafts) {
        drafts.forEach(caseManagementTmpSaveDao::removeCaptured);
    }

    // Multiple independent drafts may refer to the same note (including zero for a new note).
    // Only older callers without a selection use the same ranked, age-limited lookup as restore.
    // A blank editor or a missing/replaced row must never consume the next draft in that ranking.
    private Integer clinicDraftId(String provider, int patient, long reference, Integer openedDraftId) {
        if (openedDraftId != null && openedDraftId <= 0) return null;
        CaseManagementTmpSave draft = openedDraftId == null
                ? caseManagementTmpSaveDao.findClinicDraft(provider, patient, draftCutoff())
                : caseManagementTmpSaveDao.find(openedDraftId);
        if (draft == null || !Objects.equals(provider, draft.getProviderNo())
                || !Objects.equals(patient, draft.getDemographicNo())) return null;
        long original = Objects.requireNonNullElse(draft.getNoteId(), 0);
        if (original == reference) return draft.getId();
        // The editor restores a draft whose original note was removed as a new note.
        if (openedDraftId != null && reference == 0 && original > 0 && caseManagementNoteDAO.getNote(original) == null) {
            return draft.getId();
        }
        return null;
    }

    @Override
    public CaseManagementTmpSave getTmpSave(String providerNo, String demographicNo, String programId) {
        Date since = draftCutoff();
        return since == null ? restoreTmpSave(providerNo, demographicNo, programId)
                : restoreTmpSave(providerNo, demographicNo, programId, since);
    }

    @Override
    public CaseManagementTmpSave getTmpSaveOfNote(String providerNo, String demographicNo, String programId, long noteId) {
        if (noteId <= 0 || !StringUtils.isNumeric(demographicNo) || !StringUtils.isNumeric(programId)) return null;
        Integer patient = Integer.valueOf(demographicNo);
        Date since = draftCutoff();
        boolean skipEmpty = CarlosProperties.getInstance().isPropertyActive("encounter.remove_empty_tmp_notes");
        List<CaseManagementTmpSave> latestFirst = usesClinicDraft(programId)
                ? caseManagementTmpSaveDao.findClinicDrafts(providerNo, patient)
                : caseManagementTmpSaveDao.findInProgram(providerNo, patient, Integer.valueOf(programId)).reversed();
        List<CaseManagementTmpSave> restorable = latestFirst.stream()
                .filter(draft -> since == null || draft.getUpdateDate() != null && !draft.getUpdateDate().before(since))
                .filter(draft -> !skipEmpty || caseManagementTmpSaveDao.noteHasContent(draft.getId()))
                .toList();
        return restorable.stream().filter(draft -> draft.getNoteId() != null && draft.getNoteId() == noteId).findFirst()
                .or(() -> restorable.stream().filter(draft -> isEarlierVersionOf(noteId, draft)).findFirst())
                .orElse(null);
    }

    private boolean isEarlierVersionOf(long noteId, CaseManagementTmpSave draft) {
        CaseManagementNote newest = getNewerRevision(draft);
        return newest != null && newest.getId() == noteId;
    }

    @Override
    public CaseManagementNote getNewerRevision(CaseManagementTmpSave draft) {
        if (draft == null || draft.getNoteId() == null || draft.getNoteId() <= 0) return null;
        CaseManagementNote original = caseManagementNoteDAO.getNote(draft.getNoteId().longValue());
        // A legacy note without a uuid has no revisions, and a blank uuid would match unrelated notes.
        if (original == null || StringUtils.isBlank(original.getUuid())) return null;
        CaseManagementNote newest = caseManagementNoteDAO.getMostRecentNote(original.getUuid());
        if (newest == null || Objects.equals(newest.getId(), original.getId())
                || !String.valueOf(draft.getDemographicNo()).equals(newest.getDemographic_no())) return null;
        return newest;
    }

    private static Date draftCutoff() {
        if (!CarlosProperties.getInstance().isPropertyActive("maxTmpSave")) return null;
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_MONTH, -14);
        return cal.getTime();
    }

    @Override
    public CaseManagementTmpSave restoreTmpSave(String providerNo, String demographicNo, String programId) {
        boolean removed = false;

        logger.debug("Get tmp note. Provider: {}, demographic: {}, program: {}", providerNo, demographicNo, programId);
        CaseManagementTmpSave obj = null;

        if (demographicNo != null && ! demographicNo.isEmpty() && StringUtils.isNumeric(demographicNo)
                && programId != null && ! programId.isEmpty() && StringUtils.isNumeric(programId)) {
            obj = usesClinicDraft(programId)
                    ? caseManagementTmpSaveDao.findClinicDraft(providerNo, Integer.valueOf(demographicNo), null)
                    : caseManagementTmpSaveDao.find(providerNo, Integer.valueOf(demographicNo), Integer.valueOf(programId));
        }


        // There is a temporary note, but does it have any content besides the tag?
        if (obj != null && CarlosProperties.getInstance().isPropertyActive("encounter.remove_empty_tmp_notes")
                && !caseManagementTmpSaveDao.noteHasContent(obj.getId())) {
            logger.debug("Empty Tmp note found for providers: {}, demographic: {}, program: {}", providerNo, demographicNo, programId);

            // The temporary note available doesn't have any content anyway, so get rid of
            // it.
            removed = caseManagementTmpSaveDao.remove(obj.getId());
        }

        if (removed) {
            logger.debug("Removed empty tmp note for providers: {}, demographic: {}, program: {}", providerNo, demographicNo, programId);
            return null;
        } else {
            logger.debug("Could not remove empty tmp note -or- tmp note with content found for providers: {}, demographic: {}, program: {}", providerNo, demographicNo, programId);
            return obj;
        }
    }

    /**
     * Restores a temporary note saved more recently than the supplied date.
     *
     * @param providerNo String identifying the provider who saved the draft
     * @param demographicNo String containing the numeric patient identifier
     * @param programId String containing the numeric program identifier
     * @param date Date used as the lower bound for the saved draft
     * @return CaseManagementTmpSave matching the context and date, or null when
     *         patient or program context is missing or nonnumeric, or no draft matches
     */
    @Override
    public CaseManagementTmpSave restoreTmpSave(String providerNo, String demographicNo, String programId, Date date) {
        if (demographicNo == null || demographicNo.isEmpty() || !StringUtils.isNumeric(demographicNo)
                || programId == null || programId.isEmpty() || !StringUtils.isNumeric(programId)) {
            return null;
        }
        return usesClinicDraft(programId)
                ? caseManagementTmpSaveDao.findClinicDraft(providerNo, Integer.valueOf(demographicNo), date)
                : caseManagementTmpSaveDao.find(providerNo, Integer.valueOf(demographicNo), Integer.valueOf(programId), date);
    }

    @Override
    public List getHistory(String note_id) {
        CaseManagementNote note = caseManagementNoteDAO.getNote(Long.valueOf(note_id));
        return this.caseManagementNoteDAO.getHistory(note);
    }

    /*
     * Get all notes which have been linked to issues
     *
     * @param issueIds csv of issue ids
     *
     * @param demoNo demographic to search for
     */
    @Override
    public List<CaseManagementNote> getIssueHistory(String issueIds, String demoNo) {
        issueIds = StringUtils.trimToNull(issueIds);
        if (issueIds == null)
            return (new ArrayList<CaseManagementNote>());
        return this.caseManagementNoteDAO.getIssueHistory(issueIds, demoNo);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CaseManagementNote> filterNotes(LoggedInInfo loggedInInfo, String providerNo,
                                                Collection<CaseManagementNote> notes, String programId) {

        List<CaseManagementNote> filteredNotes = new ArrayList<CaseManagementNote>();
        if (notes.isEmpty()) {
            return filteredNotes;
        }
        if (!CarlosProperties.getInstance().isProgramsEnabled()) {
            notes.stream().filter(Objects::nonNull).forEach(filteredNotes::add);
            return applyNoteFacilityFilter(filteredNotes);
        }
        if (positiveProgramId(programId) == null) {
            for (CaseManagementNote note : notes) {
                if (note != null && isGlobalNote(note.getProgram_no(), note.getReporter_caisi_role())) filteredNotes.add(note);
            }
            return applyNoteFacilityFilter(filteredNotes);
        }

        // Get Role - if no ProgramProvider record found, show no issues.
        @SuppressWarnings("unchecked")
        List ppList = programProviderDao.getProgramProviderByProviderProgramId(providerNo, Long.valueOf(programId));
        if (ppList == null || ppList.isEmpty()) {
            return new ArrayList<CaseManagementNote>();
        }

        ProgramProvider pp = (ProgramProvider) ppList.get(0);
        Secrole role = pp.getRole();
        if (role == null || role.getId() == null) {
            return filteredNotes;
        }

        Map programAccessMap = programAccessCache.getAccessMap(Long.valueOf(programId));
        // Load up access list from program
        // @SuppressWarnings("unchecked")
        // List programAccessList = programAccessDAO.getAccessListByProgramId(new
        // Long(programId));
        // @SuppressWarnings("unchecked")
        // Map programAccessMap = convertProgramAccessListToMap(programAccessList);

        // One viewer role for this invocation. Never share a decision across users or requests.
        Map<String, Boolean> defaultGrants = new HashMap<>();
        for (CaseManagementNote cmNote : notes) {
            if (cmNote == null) continue;
            String noteRole = cmNote.getReporter_caisi_role();
            String noteRoleName = safeGetRoleName(noteRole);
            if (noteRoleName.isEmpty()) continue;
            long noteRoleId = Long.parseLong(noteRole);
            ProgramAccess pa = null;
            boolean add = false;

            // write
            pa = null;
            // read
            pa = (ProgramAccess) programAccessMap.get("read " + noteRoleName + " notes");
            if (pa != null) {
                if (pa.isAllRoles() || isRoleIncludedInAccess(pa, role)) {
                    // filteredIssues.add(cmIssue);
                    add = true;
                }
            } else {
                logger.debug(noteRoleName + " is null");
                if (noteRoleId == role.getId().longValue()) {
                    // default
                    logger.debug("noteRole " + noteRole + " = Provider Role from secRole " + role.getId());
                    add = true;
                }
            }

            // apply defaults
            if (!add) {
                if (noteRoleId == role.getId().longValue()) {
                    logger.debug("noteRole " + noteRole + " = Provider Role from secRole " + role.getId());
                    add = true;
                }
            }

            // global default role access
            if (!add) {
                String accessName = "read " + noteRoleName + " notes";
                add = defaultGrants.computeIfAbsent(accessName, key -> roleProgramAccessDAO.hasAccess(key, role.getId()));
            }

            // did it pass the test?
            if (add) {
                filteredNotes.add(cmNote);
            }
        }

        return applyNoteFacilityFilter(filteredNotes);
    }

    private List<CaseManagementNote> applyNoteFacilityFilter(List<CaseManagementNote> filteredNotes) {
        if (CarlosProperties.getInstance().isFacilityFilteringEnabled()) {
            var allowed = noteFacilityAccess();
            filteredNotes.removeIf(note -> !allowsNoteFacility(note.getProgram_no(), allowed));
        }

        return filteredNotes;
    }

    @Override
    public List<EChartNoteEntry> filterNotes1(LoggedInInfo actor, Collection<EChartNoteEntry> notes, String programId) {
        boolean usePrograms = CarlosProperties.getInstance().isProgramsEnabled();
        Long selected = usePrograms ? positiveProgramId(programId) : null;
        List<EChartNoteEntry> visible = filterNotes1(actor.getLoggedInProviderNo(), notes,
                selected == null ? "0" : selected.toString());
        if (usePrograms && selected == null) {
            visible.removeIf(note -> LOCAL_NOTE.equals(note.getType())
                    && !isGlobalNote(Long.toString(note.getProgramId()), note.getRole()));
        }
        if (CarlosProperties.getInstance().isFacilityFilteringEnabled()) {
            var allowed = noteFacilityAccess();
            visible.removeIf(note -> LOCAL_NOTE.equals(note.getType()) && note.getProgramId() != 0
                    && !allowed.test(note.getProgramId()));
        }
        return visible;
    }

    /**
     * Role-only selection for legacy callers that further constrain the result.
     *
     * @deprecated Use {@link #filterNotes1(LoggedInInfo, Collection, String)} for chart timelines.
     */
    @Deprecated(since = "2026.08")
    @Override
    public List<EChartNoteEntry> filterNotes1(String providerNo, Collection<EChartNoteEntry> notes, String programId) {

        List<EChartNoteEntry> filteredNotes = new ArrayList<EChartNoteEntry>();

        if (notes.isEmpty()) {
            return filteredNotes;
        }

        if (!CarlosProperties.getInstance().isProgramsEnabled()) return new ArrayList<>(notes);

        // If no valid program ID, return all notes unfiltered
        if (programId == null || programId.equals("0") || programId.isEmpty()) {
            return new ArrayList<EChartNoteEntry>(notes);
        }

        // Get Role - if no ProgramProvider record found, show no issues.
        @SuppressWarnings("unchecked")
        List ppList = programProviderDao.getProgramProviderByProviderProgramId(providerNo, Long.valueOf(programId));
        if (ppList == null || ppList.isEmpty()) {
            for (EChartNoteEntry note : notes) {
                if (!note.getType().equals(LOCAL_NOTE))
                    filteredNotes.add(note);
            }
            return filteredNotes;
        }

        ProgramProvider pp = (ProgramProvider) ppList.get(0);
        Secrole role = pp.getRole();
        if (role == null || role.getId() == null) {
            return notes.stream().filter(note -> !LOCAL_NOTE.equals(note.getType()))
                    .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        }

        Map programAccessMap = programAccessCache.getAccessMap(Long.valueOf(programId));

        // iterate through the issue list
        for (EChartNoteEntry cmNote : notes) {
            if (!cmNote.getType().equals(LOCAL_NOTE)) {
                filteredNotes.add(cmNote);
                continue;
            }

            String noteRole;
            String noteRoleName;
            noteRole = cmNote.getRole();
            noteRoleName = safeGetRoleName(noteRole);

            ProgramAccess pa = null;
            boolean add = false;

            // write
            pa = null;
            // read
            pa = (ProgramAccess) programAccessMap.get("read " + noteRoleName + " notes");
            if (pa != null) {
                if (pa.isAllRoles() || isRoleIncludedInAccess(pa, role)) {
                    // filteredIssues.add(cmIssue);
                    add = true;
                }
            } else {
                logger.debug(noteRoleName + " is null");
                try {
                    if (Long.valueOf(noteRole).longValue() == role.getId().longValue()) {
                        // default
                        logger.debug("noteRole " + noteRole + " = Provider Role from secRole " + role.getId());
                        add = true;
                    }
                } catch (NumberFormatException ex) {
                    logger.error("noteRole cannot be parsed: noteRole = " + noteRole);
                }
            }

            // apply defaults
            if (!add) {
                try {
                    if (Long.valueOf(noteRole).longValue() == role.getId().longValue()) {
                        logger.debug("noteRole " + noteRole + " = Provider Role from secRole " + role.getId());
                        add = true;
                    }
                } catch (NumberFormatException ex) {
                    logger.error("noteRole cannot be parsed: noteRole = " + noteRole);
                }
            }

            // global default role access
            if (!add) {
                String accessName = "read " + noteRoleName + " notes";
                if (roleCache.hasAccess(accessName, role.getId())) {
                    add = true;
                }
            }

            // did it pass the test?
            if (add) {
                filteredNotes.add(cmNote);
            }
        }

        // filter notes based on facility
        // if (CarlosProperties.getInstance().getBooleanProperty("FILTER_ON_FACILITY",
        // "true")) {
        // filteredNotes = notesFacilityFiltering(filteredNotes);
        // }

        return filteredNotes;
    }

    /** A legacy chart note without a program or role restriction. */
    private static boolean isGlobalNote(String program, String role) {
        return (StringUtils.isBlank(program) || "0".equals(program))
                && (StringUtils.isBlank(role) || "0".equals(role));
    }

    @Override
    public boolean isRoleIncludedInAccess(ProgramAccess pa, Secrole role) {
        boolean result = false;

        for (Iterator iter = pa.getRoles().iterator(); iter.hasNext(); ) {
            Secrole accessRole = (Secrole) iter.next();
            if (role.getId().longValue() == accessRole.getId().longValue()) {
                return true;
            }
        }
        return result;
    }

    @Override
    public Map<String, ProgramAccess> convertProgramAccessListToMap(List<ProgramAccess> paList) {
        Map<String, ProgramAccess> map = new HashMap<String, ProgramAccess>();
        if (paList == null) {
            return map;
        }
        for (Iterator<ProgramAccess> iter = paList.iterator(); iter.hasNext(); ) {
            ProgramAccess pa = iter.next();
            map.put(pa.getAccessType().getName().toLowerCase(), pa);
        }
        return map;
    }

    /**
     * Parses the positive Long identifiers accepted by the program access DAOs.
     *
     * @param programId String containing the program identifier
     * @return Long identifier, or null for missing, non-positive or out-of-range values
     */
    private static Long positiveProgramId(String programId) {
        if (programId == null) return null;
        try {
            long value = Long.parseLong(programId);
            return value > 0 ? value : null;
        } catch (NumberFormatException invalidProgram) {
            return null;
        }
    }

    /**
     * Counts matching issues visible through the provider's program role.
     *
     * @param providerNo String identifying the provider
     * @param programId String containing a positive Long program identifier
     * @param search String containing the issue search text
     * @return Integer match count, or zero for invalid program context or absent membership
     */
    @Override
    public Integer searchIssuesCount(String providerNo, String programId, String search) {
        if (!CarlosProperties.getInstance().isProgramsEnabled()) {
            return issueDAO.searchCount(search, clinicIssueRoles(providerNo, false));
        }

        Optional<List<Secrole>> roles = programIssueSearchRoles(providerNo, programId);
        if (roles.isEmpty()) return 0;
        return issueDAO.searchCount(search, roles.get());
    }

    /** An all-roles grant still requires a program membership with a role. */
    private Secrole programIssueRole(String providerNo, Long programKey) {
        List<ProgramProvider> providers = programProviderDao.getProgramProviderByProviderProgramId(providerNo, programKey);
        if (providers == null || providers.isEmpty()) return null;
        Secrole role = providers.get(0).getRole();
        if (role == null || role.getId() == null) {
            logger.warn("Program membership has no assigned role, withholding clinical issues");
            return null;
        }
        return role;
    }

    /**
     * Both issue search and its count use the same role selection. Missing program membership skips
     * the query altogether, whereas a member with no matching roles passes an empty list to the DAO.
     */
    private Optional<List<Secrole>> programIssueSearchRoles(String providerNo, String programId) {
        Long programKey = positiveProgramId(programId);
        if (programKey == null) return Optional.empty();
        Secrole role = programIssueRole(providerNo, programKey);
        if (role == null) return Optional.empty();
        Map<String, ProgramAccess> accessByName = convertProgramAccessListToMap(
                programAccessDAO.getAccessListByProgramId(programKey));

        List<Secrole> allowed = new ArrayList<>();
        for (Secrole candidate : roleManager.getRoles()) {
            String key = WRITE_PREFIX + candidate.getName().toLowerCase(Locale.getDefault()) + ISSUES_SUFFIX;
            ProgramAccess access = accessByName.get(key);
            boolean canWrite = access == null
                    ? candidate.getId().intValue() == role.getId().intValue()
                    : access.isAllRoles() || isRoleIncludedInAccess(access, role);
            if (canWrite) allowed.add(candidate);

            // Global access is independent of the program grant. Keep the existing order and
            // multiplicity when a role is granted by both.
            if (roleProgramAccessDAO.hasAccess(key, role.getId())) allowed.add(candidate);
        }
        return Optional.of(allowed);
    }

    /**
     * Searches the first page of issues visible through the provider's program role.
     *
     * @param providerNo String identifying the provider
     * @param programId String containing a positive Long program identifier
     * @param search String containing the issue search text
     * @return {@code List<Issue>} results, empty for invalid program context or absent membership
     */
    @Override
    public List<Issue> searchIssues(String providerNo, String programId, String search) {
        return searchIssues(providerNo, programId, search, 0, AbstractDao.MAX_LIST_RETURN_SIZE);
    }

    /**
     * Searches a page of issues visible through the provider's program role.
     *
     * @param providerNo String identifying the provider
     * @param programId String containing a positive Long program identifier
     * @param search String containing the issue search text
     * @param startIndex int offset into the matching results
     * @param numToReturn int maximum number of matching issues to return
     * @return {@code List<Issue>} results, empty for invalid program context or absent membership
     * @throws IllegalArgumentException if numToReturn exceeds the DAO result limit
     */
    @Override
    public List<Issue> searchIssues(String providerNo, String programId, String search, int startIndex,
                                    int numToReturn) {

        if (numToReturn > AbstractDao.MAX_LIST_RETURN_SIZE) {
            throw new IllegalArgumentException(
                    "Can only return a maximum of " + AbstractDao.MAX_LIST_RETURN_SIZE + " results");
        }

        if (!CarlosProperties.getInstance().isProgramsEnabled()) {
            return issueDAO.search(search, clinicIssueRoles(providerNo, false), startIndex, numToReturn);
        }

        Optional<List<Secrole>> roles = programIssueSearchRoles(providerNo, programId);
        if (roles.isEmpty()) return new ArrayList<>();
        return issueDAO.search(search, roles.get(), startIndex, numToReturn);
    }

    /**
     * Filters a list of CaseManagementIssue objects based on the provider's program role.
     *
     * @param loggedInInfo LoggedInInfo containing the caller's authenticated context
     * @param providerNo String identifying the provider
     * @param issues {@code List<CaseManagementIssue>} objects to filter
     * @param programId String containing a positive Long program identifier
     * @return {@code List<CaseManagementIssue>} objects visible to the role, empty for invalid
     *         program context or absent membership
     */
    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    @Override
    public List<CaseManagementIssue> filterIssues(LoggedInInfo loggedInInfo, String providerNo,
                                                  List<CaseManagementIssue> issues, String programId) {

        List<CaseManagementIssue> filteredIssues = new ArrayList<CaseManagementIssue>();

        if (issues.isEmpty()) {
            return issues;
        }

        if (!CarlosProperties.getInstance().isProgramsEnabled()) {
            Set<String> names = new HashSet<>();
            for (Secrole role : clinicIssueRoles(providerNo, true)) {
                names.add(role.getName().toLowerCase(java.util.Locale.ROOT));
            }
            List<CaseManagementIssue> visible = issues.stream()
                    .filter(issue -> issue.getIssue() != null && issue.getIssue().getRole() != null
                            && names.contains(issue.getIssue().getRole().toLowerCase(java.util.Locale.ROOT)))
                    .toList();
            return CarlosProperties.getInstance().isFacilityFilteringEnabled()
                    ? issuesFacilityFiltering(visible) : new ArrayList<>(visible);
        }

        // No selected program is an empty issue search, not an invalid numeric query.
        Long programKey = positiveProgramId(programId);
        if (programKey == null) return new ArrayList<>();

        Secrole role = programIssueRole(providerNo, programKey);
        if (role == null) return filteredIssues;

        // Load up access list from program
        List<ProgramAccess> programAccessList = programAccessDAO.getAccessListByProgramId(programKey);
        Map<String, ProgramAccess> programAccessMap = convertProgramAccessListToMap(programAccessList);

        // One viewer role for this invocation. Never share a decision across users or requests.
        Map<String, Boolean> defaultGrants = new HashMap<>();
        for (Iterator<CaseManagementIssue> iter = issues.iterator(); iter.hasNext(); ) {
            CaseManagementIssue cmIssue = iter.next();
            String issueRole = cmIssue.getIssue().getRole().toLowerCase();
            ProgramAccess pa = null;
            boolean add = false;

            // write
            pa = programAccessMap.get(WRITE_PREFIX + issueRole + ISSUES_SUFFIX);
            if (pa != null) {
                if (pa.isAllRoles() || isRoleIncludedInAccess(pa, role)) {
                    add = true;
                }
            } else {
                if (issueRole.equalsIgnoreCase(role.getRoleName())) {
                    // default
                    add = true;
                }
            }

            // global default role access
            if (!add) {
                String accessName = WRITE_PREFIX + issueRole + ISSUES_SUFFIX;
                add = defaultGrants.computeIfAbsent(accessName, key -> roleProgramAccessDAO.hasAccess(key, role.getId()));
            }

            pa = null;
            // read
            if (!add) {
                pa = programAccessMap.get("read " + issueRole + ISSUES_SUFFIX);
                if (pa != null) {
                    if (pa.isAllRoles() || isRoleIncludedInAccess(pa, role)) {
                        // filteredIssues.add(cmIssue);
                        add = true;
                    }
                } else {
                    if (issueRole.equalsIgnoreCase(role.getRoleName())) {
                        // default
                        add = true;
                    }
                }
            }
            // global default role access
            if (!add) {
                String accessName = "read " + issueRole + ISSUES_SUFFIX;
                add = defaultGrants.computeIfAbsent(accessName, key -> roleProgramAccessDAO.hasAccess(key, role.getId()));
            }

            // apply defaults
            if (!add) {
                if (issueRole.equalsIgnoreCase(role.getRoleName())) {
                    add = true;
                }
            }

            // did it pass the test?
            if (add) {
                filteredIssues.add(cmIssue);
            }
        }

        // filter issues based on facility
        if (CarlosProperties.getInstance().isFacilityFilteringEnabled()) {
            filteredIssues = issuesFacilityFiltering(filteredIssues);
        }

        return filteredIssues;
    }

    @Override
    public boolean canWriteIssue(LoggedInInfo actor, CaseManagementIssue issue, Integer programId) {
        if (actor == null || StringUtils.isBlank(actor.getLoggedInProviderNo())) return false;
        if (CarlosProperties.getInstance().isProgramsEnabled()) {
            return programId != null && hasIssueWriteAccess(issue, actor.getLoggedInProviderNo(), programId);
        }
        return hasClinicWriteRole(issue, clinicIssueRoles(actor.getLoggedInProviderNo(), false));
    }

    /**
     * Determines whether the given provider holds program-scoped write access to the issue's role.
     *
     * @param issue CaseManagementIssue issue whose catalogue role is checked
     * @param providerNo String provider identifier
     * @param programId int program identifier
     * @return boolean {@code true} if the provider can write the issue in the program, else {@code false}
     */
    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    public boolean hasIssueWriteAccess(CaseManagementIssue issue, String providerNo, int programId) {
        List<ProgramProvider> ppList = programProviderDao.getProgramProviderByProviderProgramId(providerNo, Long.valueOf(programId));
        if (ppList == null || ppList.isEmpty()) {
            return false;
        }

        ProgramProvider pp = ppList.get(0);
        Secrole role = pp.getRole();

        List<ProgramAccess> programAccessList = programAccessDAO.getAccessListByProgramId(Long.valueOf(programId));
        Map<String, ProgramAccess> programAccessMap = convertProgramAccessListToMap(programAccessList);

        String issueRole = issue.getIssue().getRole().toLowerCase();
        String accessName = WRITE_PREFIX + issueRole + ISSUES_SUFFIX;
        ProgramAccess pa = programAccessMap.get(accessName);
        if (pa != null) {
            if (pa.isAllRoles() || isRoleIncludedInAccess(pa, role)) {
                return true;
            }
        } else if (issueRole.equalsIgnoreCase(role.getRoleName())) {
            return true;
        }

        // global default role access
        return roleProgramAccessDAO.hasAccess(accessName, role.getId());
    }

    private static boolean hasClinicWriteRole(CaseManagementIssue issue, List<Secrole> writable) {
        String name = issue.getIssue() == null ? null : issue.getIssue().getRole();
        return !StringUtils.isBlank(name) && writable.stream()
                .anyMatch(role -> com.google.common.base.Ascii.equalsIgnoreCase(role.getName(), name));
    }

    @Override
    public Set<Long> writableIssueIdsForDisplay(LoggedInInfo actor, Integer programId, List<CaseManagementIssue> issues) {
        if (actor == null || StringUtils.isBlank(actor.getLoggedInProviderNo()) || issues.isEmpty()) return Set.of();
        String providerNo = actor.getLoggedInProviderNo();
        boolean programs = CarlosProperties.getInstance().isProgramsEnabled();
        if (programs && programId == null) return Set.of();
        List<Secrole> writable = programs ? List.of() : clinicIssueRoles(providerNo, false);
        // Resolve each role inside this transaction. Only display hints leave the service.
        Map<String, Boolean> byRole = new HashMap<>();
        Set<Long> ids = new HashSet<>();
        for (CaseManagementIssue issue : issues) {
            if (issue.getId() == null || issue.getIssue() == null) continue;
            boolean allowed = byRole.computeIfAbsent(issue.getIssue().getRole(), role -> programs
                    ? hasIssueWriteAccess(issue, providerNo, programId) : hasClinicWriteRole(issue, writable));
            if (allowed) ids.add(issue.getId());
        }
        return ids;
    }

    private List<Secrole> clinicIssueRoles(String providerNo, boolean includeRead) {
        var assignments = secUserRoleDao.getUserRoles(providerNo);
        List<Secrole> roles = roleManager.getRoles();
        List<Secrole> actorRoles = roles.stream()
                .filter(role -> assignments.stream().anyMatch(assignment ->
                        assignment.getRoleName() != null
                        && com.google.common.base.Ascii.equalsIgnoreCase(role.getName(), assignment.getRoleName())))
                .toList();
        Set<Long> granted = roleProgramAccessDAO.findIssueRolesGrantedTo(
                actorRoles.stream().map(Secrole::getId).toList(), includeRead);
        return roles.stream().filter(role -> actorRoles.contains(role) || granted.contains(role.getId())).toList();
    }

    private static List<CaseManagementIssue> issuesFacilityFiltering(List<CaseManagementIssue> issues) {
        return new ArrayList<CaseManagementIssue>(issues);
    }

    private static boolean allowsNoteFacility(String noteProgram, java.util.function.IntPredicate allowed) {
        if (StringUtils.isBlank(noteProgram) || "0".equals(noteProgram)) return true;
        int id = org.apache.commons.lang3.math.NumberUtils.toInt(noteProgram, -1);
        return id > 0 && allowed.test(id);
    }

    private static java.util.function.IntPredicate noteFacilityAccess() {
        return id -> true;
    }

    @Override
    public void updateNote(CaseManagementNote note) {
        this.caseManagementNoteDAO.updateNote(note);
    }

    @Override
    public CaseManagementNoteSaveResult saveNoteRevision(CaseManagementCPP cpp, CaseManagementNote note,
            String providerNo, String userName, String lastStr, String roleName) {
        CaseManagementNote previous = previousRevision(note);
        // Keep generated note/issue identities off the submitted draft so rollback is retryable.
        CaseManagementNote revision = note.copyForRevision();
        revision.setIssues(persistPendingRevisionIssues(note));
        if (previous != null) revision.setUuid(previous.getUuid());
        String savedText = persistNote(cpp, revision, userName, lastStr);
        if (revision.getId() == null) {
            throw new IllegalStateException("Note revision was not saved");
        }
        copyRevisionMetadata(previous == null ? null : previous.getId(), revision);
        return new CaseManagementNoteSaveResult(revision, savedText);
    }

    private Set<CaseManagementIssue> persistPendingRevisionIssues(CaseManagementNote note) {
        List<CaseManagementIssue> issues = new ArrayList<>();
        List<CaseManagementIssue> pending = new ArrayList<>();
        for (CaseManagementIssue submitted : note.getIssues()) {
            CaseManagementIssue issue = submitted;
            if (submitted.getId() == null) {
                if (!Objects.equals(String.valueOf(submitted.getDemographic_no()), note.getDemographic_no())) {
                    throw new SecurityException("Issue belongs to a different demographic");
                }
                issue = new CaseManagementIssue(submitted);
                issue.setId(null);
                issue.setProgram_id(submitted.getProgram_id());
                issue.setNotes(new HashSet<>());
                pending.add(issue);
            }
            issues.add(issue);
        }
        if (!pending.isEmpty()) caseManagementIssueDAO.saveAndUpdateCaseIssues(pending);
        // Identity assignment changes CaseManagementIssue.hashCode(). Rehash after persistence.
        return new LinkedHashSet<>(issues);
    }

    @Override
    public CaseManagementNoteSaveResult saveCppNoteRevision(CaseManagementNote note, String userName,
            String lastStr, Map<Long, Integer> notePositions, List<CaseManagementNoteExt> submittedExtensions) {
        CaseManagementCPP cpp = getCPP(note.getDemographic_no());
        if (cpp == null) cpp = new CaseManagementCPP();
        cpp.setDemographic_no(note.getDemographic_no());
        copyNoteToCpp(cpp, note);
        CaseManagementNoteSaveResult saved = saveNoteRevision(cpp, note, note.getProviderNo(), userName, lastStr, null);
        saveCPP(cpp, note.getProviderNo());
        saveCppNotePositions(note, notePositions);
        saveSubmittedCppExtensions(saved.note(), submittedExtensions);
        return saved;
    }

    private void copyNoteToCpp(CaseManagementCPP cpp, CaseManagementNote note) {
        String separator = "\n-----[[" + new Date() + "]]-----\n";
        for (CaseManagementIssue issue : note.getIssues()) {
            if (appendCppProjection(cpp, issue.getIssue().getCode(), separator + note.getNote())) break;
        }
    }

    private boolean appendCppProjection(CaseManagementCPP cpp, String code, String text) {
        // Preserve the legacy first-matching-issue mapping, including OMeds -> familyHistory.
        switch (code) {
            case "OMeds", "FamHistory" -> cpp.setFamilyHistory(cpp.getFamilyHistory() + text);
            case "SocHistory" -> cpp.setSocialHistory(cpp.getSocialHistory() + text);
            case "MedHistory" -> cpp.setMedicalHistory(cpp.getMedicalHistory() + text);
            case "Concerns" -> cpp.setOngoingConcerns(cpp.getOngoingConcerns() + text);
            case "Reminders" -> cpp.setReminders(cpp.getReminders() + text);
            case "RiskFactors" -> cpp.setRiskFactors(cpp.getRiskFactors() + text);
            default -> { return false; }
        }
        return true;
    }

    private void saveCppNotePositions(CaseManagementNote submitted, Map<Long, Integer> positions) {
        for (Map.Entry<Long, Integer> entry : new TreeMap<>(positions).entrySet()) {
            // The submitted row is historical now; its new position is already on the revision.
            if (Objects.equals(entry.getKey(), submitted.getId())) continue;
            CaseManagementNote sibling = caseManagementNoteDAO.getNoteForUpdate(entry.getKey());
            if (sibling == null) throw new StaleNoteRevisionException();
            if (!Objects.equals(sibling.getDemographic_no(), submitted.getDemographic_no())) {
                throw new SecurityException("Note position belongs to a different demographic");
            }
            // Dirty-check only this field on a locked database row; updateNote also rewrites time.
            sibling.setPosition(entry.getValue());
        }
    }

    private void saveSubmittedCppExtensions(CaseManagementNote revision, List<CaseManagementNoteExt> submitted) {
        Map<String, List<CaseManagementNoteExt>> byKey = new HashMap<>();
        for (CaseManagementNoteExt extension : caseManagementNoteExtDAO.getExtByNoteForUpdate(revision.getId())) {
            byKey.computeIfAbsent(extension.getKeyVal(), key -> new ArrayList<>()).add(extension);
        }
        for (CaseManagementNoteExt carrier : submitted) {
            List<CaseManagementNoteExt> matches = byKey.computeIfAbsent(carrier.getKeyVal(), key -> new ArrayList<>());
            if (matches.isEmpty()) {
                // A BLANK FIELD ADDS NOTHING (#5365). The chart editor posts every extension input,
                // including the ones the box hides and the ones the clinician left empty, so a new
                // Medical History item arrived with "Age at Onset", "Relationship" and the rest as
                // empty strings, and each became an empty-valued row. Only a key this revision
                // already holds can be cleared by a blank (the branch below); there is nothing to
                // clear on a key it does not hold.
                if (carriesNoValue(carrier)) continue;
                CaseManagementNoteExt extension = new CaseManagementNoteExt();
                extension.setNoteId(revision.getId());
                extension.setKeyVal(carrier.getKeyVal());
                copySubmittedExtensionValue(carrier, extension);
                saveNoteExt(extension);
                matches.add(extension);
                revision.getExtend().add(extension);
            } else {
                for (CaseManagementNoteExt extension : matches) {
                    copySubmittedExtensionValue(carrier, extension);
                    updateNoteExt(extension);
                }
            }
        }
    }

    /**
     * A submitted extension with neither a date nor any non-whitespace text. Dates always carry
     * their date value (the precision marker alone, such as the empty string for a full date, is
     * not "no value"), so only an empty text field qualifies.
     */
    private static boolean carriesNoValue(CaseManagementNoteExt carrier) {
        return carrier.getDateValue() == null && StringUtils.isBlank(carrier.getValue());
    }

    private void copySubmittedExtensionValue(CaseManagementNoteExt source, CaseManagementNoteExt target) {
        // A blank clears a held key to the empty string: whitespace-only text is no value here
        // either, or a field cleared with spaces would keep them and the editor would prefill them.
        target.setValue(carriesNoValue(source) ? "" : source.getValue());
        target.setDateValue(source.getDateValue() == null ? null : new Date(source.getDateValue().getTime()));
    }

    @Override
    public CaseManagementNote saveNoteRevisionSimple(CaseManagementNote note) {
        CaseManagementNote previous = previousRevision(note);
        CaseManagementNote revision = previous == null ? note : note.copyForRevision();
        if (previous != null) revision.setUuid(previous.getUuid());
        caseManagementNoteDAO.saveNote(revision);
        auditSignedNote(revision);
        copyRevisionMetadata(previous == null ? null : previous.getId(), revision);
        return revision;
    }

    @Override
    public CompactSaveResult saveCompactNoteRevision(LoggedInInfo login, CaseManagementNote submitted,
            List<CaseManagementIssue> submittedIssues, String originatingProgram) {
        return saveCompactNoteRevision(login, submitted, submittedIssues, originatingProgram, null);
    }

    @Override
    public CompactSaveResult saveCompactNoteRevision(LoggedInInfo login, CaseManagementNote submitted,
            List<CaseManagementIssue> submittedIssues, String originatingProgram, Integer openedDraftId) {
        if (login == null || !Objects.equals(login.getLoggedInProviderNo(), submitted.getProviderNo())) {
            throw new SecurityException("Compact note writer does not match the login");
        }
        // Lock and validate the revision before issue writes. Keep the submitted note
        // and issue identities untouched so the same editor can retry a failed commit.
        CaseManagementNote previous = previousRevision(submitted);
        List<Integer> capturedDrafts = captureDraftsForSave(submitted, originatingProgram, openedDraftId);
        CaseManagementNote note = submitted.copyForRevision();
        note.setId(submitted.getId());
        note.setRevision(revisionAfter(previous));
        if (!CarlosProperties.getInstance().isProgramsEnabled()) {
            note.setProgram_no(previous == null ? "0" : previous.getProgram_no());
            note.setReporter_caisi_role(previous == null ? "0" : previous.getReporter_caisi_role());
            note.setReporter_program_team(previous == null ? "0" : previous.getReporter_program_team());
        } else if (isPositiveProgram(originatingProgram)) {
            note.setReporter_caisi_role(writerRoleForChart(programManager, note.getProviderNo(),
                    note.getProgram_no(), originatingProgram).getId().toString());
        } else {
            throw new SecurityException("Select a program before saving a note");
        }
        // The rows stay locked until the note is stored, so nobody gives one of them another diagnosis meanwhile. In the order
        // of their ids: two saves then never wait for each other.
        Set<Long> deleted = submittedIssues.stream().map(CaseManagementIssue::getId).filter(id -> id != null && id > 0)
                .distinct().sorted().filter(id -> caseManagementIssueDAO.findForUpdate(id) == null).collect(Collectors.toSet());
        Map<CaseManagementIssue, CaseManagementIssue> copies = new IdentityHashMap<>();
        List<CaseManagementIssue> issues = new ArrayList<>();
        for (CaseManagementIssue source : submittedIssues) {
            if (!Objects.equals(String.valueOf(source.getDemographic_no()), note.getDemographic_no())) {
                throw new SecurityException("Issue belongs to a different demographic");
            }
            boolean stored = source.getId() != null && source.getId() > 0;
            if (stored && deleted.contains(source.getId())
                    && submitted.getIssues().stream().noneMatch(selected -> selected == source)) {
                // Another clinician has deleted it since the editor listed it. That must not keep the text from being saved.
                // A selected one is a conflict: the note must not lose it without a word.
                copies.put(source, null);
                issues.add(null);
                continue;
            }
            CaseManagementIssue copy = new CaseManagementIssue(source);
            copy.setId(stored ? source.getId() : null);
            copy.setProgram_id(source.getProgram_id());
            copy.setNotes(new HashSet<>());
            copies.put(source, copy);
            issues.add(copy);
        }
        List<CaseManagementIssue> selected = new ArrayList<>();
        for (CaseManagementIssue source : submitted.getIssues()) {
            if (!copies.containsKey(source)) throw new IllegalArgumentException("Selected issue is missing from the compact form");
            if (copies.get(source) != null) selected.add(copies.get(source));
        }
        saveAndUpdateCaseIssues(issues.stream().filter(Objects::nonNull).toList());
        // New issue IDs affect hashing; assemble the selected set after persistence.
        note.setIssues(new LinkedHashSet<>(selected));
        note = saveNoteRevisionSimple(note);
        removeDrafts(capturedDrafts);
        return new CompactSaveResult(note, Collections.unmodifiableList(issues));
    }

    private CaseManagementNote previousRevision(CaseManagementNote note) {
        String uuid = note.getUuid();
        if (uuid == null || uuid.isBlank()) {
            if (note.getId() == null) return null;
            CaseManagementNote original = getLegacyNoteForUpdate(note);
            uuid = original.getUuid();
            if (uuid == null || uuid.isBlank()) {
                uuid = UUID.randomUUID().toString();
                // Only initialize the chain identity on the locked historical row. Do not call
                // updateNote/saveNote: those also update timestamps or merge submitted edits.
                original.setUuid(uuid);
                return original;
            }
            // A competing legacy edit may have initialized this row while we waited for its lock.
        }
        CaseManagementNote latest = caseManagementNoteDAO.getMostRecentNoteForUpdate(uuid);
        if (latest == null) {
            if (note.getId() != null) throw new StaleNoteRevisionException();
            return null;
        }
        if (!Objects.equals(latest.getDemographic_no(), note.getDemographic_no())) {
            throw new SecurityException("Note UUID belongs to a different demographic");
        }
        if (note.getId() != null && !note.getId().equals(latest.getId())) {
            throw new StaleNoteRevisionException();
        }
        // REST annotation clients send a UUID without an ID; retain their existing links too.
        return latest;
    }

    private CaseManagementNote getLegacyNoteForUpdate(CaseManagementNote submitted) {
        CaseManagementNote original;
        try {
            original = caseManagementNoteDAO.getNoteForUpdate(submitted.getId());
        } catch (RuntimeException failure) {
            if (StaleNoteRevisionException.isConflict(failure)) throw new StaleNoteRevisionException(failure);
            throw failure;
        }
        if (original == null) throw new StaleNoteRevisionException();
        if (!Objects.equals(original.getDemographic_no(), submitted.getDemographic_no())) {
            throw new SecurityException("Note belongs to a different demographic");
        }
        return original;
    }

    private void copyRevisionMetadata(Long previousId, CaseManagementNote revision) {
        if (previousId == null) return;
        // Preserve duplicate legacy keys and their ordering; CPP edits update only the new rows.
        // The chain lock may see a revision committed after this transaction's first read.
        // Its metadata must also use locking reads, rather than the older repeatable-read snapshot.
        List<CaseManagementNoteExt> extensions = caseManagementNoteExtDAO.getExtByNoteForUpdate(previousId);
        for (CaseManagementNoteExt old : extensions.reversed()) {
            CaseManagementNoteExt copy = new CaseManagementNoteExt();
            copy.setNoteId(revision.getId());
            copy.setKeyVal(old.getKeyVal());
            copy.setValue(old.getValue());
            copy.setDateValue(old.getDateValue() == null ? null : new Date(old.getDateValue().getTime()));
            saveNoteExt(copy);
            revision.getExtend().add(copy);
        }
        List<CaseManagementNoteLink> previousLinks = caseManagementNoteLinkDAO.getLinkByNoteForUpdate(previousId);
        for (CaseManagementNoteLink old : previousLinks) {
            CaseManagementNoteLink copy = new CaseManagementNoteLink();
            copy.setNoteId(revision.getId());
            copy.setTableName(old.getTableName());
            copy.setTableId(old.getTableId());
            copy.setOtherId(old.getOtherId());
            saveNoteLink(copy);
        }
    }

    @Override
    public void saveNoteSimple(CaseManagementNote note) {
        this.caseManagementNoteDAO.saveNote(note);

    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveTicklerNote(CaseManagementNote note, long ticklerId) {
        saveLinked(note, CaseManagementNoteLink.TICKLER, ticklerId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveEmailNote(CaseManagementNote note, long emailLogId) {
        saveLinked(note, CaseManagementNoteLink.EMAIL, emailLogId);
    }

    private void saveLinked(CaseManagementNote note, Integer table, long id) {
        caseManagementNoteDAO.saveNote(note);
        caseManagementNoteLinkDAO.save(new CaseManagementNoteLink(table, id,
                Objects.requireNonNull(note.getId(), "The note was not persisted")));
    }

    @Override
    public Long saveNoteSimpleReturnID(CaseManagementNote note) {
        CaseManagementNote managed = (CaseManagementNote) this.caseManagementNoteDAO.saveAndReturn(note);
        return managed.getId();
    }

    @Override
    public boolean isClientInProgramDomain(String providerNo, String demographicNo) {
        if (!CarlosProperties.getInstance().isProgramsEnabled()) return true;
        List providerPrograms = programProviderDao.getProgramProviderByProviderNo(providerNo);

        List allAdmissions = this.admissionManager.getAdmissions(Integer.valueOf(demographicNo));

        // If client has no admissions at all, allow access (new patient or non-program patient)
        if (allAdmissions == null || allAdmissions.isEmpty()) {
            return true;
        }

        for (int x = 0; x < providerPrograms.size(); x++) {
            ProgramProvider pp = (ProgramProvider) providerPrograms.get(x);
            long programId = pp.getProgramId().longValue();

            for (int y = 0; y < allAdmissions.size(); y++) {
                Admission admission = (Admission) allAdmissions.get(y);
                long admissionProgramId = admission.getProgramId().longValue();

                if (programId == admissionProgramId) {
                    return true;
                }
            }
        }

        return false;
    }

    @Override
    public List<ProgramProvider> getProgramProviders(String providerNo) {
        List<ProgramProvider> providerPrograms = programProviderDao.getProgramProviderByProviderNo(providerNo);
        return providerPrograms;
    }

    @Override
    public List<Admission> getAdmission(Integer demographicNo) {
        List<Admission> allAdmissions = this.admissionManager.getAdmissions(Integer.valueOf(demographicNo));
        return allAdmissions;
    }

    @Override
    public boolean isClientInProgramDomain(List<ProgramProvider> providerPrograms, List<Admission> allAdmissions) {

        // If client has no admissions at all, allow access (new patient or non-program patient)
        if (allAdmissions == null || allAdmissions.isEmpty()) {
            return true;
        }

        for (int x = 0; x < providerPrograms.size(); x++) {
            ProgramProvider pp = providerPrograms.get(x);
            long programId = pp.getProgramId().longValue();

            for (int y = 0; y < allAdmissions.size(); y++) {
                Admission admission = allAdmissions.get(y);
                long admissionProgramId = admission.getProgramId().longValue();

                if (programId == admissionProgramId) {
                    return true;
                }
            }
        }

        return false;
    }

    @Override
    public void setHashAuditDao(HashAuditDao dao) {
        this.hashAuditDao = dao;
    }

    @Override
    public void setCaseManagementNoteDAO(CaseManagementNoteDAO dao) {
        this.caseManagementNoteDAO = dao;
    }

    @Override
    public void setCaseManagementNoteExtDAO(CaseManagementNoteExtDAO dao) {
        this.caseManagementNoteExtDAO = dao;
    }

    @Override
    public void setCaseManagementNoteLinkDAO(CaseManagementNoteLinkDAO dao) {
        this.caseManagementNoteLinkDAO = dao;
    }

    @Override
    public void setCaseManagementIssueDAO(CaseManagementIssueDAO dao) {
        this.caseManagementIssueDAO = dao;
    }

    @Override
    public void setProgramAccessDAO(ProgramAccessDAO programAccessDAO) {
        this.programAccessDAO = programAccessDAO;
    }

    /**
     * Injects the program access cache used for program-scoped note visibility checks.
     *
     * @param programAccessCache ProgramAccessCache program access cache bean
     */
    public void setProgramAccessCache(ProgramAccessCache programAccessCache) {
        this.programAccessCache = programAccessCache;
    }

    /**
     * Injects the role cache used for role-name and default-access lookups.
     *
     * @param roleCache RoleCache role policy cache bean
     */
    public void setRoleCache(RoleCache roleCache) {
        this.roleCache = roleCache;
    }

    @Override
    public void setIssueDAO(IssueDAO dao) {
        this.issueDAO = dao;
    }

    @Override
    public void setCaseManagementCPPDAO(CaseManagementCPPDAO dao) {
        this.caseManagementCPPDAO = dao;
    }

    @Override
    public void setProgramProviderDao(ProgramProviderDAO programProviderDao) {
        this.programProviderDao = programProviderDao;
    }

    @Override
    public void setRolesManager(RolesManager mgr) {
        this.roleManager = mgr;
    }

    @Override
    public void setProviderExtDao(ProviderExtDao providerExtDao) {
        this.providerExtDao = providerExtDao;
    }

    @Override
    public void setRoleProgramAccessDAO(RoleProgramAccessDAO roleProgramAccessDAO) {
        this.roleProgramAccessDAO = roleProgramAccessDAO;
    }

    @Override
    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = demographicDao;
    }

    @Override
    public void setCaseManagementTmpSaveDao(CaseManagementTmpSaveDao dao) {
        this.caseManagementTmpSaveDao = dao;
    }

    @Override
    public void setAdmissionManager(AdmissionManager mgr) {
        this.admissionManager = mgr;
    }

    @Override
    public void setUserPropertyDAO(UserPropertyDAO dao) {
        this.userPropertyDAO = dao;
    }

    @Override
    public void setDxresearchDAO(DxresearchDAO dao) {
        this.dxresearchDAO = dao;
    }

    @Override
    public void setSecRoleDao(SecRoleDao secRoleDao) {
        this.secRoleDao = secRoleDao;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void saveToDx(LoggedInInfo loggedInInfo, String demographicNo, String code, String codingSystem,
                         boolean association) {
        saveRegistryDiagnosis(loggedInInfo, demographicNo, code, codingSystem, association);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void saveToDx(LoggedInInfo loggedInInfo, String demographicNo, String code) {
        saveRegistryDiagnosis(loggedInInfo, demographicNo, code, null, false);
    }

    // Both saveToDx overloads and the signed note save supply the READ_COMMITTED transaction.
    // Keep the registry lock until that caller commits.
    private void saveRegistryDiagnosis(LoggedInInfo loggedInInfo, String demographicNo, String code,
                                       String codingSystem, boolean association) {
        if (codingSystem == null) {
            codingSystem = "icd10";
        }

        Dxresearch dx = new Dxresearch();
        dx.setDxresearchCode(code);
        dx.setCodingSystem(codingSystem);
        dx.setDemographicNo(Integer.parseInt(demographicNo));
        dx.setStartDate(new Date());
        dx.setUpdateDate(new Date());
        dx.setStatus('A');
        dx.setAssociation(association ? (byte) 1 : (byte) 0);
        dx.setProviderNo(loggedInInfo.getLoggedInProviderNo());
        if (!dxresearchDAO.reuseEntry(dx)) {
            this.dxresearchDAO.save(dx);
        }
    }

    @Override
    public List<Dxresearch> getDxByDemographicNo(String demographicNo) {
        return this.dxresearchDAO.getByDemographicNo(Integer.parseInt(demographicNo));
    }

    /**
     * This method takes in a string (template) eg "Signed on ${DATE} by
     * {$USERSIGNATURE}" it then searches the string for values surrounded by ${ }.
     * Once a value is found it looks in the map to see if there is a value for that
     * key. If it doesn't find a
     * value in the map, it looks in the in recource bundle (this allows templates
     * to be i18n compliant). If nothing is found in the resource bundle the value
     * is added as a blank in the returned formatted string. This is the default
     * signing line.
     * ECHART_SIGN_LINE=[${encounter.class.EctSaveEncounterAction.msgSigned}
     * ${DATE} ${encounter.class.EctSaveEncounterAction.msgSigBy}
     * ${USERSIGNATURE}]\n
     *
     * @param template string with template values used to create the String that is
     *                 returned
     * @param rc       The current locale's resource bundle
     * @param map      Values that can be subtituted in.
     * @return Formatted String
     */
    @Override
    public String getTemplateSignature(String template, ResourceBundle rc, Map<String, String> map) {
        StringBuilder ret = new StringBuilder();
        int tagstart = -2;
        int tagend;
        int currentPosition = 0;
        while ((tagstart = template.indexOf("${", tagstart + 2)) >= 0) {
            tagend = template.indexOf("}", tagstart);
            String substituteName = template.substring(tagstart + 2, tagend);
            String substituteValue = map.get(substituteName);
            if (substituteValue == null) {
                try {
                    substituteValue = rc.getString(substituteName);
                } catch (Exception e) {
                    substituteValue = "";
                }
            }

            ret.append(template.substring(currentPosition, tagstart));
            ret.append(substituteValue);
            currentPosition = tagend + 1;
        }

        ret.append(template.substring(currentPosition));
        return ret.toString();
    }

    @Override
    public String getSignature(String cproviderNo, String userName, String roleName, Locale locale, int type) {

        SimpleDateFormat dt = new SimpleDateFormat("dd-MMM-yyyy H:mm", locale);
        Date now = new Date();
        // add the time, signiture and role at the end of note
        String rolename = (roleName != null) ? roleName : "";
        // if have signiture setting, use signiture as username
        String tempS = null;
        try {
            // Null check for providerExtDao and cproviderNo
            if (providerExtDao == null || cproviderNo == null) {
                logger.warn("providerExtDao or cproviderNo is null. Cannot fetch providers's signature.");
            } else {
                // Fetch providers's signature
                ProviderExt pe = providerExtDao.find(cproviderNo);
                if (pe != null) {
                    tempS = pe.getSignature();
                } else {
                    // Handle the case where ProviderExt is not found
                    logger.warn("ProviderExt not found for providers number: " + cproviderNo);
                }
            }
        } catch (Exception e) {
            // Log the exception with error details
            logger.error("Error fetching providers's signature for providers number: " + cproviderNo, e);
        }

        if (tempS != null && !tempS.trim().isEmpty()) {
            userName = tempS;
        }

        String signature;
        ResourceBundle resourceBundle = null;
        try {
            resourceBundle = ResourceBundle.getBundle("oscarResources", locale);
        } catch (Exception e) {
            logger.error("Error fetching resource bundle for locale: " + locale, e);
        }

        if (userName != null && !"".equals(userName.trim())) {
            try {
                HashMap map = new HashMap();
                map.put("DATE", dt.format(now));
                map.put("USERSIGNATURE", userName);
                map.put("ROLENAME", rolename);

                String signLine;

                if (type == this.SIGNATURE_SIGNED) {
                    // TODO: In the future pull this from a USER/PROGRAM preference.
                    signLine = CarlosProperties.getInstance().getProperty("ECHART_SIGN_LINE");
                    signature = getTemplateSignature(signLine, resourceBundle, map);
                } else if (type == this.SIGNATURE_VERIFY) {
                    signLine = CarlosProperties.getInstance().getProperty("ECHART_VERSIGN_LINE");
                    signature = getTemplateSignature(signLine, resourceBundle, map);
                } else {
                    throw new IllegalArgumentException("No Signature type defined");
                }

                if (signLine == null) {
                    throw new IllegalStateException("Sign line property not found for type: " + type);
                }

                signature = getTemplateSignature(signLine, resourceBundle, map);
            } catch (Exception eSignature) {
                signature = "[Unknown Signature Type Requested]";
                logger.error("Signature error while signing note ", eSignature);
            }
        } else {
            signature = "\n[" + dt.format(now) + "]\n";
        }

        return signature;
    }

    private boolean filled(String s) {
        return (s != null && s.trim().length() > 0);
    }

    @Override
    public void seteChartDao(EChartDao eChartDao) {
        this.eChartDao = eChartDao;
    }

    @Override
    public void setEncounterWindowDao(EncounterWindowDao encounterWindowDao) {
        this.encounterWindowDao = encounterWindowDao;
    }

    /**
     * Gets all the notes.
     * Caisi - filter notes.
     * Grab the last unsigned note by this provider in the requested program.
     * In clinic-wide mode, use the provider's latest legacy unsigned note if there is no
     * current clinic note. Callers still check the selected note's patient and visibility.
     *
     * @param programId the program ID
     * @param demono the demographic number
     * @param providerNo the provider number
     * @return the last saved case management note
     */
    @Override
    public CaseManagementNote getLastSaved(String programId, String demono, String providerNo) {
        List<EChartNoteEntry> entries = unsignedNoteEntries(demono);
        String selected = StringUtils.isEmpty(programId) ? "0" : programId;
        long requestedProgram = Long.parseLong(selected);
        entries = filterNotes1(providerNo, entries, selected);
        entries.sort(EChartNoteEntry.getDateComparatorDesc());

        CaseManagementNote latest = latestNoteByProvider(entries, providerNo, id -> id == requestedProgram);
        if (latest != null || !usesClinicDraft(selected)) return latest;
        return latestNoteByProvider(entries, providerNo, id -> id != 0);
    }

    private List<EChartNoteEntry> unsignedNoteEntries(String demographicNo) {
        List<EChartNoteEntry> entries = new ArrayList<>();
        Set<String> seenRevisions = new HashSet<>();
        for (Map<String, Object> note : caseManagementNoteDAO.getUnsignedRawNoteInfoMapByDemographic(demographicNo)) {
            // The DAO returns the newest revision first. Legacy notes without a UUID are independent.
            String uuid = (String) note.get("uuid");
            if (StringUtils.isNotBlank(uuid) && !seenRevisions.add(uuid)) continue;
            EChartNoteEntry entry = new EChartNoteEntry();
            entry.setId(note.get("id"));
            entry.setDate((Date) note.get("observation_date"));
            entry.setProviderNo((String) note.get("providerNo"));
            entry.setProgramId(ConversionUtils.fromIntString(note.get("program_no")));
            entry.setRole((String) note.get("reporter_caisi_role"));
            entry.setType(LOCAL_NOTE);
            entries.add(entry);
        }
        return entries;
    }

    private CaseManagementNote latestNoteByProvider(List<EChartNoteEntry> entries, String providerNo,
            java.util.function.IntPredicate matchesProgram) {
        for (EChartNoteEntry entry : entries) {
            if (!matchesProgram.test(entry.getProgramId()) || !providerNo.equals(entry.getProviderNo())) {
                continue;
            }
            CaseManagementNote note = getNote(String.valueOf(entry.getId()));
            if (note != null && providerNo.equals(note.getProviderNo())) return note;
        }
        return null;
    }

    @Override
    public CaseManagementNote makeNewNote(String providerNo, String demographicNo, String encType, String appointmentNo,
                                          Locale locale) {
        CaseManagementNote note = new CaseManagementNote();
        note.setProviderNo(providerNo);
        note.setDemographic_no(demographicNo);

        note.setNote("");
        // The chart and stored notes write 0 for "no appointment".
        if (StringUtils.isNotBlank(appointmentNo) && !"0".equals(appointmentNo)) {
            int id = Integer.parseInt(appointmentNo);
            if (id <= 0) throw new IllegalArgumentException("Invalid appointment");
            Appointment appointment = oscarAppointmentDao.find(id);
            if (appointment == null || appointment.getDemographicNo() != Integer.parseInt(demographicNo)) {
                throw new IllegalArgumentException("Invalid appointment");
            }
            if (!CarlosProperties.getInstance().isPropertyActive("encounter.empty_new_note")) {
                note.setNote("[" + UtilDateUtilities.DateToString(appointment.getAppointmentDate(),
                        "dd-MMM-yyyy", locale) + " .: " + StringUtils.defaultString(appointment.getReason()) + "] \n");
                note.setAppointmentNo(id);
            }
        }

        if (encType == null || encType.equals("")) {
            note.setEncounter_type("");
        } else {
            note.setEncounter_type(encType);
        }

        return note;

    }

    // Move this out of here.
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String updateApptStatus(String status, String type) {
        ApptStatusData as = new ApptStatusData();
        as.setApptStatus(status);

        if (type.equalsIgnoreCase("sign"))
            status = as.signStatus();
        if (type.equalsIgnoreCase("verify"))
            status = as.verifyStatus();

        return status;
    }

    // add new note link if note is document or prescript note
    @Override
    public void addNewNoteLink(Long noteId) {
        CaseManagementNote cmn = getNote(noteId.toString());
        List<CaseManagementNote> cmnList = getNotesByUUID(cmn.getUuid());
        Long firstNoteId;
        Long lastNoteId;
        List<Long> noteIdList = new ArrayList<Long>();
        for (CaseManagementNote note : cmnList) {
            noteIdList.add(note.getId());
        }
        if (noteIdList.size() > 0) {
            Collections.sort(noteIdList);
            firstNoteId = noteIdList.get(0);
            lastNoteId = noteIdList.get(noteIdList.size() - 1);
            if (firstNoteId != lastNoteId) {
                CaseManagementNote firstNote = getNote(firstNoteId.toString());
                if (firstNote.isDocumentNote()) {
                    Long tableId = EDocUtil.getTableIdFromNoteId(firstNote.getId());
                    CaseManagementNoteLink cmnl = new CaseManagementNoteLink();
                    cmnl.setNoteId(lastNoteId);
                    cmnl.setTableName(CaseManagementNoteLink.DOCUMENT);
                    cmnl.setTableId(tableId);
                    saveNoteLink(cmnl);
                } else if (firstNote.isRxAnnotation()) {

                    CaseManagementNoteLink latestLink = getLatestLinkByNote(firstNote.getId());

                    CaseManagementNoteLink cmnl = new CaseManagementNoteLink();
                    cmnl.setNoteId(lastNoteId);
                    cmnl.setTableName(CaseManagementNoteLink.DRUGS);
                    cmnl.setTableId(latestLink.getTableId());
                    saveNoteLink(cmnl);
                    // EDocUtil.addCaseMgmtNoteLink(cmnl);
                }
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CaseManagementNote saveCaseManagementNote(LoggedInInfo loggedInInfo, CaseManagementNote note,
                                                     List<CaseManagementIssue> issuelist, CaseManagementCPP cpp, String ongoing, boolean verify, Locale locale,
                                                     Date now, String userName, String user, String remoteAddr,
                                                     String lastSavedNoteString) throws Exception {
        // Preserve the historical contract for REST and other integrations whose
        // originating program is the note's program.
        return persistEditorRevision(loggedInInfo, note, issuelist, cpp,
                new RevisionContext(verify, locale, now, userName, user, remoteAddr, lastSavedNoteString),
                new DraftOrigin(note.getProgram_no(), false, null, null));
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CaseManagementNote saveCaseManagementNote(LoggedInInfo loggedInInfo, CaseManagementNote note,
                                                     List<CaseManagementIssue> issuelist, CaseManagementCPP cpp, String ongoing, boolean verify, Locale locale,
                                                     Date now, String userName, String user, String remoteAddr,
                                                     String lastSavedNoteString, String draftProgram) throws Exception {
        return persistEditorRevision(loggedInInfo, note, issuelist, cpp,
                new RevisionContext(verify, locale, now, userName, user, remoteAddr, lastSavedNoteString),
                new DraftOrigin(draftProgram, true, null, null));
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CaseManagementNote saveCaseManagementNote(LoggedInInfo loggedInInfo, CaseManagementNote note,
                                                     List<CaseManagementIssue> issuelist, CaseManagementCPP cpp, String ongoing, boolean verify, Locale locale,
                                                     Date now, String userName, String user, String remoteAddr,
                                                     String lastSavedNoteString, String draftProgram, CaseManagementIssue removedIssue) throws Exception {
        if (removedIssue == null) throw new SecurityException("Issue deletion does not belong to the note patient");
        return persistEditorRevision(loggedInInfo, note, issuelist, cpp,
                new RevisionContext(verify, locale, now, userName, user, remoteAddr, lastSavedNoteString),
                new DraftOrigin(draftProgram, true, removedIssue, null));
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CaseManagementNote saveCaseManagementNote(LoggedInInfo loggedInInfo, CaseManagementNote note,
            List<CaseManagementIssue> issuelist, CaseManagementCPP cpp, String ongoing, boolean verify, Locale locale,
            Date now, String userName, String user, String remoteAddr, String lastSavedNoteString,
            String draftProgram, CaseManagementIssue removedIssue, Integer openedDraftId) throws Exception {
        return persistEditorRevision(loggedInInfo, note, issuelist, cpp,
                new RevisionContext(verify, locale, now, userName, user, remoteAddr, lastSavedNoteString),
                new DraftOrigin(draftProgram, true, removedIssue, openedDraftId));
    }

    private record RevisionContext(boolean verify, Locale locale, Date now, String userName, String user,
            String remoteAddr, String lastSavedNoteString) {}

    private record DraftOrigin(String program, boolean explicitChartOrigin, CaseManagementIssue removedIssue,
            Integer openedDraftId) {}

    // Each public entry point supplies the transaction, including rollback for checked exceptions.
    private CaseManagementNote persistEditorRevision(LoggedInInfo loggedInInfo, CaseManagementNote submitted,
            List<CaseManagementIssue> issuelist, CaseManagementCPP cpp, RevisionContext context, DraftOrigin origin) {
        CaseManagementIssue removedIssue = origin.removedIssue();
        if (removedIssue != null && (removedIssue.getId() == null || removedIssue.getId() <= 0
                || !Objects.equals(submitted.getDemographic_no(), String.valueOf(removedIssue.getDemographic_no())))) {
            throw new SecurityException("Issue deletion does not belong to the note patient");
        }

        // A failed transaction leaves the editor's submitted object available for retry.
        // Do not retain a failed attempt's added signature or revision counter on it.
        CaseManagementNote note = submitted.copyForRevision();
        note.setId(submitted.getId());
        boolean usePrograms = CarlosProperties.getInstance().isProgramsEnabled();
        ProgramManager activeProgramManager = usePrograms ? programManager : null;
        CaseManagementNote retained = previousRevision(note);
        List<Integer> capturedDrafts = captureDraftsForSave(submitted, origin.program(), origin.openedDraftId());

        Appointment appointment = lockAppointment(note, oscarAppointmentDao);

        Long oldNoteId = note.getId();
        if (removedIssue != null) {
            CaseManagementIssue storedIssue = lockIssuesInOrder(removedIssue, issuelist);
            removeUnusedIssue(note, removedIssue, storedIssue);
        }

        boolean newNote = note.getCreate_date() == null;
        if (newNote) note.setCreate_date(context.now());
        String roleName = applyWriterRole(note, retained, origin, usePrograms, activeProgramManager);
        note.setReporter_program_team(retained == null ? "0" : retained.getReporter_program_team());

        /* save all issue changes for demographic after appointment ownership is checked */
        saveAndUpdateCaseIssues(issuelist);
        String appointmentStatus = appendSignature(note, roleName, context, appointment);
        if (note.isSigned()) saveDiagnoses(loggedInInfo, note);

        // Derive the published count from the locked database row. A legacy
        // UUID-null source reports zero until its first revision initializes the chain.
        note.setRevision(revisionAfter(retained));

        /* save note including add signature */
        note = saveNoteRevision(cpp, note, note.getProviderNo(), context.userName(),
                context.lastSavedNoteString(), roleName).note();

        // A rejected revision must leave even the managed appointment unchanged. Archive
        // the old values only after the note succeeds, before changing status or audit data.
        if (appointment != null) {
            appointmentArchiveDao.archiveAppointment(appointment);
            if (appointmentStatus != null) appointment.setStatus(appointmentStatus);
            appointment.setLastUpdateUser(note.getProviderNo());
            oscarAppointmentDao.merge(appointment);
        }

        // A shared note keeps its original program. Draft cleanup belongs to the chart
        // that submitted the revision and must commit in the same transaction.
        removeDrafts(capturedDrafts);

        if (oldNoteId != null) copyCms4Link(oldNoteId, note);

        String logAction = newNote ? LogConst.ADD : LogConst.UPDATE;
        // The row describes the saved revision (NoteAuditData). The note text stays in the chart.
        LogAction.addLog(context.user(), logAction, LogConst.CON_CME_NOTE, Integer.toString(note.getId().intValue()),
                context.remoteAddr(), note.getDemographic_no(),
                io.github.carlos_emr.carlos.casemgmt.common.NoteAuditData.describe(note));
        return note;
    }

    private static Appointment lockAppointment(CaseManagementNote note, OscarAppointmentDao appointmentDao) {
        // Keep the version being archived stable through the note and appointment commit.
        // A failed lookup must roll back the revision.
        Appointment appointment = note.getAppointmentNo() > 0
                ? appointmentDao.findForUpdate(note.getAppointmentNo()) : null;
        if (appointment != null
                && !Objects.equals(note.getDemographic_no(), String.valueOf(appointment.getDemographicNo()))) {
            throw new SecurityException("Appointment does not belong to this note's patient");
        }
        return appointment;
    }

    /**
     * Locks the union of the issue being removed and all existing issues in the list in ascending
     * ID order so concurrent editors acquire row locks in one canonical order.
     */
    private CaseManagementIssue lockIssuesInOrder(CaseManagementIssue removedIssue,
            List<CaseManagementIssue> issuelist) {
        List<Long> ids = new ArrayList<>();
        if (removedIssue.getId() != null && removedIssue.getId() > 0) ids.add(removedIssue.getId());
        if (issuelist != null) {
            for (CaseManagementIssue issue : issuelist) {
                if (issue != null && issue.getId() != null && issue.getId() > 0) ids.add(issue.getId());
            }
        }
        CaseManagementIssue storedRemoved = null;
        for (Long id : ids.stream().distinct().sorted().toList()) {
            CaseManagementIssue locked = caseManagementIssueDAO.findForUpdate(id);
            if (id.equals(removedIssue.getId())) {
                if (locked == null) throw new PatientIssuesChangedException();
                storedRemoved = locked;
            }
        }
        return storedRemoved;
    }

    private void removeUnusedIssue(CaseManagementNote note, CaseManagementIssue removedIssue,
            CaseManagementIssue storedIssue) {
        // Whoever replaces the diagnosis writes the same row, and so waits for this transaction or is waited for.
        // All later failures roll the deletion back.
        if (storedIssue == null
                || !Objects.equals(note.getDemographic_no(), String.valueOf(storedIssue.getDemographic_no()))
                || removedIssue.getIssue_id() != storedIssue.getIssue_id()) {
            throw new PatientIssuesChangedException();
        }
        // The native editor offers Delete only for unused issues. Recheck the
        // stored links: a stale form must never delete historical note associations.
        if (!storedIssue.getNotes().isEmpty()) throw new PatientIssuesChangedException();
        deleteIssueById(storedIssue);
    }

    private String applyWriterRole(CaseManagementNote note, CaseManagementNote retained, DraftOrigin origin,
            boolean usePrograms, ProgramManager programManager) {
        String draftProgram = origin.program();
        String role;
        String roleName;
        if (!usePrograms) {
            note.setProgram_no(retained == null ? "0" : retained.getProgram_no());
            role = retained == null ? "0" : retained.getReporter_caisi_role();
            roleName = "";
        } else if (origin.explicitChartOrigin() && isPositiveProgram(draftProgram)) {
            // Preserve the writer's existing role in the stored note's program.
            // A shared-note editor may instead belong only to the originating chart.
            Secrole writerRole = writerRoleForChart(programManager, note.getProviderNo(), note.getProgram_no(), draftProgram);
            role = writerRole.getId().toString();
            roleName = writerRole.getRoleName();
        } else {
            // Legacy integrations and the global program retain their historical policy.
            try {
                role = String.valueOf(
                        (programManager.getProgramProvider(note.getProviderNo(), note.getProgram_no())).getRole().getId());
            } catch (Exception e) {
                role = "0";
            }
            roleName = getRoleName(note.getProviderNo(), note.getProgram_no());
        }
        note.setReporter_caisi_role(role);
        return roleName;
    }

    private String appendSignature(CaseManagementNote note, String roleName, RevisionContext context,
            Appointment appointment) {
        boolean verify = context.verify();
        if (!verify && !note.isSigned()) return null;

        String action = verify ? "verification" : "signing";
        try {
            if (note.getProviderNo() == null) {
                logger.warn("Provider number is null for {}", action);
                return null;
            }
            String message = getSignature(note.getProviderNo(), context.userName(), roleName, context.locale(),
                    verify ? SIGNATURE_VERIFY : SIGNATURE_SIGNED);
            note.setNote(note.getNote() + "\n" + message);
            if (appointment != null) {
                return updateApptStatus(appointment.getStatus(), verify ? "verify" : "sign");
            }
        } catch (ProviderNotFoundException e) {
            logger.error("Error while getting signature for {}: {}", action, e.getMessage());
        }
        return null;
    }

    private void saveDiagnoses(LoggedInInfo loggedInInfo, CaseManagementNote note) {
        for (CaseManagementIssue issue : note.getIssues()) {
            if (!issue.isCertain()) continue;
            DxAssociation association = dxDao.findAssociation(issue.getIssue().getType(), issue.getIssue().getCode());
            if (association != null) {
                saveRegistryDiagnosis(loggedInInfo, note.getDemographic_no(), association.getDxCode(),
                        association.getDxCodeType(), true);
            }
        }
    }

    private void copyCms4Link(Long oldNoteId, CaseManagementNote note) {
        for (CaseManagementNoteLink link : getLinkByTableIdDesc(CaseManagementNoteLink.CASEMGMTNOTE, oldNoteId)) {
            CaseManagementNote linkedNote = getNote(link.getNoteId().toString());
            if (linkedNote != null && linkedNote.getNote().startsWith("imported.cms4.2011.06")) {
                saveNoteLink(new CaseManagementNoteLink(CaseManagementNoteLink.CASEMGMTNOTE,
                        note.getId(), link.getNoteId()));
                return;
            }
        }
    }

    private static boolean isPositiveProgram(String program) {
        if (program == null) return false;
        try {
            return Long.parseLong(program) > 0;
        } catch (NumberFormatException invalidProgram) {
            return false;
        }
    }

    private static String revisionAfter(CaseManagementNote previous) {
        if (previous == null) return "1";
        int baseline;
        try { baseline = Math.max(1, Integer.parseInt(previous.getRevision())); }
        catch (NumberFormatException legacyCounter) { baseline = 1; }
        return Integer.toString(Math.addExact(baseline, 1));
    }

    private static Secrole writerRoleInProgram(ProgramManager programs, String provider, String program) {
        if (!isPositiveProgram(program)) return null;
        ProgramProvider membership = programs.getProgramProvider(provider, program);
        Secrole role = membership == null ? null : membership.getRole();
        return role != null && role.getId() != null && role.getId() > 0
                && StringUtils.isNotBlank(role.getRoleName()) ? role : null;
    }

    private static Secrole writerRoleForChart(ProgramManager programs, String provider, String storedProgram, String originatingProgram) {
        Secrole role = writerRoleInProgram(programs, provider, storedProgram);
        if (role == null && !Objects.equals(storedProgram, originatingProgram)) {
            role = writerRoleInProgram(programs, provider, originatingProgram);
        }
        if (role == null) throw new SecurityException("No writer role for the chart program");
        return role;
    }

    @Override
    public void setCPPMedicalHistory(CaseManagementCPP cpp, String providerNo, List accessRight) {

        if (greaterEqualLevel(3, providerNo)) {
            String mHis = cpp.getMedicalHistory();
            if (mHis != null) {
                mHis = mHis.replaceAll("\r\n", "\n");
                mHis = mHis.replaceAll("\r", "\n");
            }
            List<CaseManagementIssue> allIssues = getIssues(Integer.parseInt(cpp.getDemographic_no()));

            Iterator<CaseManagementIssue> itr = allIssues.iterator();
            while (itr.hasNext()) {
                CaseManagementIssue cis = itr.next();
                String issustring = cis.getIssue().getDescription();
                if (cis.isMajor() && cis.isResolved()) {
                    if (mHis != null && mHis.indexOf(issustring) < 0)
                        mHis = mHis + issustring + ";\n";
                } else {

                    if (mHis != null && mHis.indexOf(issustring) >= 0)
                        mHis = mHis.replaceAll(issustring + ";\n", "");
                }
            }
            if (mHis != null) {
                mHis = mHis.replaceAll("\r\n", "\n");
                mHis = mHis.replaceAll("\r", "\n");
            }
            cpp.setMedicalHistory(mHis);
        }
    }

    @Override
    public String listNotes(String code, String providerNo, String demoNo) {
        // filter the notes by the checked issues
        List<Issue> issues = getIssueInfoByCode(providerNo, code);

        String[] issueIds = new String[issues.size()];
        int idx = 0;
        for (Issue issue : issues) {
            issueIds[idx] = String.valueOf(issue.getId());
        }

        // need to apply issue filter
        List<CaseManagementNote> notes = getNotes(demoNo, issueIds);
        StringBuffer noteStr = new StringBuffer();
        for (CaseManagementNote n : notes) {
            if (!n.isLocked() && !n.isArchived())
                noteStr.append(n.getNote() + "\n");
        }

        return noteStr.toString();
    }

    /**
     * Helper method to safely extract role name from role ID string with proper error handling and logging.
     *
     * @param roleIdStr The role ID as a string
     * @return The lowercase role name, or empty string if role ID is invalid or role not found
     */
    private String safeGetRoleName(String roleIdStr) {
        if (roleIdStr == null || roleIdStr.trim().isEmpty()) {
            logger.debug("Note has null or empty role");
            return "";
        }
        try {
            Long roleId = Long.valueOf(roleIdStr);
            logger.debug("Looking up role ID: " + roleId);
            Secrole secrole = roleCache.getRole(roleId);
            if (secrole != null && StringUtils.isNotBlank(secrole.getName())) {
                String name = secrole.getName().toLowerCase();
                logger.debug("Found role: " + name + " for ID: " + roleId);
                return name;
            }
        } catch (NumberFormatException e) {
            logger.warn("Invalid role format: '" + roleIdStr + "' - not a valid Long");
        }
        return "";
    }

    @Override
    public List<CaseManagementIssueListDTO> getIssueDTOs(LoggedInInfo loggedInInfo, String demographicNo) {
        requireDemographicRead(loggedInInfo, demographicNo);
        List<CaseManagementIssueListDTO> results = caseManagementIssueDAO.findIssueDTOsByDemographicNo(demographicNo);
        LogAction.addLogSynchronous(loggedInInfo, "CaseManagementManager.getIssueDTOs",
                "demographicNo=" + demographicNo);
        return results;
    }

    @Override
    public List<CaseManagementNoteListDTO> getNoteDTOs(LoggedInInfo loggedInInfo, String demographicNo) {
        requireDemographicRead(loggedInInfo, demographicNo);
        List<CaseManagementNoteListDTO> results = caseManagementNoteDAO.findNoteDTOsByDemographicNo(demographicNo);
        LogAction.addLogSynchronous(loggedInInfo, "CaseManagementManager.getNoteDTOs",
                "demographicNo=" + demographicNo);
        return results;
    }

}
