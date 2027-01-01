/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Derived from DmsInboxManage2Action.java.
 */
package io.github.carlos_emr.carlos.documentManager.inbox;

import java.util.Set;

import org.apache.commons.lang3.StringUtils;

/**
 * What the inbox is to show.
 *
 * @param searchProviderNo whose inbox: a provider number, 0 for items nobody has claimed, -1 for all; not there: the one
 *        of the user
 * @param searchProviderAll 0 or -1 from the choice of the search window, which goes before {@code searchProviderNo}
 * @param status N for new items, and those only if it is not there; A, F; empty or -1 for all
 * @param abnormalStatus {@code all}, {@code normalOnly} or {@code abnormalOnly}
 * @since 2026-12-31
 */
public record DocumentInboxSearchForm(String searchProviderNo, String searchProviderAll, String status,
        String abnormalStatus, String startDate, String endDate, String fname, String lname, String hnum) {

    private static final String ALL = "all";
    private static final Set<String> KINDS = Set.of(ALL, "normalOnly", "abnormalOnly");

    public DocumentInboxSearchForm {
        status = storedStatus(status);
        abnormalStatus = abnormalStatus != null && KINDS.contains(abnormalStatus) ? abnormalStatus : ALL;
        fname = StringUtils.trimToEmpty(fname);
        lname = StringUtils.trimToEmpty(lname);
        hnum = StringUtils.trimToEmpty(hnum);
    }

    public String inboxOf(String userNo) {
        return searchProviderAll != null ? searchProviderAll : StringUtils.defaultString(searchProviderNo, userNo);
    }

    public boolean isForPatients() {
        return !(fname + lname + hnum).isEmpty();
    }

    /** @return the status as the routes keep it, empty for any */
    static String storedStatus(String status) {
        if (status == null) {
            return "N";
        }
        return "-1".equals(status) ? "" : status;
    }
}
