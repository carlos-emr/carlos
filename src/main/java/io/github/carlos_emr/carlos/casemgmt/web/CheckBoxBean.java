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
    private Flags renderedFlags = new Flags(issue);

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

    /** Stage pending edits without treating them as the flags originally rendered. */
    CheckBoxBean copyForRevision(CaseManagementIssue staged) {
        CheckBoxBean copy = new CheckBoxBean();
        copy.issue = staged;
        copy.renderedFlags = renderedFlags;
        copy.issueDisplay = issueDisplay;
        copy.checked = checked;
        copy.isUsed = isUsed;
        return copy;
    }

    /** Apply only edits made since this checkbox was populated, leaving concurrent edits intact. */
    void applyFlagEdits(CaseManagementIssue target, jakarta.servlet.http.HttpServletRequest request, int index) {
        if (renderedFlags == null) return;
        // Compact saves carry the session edits. The full editor can also post legacy
        // dropdowns. Accept only a single recognized value for a verified row index.
        String prefix = "issueCheckList[" + index + "].issueDisplay.";
        boolean acute = flag(request, prefix + "acute", issueDisplay.acute, "acute", "chronic", issue.isAcute());
        boolean certain = flag(request, prefix + "certain", issueDisplay.certain, "certain", "uncertain", issue.isCertain());
        boolean major = flag(request, prefix + "major", issueDisplay.major, "major", "not major", issue.isMajor());
        boolean resolved = flag(request, prefix + "resolved", issueDisplay.resolved, "resolved", "unresolved", issue.isResolved());
        if (acute != renderedFlags.acute()) target.setAcute(acute);
        if (certain != renderedFlags.certain()) target.setCertain(certain);
        if (major != renderedFlags.major()) target.setMajor(major);
        if (resolved != renderedFlags.resolved()) target.setResolved(resolved);
    }

    private boolean flag(jakarta.servlet.http.HttpServletRequest request, String field, String display,
                                String positive, String negative, boolean staged) {
        if (request == null) return staged;
        String[] posted = request.getParameterValues(field);
        // A disabled or staged display can contain defaults. Only explicit edits count there.
        if (posted == null && (!issueDisplay.isWriteAccess() || issue.getId() == null || issue.getId() <= 0)) return staged;
        String value = posted == null ? display : posted.length == 1 ? posted[0] : null;
        if (positive.equals(value)) return true;
        if (negative.equals(value)) return false;
        return staged;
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
