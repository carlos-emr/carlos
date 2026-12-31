/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.casemgmt.model;

import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonFormat;

import io.github.carlos_emr.carlos.model.BaseObject;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramAccess;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.dao.RoleProgramAccessDAO;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.model.security.Secrole;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@jakarta.persistence.Entity
@jakarta.persistence.Table(name = "casemgmt_issue")
@jakarta.persistence.Access(jakarta.persistence.AccessType.PROPERTY)
// An update names only the changed columns: a new status must not write back a diagnosis that another transaction has just replaced.
@org.hibernate.annotations.DynamicUpdate
public class CaseManagementIssue extends BaseObject {

    private transient ProgramProviderDAO programProviderDao;
    private transient ProgramAccessDAO programAccessDao;
    private transient RoleProgramAccessDAO roleProgramAccessDAO;

    protected Long id;
    protected Integer demographic_no;
    protected long issue_id;
    protected boolean acute;
    // protected boolean medical_diagnosis;
    protected boolean certain;
    protected boolean major;
    // protected boolean active;
    protected boolean resolved;
    protected String type;
    @JsonFormat(shape = JsonFormat.Shape.NUMBER)
    protected Date update_date = new Date();
    protected Set notes = new HashSet();
    protected Issue issue;
    protected Integer program_id = null;

    protected int hashCode = Integer.MIN_VALUE;

    private Status knownStatus;

    /** What a clinician can say about an issue besides its diagnosis. */
    protected record Status(boolean acute, boolean certain, boolean major, boolean resolved) implements java.io.Serializable { }

    public String toString() {
        return "CaseManagementIssue: id=" + id;
    }

    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (null == obj) return false;
        if (!(obj instanceof CaseManagementIssue)) return false;
        else {
            CaseManagementIssue mObj = (CaseManagementIssue) obj;
            if (null == this.getId() || null == mObj.getId()) return false;
            else return (this.getId().equals(mObj.getId()));
        }
    }

    public int hashCode() {
        if (Integer.MIN_VALUE == this.hashCode) {
            if (null == this.getId()) return super.hashCode();
            else {
                String hashStr = this.getClass().getName() + ":" + this.getId().hashCode();
                this.hashCode = hashStr.hashCode();
            }
        }
        return this.hashCode;
    }

    public CaseManagementIssue() {
        update_date = new Date();
    }

    @jakarta.persistence.Transient
    private ProgramProviderDAO getProgramProviderDao() {
        if (programProviderDao == null) {
            programProviderDao = (ProgramProviderDAO) SpringUtils.getBean(ProgramProviderDAO.class);
        }
        return programProviderDao;
    }

    @jakarta.persistence.Transient
    private ProgramAccessDAO getProgramAccessDao() {
        if (programAccessDao == null) {
            programAccessDao = (ProgramAccessDAO) SpringUtils.getBean(ProgramAccessDAO.class);
        }
        return programAccessDao;
    }

    @jakarta.persistence.Transient
    private RoleProgramAccessDAO getRoleProgramAccessDAO() {
        if (roleProgramAccessDAO == null) {
            roleProgramAccessDAO = (RoleProgramAccessDAO) SpringUtils.getBean(RoleProgramAccessDAO.class);
        }
        return roleProgramAccessDAO;
    }

    /*
     * Copy constructor performs copy
     */
    public CaseManagementIssue(CaseManagementIssue cMgmtIssue) {

        this.setId(0L); // so hibernate will think it a non persisted obj
        this.setDemographic_no(cMgmtIssue.getDemographic_no());
        this.setIssue_id(cMgmtIssue.getIssue_id());
        this.setAcute(cMgmtIssue.isAcute());
        this.setCertain(cMgmtIssue.isCertain());
        this.setMajor(cMgmtIssue.isMajor());
        this.setResolved(cMgmtIssue.isResolved());
        this.setType(cMgmtIssue.getType());
        this.setUpdate_date(cMgmtIssue.getUpdate_date());
        this.setNotes(cMgmtIssue.getNotes());
        this.setIssue(cMgmtIssue.getIssue());
        this.knownStatus = cMgmtIssue.knownStatus();
    }

    /** Takes the present status as the stored one. What is set after this is a change of whoever holds this object. */
    @jakarta.persistence.PostLoad
    @jakarta.persistence.PostPersist
    @jakarta.persistence.PostUpdate
    public void statusIsStored() {
        knownStatus = new Status(acute, certain, major, resolved);
    }

    // A method, so that a copy of a lazy proxy gets it too.
    protected Status knownStatus() {
        return knownStatus;
    }

    /**
     * Brings an editor's copy of an issue up to date with its row. The diagnosis and the type are always those of the row. Of
     * the status, what the editor has changed stays, unless the row stands for another diagnosis by now: the change was not
     * meant for that one.
     *
     * @param stored the row, with its diagnosis loaded
     */
    public void takeOver(CaseManagementIssue stored) {
        Status before = issue_id == stored.getIssue_id() ? knownStatus : new Status(acute, certain, major, resolved);
        if (issue_id != stored.getIssue_id()) {
            issue_id = stored.getIssue_id();
            issue = stored.getIssue();
        }
        type = stored.getType();
        if (before != null) {
            if (acute == before.acute()) acute = stored.isAcute();
            if (certain == before.certain()) certain = stored.isCertain();
            if (major == before.major()) major = stored.isMajor();
            if (resolved == before.resolved()) resolved = stored.isResolved();
        }
        knownStatus = new Status(stored.isAcute(), stored.isCertain(), stored.isMajor(), stored.isResolved());
    }
    @jakarta.persistence.Column(name = "acute")

    public boolean isAcute() {
        return acute;
    }

    public void setAcute(boolean acute) {
        this.acute = acute;
    }
    @jakarta.persistence.Column(name = "certain")

    public boolean isCertain() {
        return certain;
    }

    public void setCertain(boolean certain) {
        this.certain = certain;
    }
    @jakarta.persistence.Column(name = "demographic_no")

    public Integer getDemographic_no() {
        return demographic_no;
    }

    public void setDemographic_no(Integer demographic_no) {
        this.demographic_no = demographic_no;
    }
    @jakarta.persistence.Id

    @jakarta.persistence.GeneratedValue(strategy = jakarta.persistence.GenerationType.IDENTITY)

    @jakarta.persistence.Column(name = "id")

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    /**
     * deprecated too inefficient and too many dependencies use IssueDao
     */
    @jakarta.persistence.ManyToOne(fetch = jakarta.persistence.FetchType.LAZY)
    @jakarta.persistence.JoinColumn(name = "issue_id", insertable = false, updatable = false)
    public Issue getIssue() {
        return issue;
    }

    /**
     * deprecated too inefficient and too many dependencies use IssueDao
     */
    public void setIssue(Issue issue) {
        this.issue = issue;
    }
    @jakarta.persistence.Column(name = "issue_id")

    public long getIssue_id() {
        return issue_id;
    }

    public void setIssue_id(long issue_id) {
        this.issue_id = issue_id;
    }
    @jakarta.persistence.Column(name = "major")

    public boolean isMajor() {
        return major;
    }

    public void setMajor(boolean major) {
        this.major = major;
    }

    /*
     *    @jakarta.persistence.Transient
    public boolean isMedical_diagnosis() { return medical_diagnosis; } public void setMedical_diagnosis(boolean medical_diagnosis) { this.medical_diagnosis = medical_diagnosis; }
     */

    /**
     * deprecated too inefficient and too many dependencies use CaseManagementIssueNotesDao
     */
    @jakarta.persistence.ManyToMany(fetch = jakarta.persistence.FetchType.LAZY, targetEntity = CaseManagementNote.class, mappedBy = "issues")
    public Set getNotes() {
        return notes;
    }

    /**
     * deprecated too inefficient and too many dependencies use CaseManagementIssueNotesDao
     */
    public void setNotes(Set notes) {
        this.notes = notes;
    }
    @jakarta.persistence.Column(name = "resolved")

    public boolean isResolved() {
        return resolved;
    }

    public void setResolved(boolean resolved) {
        this.resolved = resolved;
    }
    @jakarta.persistence.Column(name = "type")

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }
    @jakarta.persistence.Column(name = "update_date")
    @jakarta.persistence.Temporal(jakarta.persistence.TemporalType.TIMESTAMP)

    public Date getUpdate_date() {
        return update_date;
    }

    public void setUpdate_date(Date update_date) {
        this.update_date = update_date;
    }

    /**
     * Stamps {@code update_date} when this row is about to be updated.
     *
     * <p>Hibernate calls this only for an entity whose flush-time dirty check, against the state
     * it loaded from the database, found a changed column. So the date moves when one of the
     * issue's own values changes, and not when a note save merely lists the issue or links a note
     * to it (the link rows belong to the note). {@code CaseManagementIssueDAOImpl} stamps new rows
     * and keeps a caller's copy of the date from counting as a change.</p>
     */
    @jakarta.persistence.PreUpdate
    protected void stampChange() {
        this.update_date = new Date();
    }

    @jakarta.persistence.Column(name = "program_id")

    public Integer getProgram_id() {
        return program_id;
    }

    public void setProgram_id(Integer program_id) {
        this.program_id = program_id;
    }

    public boolean isWriteAccess(String providerNo, int programId) {
        Boolean result = calculateWriteAccess(providerNo, programId);
        return (result);
    }

    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    private boolean calculateWriteAccess(String providerNo, int programId) {
        List<ProgramProvider> ppList = getProgramProviderDao().getProgramProviderByProviderProgramId(providerNo, Long.valueOf(programId));
        if (ppList == null || ppList.isEmpty()) {
            return (false);
        }

        ProgramProvider pp = ppList.get(0);
        Secrole role = pp.getRole();

        List<ProgramAccess> programAccessList = getProgramAccessDao().getAccessListByProgramId(Long.valueOf(programId));
        Map<String, ProgramAccess> programAccessMap = convertProgramAccessListToMap(programAccessList);

        String issueRole = getIssue().getRole().toLowerCase();
        ProgramAccess pa = null;

        String accessName = "write " + issueRole + " issues";
        pa = programAccessMap.get(accessName);
        if (pa != null) {
            if (pa.isAllRoles() || isRoleIncludedInAccess(pa, role)) {
                return (true);
            }
        } else {
            if (issueRole.equalsIgnoreCase(role.getRoleName())) {
                return (true);
            }
        }

        //global default role access
        if (getRoleProgramAccessDAO().hasAccess(accessName, role.getId())) {
            return (true);
        }
        return (false);
    }

    private static boolean isRoleIncludedInAccess(ProgramAccess pa, Secrole role) {
        boolean result = false;

        for (Secrole accessRole : pa.getRoles()) {
            if (role.getId().longValue() == accessRole.getId().longValue()) {
                return true;
            }
        }

        return result;
    }

    private static Map<String, ProgramAccess> convertProgramAccessListToMap(List<ProgramAccess> programAccessList) {
        Map<String, ProgramAccess> map = new HashMap<String, ProgramAccess>();

        for (Iterator<ProgramAccess> iter = programAccessList.iterator(); iter.hasNext(); ) {
            ProgramAccess pa = iter.next();
            map.put(pa.getAccessType().getName().toLowerCase(), pa);
        }
        return map;
    }
}
