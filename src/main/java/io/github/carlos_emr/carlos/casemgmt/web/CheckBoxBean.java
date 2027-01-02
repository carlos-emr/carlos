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

package io.github.carlos_emr.carlos.casemgmt.web;

import java.io.Serializable;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementViewAction.IssueDisplay;

public class CheckBoxBean implements Serializable {
    private String checked = "off";
    private CaseManagementIssue issue = new CaseManagementIssue();
    private IssueDisplay issueDisplay = new IssueDisplay();
    private boolean isUsed = false;
    private Flags renderedFlags;

    // Both the display and the session issue can change in place while editing.
    private record Flags(boolean acute, boolean certain, boolean major, boolean resolved) implements Serializable {
        Flags(CaseManagementIssue value) {
            this(value.isAcute(), value.isCertain(), value.isMajor(), value.isResolved());
        }
    }


    public CaseManagementIssue getIssue() {
        return issue;
    }

    public void setIssue(CaseManagementIssue issue) {
        this.issue = issue;
        renderedFlags = issue == null ? null : new Flags(issue);
    }

    /** Apply only edits made since this checkbox was populated, leaving concurrent edits intact. */
    void applyFlagEdits(CaseManagementIssue target, boolean compact) {
        if (renderedFlags == null || !issueDisplay.isWriteAccess()) return;
        boolean acute = compact || issueDisplay.acute == null ? issue.isAcute() : "acute".equals(issueDisplay.acute);
        boolean certain = compact || issueDisplay.certain == null ? issue.isCertain() : "certain".equals(issueDisplay.certain);
        boolean major = compact || issueDisplay.major == null ? issue.isMajor() : "major".equals(issueDisplay.major);
        boolean resolved = compact || issueDisplay.resolved == null ? issue.isResolved() : "resolved".equals(issueDisplay.resolved);
        if (acute != renderedFlags.acute()) target.setAcute(acute);
        if (certain != renderedFlags.certain()) target.setCertain(certain);
        if (major != renderedFlags.major()) target.setMajor(major);
        if (resolved != renderedFlags.resolved()) target.setResolved(resolved);
    }

    /** Rebase the next save on the committed issue, including its current catalogue entry. */
    void publishSavedIssue(CaseManagementIssue saved) {
        setIssue(saved);
        issueDisplay.setAcute(saved.isAcute() ? "acute" : "chronic");
        issueDisplay.setCertain(saved.isCertain() ? "certain" : "uncertain");
        issueDisplay.setMajor(saved.isMajor() ? "major" : "not major");
        issueDisplay.setResolved(saved.isResolved() ? "resolved" : "unresolved");
        if (saved.getIssue() != null) {
            issueDisplay.setCode(saved.getIssue().getCode());
            issueDisplay.setDescription(saved.getIssue().getDescription());
            issueDisplay.setRole(saved.getIssue().getRole());
            issueDisplay.setPriority(saved.getIssue().getPriority());
            issueDisplay.setSortOrderId(saved.getIssue().getSortOrderId());
        }
    }

    public boolean isUsed() {
        return isUsed;
    }

    public void setUsed(boolean used) {
        this.isUsed = used;
    }

    public String getChecked() {
        return checked;
    }

    public void setChecked(String checked) {
        this.checked = checked;
    }

    public IssueDisplay getIssueDisplay() {
        return issueDisplay;
    }

    public void setIssueDisplay(IssueDisplay issueDisplay) {
        this.issueDisplay = issueDisplay;
    }

    /* this is for debugging in CaseManagementEntry2Action - noteSave(), please keep it for future development
    @Override
    public String toString() {
        return "CheckBoxBean{" +
                "checked='" + checked + '\'' +
                ", isUsed=" + isUsed +
                ", issueId=" + (issue != null ? issue.getId() : "null") +
                ", issueDisplay=" + (issueDisplay != null ? issueDisplay.toString() : "null") +
                '}';
    }*/
}
