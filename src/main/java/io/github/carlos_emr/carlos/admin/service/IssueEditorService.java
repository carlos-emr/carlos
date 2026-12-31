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

package io.github.carlos_emr.carlos.admin.service;

import java.util.Date;
import java.util.List;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.services.IssueAdminManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Changes the issues that a clinic has made itself. The issues of a coding system stay as they were delivered. */
@Service
public class IssueEditorService {

    private static final int LONGEST_CODE = 20;
    private static final int LONGEST_DESCRIPTION = 255;
    private static final int LONGEST_ROLE = 100;

    private final IssueAdminManager issues;
    private final SecRoleDao roles;

    public IssueEditorService(IssueAdminManager issues, SecRoleDao roles) {
        this.issues = issues;
        this.roles = roles;
    }

    /** An issue is not stored because of what the user entered. */
    public static class IssueRefusedException extends RuntimeException {
        private final String textKey;

        IssueRefusedException(String textKey) {
            super(textKey);
            this.textKey = textKey;
        }

        /** The sentence for the user, as a key of the {@code oscarResources} files. */
        public String textKey() {
            return textKey;
        }
    }

    /** The issue is gone or belongs to a coding system, so that no input could change it. */
    public static final class IssueNotEditableException extends IssueRefusedException {
        IssueNotEditableException(String textKey) {
            super(textKey);
        }
    }

    public List<Issue> all() {
        return issues.getIssueAdmins();
    }

    public List<String> roleNames() {
        return roles.findAllNames();
    }

    /** @throws IssueNotEditableException if there is no such issue or the clinic did not make it */
    public Issue editable(long id) {
        Issue issue = issues.getIssueAdmin(String.valueOf(id));
        if (issue == null) {
            throw new IssueNotEditableException("issueAdmin.missing");
        }
        if (StringUtils.isNotBlank(issue.getType()) && !Issue.CUSTOM_ISSUE.equals(issue.getType())) {
            throw new IssueNotEditableException("issueAdmin.msgNotEditable");
        }
        return issue;
    }

    /**
     * Stores an issue and writes it into the log. Two administrators at the same moment wait for each other, so that a code
     * stays unique; the lock comes before anything is read.
     *
     * @param id the issue to change, or null for a new one
     * @throws IssueRefusedException if a value is missing, too long, unknown or already in use
     */
    @Transactional
    public void save(LoggedInInfo user, Long id, String code, String description, String role) {
        roles.lockRoleAdministration();
        Issue issue = id == null ? new Issue() : editable(id);
        String newCode = StringUtils.trimToEmpty(code);
        String newDescription = StringUtils.trimToEmpty(description);
        String newRole = StringUtils.trimToEmpty(role);
        requireAcceptable(newCode, newDescription, newRole);
        requireUnused(newCode, id);

        issue.setType(Issue.CUSTOM_ISSUE);                      // an old issue of the clinic can have none
        issue.setCode(newCode);
        issue.setDescription(newDescription);
        issue.setRole(newRole);
        issue.setUpdate_date(new Date());
        issues.saveIssueAdmin(issue);
        LogAction.addLogSynchronous(user, id == null ? "IssueAdmin.create" : "IssueAdmin.update",
                "issueId=" + issue.getId());
    }

    private void requireAcceptable(String code, String description, String role) {
        require(!code.isEmpty() && !description.isEmpty(), "issueAdmin.msgCodeAndDescriptionRequired");
        require(code.length() <= LONGEST_CODE, "issueAdmin.msgCodeTooLong");
        require(description.length() <= LONGEST_DESCRIPTION, "issueAdmin.msgDescriptionTooLong");
        require(!role.isEmpty(), "issueAdmin.msgRoleRequired");
        require(role.length() <= LONGEST_ROLE, "issueAdmin.msgRoleTooLong");
        List<String> known = roleNames();
        require(known.isEmpty() || known.contains(role), "issueAdmin.msgRoleUnknown");
    }

    /** The database compares codes without letter case, and so does this check. */
    // FindSecBugs IMPROPER_UNICODE: comparison of the code of an issue; not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "comparison of the code of an issue; not a security or authorization decision")
    private void requireUnused(String code, Long id) {
        for (Issue other : issues.findCandidatesByCode(code)) {
            require(!code.equalsIgnoreCase(other.getCode()) || Objects.equals(other.getId(), id), "issueAdmin.code.exist");
        }
    }

    private static void require(boolean accepted, String textKey) {
        if (!accepted) {
            throw new IssueRefusedException(textKey);
        }
    }
}
