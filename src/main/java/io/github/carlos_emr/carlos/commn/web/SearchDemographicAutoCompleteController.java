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


package io.github.carlos_emr.carlos.commn.web;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.provider.dto.ProviderSummaryDTO;
import io.github.carlos_emr.carlos.utility.AppointmentUtil;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.CarlosProperties;

/**
 * Struts 2 action providing JSON autocomplete results for demographic (patient) searches.
 * Used by appointment booking and other patient-lookup flows.
 *
 * @since 2026-02-20
 */
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class SearchDemographicAutoCompleteController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();
    private static final ObjectMapper objectMapper = new ObjectMapper();
    private final SecurityInfoManager securityInfoManager;
    private final DemographicDao demographicDao;
    private final DemographicCustDao demographicCustDao;
    private final ProviderDao providerDao;

    public SearchDemographicAutoCompleteController(SecurityInfoManager securityInfoManager,
            DemographicDao demographicDao, DemographicCustDao demographicCustDao, ProviderDao providerDao) {
        this.securityInfoManager = securityInfoManager;
        this.demographicDao = demographicDao;
        this.demographicCustDao = demographicCustDao;
        this.providerDao = providerDao;
    }



    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @RequestMapping(path = "/demographic/SearchDemographic", method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = {"XSS_SERVLET", "IMPROPER_UNICODE"}, justification = "XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink. case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        boolean outOfDomain = !CarlosProperties.getInstance().isProgramsEnabled()
                || "true".equals(request.getParameter("outofdomain"));

        String searchStr = request.getParameter("demographicKeyword");

        if (searchStr == null) {
            searchStr = request.getParameter("query");
        }

        if (searchStr == null) {
            searchStr = request.getParameter("name");
        }

        if (searchStr == null) {
            searchStr = request.getParameter("term");
        }

        boolean activeOnly = false;
        activeOnly = request.getParameter("activeOnly") != null && request.getParameter("activeOnly").equalsIgnoreCase("true");
        boolean jqueryJSON = request.getParameter("jqueryJSON") != null && request.getParameter("jqueryJSON").equalsIgnoreCase("true");


        if (searchStr == null || searchStr.trim().isEmpty()) {
            response.setContentType("application/json");
            response.getWriter().write("[]");
            return null;
        }

        String searchType = request.getParameter("searchType");
        if (searchType == null) {
            searchType = "name";
        }

        // Parse inactive statuses once for activeOnly filtering across all search types
        List<String> stati = null;
        if (activeOnly) {
            CarlosProperties props = CarlosProperties.getInstance();
            String pstatus = props.getProperty("inactive_statuses", "IN, DE, IC, ID, MO, FI");
            pstatus = pstatus.replaceAll("'", "").replaceAll("\\s", "");
            stati = Arrays.asList(pstatus.split(","));
        }

        // The global _demographic r check above does not honour a patient-specific record lock
        // (_demographic$<id> / _eChart$<id>). Resolve the locked set before searching, so
        // missing privilege metadata fails closed before any patient row is read.
        Set<Integer> deniedPatients = PatientReadAccess.deniedPatientsFromRequest(request, securityInfoManager,
                loggedInInfo, "_demographic", SecurityInfoManager.READ);

        List<Demographic> list = null;

        if (!"phone".equals(searchType) && searchStr.length() == 8 && searchStr.matches("([0-9]*)")) {
            list = demographicDao.searchDemographicByDOB(searchStr.substring(0, 4) + "-" + searchStr.substring(4, 6) + "-" + searchStr.substring(6, 8), 100, 0, providerNo, outOfDomain);
        } else if ("hinOrPhone".equals(searchType)) {
            list = searchByHinOrPhone(demographicDao, searchStr, stati, providerNo, outOfDomain);
        } else if ("hin".equals(searchType)) {
            if (activeOnly) {
                list = demographicDao.searchDemographicByHINAndNotStatus(searchStr, stati, 20, 0, providerNo, outOfDomain);
            } else {
                list = demographicDao.searchDemographicByHIN(searchStr, 20, 0, providerNo, outOfDomain);
            }
        } else if ("phone".equals(searchType)) {
            if (activeOnly) {
                list = demographicDao.searchDemographicByPhoneAndNotStatus(searchStr, stati, 20, 0, providerNo, outOfDomain);
            } else {
                list = demographicDao.searchDemographicByPhone(searchStr, 20, 0, providerNo, outOfDomain);
            }
        } else if ("address".equals(searchType)) {
            if (activeOnly) {
                list = demographicDao.searchDemographicByAddressAndNotStatus(searchStr, stati, 20, 0, providerNo, outOfDomain);
            } else {
                list = demographicDao.searchDemographicByAddress(searchStr, 20, 0, providerNo, outOfDomain);
            }
        } else if (activeOnly) {
            list = demographicDao.searchDemographicByNameAndNotStatus(searchStr, stati, 100, 0, providerNo, outOfDomain);
            if (list.size() == 100) {
                MiscUtils.getLogger().warn("More results exists than returned");
            }
        } else {
            list = demographicDao.searchDemographicByName(searchStr, 100, 0, providerNo, outOfDomain);
            if (list.size() == 100) {
                MiscUtils.getLogger().warn("More results exists than returned");
            }
        }

        // Drop locked patients, keeping the DAO's order, before any per-patient lookup (custom
        // alert, providers, next appointment) or JSON field is built. A page can therefore hold
        // fewer rows than the DAO limit; the limit itself is unchanged.
        if (!deniedPatients.isEmpty()) {
            List<Demographic> readable = new ArrayList<>(list.size());
            for (Demographic demo : list) {
                if (demo.getDemographicNo() == null || !deniedPatients.contains(demo.getDemographicNo())) {
                    readable.add(demo);
                }
            }
            list = readable;
        }

        // Batch-load all referenced provider numbers in a single query instead of N+1 RxProviderData lookups
        Set<String> providerNos = new LinkedHashSet<>();
        for (Demographic demo : list) {
            if (demo.getProviderNo() != null && !demo.getProviderNo().isEmpty()) {
                providerNos.add(demo.getProviderNo());
            }
        }
        boolean workflowEnhance = CarlosProperties.getInstance().isPropertyActive("workflow_enhance");
        // Batch-load all DemographicCust records in one query instead of N+1 find() calls per keystroke
        List<Integer> demoIdsForCust = new ArrayList<>(list.size());
        for (Demographic demo : list) {
            demoIdsForCust.add(demo.getDemographicNo());
        }
        Map<Integer, DemographicCust> dcMap = demographicCustDao.findByDemographicNos(demoIdsForCust);
        if (dcMap == null) {
            dcMap = new HashMap<>();
        }
        if (workflowEnhance) {
            for (DemographicCust dc : dcMap.values()) {
                if (dc != null) {
                    String n = StringUtils.trimToNull(dc.getNurse());
                    String r = StringUtils.trimToNull(dc.getResident());
                    String m = StringUtils.trimToNull(dc.getMidwife());
                    if (n != null) providerNos.add(n);
                    if (r != null) providerNos.add(r);
                    if (m != null) providerNos.add(m);
                }
            }
        }
        Map<String, ProviderSummaryDTO> providerMap = providerNos.isEmpty()
                ? new HashMap<>()
                : providerDao.getProviderSummariesByIds(providerNos);

        // Batch-load the next appointments in a single query: this list is up to 100 rows and the
        // schedule's quick search issues a request per keystroke, so a per-row lookup would be
        // 100 queries a keystroke.
        Map<Integer, String> nextAppointments = new HashMap<>();
        if (workflowEnhance) {
            List<Integer> demographicNos = new ArrayList<>();
            for (Demographic demo : list) {
                demographicNos.add(demo.getDemographicNo());
            }
            nextAppointments = AppointmentUtil.getNextAppointments(demographicNos);
        }

        // Edit Appointment displays the chart number alongside the selected patient's name.
        boolean includeChartNo = jqueryJSON && "true".equals(request.getParameter("includeChartNo"));
        List<HashMap<String, String>> secondList = new ArrayList<HashMap<String, String>>();
        for (Demographic demo : list) {
            HashMap<String, String> h = new HashMap<String, String>();
            h.put("formattedDob", demo.getFormattedDob());
            h.put("fomattedDob", demo.getFormattedDob()); // backward compat: legacy misspelled key still used by 4+ JSPs
            h.put("formattedName", demo.getFormattedName());
            h.put("demographicNo", String.valueOf(demo.getDemographicNo()));
            h.put("status", demo.getPatientStatus() != null ? demo.getPatientStatus() : "");
            h.put("rosterStatus", demo.getRosterStatus() != null ? demo.getRosterStatus() : "");
            if (includeChartNo) h.put("chartNo", StringUtils.trimToEmpty(demo.getChartNo()));
            h.put("cellPhone", demo.getCellPhone() != null ? demo.getCellPhone() : "");
            h.put("phone", demo.getPhone() != null ? demo.getPhone() : "");
            h.put("email", demo.getEmail() != null ? demo.getEmail() : "");
            h.put("hin", demo.getHin() != null ? demo.getHin() : "");
            h.put("address", demo.getAddress() != null ? demo.getAddress() : "");

            if (demo.getProviderNo() != null && !demo.getProviderNo().isEmpty()) {
                h.put("providerNo", demo.getProviderNo());
                ProviderSummaryDTO prov = providerMap.get(demo.getProviderNo());
                if (prov != null) {
                    h.put("providerName", prov.getFormattedName());
                }
            }

            // Reuse pre-loaded DemographicCust from the cache
            DemographicCust demographicCust = dcMap.get(demo.getDemographicNo());

            String alertText = (demographicCust != null && demographicCust.getAlert() != null) ? demographicCust.getAlert() : "";
            h.put("alert", alertText);

            if (workflowEnhance) {
                h.put("nextAppointment", nextAppointments.getOrDefault(demo.getDemographicNo(), ""));

                if (demographicCust != null) {
                    String cust1 = StringUtils.trimToNull(demographicCust.getNurse());
                    String cust2 = StringUtils.trimToNull(demographicCust.getResident());
                    String cust4 = StringUtils.trimToNull(demographicCust.getMidwife());
                    putCustProvider(h, "cust1", cust1, providerMap);
                    putCustProvider(h, "cust2", cust2, providerMap);
                    putCustProvider(h, "cust4", cust4, providerMap);
                }
            }


            // Derived fields required by jQuery autocomplete widget (label/value are the standard autocomplete contract)
            String statusLabel = h.getOrDefault("status", "");
            h.put("label", h.getOrDefault("formattedName", "") + " " + h.getOrDefault("formattedDob", "") + " (" + statusLabel + ")");
            h.put("value", h.getOrDefault("demographicNo", ""));
            // Alias fields to match the field names accessed by the JS select handler
            h.put("provider", h.getOrDefault("providerName", ""));
            h.put("nextAppt", h.getOrDefault("nextAppointment", ""));
            secondList.add(h);
        }

        HashMap<String, List<HashMap<String, String>>> d = new HashMap<String, List<HashMap<String, String>>>();
        d.put("results", secondList);
        response.setContentType("application/json");
        if (jqueryJSON) {
            response.getWriter().print(formatJSON(secondList));
            response.getWriter().flush();
        } else {
            String jsonString = objectMapper.writeValueAsString(d);
            response.getWriter().write(jsonString);
        }
        return null;

    }

    /**
     * Ten digits are a health number as well as a phone number. A health number is stored without the groups, the
     * province and the version code it may be typed with, so its digits are searched, and the entry as it was
     * typed for one that was stored so. A patient whom several of these find is listed once.
     *
     * @param inactiveStatuses the statuses to leave out, or {@code null} for patients of every status
     */
    private static List<Demographic> searchByHinOrPhone(DemographicDao demographicDao, String typed,
            List<String> inactiveStatuses, String providerNo, boolean outOfDomain) {
        String digits = typed.replaceAll("\\D", "");
        Set<String> healthNumbers = new LinkedHashSet<>();
        if (digits.length() == 10) {
            healthNumbers.add(digits);
        }
        healthNumbers.add(typed);

        List<Demographic> found = new ArrayList<>();
        for (String hin : healthNumbers) {
            found.addAll(inactiveStatuses == null
                    ? demographicDao.searchDemographicByHIN(hin, 20, 0, providerNo, outOfDomain)
                    : demographicDao.searchDemographicByHINAndNotStatus(hin, inactiveStatuses, 20, 0, providerNo, outOfDomain));
        }
        found.addAll(inactiveStatuses == null
                ? demographicDao.searchDemographicByPhone(typed, 20, 0, providerNo, outOfDomain)
                : demographicDao.searchDemographicByPhoneAndNotStatus(typed, inactiveStatuses, 20, 0, providerNo, outOfDomain));

        Map<Integer, Demographic> once = new LinkedHashMap<>();
        for (Demographic patient : found) {
            once.putIfAbsent(patient.getDemographicNo(), patient);
        }
        return new ArrayList<>(once.values());
    }

    private static void putCustProvider(HashMap<String, String> h, String key, String providerNo,
                                           Map<String, ProviderSummaryDTO> providerMap) {
        if (providerNo == null) return;
        h.put(key, providerNo);
        ProviderSummaryDTO prov = providerMap.get(providerNo);
        if (prov != null) h.put(key + "Name", prov.getFormattedName());
    }

    private String formatJSON(List<HashMap<String, String>> info) {
        try {
            // Use ObjectMapper for proper JSON escaping and null handling
            return objectMapper.writeValueAsString(info);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error serializing autocomplete JSON", e);
            return "[]";
        }
    }

}
