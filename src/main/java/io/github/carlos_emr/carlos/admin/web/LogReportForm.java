/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.web;

import java.sql.Date;
import java.util.Objects;

import io.github.carlos_emr.MyDateFormat;

/**
 * The search form of the log report. Without a date the report has no limit on that side.
 *
 * @param providerNo a provider, or {@code *} for all of them
 * @param content    {@code login}, or anything else for every content type: no entry of the log has the content
 *                   "admin", which the form sends for it
 */
public record LogReportForm(String providerNo, String content, String startDate, String endDate) {

    static final LogReportForm EMPTY = new LogReportForm(null, null, null, null);

    private static final String ALL_PROVIDERS = "*";
    private static final String LOGINS = "login";

    public LogReportForm {
        providerNo = Objects.requireNonNullElse(providerNo, ALL_PROVIDERS);
        content = Objects.requireNonNullElse(content, "");
        startDate = Objects.requireNonNullElse(startDate, "");
        endDate = Objects.requireNonNullElse(endDate, "");
    }

    public boolean forAllProviders() {
        return ALL_PROVIDERS.equals(providerNo);
    }

    public boolean forLogins() {
        return LOGINS.equals(content);
    }

    /** @return null if the text is no date */
    Date from() {
        return MyDateFormat.getSysDate(startDate.isEmpty() ? "1900-01-01" : startDate);
    }

    /** @return the midnight after the last day of the report, or null if the text is no date */
    Date until() {
        return MyDateFormat.getSysDateEX(endDate.isEmpty() ? "2999-01-01" : endDate, 1);
    }
}
