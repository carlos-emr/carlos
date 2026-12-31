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

import io.github.carlos_emr.carlos.casemgmt.dao.*;
import io.github.carlos_emr.carlos.casemgmt.dto.CaseManagementIssueListDTO;
import io.github.carlos_emr.carlos.casemgmt.dto.CaseManagementNoteListDTO;
import io.github.carlos_emr.carlos.casemgmt.dto.CaseManagementNoteSaveResult;
import io.github.carlos_emr.carlos.casemgmt.model.*;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.AccessType;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramAccess;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.common.EChartNoteEntry;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.util.LabelValueBean;

import java.util.*;

public interface CaseManagementManager {

    public enum IssueType {
        OMEDS, SOCHISTORY, MEDHISTORY, CONCERNS, REMINDERS, FAMHISTORY, RISKFACTORS
    }

    public final int SIGNATURE_SIGNED = 1;
    public final int SIGNATURE_VERIFY = 2;

    public void setAppointmentArchiveDao(AppointmentArchiveDao appointmentArchiveDao);

    public void setDxDao(DxDao dxDao);

    public CaseManagementIssue getIssueByIssueCode(String demo, String issue_code);

    public CaseManagementIssue getIssueById(String demo, String issue_id);

    public void setProgramManager(ProgramManager programManager);

    public void getEditors(CaseManagementNote note);

    public void getEditors(Collection<CaseManagementNote> notes);

    public List<Provider> getAllEditors(String demographicNo);

    public UserProperty getUserProperty(String provider_no, String name);

    public EncounterWindow getEctWin(String provider);

    public SecRole getSecRoleByRoleName(String roleName);

    public void saveNoteExt(CaseManagementNoteExt cExt);

    public void updateNoteExt(CaseManagementNoteExt cExt);

    public void saveNoteLink(CaseManagementNoteLink cLink);

    public String saveNote(CaseManagementCPP cpp, CaseManagementNote note, String cproviderNo, String userName,
                           String lastStr, String roleName);

    public List getNotes(String demographic_no, UserProperty prop);

    public List<CaseManagementNote> getCPP(String demoNo, long issueId, UserProperty prop);

    public List<CaseManagementNote> getNotes(String demographic_no, String[] issues, UserProperty prop);

    public List<CaseManagementNote> getNotes(LoggedInInfo loggedInInfo, String demographic_no, String[] issues,
                                             UserProperty prop);

    public List<CaseManagementNote> getNotes(String demographic_no);

    public List<CaseManagementNote> getNotes(String demographic_no, Integer maxNotes);

    public List<CaseManagementNote> getNotes(String demographic_no, String[] issues);

    public List<CaseManagementNote> getNotes(LoggedInInfo loggedInInfo, String demographic_no, String[] issues);

    public List<CaseManagementNote> getNotes(String demographic_no, String[] issues, Integer maxNotes);

    public List<CaseManagementNote> getNotesWithLimit(String demographic_no, Integer offset, Integer numToReturn);

    /**
     * Finds latest note versions observed at or after startDate and strictly before endDate.
     *
     * @param demographic_no patient identifier
     * @param startDate inclusive observation timestamp
     * @param endDate exclusive observation timestamp
     * @return matching note versions
     */
    public List<CaseManagementNote> getNotesInDateRange(String demographic_no, Date startDate, Date endDate);

    public List<CaseManagementNote> getActiveNotes(String demographic_no, String[] issues);

    public List<CaseManagementNote> getActiveNotes(LoggedInInfo loggedInInfo, String demographic_no, String[] issues);

    public List<CaseManagementIssue> getIssues(int demographic_no);

    public Issue getIssueIByCmnIssueId(int cmnIssueId);

    public List<CaseManagementIssue> getIssuesByNote(int noteId);

    public List<CaseManagementIssue> getIssues(int demographic_no, Boolean resolved);

    boolean canWriteIssue(LoggedInInfo actor, CaseManagementIssue issue, Integer programId);

    /** For rendering one issue list only. Mutations must call canWriteIssue with the current issue. */
    Set<Long> writableIssueIdsForDisplay(LoggedInInfo actor, Integer programId, List<CaseManagementIssue> issues);

    public List<CaseManagementIssue> getIssues(String demographic_no, List accessRight);

    public boolean inAccessRight(String right, String issueAccessType, List accessRight);

    public Issue getIssue(String issue_id);

    public Issue getIssueByCode(IssueType issueCode);

    public Issue getIssueByCode(String issueCode);

    public CaseManagementNote getNote(String note_id);

    public String getNoteContentForDisplay(String noteContent);

    public List<CaseManagementNote> getNotesByUUID(String uuid);

    public CaseManagementNote getMostRecentNote(String uuid);

    public CaseManagementNoteExt getNoteExt(Long id);

    public List<CaseManagementNoteExt> getExtByNote(Long noteId);

    public List getExtByKeyVal(String keyVal);

    public List getExtByValue(String keyVal, String value);

    public List getExtBeforeDate(String keyVal, Date dateValue);

    public List getExtAfterDate(String keyVal, Date dateValue);

    public CaseManagementNoteLink getNoteLink(Long id);

    public List getLinkByNote(Long noteId);

    public CaseManagementNoteLink getLatestLinkByNote(Long noteId);

    public List getLinkByTableId(Integer tableName, Long tableId);

    public List<CaseManagementNoteLink> getLinkByTableId(Integer tableName, Long tableId, String otherId);

    public List<CaseManagementNoteLink> getLinkByTableIdDesc(Integer tableName, Long tableId);

    public List<CaseManagementNoteLink> getLinkByTableIdDesc(Integer tableName, Long tableId, String otherId);

    public CaseManagementNoteLink getLatestLinkByTableId(Integer tableName, Long tableId, String otherId);

    public CaseManagementNoteLink getLatestLinkByTableId(Integer tableName, Long tableId);

    public CaseManagementCPP getCPP(String demographic_no);

    public List<Allergy> getAllergies(String demographic_no);

    public List<Drug> getPrescriptions(String demographic_no, boolean all);

    public List<Drug> getCurrentPrescriptions(int demographic_no);

    public List<Drug> getPrescriptions(LoggedInInfo loggedInInfo, int demographicId, boolean all);

    public List<LabelValueBean> getMsgBeans(Integer demographicNo);

    public void deleteIssueById(CaseManagementIssue issue);

    public void saveAndUpdateCaseIssues(List issuelist);

    public void saveCaseIssue(CaseManagementIssue issue);

    /**
     * Adds issues of the catalogue to those of a patient, all or none. An issue that the patient has already, because another
     * clinician has just added it, is not stored a second time.
     *
     * @param added new issues of the patient, not stored yet
     * @return the stored issues, in the same order
     * @throws PatientIssuesChangedException if the catalogue has lost one of them. Nothing is stored then.
     */
    List<CaseManagementIssue> addCaseIssues(Integer demographicNo, List<CaseManagementIssue> added);

    /**
     * Puts another diagnosis of the catalogue in the place of the one that an issue of a patient stands for.
     *
     * @param shown       the issue with the diagnosis that the user has seen and wants to replace
     * @param renameInCpp also write the type of the new diagnosis, and its name in the ongoing concerns of the patient
     * @return the issue as it is stored now
     * @throws PatientIssuesChangedException if the issue is gone or stands for another diagnosis by now, or if the patient has
     *                                       the new diagnosis already. Nothing is changed then.
     */
    CaseManagementIssue changeDiagnosis(CaseManagementIssue shown, Long newIssueId, boolean renameInCpp);

    /**
     * Stores what a user has changed of the status of an issue: acute, certain, major, resolved.
     *
     * @param issue the issue with the diagnosis that the user has seen, and the new status. It has the stored status afterwards.
     * @throws PatientIssuesChangedException if the issue is gone or stands for another diagnosis by now. Nothing is changed then.
     */
    void saveIssueStatus(CaseManagementIssue issue);

    /**
     * Deletes an issue of a patient that no note is linked to.
     *
     * @param shown the issue with the diagnosis that the user has seen
     * @throws PatientIssuesChangedException if the issue is gone, stands for another diagnosis or belongs to a note by now.
     *                                       Nothing is changed then.
     */
    void deleteUnusedIssue(CaseManagementIssue shown);

    public Issue getIssueInfo(Long l);

    public List getAllIssueInfo();

    public void saveCPP(CaseManagementCPP cpp, String providerNo);

    public List<Issue> getIssueInfoByCode(String providerNo, String[] codes);

    public List<Issue> getIssueInfoByCode(String providerNo, String code);

    public Issue getIssueInfoByCode(String code);

    public Issue getIssueInfoByTypeAndCode(String type, String code);

    public void saveIssue(Issue issue);

    public List<Issue> getIssueInfoBySearch(String providerNo, String search, List accessRight);

    public void removeIssueFromCPP(String demoNo, CaseManagementIssue issue);

    public void changeIssueInCPP(String demoNo, String origIssueDesc, String newIssueDesc);

    public List<CaseManagementIssue> getFilteredNotes(String providerNo, String demographic_no);

    public boolean haveIssue(Long issid, Long noteId, String demoNo);

    public boolean haveIssue(Long issid, String demoNo);

    public boolean greaterEqualLevel(int level, String providerNo);

    public List<AccessType> getAccessRight(String providerNo, String demoNo, String programId);

    public boolean roleInAccess(Long roleId, ProgramAccess pa);

    public void addrt(List<AccessType> rt, AccessType at);

    public boolean hasAccessRight(String accessName, String accessType, String providerNo, String demoNo, String pId);

    public String getRoleName(String providerNo, String program_id);

    public String getDemoName(String demoNo);

    public String getDemoGender(String demoNo);

    public String getDemoAge(String demoNo);

    public String getDemoPhn(String demoNo);

    public String getDemoDOB(String demoNo);

    /**
     * Returns the patient's most responsible provider number ({@code demographic.provider_no}).
     *
     * @param demoNo the patient's demographic number
     * @return the provider number, or an empty string when the patient or the MRP is absent
     */
    public String getDemoProviderNo(String demoNo);

    public List<CaseManagementNote> search(CaseManagementSearchBean searchBean);

    public void tmpSave(String providerNo, String demographicNo, String programId, String noteId, String note);

    /**
     * Atomically replaces the draft for one provider, patient and program. A failed replacement
     * rolls back deletion of the previous draft. Text the provider typed for an older version of
     * another note ({@link #getNewerRevision}) is kept.
     *
     * @param providerNo String identifying the provider who owns the draft
     * @param demographicNo String containing the patient identifier
     * @param programId String containing the program identifier
     * @param noteId String containing the note identifier, or null/empty for a new note
     * @param note String containing the draft text
     */
    void replaceTmpSave(String providerNo, String demographicNo, String programId, String noteId, String note);

    /**
     * Replaces a web editor's draft while holding its validated note lease.
     *
     * @return the replaced draft's ID, or null if the observed lease was lost
     */
    Integer replaceTmpSaveWithOwnedLock(CasemgmtNoteLock observed, String programId, String noteId, String note);

    /** Replace the draft this editor opened. Zero means a new editor without a draft. */
    Integer replaceTmpSaveWithOwnedLock(CasemgmtNoteLock observed, String programId, String noteId, String note,
            Integer openedDraftId);

    /**
     * Runs a web editor's full save only while the editor still holds the note lock it was
     * authorized under, inside the save's own transaction.
     *
     * <p>The editor's lock is checked before a save is called, but in a transaction of its own.
     * An idle lock is handed to whoever asks for the note next
     * ({@code CasemgmtNoteLockDao.claimIdle}), so a save that stalls for longer than the lease
     * between that check and its commit could otherwise be stored after the note has gone to
     * another editor. Here the lock row is read for update first: a takeover that came first
     * refuses the save, and one that comes later waits until the save has committed. The lock is
     * then pointed at the revision the save stored, in the same transaction, without writing any
     * other column of it.</p>
     *
     * @param observed the lock as it was found for this editor: its id, patient, note, provider
     *        and session
     * @param save the save to run; it joins this transaction
     * @param savedNoteId reads the stored revision's id from what {@code save} returned
     * @param <T> what the save returns
     * @return what {@code save} returned
     * @throws NoteLockLostException when the lock no longer belongs to that provider and session;
     *         the save is not run
     * @throws Exception whatever {@code save} throws; the transaction is rolled back
     * @since 2026-12-08
     */
    <T> T saveWithOwnedNoteLock(CasemgmtNoteLock observed, java.util.concurrent.Callable<T> save,
                                java.util.function.Function<T, Long> savedNoteId) throws Exception;

    /**
     * Removes the provider's drafts for one patient and program, for New Note and for clients that
     * name no draft. Text typed for an older version of a note ({@link #getNewerRevision}) is kept;
     * only {@link #discardTmpSave} removes it.
     */
    public void deleteTmpSave(String providerNo, String demographicNo, String programId);

    void discardTmpSave(String providerNo, String demographicNo, String programId, int draftId);

    public CaseManagementTmpSave getTmpSave(String providerNo, String demographicNo, String programId);

    /**
     * The provider's latest draft of one note, also when {@link #getTmpSave} restores a draft of
     * another note because that one was stored later. Every chart window stores drafts of its own.
     *
     * @param noteId the newest version of the note
     * @return a draft of that version, or else one of an earlier version ({@link #getNewerRevision});
     *         null when there is none
     * @since 2026-12-25
     */
    CaseManagementTmpSave getTmpSaveOfNote(String providerNo, String demographicNo, String programId, long noteId);

    /**
     * The newest revision of the note a draft was typed for, when the note was revised after the
     * draft's own version. A draft on such an older version can no longer be saved there: every
     * save is refused with {@link StaleNoteRevisionException}.
     *
     * @param draft an unsaved chart draft
     * @return the newest revision, or null when the draft's note is current, was a new note, no
     *         longer exists or does not belong to the draft's patient
     * @since 2026-12-24
     */
    CaseManagementNote getNewerRevision(CaseManagementTmpSave draft);

    public CaseManagementTmpSave restoreTmpSave(String providerNo, String demographicNo, String programId);

    public CaseManagementTmpSave restoreTmpSave(String providerNo, String demographicNo, String programId, Date date);

    public List getHistory(String note_id);

    public List<CaseManagementNote> getIssueHistory(String issueIds, String demoNo);

    public List<CaseManagementNote> filterNotes(LoggedInInfo loggedInInfo, String providerNo,
                                                Collection<CaseManagementNote> notes, String programId);

    /** @deprecated Use the actor-aware overload for chart timelines and clinical note visibility. */
    @Deprecated(since = "2026.08")
    List<EChartNoteEntry> filterNotes1(String providerNo, Collection<EChartNoteEntry> notes, String programId);

    /** Applies role and facility visibility before a clinical timeline is counted or paginated. */
    List<EChartNoteEntry> filterNotes1(LoggedInInfo actor, Collection<EChartNoteEntry> notes, String programId);

    public boolean isRoleIncludedInAccess(ProgramAccess pa, Secrole role);

    public Map<String, ProgramAccess> convertProgramAccessListToMap(List<ProgramAccess> paList);

    public Integer searchIssuesCount(String providerNo, String programId, String search);

    public List<Issue> searchIssues(String providerNo, String programId, String search);

    public List<Issue> searchIssues(String providerNo, String programId, String search, int startIndex,
                                    int numToReturn);

    public List<CaseManagementIssue> filterIssues(LoggedInInfo loggedInInfo, String providerNo,
                                                  List<CaseManagementIssue> issues, String programId);

    public void updateNote(CaseManagementNote note);

    /** Saves a chart edit as a new row, retaining the previous revision and its metadata. */
    CaseManagementNoteSaveResult saveNoteRevision(CaseManagementCPP cpp, CaseManagementNote note,
            String providerNo, String userName, String lastStr, String roleName);

    /**
     * Saves a CPP revision, projection, issues, extensions and sibling positions atomically.
     * The returned note owns persisted issue identities; submitted carriers remain retryable.
     *
     * @since 2026-10-15
     */
    CaseManagementNoteSaveResult saveCppNoteRevision(CaseManagementNote note, String userName, String lastStr,
            Map<Long, Integer> notePositions, List<CaseManagementNoteExt> submittedExtensions);

    /** Saves an edit whose history text has already been prepared by the caller. */
    CaseManagementNote saveNoteRevisionSimple(CaseManagementNote note);

    /** The compact editor publishes its issue selection only after the complete save commits. */
    record CompactSaveResult(CaseManagementNote note, List<CaseManagementIssue> issues) { }

    /**
     * Saves the compact editor's revision, issue changes and originating draft deletion atomically.
     * Submitted carriers remain unchanged so the same editor can retry a failed transaction.
     *
     * @param login authenticated context whose provider must match the submitted writer
     * @param note submitted note with its selected issue instances
     * @param issues ordered form issues, including the selected instances from {@code note}
     * @param originatingProgram chart program owning the draft; null leaves drafts unchanged
     * @return persisted revision and issues in their submitted order, published after commit. An issue stands for the diagnosis
     *         of its row, also if another clinician has replaced that meanwhile; null for one that is not selected and has been
     *         deleted meanwhile. A selected one that has been deleted is a conflict, and nothing is saved
     * @throws StaleNoteRevisionException when the selected source is no longer current
     * @throws SecurityException when the writer, issue patient or chart role is invalid
     * @since 2026-10-24
     */
    CompactSaveResult saveCompactNoteRevision(LoggedInInfo login, CaseManagementNote note,
            List<CaseManagementIssue> issues, String originatingProgram);

    /** Save the compact editor's revision with its exact draft selection. Zero leaves other drafts intact. */
    CompactSaveResult saveCompactNoteRevision(LoggedInInfo login, CaseManagementNote note,
            List<CaseManagementIssue> issues, String originatingProgram, Integer openedDraftId);

    public void saveNoteSimple(CaseManagementNote note);

    /** Save the new note revision and its Tickler link in the same transaction. */
    void saveTicklerNote(CaseManagementNote note, long ticklerId);

    /** Saves the new note about an email that was sent, and its link to the email, in one transaction. */
    void saveEmailNote(CaseManagementNote note, long emailLogId);

    public Long saveNoteSimpleReturnID(CaseManagementNote note);

    public boolean isClientInProgramDomain(String providerNo, String demographicNo);

    public List<ProgramProvider> getProgramProviders(String providerNo);

    public List<Admission> getAdmission(Integer demographicNo);

    public boolean isClientInProgramDomain(List<ProgramProvider> providerPrograms, List<Admission> allAdmissions);

    public void setHashAuditDao(HashAuditDao dao);

    public void setCaseManagementNoteDAO(CaseManagementNoteDAO dao);

    public void setCaseManagementNoteExtDAO(CaseManagementNoteExtDAO dao);

    public void setCaseManagementNoteLinkDAO(CaseManagementNoteLinkDAO dao);

    public void setCaseManagementIssueDAO(CaseManagementIssueDAO dao);

    public void setProgramAccessDAO(ProgramAccessDAO programAccessDAO);

    public void setIssueDAO(IssueDAO dao);

    public void setCaseManagementCPPDAO(CaseManagementCPPDAO dao);

    public void setProgramProviderDao(ProgramProviderDAO programProviderDao);

    public void setRolesManager(RolesManager mgr);

    public void setProviderExtDao(ProviderExtDao providerExtDao);

    public void setRoleProgramAccessDAO(RoleProgramAccessDAO roleProgramAccessDAO);

    public void setDemographicDao(DemographicDao demographicDao);

    public void setCaseManagementTmpSaveDao(CaseManagementTmpSaveDao dao);

    public void setAdmissionManager(AdmissionManager mgr);

    public void setUserPropertyDAO(UserPropertyDAO dao);

    public void setDxresearchDAO(DxresearchDAO dao);

    public void setSecRoleDao(SecRoleDao secRoleDao);

    public void saveToDx(LoggedInInfo loggedInInfo, String demographicNo, String code, String codingSystem,
                         boolean association);

    public void saveToDx(LoggedInInfo loggedInInfo, String demographicNo, String code);

    public List<Dxresearch> getDxByDemographicNo(String demographicNo);

    public String getTemplateSignature(String template, ResourceBundle rc, Map<String, String> map);

    public String getSignature(String cproviderNo, String userName, String roleName, Locale locale, int type);

    public void seteChartDao(EChartDao eChartDao);

    public void setEncounterWindowDao(EncounterWindowDao encounterWindowDao);

    public CaseManagementNote getLastSaved(String programId, String demono, String providerNo);

    public CaseManagementNote makeNewNote(String providerNo, String demographicNo, String encType, String appointmentNo,
                                          Locale locale);

    public void addNewNoteLink(Long noteId);

    public CaseManagementNote saveCaseManagementNote(LoggedInInfo loggedInInfo, CaseManagementNote note,
                                                     List<CaseManagementIssue> issuelist, CaseManagementCPP cpp, String ongoing, boolean verify, Locale locale,
                                                     Date now, String userName, String user, String remoteAddr,
                                                     String lastSavedNoteString) throws Exception;

    /**
     * Saves a revision and clears only the draft belonging to the originating chart program.
     * The note retains its own program when an authorized chart edits a shared note.
     * For a positive chart origin, a writer without a role in the stored program uses
     * their origin program's role for the revision and signature; missing both refuses the save.
     * A null draft program leaves drafts intact. The original overload retains its
     * note-program cleanup for integrations that do not supply a separate chart context.
     *
     * @param loggedInInfo LoggedInInfo the authenticated session context
     * @param note CaseManagementNote the note revision to save
     * @param issuelist List&lt;CaseManagementIssue&gt; issues associated with the revision
     * @param cpp CaseManagementCPP the patient's CPP entry
     * @param ongoing String the ongoing-concerns text
     * @param verify boolean whether to verify the revision
     * @param locale Locale used to format the saved note
     * @param now Date the save timestamp
     * @param userName String the saving user's display name
     * @param user String the saving provider identifier
     * @param remoteAddr String the client address used for auditing
     * @param lastSavedNoteString String the previously saved note text
     * @param draftProgram String the originating chart program; null preserves drafts
     * @return CaseManagementNote the saved revision
     * @throws Exception if any part of the transactional note, issue or CPP save fails
     */
    public CaseManagementNote saveCaseManagementNote(LoggedInInfo loggedInInfo, CaseManagementNote note,
                                                     List<CaseManagementIssue> issuelist, CaseManagementCPP cpp, String ongoing, boolean verify, Locale locale,
                                                     Date now, String userName, String user, String remoteAddr,
                                                     String lastSavedNoteString, String draftProgram) throws Exception;

    /**
     * Removes an unused chart issue and its CPP entry in the same transaction as the required note revision.
     *
     * @param loggedInInfo LoggedInInfo the authenticated session context
     * @param note CaseManagementNote the required note revision to save
     * @param issuelist List&lt;CaseManagementIssue&gt; issues associated with the revision
     * @param cpp CaseManagementCPP the patient's CPP entry
     * @param ongoing String the ongoing-concerns text
     * @param verify boolean whether to verify the revision
     * @param locale Locale used to format the saved note
     * @param now Date the save timestamp
     * @param userName String the saving user's display name
     * @param user String the saving provider identifier
     * @param remoteAddr String the client address used for auditing
     * @param lastSavedNoteString String the previously saved note text
     * @param draftProgram String the originating chart program; null preserves drafts
     * @param removedIssue CaseManagementIssue the required persisted, unused issue belonging to the note patient
     * @return CaseManagementNote the saved revision
     * @throws Exception if the issue is invalid or any part of the transactional note, issue or CPP update fails
     */
    public CaseManagementNote saveCaseManagementNote(LoggedInInfo loggedInInfo, CaseManagementNote note,
                                                     List<CaseManagementIssue> issuelist, CaseManagementCPP cpp, String ongoing, boolean verify, Locale locale,
                                                     Date now, String userName, String user, String remoteAddr,
                                                     String lastSavedNoteString, String draftProgram, CaseManagementIssue removedIssue) throws Exception;

    /** Save the full editor's revision and optional issue removal with the draft it opened, or zero for none. */
    CaseManagementNote saveCaseManagementNote(LoggedInInfo loggedInInfo, CaseManagementNote note,
            List<CaseManagementIssue> issuelist, CaseManagementCPP cpp, String ongoing, boolean verify, Locale locale,
            Date now, String userName, String user, String remoteAddr, String lastSavedNoteString,
            String draftProgram, CaseManagementIssue removedIssue, Integer openedDraftId) throws Exception;

    public void setCPPMedicalHistory(CaseManagementCPP cpp, String providerNo, List accessRight);

    public String listNotes(String code, String providerNo, String demoNo);

    /**
     * Returns lightweight case management issue DTOs for a demographic.
     * Enforces {@code _demographic} read privilege scoped to the patient
     * and writes a synchronous audit log entry. The underlying DAO guards
     * against non-numeric input — see
     * {@link CaseManagementIssueDAO#findIssueDTOsByDemographicNo(String)}.
     *
     * @param loggedInInfo LoggedInInfo the logged-in user context
     * @param demographicNo String the patient demographic number
     * @return List&lt;CaseManagementIssueListDTO&gt; ordered by update_date descending
     * @throws SecurityException if the caller lacks {@code _demographic} read privilege
     * @since 2026-04-12
     */
    List<CaseManagementIssueListDTO> getIssueDTOs(LoggedInInfo loggedInInfo, String demographicNo);

    /**
     * Returns lightweight case management note DTOs for a demographic.
     * Enforces {@code _demographic} read privilege scoped to the patient
     * and writes a synchronous audit log entry.
     *
     * @param loggedInInfo LoggedInInfo the logged-in user context
     * @param demographicNo String the patient demographic number
     * @return List&lt;CaseManagementNoteListDTO&gt; ordered by observation_date descending
     * @throws SecurityException if the caller lacks {@code _demographic} read privilege
     * @since 2026-04-12
     */
    List<CaseManagementNoteListDTO> getNoteDTOs(LoggedInInfo loggedInInfo, String demographicNo);

}
