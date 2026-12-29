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
package io.github.carlos_emr.carlos.fax.action;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.form.JSONUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.util.List;

/**
 * GET-only JSON autocomplete endpoint returning combined specialist, provider and pharmacy fax recipients.
 *
 * <p>Requires {@code _fax} read privilege. Returns up to {@value #MAX_RESULTS} results, filled in
 * that order: specialists first, then active providers with a {@code faxnumber} user property,
 * then pharmacies, each source using only the rows the earlier ones left.
 *
 * <p>Response shape per item:
 * <ul>
 *   <li>{@code name} – display name (specialist and provider: "Last, First", or whichever part is
 *       present; pharmacy: "Name (City)")</li>
 *   <li>{@code fax}  – fax number string</li>
 *   <li>{@code badge} – label for the Bootstrap badge (specialist: service description, or
 *       "Specialist" when blank; provider: "Provider"; pharmacy: "pharmacy")</li>
 *   <li>{@code type} – "SPECIALIST", "PROVIDER" or "PHARMACY"</li>
 * </ul>
 *
 * <p>Specialist entries respect {@code hideFromView}: specialists with that flag set are excluded.
 * A specialist enrolled in multiple services produces one entry per matching service, each with
 * its own service-description badge.
 *
 * @since 2026-06
 */
@PageController
public class FaxRecipientSearchController extends PageSupport {

    private static final Logger logger = MiscUtils.getLogger();
    private static final int MAX_RESULTS = 20;

    // transient: ActionSupport is Serializable but these Spring collaborators are not, and a
    // Struts action is built fresh per request, so none of them is state worth carrying.
    private final transient SecurityInfoManager securityInfoManager;
    private final transient PharmacyInfoDao pharmacyInfoDao;
    private final transient ServiceSpecialistsDao serviceSpecialistsDao;
    private final transient ProviderDao providerDao;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Constructor-injected by the Struts Spring object factory. */
    public FaxRecipientSearchController(SecurityInfoManager securityInfoManager, PharmacyInfoDao pharmacyInfoDao,
                                     ServiceSpecialistsDao serviceSpecialistsDao, ProviderDao providerDao) {
        this.securityInfoManager = securityInfoManager;
        this.pharmacyInfoDao = pharmacyInfoDao;
        this.serviceSpecialistsDao = serviceSpecialistsDao;
        this.providerDao = providerDao;
    }

    @RequestMapping(path = "/fax/SearchFaxRecipient", method = {RequestMethod.GET, RequestMethod.POST})
    // Sonar flags the constant NONE return. That is the contract for a direct-response action:
    // this endpoint writes JSON itself, and any named result would resolve to a JSP forward that
    // corrupts the response body. Status codes carry the outcome instead.
    @SuppressWarnings("java:S3516") // direct-response action: NONE on every branch is mandatory
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        if (!"GET".equals(request.getMethod())) {
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            response.setHeader("Allow", "GET");
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", "r", null)) {
            // Return 403 JSON rather than throwing SecurityException: this is a
            // JSON-only autocomplete endpoint with no Struts exception mapping, so
            // an uncaught exception would bubble as a 500 HTML response that the
            // JS caller cannot parse. Standard page actions should throw instead.
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            JSONUtil.jsonResponse(response, objectMapper.createArrayNode().toString());
            return NONE;
        }

        String term = StringUtils.trimToEmpty(request.getParameter("term"));
        if (term.length() < 2) {
            JSONUtil.jsonResponse(response, objectMapper.createArrayNode().toString());
            return NONE;
        }

        ArrayNode results = objectMapper.createArrayNode();
        try {
            addSpecialistResults(term, results);
            addProviderResults(term, results);
            addPharmacyResults(term, results);
        } catch (RuntimeException failure) {
            logger.warn("Fax recipient directory lookup failed ({})", failure.getClass().getSimpleName());
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            JSONUtil.jsonResponse(response, objectMapper.createArrayNode().toString());
            return NONE;
        }

        JSONUtil.jsonResponse(response, results.toString());
        return NONE;
    }

    private void addProviderResults(String term, ArrayNode results) {
        int remaining = MAX_RESULTS - results.size();
        if (remaining <= 0) return;
        for (Object[] row : providerDao.searchFaxRecipients(term, remaining)) {
            Provider provider = (Provider) row[0];
            ObjectNode item = objectMapper.createObjectNode();
            item.put("name", displayName(provider.getLastName(), provider.getFirstName()));
            // The query filters on TRIM(value); return the same trimmed number it matched on.
            item.put("fax", StringUtils.trimToEmpty((String) row[1]));
            item.put("badge", "Provider");
            item.put("type", "PROVIDER");
            results.add(item);
        }
    }

    /**
     * Joins a specialist's name parts without rendering the word "null".
     *
     * <p>{@code lName} is nullable in the schema and {@code setLastName} trims blanks to null, so
     * a directory-imported organisation row commonly has only a first name. Concatenating it
     * unguarded put the literal string "null" in the picker, and because the chosen name is
     * submitted with the cover page and set verbatim on the FaxJob, it was printed on the sheet
     * faxed to the external site.
     */
    private static String displayName(String lastName, String firstName) {
        String last = StringUtils.trimToEmpty(lastName);
        String first = StringUtils.trimToEmpty(firstName);
        if (last.isEmpty()) {
            return first;
        }
        return first.isEmpty() ? last : last + ", " + first;
    }

    /**
     * Appends specialist-with-service rows matching the keyword. One entry per (specialist, service)
     * tuple. Specialists without any service enrollment are not included here.
     */
    private void addSpecialistResults(String term, ArrayNode results) {
        int remaining = MAX_RESULTS - results.size();
        if (remaining <= 0) return;
        try {
            List<Object[]> rows = serviceSpecialistsDao.searchSpecialistsWithService(term, remaining);
            for (Object[] row : rows) {
                ProfessionalSpecialist spec = (ProfessionalSpecialist) row[0];
                String serviceDesc = (String) row[1];

                if (StringUtils.isBlank(spec.getFaxNumber())) continue;

                ObjectNode item = objectMapper.createObjectNode();
                item.put("name", displayName(spec.getLastName(), spec.getFirstName()));
                item.put("fax", spec.getFaxNumber());
                item.put("badge", StringUtils.defaultIfBlank(serviceDesc, "Specialist"));
                item.put("type", "SPECIALIST");
                results.add(item);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Specialist directory unavailable", e);
        }
    }

    /**
     * Appends active pharmacy entries whose name or address matches the keyword.
     */
    private void addPharmacyResults(String term, ArrayNode results) {
        int remaining = MAX_RESULTS - results.size();
        if (remaining <= 0) return;
        try {
            // Matches keyword against name/address, "" accepts any city. The DAO returns only
            // pharmacies that have a fax number, so the row cap is spent entirely on usable
            // recipients rather than on entries the picker would have to discard.
            List<PharmacyInfo> pharmacies = pharmacyInfoDao.searchFaxablePharmacies(term, "", remaining);
            for (PharmacyInfo ph : pharmacies) {
                String displayName = StringUtils.defaultIfBlank(ph.getName(), "Unknown Pharmacy");
                String city = StringUtils.trimToEmpty(ph.getCity());
                if (!city.isEmpty()) {
                    displayName = displayName + " (" + city + ")";
                }

                ObjectNode item = objectMapper.createObjectNode();
                item.put("name", displayName);
                item.put("fax", ph.getFax());
                item.put("badge", "pharmacy");
                item.put("type", "PHARMACY");
                results.add(item);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Pharmacy directory unavailable", e);
        }
    }
}
