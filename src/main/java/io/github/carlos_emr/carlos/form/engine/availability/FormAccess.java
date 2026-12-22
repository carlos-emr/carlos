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
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Who may see or change the forms of a chart. The host rules always apply. A package or the site inventory can only add
 * restrictions.
 */
@Service
public class FormAccess {
    private static final HistorySource.Access OPEN = new HistorySource.Access(List.of(), Set.of(), false);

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

    /** Rights of one user on one chart. Use it for one request only: it remembers what it has looked up. */
    public Chart chart(LoggedInInfo user, int demographicNo) {
        return new Chart(user, demographicNo);
    }

    public final class Chart {
        private final LoggedInInfo user;
        private final String patient;
        private final Map<String, Boolean> known = new HashMap<>();
        private List<String> roles;
        private Boolean unlocked;

        private Chart(LoggedInInfo user, int demographicNo) {
            this.user = user;
            this.patient = Integer.toString(demographicNo);
        }

        /** Forms of this chart may be listed and opened. */
        public boolean readable() {
            return user != null && patientVisible() && has("_form", SecurityInfoManager.READ);
        }

        /** New revisions may be saved in this chart. */
        public boolean writable() {
            return readable() && has("_form", SecurityInfoManager.WRITE);
        }

        /** The form as such may be mentioned: everything except the rule about its author. */
        public boolean mayList(Registration.Access access) {
            return access == null || access.require().stream()
                    .allMatch(needed -> !needed.read() && needed.write() || has(needed.object(), SecurityInfoManager.READ))
                    && noneExcluded(access.denyWhenExcluded());
        }

        public boolean mayList(HistorySource.Access access) {
            HistorySource.Access rule = access == null ? OPEN : access;
            return rule.require().stream().allMatch(object -> has(object, SecurityInfoManager.READ)) && noneExcluded(rule.denyWhenExcluded());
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

        private boolean patientVisible() {
            if (unlocked == null) unlocked = security.isAllowedAccessToPatientRecord(user, Integer.valueOf(patient));
            return unlocked && has("_demographic", SecurityInfoManager.READ);
        }

        private boolean has(String object, String right) {
            Boolean answer = known.get(right + object);
            if (answer == null) known.put(right + object, answer = security.hasPrivilege(user, object, right, patient));
            return answer;
        }

        /**
         * An explicit {@code o} row denies. {@code hasPrivilege} cannot answer this: it says no both for "not granted"
         * and for "excluded", and somebody without any row must not be refused here.
         */
        private boolean noneExcluded(Collection<String> objects) {
            for (String object : objects) {
                if (known.computeIfAbsent("o" + object, _ -> excluded(object) || excluded(object + "$" + patient))) return false;
            }
            return true;
        }

        private boolean excluded(String object) {
            if (roles == null) roles = OscarRoleObjectPrivilege.resolveActiveRoleNames(security, user);
            List<PrivilegeRow> found = rows.apply(object);
            return OscarRoleObjectPrivilege.hasEveryoneNoRights(found) || OscarRoleObjectPrivilege.evaluateRows(found, object,
                    user.getLoggedInProviderNo(), roles, object.indexOf('$') >= 0, SecurityInfoManager.NORIGHTS);
        }

        /** Older columns are numeric and lost leading zeros. A record without an author belongs to nobody. */
        private boolean isAuthor(String author) {
            String own = user.getLoggedInProviderNo();
            return author != null && own != null && !author.isBlank() && number(author).equals(number(own));
        }

        private static String number(String provider) {
            String text = provider.trim();
            return text.matches("0+[0-9]+") ? text.replaceFirst("^0+(?=[0-9])", "") : text;
        }
    }
}
