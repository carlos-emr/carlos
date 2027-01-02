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


package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The search in the drug database: the list below the search box, the page with the results, and the notice that a
 * product is no longer sold.
 */
@Controller
public class RxSearchDrugController {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;

    public RxSearchDrugController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /** The page with the results. A link that names only the patient opens it without a search. */
    @GetOrPostMapping(value = "/rx/searchDrug", params = "!method")
    @RequiresPrivilege("_rx")
    public String showResults(@RequestParam(required = false) String genericSearch,
            @RequestParam(required = false) String searchRoute, @RequestParam(required = false) String searchString,
            HttpServletRequest request) {
        return prepareResults(genericSearch, searchRoute, searchString, request, false);
    }

    /** The same for the pages of CARLOS Rx. */
    @GetOrPostMapping(value = "/carlosrx/searchDrug", params = "!method")
    @RequiresPrivilege("_rx")
    public String showResultsInCarlosRx(@RequestParam(required = false) String genericSearch,
            @RequestParam(required = false) String searchRoute, @RequestParam(required = false) String searchString,
            HttpServletRequest request) {
        return prepareResults(genericSearch, searchRoute, searchString, request, true);
    }

    private String prepareResults(String genericSearch, String searchRoute, String searchString,
            HttpServletRequest request, boolean carlosRx) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
        if (bean == null || !bean.isValid()) {
            return carlosRx ? "redirect:/carlosrx/error.html" : "redirect:/rx/error.html";
        }
        RxDrugData.DrugSearch found = null;
        boolean searchNotSubmitted = false;
        try {
            RxDrugData drugs = new RxDrugData();
            if (genericSearch != null) {
                found = drugs.listDrugFromElement(genericSearch);
            } else if (StringUtils.isNotEmpty(searchRoute)) {
                found = drugs.listDrugByRoute(searchString, searchRoute);
            } else if (searchString != null) {
                found = drugs.listDrug(searchString);
            } else {
                // DrugRef takes a missing term as a request for every product.
                searchNotSubmitted = true;
                request.setAttribute("rxSearchNotSubmitted", Boolean.TRUE);
            }
        } catch (Exception failure) {
            logger.error("Drug search failed ({})", LogSafe.exceptionTrace(failure));
        }
        request.setAttribute("drugSearch", found);
        // The links of the page carry the patient on to the next one. The resolver accepts a repeated number.
        int patient = RxSessionBeanResolver.requestedDemographicNo(request);
        String demoParam = patient > 0 ? String.valueOf(patient) : null;
        request.setAttribute("demoNo", demoParam);
        request.setAttribute("chooseDrugView", RxChooseDrugViewModelAssembler.assemble(
                request, bean, found, demoParam, searchNotSubmitted, carlosRx));
        return carlosRx ? "carlosrx/ChooseDrug" : "rx/ChooseDrug";
    }

    /**
     * The products for the list below the search box.
     *
     * @param wildcard {@code true} if the names must begin with the words, {@code false} if they may contain them
     */
    @PostMapping({"/rx/searchDrugSuggestions", "/carlosrx/searchDrugSuggestions"})
    @RequiresSignIn("answers a missing _rx right with JSON, which the search box reads")
    public void suggest(@RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "false") boolean wildcard, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        if (!securityInfoManager.hasPrivilege(user, "_rx", SecurityInfoManager.READ, null)) {
            JsonResponseWriter.write(response, HttpServletResponse.SC_FORBIDDEN, Map.of("error", "search_forbidden"));
            return;
        }
        List<?> products;
        try {
            products = new RxDrugRef().searchDrugSuggestions(query, wildcard);
        } catch (Exception failure) {
            logger.error("DrugRef search failed ({})", LogSafe.exceptionTrace(failure));
            answerUnavailable(response);
            return;
        }
        // A completed search has products with names, or one row that says that there is none.
        boolean onlyRow = products != null && products.size() == 1;
        if (products == null || products.isEmpty() || !products.stream().allMatch(row -> isUsable(row, onlyRow))) {
            logger.error("DrugRef search returned rows that are no products");
            answerUnavailable(response);
            return;
        }
        JsonResponseWriter.write(response, Map.of("results", products));
    }

    private static void answerUnavailable(HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                Map.of("error", "search_unavailable"));
    }

    private static boolean isUsable(Object value, boolean onlyRow) {
        if (!(value instanceof Map<?, ?> row) || row.get("id") == null
                || !(row.get("name") instanceof String name) || name.isBlank()) {
            return false;
        }
        try {
            int id = Integer.parseInt(row.get("id").toString());
            return id > 0 || id == 0 && onlyRow;
        } catch (NumberFormatException _) {
            return false;
        }
    }

    /**
     * Tells the page since when a product is no longer sold; no date means that it still is. Without an answer of the
     * drug database the page says that the product was not checked.
     */
    @PostMapping({"/rx/searchDrugInactiveDate", "/carlosrx/searchDrugInactiveDate"})
    @RequiresPrivilege("_rx")
    public void tellInactiveDate(@RequestParam(required = false) String din, HttpServletResponse response)
            throws IOException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        Map<String, Object> answer = new HashMap<>();
        try {
            List<?> dates = new RxDrugRef().getInactiveDate(din);
            if (dates == null || !dates.stream().allMatch(Date.class::isInstance)) {
                throw new IllegalStateException("Invalid inactive-date response");
            }
            answer.put("inactiveDate", dates.isEmpty() ? null : calendarDay((Date) dates.getFirst()).toString());
        } catch (Exception failure) {
            logger.error("Inactive drug date lookup failed ({})", LogSafe.exceptionTrace(failure));
            JsonResponseWriter.write(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    Map.of("checked", false, "error", "Drug status could not be checked"));
            return;
        }
        answer.put("checked", true);
        JsonResponseWriter.write(response, answer);
    }

    /** A date of SQL has no time of day and refuses to be asked for its instant. */
    private static LocalDate calendarDay(Date date) {
        return date instanceof java.sql.Date day ? day.toLocalDate()
                : Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
    }
}
