/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.report.pageUtil;

import java.time.LocalDate;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.report.data.RptByExampleData;
import io.github.carlos_emr.carlos.report.service.QueryByExampleFavouriteService;
import io.github.carlos_emr.carlos.report.service.QueryByExampleHistoryService;
import io.github.carlos_emr.carlos.report.service.QueryByExampleService;
import io.github.carlos_emr.carlos.report.service.QueryByExampleService.Run;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Query by Example: a query that a user of the reports types, its result, and the queries that ran. */
@Controller
public class QueryByExampleController {

    private static final String PAGE = "oscarReport/RptByExample";

    private final QueryByExampleService queries;
    private final QueryByExampleFavouriteService favourites;
    private final QueryByExampleHistoryService history;

    public QueryByExampleController(QueryByExampleService queries, QueryByExampleFavouriteService favourites,
            QueryByExampleHistoryService history) {
        this.queries = queries;
        this.favourites = favourites;
        this.history = history;
    }

    /** Shows a query that the address names, and does not run it. */
    @GetMapping("/oscarReport/RptByExample")
    @RequiresPrivilege({"_admin", "_admin.reporting"})
    public String open(@RequestParam(defaultValue = "") String sql, LoggedInInfo user, Model model) {
        show(sql, user, model);
        queries.knownProblem().ifPresent(problem -> model.addAttribute("problem", problem));
        return PAGE;
    }

    @PostMapping("/oscarReport/RptByExample")
    @RequiresPrivilege({"_admin", "_admin.reporting"})
    public String run(@RequestParam(defaultValue = "") String sql, LoggedInInfo user, Model model) {
        show(sql, user, model);
        Run run = queries.run(user, sql);
        model.addAttribute("problem", run.problem());
        model.addAttribute("result", run.result());
        model.addAttribute("resultTable",
                run.result() == null ? null : QueryByExampleResultTableViewModel.fromHtml(run.result().html()));
        model.addAttribute("missingInHistory", run.missingInHistory());
        model.addAttribute("rowLimit", RptByExampleData.MAX_ROWS);
        model.addAttribute("characterLimit", RptByExampleData.MAX_OUTPUT_CHARACTERS);
        model.addAttribute("timeoutSeconds", RptByExampleData.QUERY_TIMEOUT_SECONDS);
        return PAGE;
    }

    /** The queries of all users between two days; without days those of the last year, today included. */
    @GetOrPostMapping("/oscarReport/RptViewAllQueryByExamples")
    @RequiresPrivilege({"_admin", "_report"})
    public String history(@RequestParam(required = false) String startDate, @RequestParam(required = false) String endDate,
            Model model) {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        String from = startDate == null ? tomorrow.minusYears(1).toString() : startDate;
        String to = endDate == null ? tomorrow.toString() : endDate;
        model.addAttribute("startDate", from);
        model.addAttribute("endDate", to);
        model.addAttribute("queries", history.between(from, to));
        return "oscarReport/RptViewAllQueryByExamples";
    }

    private void show(String sql, LoggedInInfo user, Model model) {
        model.addAttribute("submittedSql", sql);
        model.addAttribute("favorites", favourites.all(user.getLoggedInProviderNo()));
    }
}
