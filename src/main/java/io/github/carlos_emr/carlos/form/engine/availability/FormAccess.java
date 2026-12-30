/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager.PrivilegeSnapshot;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Who may see or change the forms of a chart. The host rules always apply. Every form has one right that opens it,
 * usually {@code _form}; a package or the site inventory can only add restrictions. The answers have no effect on the
 * session; an action that opens a chart by request still calls {@code SecurityInfoManager.hasPrivilege}, which also locks
 * a session that tries a blocked patient.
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

    /**
     * Whether a list of forms can have anything for this user, before the list itself asks for the right of each form.
     *
     * @param patient null for the right as such. With a patient only {@code _form} locks a session that tries a blocked one:
     *                nobody asked for the other forms by opening a list.
     */
    public static boolean mayOpenSome(SecurityInfoManager security, LoggedInInfo user, String patient) {
        return security.hasPrivilege(user, Registration.FORM, SecurityInfoManager.READ, patient)
                || Registration.RIGHTS.stream().anyMatch(right -> security.hasPrivilegeReadOnly(user, right, SecurityInfoManager.READ, patient));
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
        private String providerGroup;
        private Boolean known;

        private Chart(LoggedInInfo user, int demographicNo) {
            this.user = user;
            this.demographicNo = demographicNo;
            this.patient = Integer.toString(demographicNo);
            var objects = new ArrayList<>(List.of("_demographic", "_demographic$" + patient, "_eChart$" + patient));
            Registration.RIGHTS.forEach(right -> objects.addAll(List.of(right, right + "$" + patient)));
            this.granted = user == null || demographicNo <= 0 ? null : security.readOnlySnapshot(user, objects);
        }

        /** Forms of this chart that {@code right} opens may be listed and opened, see {@link FormPlan#right()}. */
        public boolean readable(String right) {
            if (known == null) known = granted != null && granted.isAllowedAccessToPatientRecord(demographicNo) && has("_demographic", SecurityInfoManager.READ);
            return known && has(right, SecurityInfoManager.READ);
        }

        /** New revisions of forms that {@code right} opens may be saved in this chart. */
        public boolean writable(String right) {
            return readable(right) && has(right, SecurityInfoManager.WRITE);
        }

        /** The form as such may be mentioned: every rule except the one about the author of a record. */
        public boolean mayList(FormPlan plan) {
            Registration.Access access = plan.registration().access();
            return readable(plan.right()) && (access == null || access.require().stream()
                    .allMatch(needed -> !needed.read() || has(needed.object(), SecurityInfoManager.READ))
                    && noneExcluded(access.denyWhenExcluded()));
        }

        /** @param right that of the form that shows the records, {@link Registration#FORM} when no form is installed for them */
        public boolean mayList(HistorySource.Access site, String right) {
            return readable(right) && (site == null || site.require().stream().allMatch(object -> has(object, SecurityInfoManager.READ))
                    && noneExcluded(site.denyWhenExcluded()));
        }

        public boolean mayRead(FormPlan plan, String author) {
            Registration.Access access = plan.registration().access();
            return mayList(plan) && (access == null || !access.authorOnly() || isAuthor(author));
        }

        public boolean mayRead(HistorySource.Access site, String right, String author) {
            return mayList(site, right) && (site == null || !site.authorOnly() || isAuthor(author));
        }

        /** {@code author} is null for a new record. */
        public boolean mayWrite(FormPlan plan, String author) {
            Registration.Access access = plan.registration().access();
            return writable(plan.right()) && (author == null ? mayList(plan) : mayRead(plan, author)) && (access == null || access.require().stream()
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
            if (roles == null) {
                providerGroup = OscarRoleObjectPrivilege.providerGroup(security, user.getLoggedInProviderNo());
                roles = OscarRoleObjectPrivilege.resolveActiveRoleNames(security, user);
            }
            return objects.stream().noneMatch(object -> excluded.computeIfAbsent(object, _ -> excluded(object) || excluded(object + "$" + patient)));
        }

        private boolean excluded(String object) {
            List<PrivilegeRow> found = rows.apply(object);
            return OscarRoleObjectPrivilege.hasEveryoneNoRights(found) || OscarRoleObjectPrivilege.evaluateRows(found, object,
                    providerGroup, roles, object.indexOf('$') >= 0, SecurityInfoManager.NORIGHTS);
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
