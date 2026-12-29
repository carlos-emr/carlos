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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.Writer;
import java.util.List;
import java.util.Map;
import java.util.Vector;

@PageController
public final class RxSearchDrugController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private RxDrugRef drugref;
    private static Logger logger = MiscUtils.getLogger();

    /** Shared, thread-safe ObjectMapper (safe after configuration). */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    public RxSearchDrugController(SecurityInfoManager securityInfoManager) {
        this.drugref = new RxDrugRef();
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/carlosrx/searchDrug", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/ChooseDrug.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/500.jsp")
    public String searchDrug(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = "/rx/searchDrug", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/ChooseDrug.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/500.jsp")
    public String rxSearchDrug(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    /**
     * Drug search for the Rx page; reads the patient through the resolver rather than binding
     * {@code demographicNo} (needs {@code _rx} read). Does not change any patient's Rx state.
     *
     * @return the search result view
     */
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {

        boolean canReadRx = securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_rx", "r", null);
        String method = request.getParameter("method");
        if (!canReadRx) {
            if ("searchAllCategories".equals(method)) {
                return writeSearchError(response, HttpServletResponse.SC_FORBIDDEN, "search_forbidden");
            }
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "missing required sec object (_rx)");
            return NONE;
        }

        if ("searchAllCategories".equals(method)) {
            return searchAllCategories(request, response);
        } else if ("searchBrandName".equals(method)) {
            return searchBrandName(request, response);
        } else if ("searchGenericName".equals(method)) {
            return searchGenericName(request, response);
        } else if ("searchNaturalRemedy".equals(method)) {
            return searchNaturalRemedy();
        } else if ("inactiveDate".equals(method)) {
            return getInactiveDate(request, response);
        }


        // Setup variables
        String genericSearch = this.getGenericSearch();
        //String searchString = reqForm.getSearchString();
        //String searchRoute = reqForm.getSearchRoute();
        if (searchRoute == null) searchRoute = "";

        RxDrugData drugData = new RxDrugData();

        RxDrugData.DrugSearch drugSearch = null;

        try {
            if (genericSearch != null) {
                drugSearch = drugData.listDrugFromElement(genericSearch);
            } else if (!searchRoute.equals("")) {
                drugSearch = drugData.listDrugByRoute(searchString, searchRoute);
            } else if (searchString != null) {
                drugSearch = drugData.listDrug(searchString);
            } else {
                // Back to Search supplies only the patient. DrugRef treats a null term as
                // a request for every product. Keep explicit searches, including route-only ones.
                request.setAttribute("rxSearchNotSubmitted", Boolean.TRUE);
            }
        } catch (Exception connEx) {
            MiscUtils.getLogger().error("Error", connEx);
        }
        request.setAttribute("drugSearch", drugSearch);
        // The patient comes from the request through the resolver (a repeated demographicNo is
        // accepted there); the drug list links carry it on to the next Rx page (#3908).
        int requestedDemographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        this.demographicNo = requestedDemographicNo > 0 ? String.valueOf(requestedDemographicNo) : null;
        request.setAttribute("demoNo", this.demographicNo);

        return SUCCESS;
    }

    public String searchAllCategories(HttpServletRequest request, HttpServletResponse response) throws IOException {
        logger.debug("Calling searchAllCategories");
        Parameter parameter = Parameter.from(request.getParameterMap());
        List<?> results;
        try {
            results = drugref.searchDrugSuggestions(parameter.searchString(), wildCardRight(parameter.wildcard()));
        } catch (Exception e) {
            logger.error("DrugRef search failed ({})", e.getClass().getSimpleName());
            return writeSearchError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "search_unavailable");
        }
        // A completed search can return one no-match placeholder or a list of named products.
        if (results == null || results.isEmpty() || !results.stream().allMatch(row -> isUsableSuggestion(row, results.size() == 1))) {
            logger.error("DrugRef search returned an invalid result envelope");
            return writeSearchError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "search_unavailable");
        }
        preventResponseCaching(response);
        response.setCharacterEncoding("UTF-8");
        jsonify(results, response);
        return NONE;
    }

    private static boolean isUsableSuggestion(Object value, boolean onlyRow) {
        if (!(value instanceof Map<?, ?> row) || row.get("id") == null
                || !(row.get("name") instanceof String name) || name.isBlank()) return false;
        String id = row.get("id").toString();
        if ("0".equals(id)) return onlyRow;
        try {
            return Integer.parseInt(id) > 0;
        } catch (NumberFormatException _) {
            return false;
        }
    }

    private void preventResponseCaching(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    private String writeSearchError(HttpServletResponse response, int status, String code) throws IOException {
        response.setStatus(status);
        preventResponseCaching(response);
        JsonResponseWriter.write(response, Map.of("error", code));
        return NONE;
    }

    public String searchBrandName(HttpServletRequest request, HttpServletResponse response) {
        return searchCategory(request, response, RxDrugRef.CAT_BRAND);
    }

    public String searchGenericName(HttpServletRequest request, HttpServletResponse response) {
        return searchCategory(request, response, RxDrugRef.CAT_AI_COMPOSITE_GENERIC);
    }

    private String searchCategory(HttpServletRequest request, HttpServletResponse response, int category) {
        Parameter parameter = Parameter.from(request.getParameterMap());
        Vector<?> results = drugref.list_search_element_select_categories(
                parameter.searchString(), new Vector<>(List.of(category)), wildCardRight(parameter.wildcard()));
        try {
            if (results == null) {
                return writeSearchError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "search_unavailable");
            }
            preventResponseCaching(response);
            response.setCharacterEncoding("UTF-8");
            jsonify(results, response);
        } catch (IOException e) {
            logger.error("Drug search JSON encoding failed ({})", e.getClass().getSimpleName());
            return ERROR;
        }
        return null;
    }

    @SuppressWarnings({"unused", "unchecked", "rawtypes"})
    public String searchNaturalRemedy() {

        return null;
    }


    // FindSecBugs XSS_SERVLET: Jackson serializes every value into an application/json response;
    // returning NONE prevents JSP/HTML rendering. See docs/static-analysis-workflows.md.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "Jackson ObjectNode serialization with application/json content type; no HTML rendering")
    private String getInactiveDate(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setContentType("application/json");
        preventResponseCaching(response);
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        try {
            Vector<?> dates = drugref.getInactiveDate(request.getParameter("din"));
            if (dates == null || dates.stream().anyMatch(value -> !(value instanceof java.util.Date))) {
                throw new IllegalStateException("Invalid inactive-date response");
            }
            result.put("checked", true);
            if (dates.isEmpty()) {
                result.putNull("inactiveDate");
            } else {
                java.util.Date date = (java.util.Date) dates.firstElement();
                java.time.LocalDate calendarDate = date instanceof java.sql.Date sqlDate
                        ? sqlDate.toLocalDate()
                        : java.time.Instant.ofEpochMilli(date.getTime())
                                .atZone(java.time.ZoneId.systemDefault()).toLocalDate();
                result.put("inactiveDate", calendarDate.toString());
            }
            // Retain the previous results payload for existing consumers.
            Vector<Object> legacyResults = new Vector<>(dates);
            legacyResults.add(request.getParameter("id"));
            result.set("results", OBJECT_MAPPER.valueToTree(legacyResults));
        } catch (Exception e) {
            logger.error("Inactive drug date lookup failed ({})", e.getClass().getSimpleName());
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            result.removeAll();
            result.put("checked", false);
            result.put("error", "Drug status could not be checked");
        }
        response.getWriter().write(result.toString());
        return NONE;
    }

    /**
     * Utilty methods - should be split into a class if they get any bigger.
     */

    private static boolean wildCardRight(final String wildcard) {
        if (!StringUtils.isBlank(wildcard)) {
            return Boolean.valueOf(wildcard);
        }
        return Boolean.FALSE;
    }

    private static void jsonify(final List<?> data,
                                final HttpServletResponse response) throws IOException {

        response.setContentType("application/json");

        ObjectMapper mapper = OBJECT_MAPPER;
        ObjectNode jsonArray = mapper.valueToTree(Map.of("results", data));
        Writer jsonWriter = response.getWriter();
        jsonWriter.write(jsonArray.toString());

        jsonWriter.flush();
        jsonWriter.close();

    }

    /**
     * The search terms for one request.
     *
     * <p>These were {@code static} fields mutated in place by a {@code setParameters} call at the
     * top of each search method. Being static, they were shared across every request in the JVM
     * regardless of action lifecycle, so two prescribers searching at the same moment overwrote
     * each other's term between the write and the read a few lines later — one clinician's search
     * silently returning the other's drug list. Per-request state removes the shared mutable field
     * entirely; nothing outside a single method call ever sees one.</p>
     *
     * <p>Note this was <em>only</em> ever about the {@code static} modifier. Struts 7 with the
     * Spring object factory builds a new action instance per request, so the ordinary instance
     * fields on this class are not shared between threads and need no such treatment.</p>
     */
    private static final class Parameter {

        private final String searchString;
        private final String wildcard;

        private Parameter(String searchString, String wildcard) {
            this.searchString = searchString;
            this.wildcard = wildcard;
        }

        static Parameter from(Map<String, String[]> parameters) {
            String search = "";
            if (parameters.containsKey("name")) {
                search = parameters.get("name")[0];
            } else if (parameters.containsKey("query")) {
                search = parameters.get("query")[0];
            } else if (parameters.containsKey("searchString")) {
                search = parameters.get("searchString")[0];
            }

            String wildcard = "";
            if (parameters.containsKey("wildcard")) {
                wildcard = parameters.get("wildcard")[0];
            }

            return new Parameter(search, wildcard);
        }

        String searchString() {
            return searchString;
        }

        String wildcard() {
            return wildcard;
        }
    }


    private String demographicNo = null;
    @FormField
    private String searchString = null;
    @FormField
    private String searchRoute = null;
    private String genericString = null;
    @FormField
    private String otcExcluded = null;
    private String ahfsString = null;


    public String getAction() {
        MiscUtils.getLogger().debug("Can i be deleted GETTER getAction RxSearchDrug2Form");
        return "";
    }

    public void getAction(String d) {
        MiscUtils.getLogger().debug("Can i be deleted SETTER getAction RxSearchDrug2Form");
    }

    public String getAhfsSearch() {
        return ahfsString;
    }

    public void setAhfsSearch(@FormField String str) {
        ahfsString = str;
    }

    public String getOtcExcluded() {
        if (otcExcluded == null) {
            otcExcluded = "0";
        }
        return otcExcluded;
    }

    public void setOtcExcluded(String str) {
        otcExcluded = str;
    }


    public String getDemographicNo() {
        return (this.demographicNo);
    }

    /**
     * Not a Struts parameter: {@link #execute} reads the patient from the request through
     * {@link RxSessionBeanResolver#requestedDemographicNo}, which accepts a repeated equal value.
     */
    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getSearchString() {
        return (this.searchString);
    }

    public void setSearchString(String searchString) {
        this.searchString = searchString;
    }

    public String getSearchRoute() {
        return (this.searchRoute);
    }

    public void setSearchRoute(String searchRoute) {
        this.searchRoute = searchRoute;
    }

    public String getGenericSearch() {
        return genericString;
    }

    public void setGenericSearch(@FormField String str) {
        genericString = str;
    }
}
