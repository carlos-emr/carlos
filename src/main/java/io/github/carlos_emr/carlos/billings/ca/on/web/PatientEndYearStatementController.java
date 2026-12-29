/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * Initial-render gate for {@code /billing/CA/ON/endYearStatement}. Renders
 * the empty form (with optional first/last-name echoes) and clears any
 * stale {@code summary} from the session so the JSP doesn't show a
 * leftover invoice table from a previous run.
 *
 * <p>The three workflow paths the legacy action used to dispatch on
 * (search / pdf / demosearch) now have their own action classes and
 * URLs:</p>
 * <ul>
 *   <li>{@link SearchEndYearStatementController} —
 *       {@code endYearStatement/search}</li>
 *   <li>{@link PrintEndYearStatementPdfController} —
 *       {@code endYearStatement/pdf}</li>
 *   <li>{@link DemoSearchEndYearStatementController} —
 *       {@code endYearStatement/demosearch}</li>
 * </ul>
 *
 * @since 2026-04-26 (refactor)
 */
@PageController
public class PatientEndYearStatementController extends PageSupport {

    @GetOrPostMapping("/billing/CA/ON/endYearStatement")
    @RequiresPrivilege("_billing")
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/endYearStatement.jsp")
    public String execute(HttpServletRequest request) {
        PatientEndYearStatements.echoNames(request);
        // The page shows only a statement its own request computed (requestScope.summary), so
        // there is no session copy to clear any more (issue #4673).
        return SUCCESS;
    }
}
