/**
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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * Struts2 action for demographic appointment history. Replaces the
 * {@code demographiccontrol.jsp} {@code displaymode=appt_history} route.
 * Forwards to {@code demographicappthistory.jsp}, which handles its own
 * data loading via Spring-managed DAOs and Managers.
 *
 * @since 2026-04-04
 */
@PageController
public class DemographicApptHistoryController extends PageSupport {

    /**
     * Validates session and demographic read privileges, then forwards to the
     * appointment history JSP.
     *
     * @return {@link #SUCCESS} on successful authorization
     */
    @GetOrPostMapping("/demographic/DemographicApptHistory")
    @RequiresPrivilege("_demographic")
    @Outcome(view = "/WEB-INF/jsp/demographic/demographicappthistory.jsp")
    public String execute() {
        return SUCCESS;
    }
}
