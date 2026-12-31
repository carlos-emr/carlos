/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * <p>
 * Modifications made by Magenta Health in 2024.
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from TicklerList2Action.java.
 */

package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.io.IOException;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.tickler.service.TicklerListLoader;
import io.github.carlos_emr.carlos.tickler.service.TicklerListQuery;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The list of ticklers, one page at a time, for the table of the tickler page. */
@Controller
public class TicklerListController {

    private static final String TICKLER = "_tickler";
    private static final int USUAL_LENGTH = 25;

    /** The place of the column in the table. By every other column the list is ordered by the day of the service. */
    private static final String PRIORITY_COLUMN = "6";

    private final SecurityInfoManager security;
    private final TicklerListLoader ticklers;

    public TicklerListController(SecurityInfoManager security, TicklerListLoader ticklers) {
        this.security = security;
        this.ticklers = ticklers;
    }

    @GetMapping("/tickler/ListTicklers")
    @RequiresPrivilege(TICKLER)
    public void list(@ModelAttribute TicklerListForm form, LoggedInInfo user, Locale locale, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        int patient = requestedPatient(request);
        if (patient > 0) {
            PatientReadAccess.requirePatient(security, user, patient, TICKLER, SecurityInfoManager.READ);
        }
        TicklerListQuery query = query(form, request);
        if (patient > 0) {
            query.filter().setDemographicNo(Integer.toString(patient));
        }
        JsonResponseWriter.write(response, ticklers.load(user, query, locale));
    }

    private static TicklerListQuery query(TicklerListForm form, HttpServletRequest request) {
        CustomFilter filter;
        try {
            filter = form.filter();
        } catch (IllegalArgumentException unreadableDay) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, unreadableDay);
        }
        filter.setSortColumn(PRIORITY_COLUMN.equals(text(request, "order[0][column]")) ? "priority" : "serviceDate");
        filter.setSort_order("asc".equals(text(request, "order[0][dir]")) ? "asc" : "desc");
        String search = text(request, "search[value]");
        if (!search.isEmpty()) {
            filter.setSearchTerm(search);
        }
        return new TicklerListQuery(filter, valueOr(form.draw(), 1), Math.max(valueOr(form.start(), 0), 0),
                valueOr(form.length(), USUAL_LENGTH));
    }

    private static int requestedPatient(HttpServletRequest request) {
        try {
            return PatientReadAccess.requestedListPatient(request);
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, invalid);
        }
    }

    private static String text(HttpServletRequest request, String name) {
        return StringUtils.trimToEmpty(request.getParameter(name));
    }

    private static int valueOr(Integer value, int usual) {
        return value == null ? usual : value;
    }
}
