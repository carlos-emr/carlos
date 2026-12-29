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

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.apache.commons.io.IOUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.model.DemographicArchive;
import io.github.carlos_emr.carlos.commn.model.DemographicExtArchive;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

@PageController
public class DemographicController extends PageSupport {
    private final DemographicDao demographicDao;
    private final DemographicArchiveDao demographicArchiveDao;
    private final DemographicExtArchiveDao demographicExtArchiveDao;
    private final SecurityInfoManager securityInfoManager;

    
    private static final ObjectMapper objectMapper = new ObjectMapper();

    public DemographicController(DemographicDao demographicDao, DemographicArchiveDao demographicArchiveDao,
            DemographicExtArchiveDao demographicExtArchiveDao, SecurityInfoManager securityInfoManager) {
        this.demographicDao = demographicDao;
        this.demographicArchiveDao = demographicArchiveDao;
        this.demographicExtArchiveDao = demographicExtArchiveDao;
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/demographicSupport", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String method = request.getParameter("method");
        if ("getSubdivisionCodes".equals(method)) {
            return getSubdivisionCodes(request, response);
        } else if ("getCountryAndProvinceCodes".equals(method)) {
            return getCountryAndProvinceCodes(request, response);
        } else if ("getAddressAndPhoneHistoryAsJson".equals(method)) {
            return getAddressAndPhoneHistoryAsJson(request, response);
        } else if ("checkForDuplicates".equals(method)) {
            return checkForDuplicates(request, response);
        }
        return getSubdivisionCodes(request, response);
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String getSubdivisionCodes(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        requireDemographicRead(request);

        String selectedCountry = request.getParameter("country");

        ArrayNode results = objectMapper.createArrayNode();
        ObjectNode obj = null;

        try {
            InputStream in = this.getClass().getClassLoader()
                    .getResourceAsStream("iso-3166-2.json");
            String theString = IOUtils.toString(in, "UTF-8");
            obj = (ObjectNode) objectMapper.readTree(theString);
        } catch (Exception e) {
            MiscUtils.getLogger().warn("Warning", e);
        }

        if (obj != null) {
            if (selectedCountry == null) {
                Iterator<String> iter = obj.fieldNames();
                while (iter.hasNext()) {
                    String countryCode = iter.next();
                    String countryName = ((ObjectNode) obj.get(countryCode)).get("name").asText();
                    ObjectNode r = objectMapper.createObjectNode();
                    r.put("value", countryCode);
                    r.put("label", countryName);
                    results.add(r);
                }
            } else {
                ObjectNode country = (ObjectNode) obj.get(selectedCountry);
                ObjectNode divisions = (ObjectNode) country.get("divisions");
                Iterator<String> iter = divisions.fieldNames();
                while (iter.hasNext()) {
                    String divisionCode = iter.next();
                    String divisionName = divisions.get(divisionCode).asText();
                    ObjectNode r = objectMapper.createObjectNode();
                    r.put("value", divisionCode);
                    r.put("label", divisionName);
                    results.add(r);
                }
            }
        }

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(results.toString());

        return null;
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String getCountryAndProvinceCodes(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        requireDemographicRead(request);

        String selectedCountry = request.getParameter("country");
        //	String selectedSubDivision = request.getParameter("subdividion");

        ArrayNode results = objectMapper.createArrayNode();

        ObjectNode obj = null;
        try {
            InputStream in = this.getClass().getClassLoader()
                    .getResourceAsStream("iso-3166-2.json");
            String theString = IOUtils.toString(in, "UTF-8");
            obj = (ObjectNode) objectMapper.readTree(theString);
        } catch (Exception e) {
            MiscUtils.getLogger().warn("Warning", e);
        }

        if (obj != null) {

            if (selectedCountry == null) {
                Iterator<String> iter = obj.fieldNames();
                while (iter.hasNext()) {
                    String countryCode = iter.next();
                    String countryName = ((ObjectNode) obj.get(countryCode)).get("name").asText();
                    ObjectNode r = objectMapper.createObjectNode();
                    r.put("value", countryCode);
                    r.put("label", countryName);
                    results.add(r);
                }
            } else if ("".equals(selectedCountry)) {

            } else {
                ObjectNode country = (ObjectNode) obj.get(selectedCountry);
                ObjectNode divisions = (ObjectNode) country.get("divisions");
                Iterator<String> iter = divisions.fieldNames();
                while (iter.hasNext()) {
                    String divisionCode = iter.next();
                    String divisionName = divisions.get(divisionCode).asText();
                    ObjectNode r = objectMapper.createObjectNode();
                    r.put("value", divisionCode);
                    r.put("label", divisionName);
                    results.add(r);
                }
            }
        }

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(results.toString());

        return null;
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String getAddressAndPhoneHistoryAsJson(HttpServletRequest request, HttpServletResponse response)
            throws Exception {

        String demographicNo = request.getParameter("demographicNo");

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        if (demographicNo != null) {
            List<DemographicArchive> archives = demographicArchiveDao.findByDemographicNoChronologically(Integer.parseInt(demographicNo));

            // The values last listed, carried from one archived version to the next, so that a version whose
            // address or phone did not change is not listed again.
            String address = "";
            String city = "";
            String province = "";
            String postal = "";
            String phone = "";
            String phone2 = "";
            String cell = "";
            String hPhoneExt = "";
            String wPhoneExt = "";

            List<DemographicHistoryItem> items = new ArrayList<DemographicHistoryItem>();

            for (DemographicArchive archive : archives) {

                List<DemographicExtArchive> exts = demographicExtArchiveDao.getDemographicExtArchiveByArchiveId(archive.getId());
                java.util.Map<String, DemographicExtArchive> extMap = new java.util.HashMap<String, DemographicExtArchive>();
                for (DemographicExtArchive ext : exts) {
                    extMap.put(ext.getKey(), ext);
                }
                String nextHomeExtension = historyExtensionValue(extMap.get("hPhoneExt"));
                String nextWorkExtension = historyExtensionValue(extMap.get("wPhoneExt"));
                String nextCell = historyExtensionValue(extMap.get("demo_cell"));

                if (!Objects.equals(address, archive.getAddress()) || !Objects.equals(city, archive.getCity())
                        || !Objects.equals(province, archive.getProvince()) || !Objects.equals(postal, archive.getPostal())) {

                    items.add(new DemographicHistoryItem(new String(archive.getAddress() + ", " + archive.getCity() + "," + archive.getProvince() + "," + archive.getPostal()), "address", archive.getLastUpdateDate()));
                    address = archive.getAddress();
                    city = archive.getCity();
                    province = archive.getProvince();
                    postal = archive.getPostal();
                }

                if (!PhoneColumn.unchanged(phone, archive.getPhone(), PhoneFieldKind.PATIENT_PHONE)
                        || !hPhoneExt.equals(nextHomeExtension)) {
                    //new home phone
                    String shown = Objects.toString(PhoneColumn.historyValue(archive.getPhone()), "");
                    items.add(new DemographicHistoryItem(shown + extensionSuffix(extMap.get("hPhoneExt")),
                            "phone", archive.getLastUpdateDate()));
                    phone = archive.getPhone();
                    hPhoneExt = nextHomeExtension;
                }

                if (!PhoneColumn.unchanged(phone2, archive.getPhone2(), PhoneFieldKind.PATIENT_PHONE)
                        || !wPhoneExt.equals(nextWorkExtension)) {
                    //new work phone
                    String shown = Objects.toString(PhoneColumn.historyValue(archive.getPhone2()), "");
                    items.add(new DemographicHistoryItem(shown + extensionSuffix(extMap.get("wPhoneExt")),
                            "phone2", archive.getLastUpdateDate()));
                    phone2 = archive.getPhone2();
                    wPhoneExt = nextWorkExtension;
                }

                if (!PhoneColumn.unchanged(cell, nextCell, PhoneFieldKind.PATIENT_PHONE)) {
                    //new cell phone
                    items.add(new DemographicHistoryItem(PhoneColumn.historyValue(nextCell), "cell", archive.getLastUpdateDate()));
                    cell = nextCell;
                }

            }

            ObjectMapper mapper = new ObjectMapper();
            String json = mapper.writeValueAsString(items);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().print(json);
        }


        return null;
    }

    /** "x" and the extension, to follow a phone number in the history, or nothing when the extension is blank. */
    private static String extensionSuffix(DemographicExtArchive ext) {
        String value = historyExtensionValue(ext);
        return value.isEmpty() ? "" : "x" + value;
    }

    /**
     * The country and province lookups serve only the demographic add/edit pages: they answer the same signed-in
     * demographic reader as the other lookups of this action, never an anonymous request. A request without a
     * session is refused before the rights lookup, which would otherwise log the missing identity as an error.
     */
    private void requireDemographicRead(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }

    /** Missing, null and blank extension rows all represent the same cleared value. */
    private static String historyExtensionValue(DemographicExtArchive ext) {
        return ext == null || ext.getValue() == null || ext.getValue().isBlank() ? "" : ext.getValue();
    }

    public String checkForDuplicates(HttpServletRequest request, HttpServletResponse response) {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request),
                "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        String firstName = request.getParameter("firstName");
        String lastName = request.getParameter("lastName");
        Map<String, Object> result = new HashMap<>();

        if (firstName == null || firstName.trim().isEmpty()
                || lastName == null || lastName.trim().isEmpty()) {
            result.put("hasDuplicates", false);
        } else {
            result.put("hasDuplicates", demographicDao.existsByFirstAndLastName(
                    firstName.trim(), lastName.trim()));
        }

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        try {
            objectMapper.writeValue(response.getWriter(), result);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error in checkForDuplicates", e);
        }

        return null;
    }
}
