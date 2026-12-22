/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.availability;

import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager.PrivilegeSnapshot;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Who may see or change the forms of a chart. The host rules always apply. A package or the site inventory can only add
 * restrictions. The answers have no effect on the session; an action that opens a chart by request still calls
 * {@code SecurityInfoManager.hasPrivilege}, which also locks a session that tries a blocked patient.
 */
@Service
public class FormAccess {
    private final SecurityInfoManager security;
    private final Function<String, List<PrivilegeRow>> rows;

    @Autowired
    public FormAccess(SecurityInfoManager security) {
        this(security, OscarRoleObjectPrivilege::getPrivilegeRows);
    }

    /** {@code rows} reads the privilege rows of one security object. */
    public FormAccess(SecurityInfoManager security, Function<String, List<PrivilegeRow>> rows) {
        this.security = security;
        this.rows = rows;
    }

    /** Rights of one user on one chart. Use it for one request only: privileges are read once. */
    public Chart chart(LoggedInInfo user, int demographicNo) {
        return new Chart(user, demographicNo);
    }

    public final class Chart {
        private final LoggedInInfo user;
        private final int demographicNo;
        private final String patient;
        private final PrivilegeSnapshot granted;
        private final Map<String, Boolean> excluded = new HashMap<>();
        private List<String> roles;
        private Boolean readable;

        private Chart(LoggedInInfo user, int demographicNo) {
            this.user = user;
            this.demographicNo = demographicNo;
            this.patient = Integer.toString(demographicNo);
            this.granted = user == null || demographicNo <= 0 ? null : security.readOnlySnapshot(user, List.of("_form", "_form$" + patient,
                    "_demographic", "_demographic$" + patient, "_eChart$" + patient));
        }

        /** Forms of this chart may be listed and opened. */
        public boolean readable() {
            if (readable == null) {
                readable = granted != null && granted.isAllowedAccessToPatientRecord(demographicNo)
                        && has("_demographic", SecurityInfoManager.READ) && has("_form", SecurityInfoManager.READ);
            }
            return readable;
        }

        /** New revisions may be saved in this chart. */
        public boolean writable() {
            return readable() && has("_form", SecurityInfoManager.WRITE);
        }

        /** The form as such may be mentioned: every rule except the one about the author of a record. */
        public boolean mayList(Registration.Access access) {
            return readable() && (access == null || access.require().stream()
                    .allMatch(needed -> !needed.read() || has(needed.object(), SecurityInfoManager.READ))
                    && noneExcluded(access.denyWhenExcluded()));
        }

        public boolean mayList(HistorySource.Access access) {
            return readable() && (access == null || access.require().stream().allMatch(object -> has(object, SecurityInfoManager.READ))
                    && noneExcluded(access.denyWhenExcluded()));
        }

        public boolean mayRead(Registration.Access access, String author) {
            return mayList(access) && (access == null || !access.authorOnly() || isAuthor(author));
        }

        public boolean mayRead(HistorySource.Access access, String author) {
            return mayList(access) && (access == null || !access.authorOnly() || isAuthor(author));
        }

        /** {@code author} is null for a new record. */
        public boolean mayWrite(Registration.Access access, String author) {
            return writable() && (author == null ? mayList(access) : mayRead(access, author)) && (access == null || access.require().stream()
                    .allMatch(needed -> !needed.write() || has(needed.object(), SecurityInfoManager.WRITE)));
        }

        private boolean has(String object, String right) {
            return granted.hasPrivilege(object, right, patient);
        }

        /**
         * An explicit {@code o} row denies. {@code hasPrivilege} cannot answer this: it says no both for "not granted"
         * and for "excluded", and somebody without any row must not be refused here.
         */
        private boolean noneExcluded(Collection<String> objects) {
            if (roles == null) roles = OscarRoleObjectPrivilege.resolveActiveRoleNames(security, user);
            return objects.stream().noneMatch(object -> excluded.computeIfAbsent(object, _ -> excluded(object) || excluded(object + "$" + patient)));
        }

        private boolean excluded(String object) {
            List<PrivilegeRow> found = rows.apply(object);
            return OscarRoleObjectPrivilege.hasEveryoneNoRights(found) || OscarRoleObjectPrivilege.evaluateRows(found, object,
                    user.getLoggedInProviderNo(), roles, object.indexOf('$') >= 0, SecurityInfoManager.NORIGHTS);
        }

        /** Older columns are numeric and lost leading zeros. A record without an author belongs to nobody. */
        private boolean isAuthor(String author) {
            String own = user.getLoggedInProviderNo();
            return author != null && own != null && !author.isBlank() && withoutZeros(author).equals(withoutZeros(own));
        }

        private static String withoutZeros(String provider) {
            return provider.trim().replaceFirst("^0+(?=[0-9]+$)", "");
        }
    }
}
