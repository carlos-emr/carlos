/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.Assignment;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.Author;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.State;
import java.util.List;

/**
 * Writes the audit record of a change to the organisations of a clinician. The record names the clinician, the
 * administrator, the organisation, and the assignment before and after (OntarioMD SSO06.03).
 *
 * @since 2026-12-31
 */
public class OneIdUaoAuditService {

    /** Length of {@code oneid_security_audit.detail_summary}, in characters. */
    private static final int MAX_AUDIT_DETAIL_LENGTH = 512;

    private final OneIdSecurityAuditService audit;
    private final SecurityDao logins;

    public OneIdUaoAuditService(OneIdSecurityAuditService audit, SecurityDao logins) {
        this.audit = audit;
        this.logins = logins;
    }

    /**
     * Writes the record in the transaction of the change.
     *
     * @param before {@code null} for a new assignment
     * @return the reference of the record
     */
    String record(String change, Assignment assignment, State before, State after, Author author) {
        return audit.recordInTransaction(author.deploymentId(), "ONEID_UAO_UPDATED", "SUCCESS", change,
                onlyLoginOf(assignment.providerNo()), author.securityNo(), null, author.clientIp(), null,
                describeChange(assignment, before, after));
    }

    /**
     * The account the audit files the change under. An assignment belongs to a provider, who may
     * have several logins or none: the record then names the provider only.
     */
    private Integer onlyLoginOf(String providerNo) {
        List<Security> found = logins.findByProviderNo(providerNo);
        return found.size() == 1 ? found.get(0).getSecurityNo() : null;
    }

    /** What the audit says of a change; long names are shortened so that both states stay readable. */
    private static String describeChange(Assignment assignment, State before, State after) {
        String start = "provider=" + assignment.providerNo() + ";org=" + assignment.uaoUpi() + ";before=";
        int names = MAX_AUDIT_DETAIL_LENGTH
                - (start + describe(before, 0) + ";after=" + describe(after, 0)).length();
        int nameLength = before == null ? names : names / 2;
        return start + describe(before, nameLength) + ";after=" + describe(after, nameLength);
    }

    private static String describe(State state, int nameLength) {
        return state == null ? "(none)" : "(active=" + state.active() + ",default=" + state.defaultAuthority()
                + ",name=\"" + shorten(state.friendlyName(), nameLength) + "\")";
    }

    private static String shorten(String name, int maxLength) {
        // A quotation mark in the name must not look like the end of it.
        String text = name == null ? "" : name.replace('"', '\'');
        if (text.length() <= maxLength) {
            return text;
        }
        int end = Math.max(0, maxLength - 3);
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return end == 0 ? "" : text.substring(0, end) + "...";
    }
}
