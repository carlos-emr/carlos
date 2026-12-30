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
 * 
 * Migrated from CXF OAuth2 to ScribeJava OAuth1 implementation.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.carlos.webserv.rest.to.OscarSearchResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.OscarLogManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.model.ProviderSettings;
import io.github.carlos_emr.carlos.utility.AppointmentQuickLinks;
import io.github.carlos_emr.carlos.utility.JsDateSerializer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.web.PatientListApptBean;
import io.github.carlos_emr.carlos.web.PatientListApptItemBean;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ProviderConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.AbstractSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.RestResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ProviderTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestInternalServerErrorException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestNotFoundException;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ProviderTransfer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import io.github.carlos_emr.carlos.utility.LogSafe;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * REST service for provider-related operations using OAuth 1.0a authentication.
 *
 * This service provides endpoints for managing providers, retrieving provider information,
 * and handling provider settings. It uses ScribeJava OAuth1 for authentication.
 */
@Component("ProviderService")
@RequestMapping(value = "/providerService",
        produces = MediaType.APPLICATION_XML_VALUE,
        consumes = MediaType.APPLICATION_JSON_VALUE)
public class ProviderService extends AbstractServiceImpl {

    private static final Logger logger = MiscUtils.getLogger();

    private static final ObjectMapper objectMapper = new ObjectMapper();

    static {
        SimpleModule module = new SimpleModule();
        module.addSerializer(java.sql.Date.class, new JsDateSerializer());
        objectMapper.registerModule(module);
    }

    @Autowired
    ProviderDao providerDao;

    @Autowired
    ProviderManager2 providerManager;

    @Autowired
    OscarLogManager oscarLogManager;

    @Autowired
    DemographicManager demographicManager;

    @Autowired
    SecurityInfoManager securityInfoManager;



    public ProviderService() {
    }

    /**
     * Retrieves all active providers.
     * 
     * @return OscarSearchResponse containing list of providers
     * @deprecated Use getProvidersAsJSON instead
     */
    @GetMapping("/providers")
    @Deprecated
    public OscarSearchResponse<ProviderTransfer> getProviders() {
        try {
            logger.debug("Retrieving active providers");

            OscarSearchResponse<ProviderTransfer> lst = new
                OscarSearchResponse<ProviderTransfer>();

            for (Provider p : visible(getLoggedInInfo(), providerDao.getActiveProviders())) {
                lst.getContent().add(ProviderTransfer.toTransfer(p));
            }
            lst.setTimestamp(new Date());
            lst.setTotal(lst.getContent().size());

            logger.info("Successfully retrieved {} providers", lst.getTotal());
            return lst;
            
        } catch (Exception e) {
            logger.error("Error retrieving providers: {}", e.getMessage(), e);
            throw new RestInternalServerErrorException();
        }
    }

    /**
     * Retrieves all active providers as JSON.
     * 
     * @return AbstractSearchResponse containing list of providers in JSON format
     */
    @GetMapping(value = "/providers_json", produces = MediaType.APPLICATION_JSON_VALUE)
    public AbstractSearchResponse<ProviderTo1> getProvidersAsJSON() {
        try {
            logger.debug("Retrieving active providers as JSON");


            LoggedInInfo loggedInInfo = getLoggedInInfo();
            List<ProviderTo1> providers = new ProviderConverter().getAllAsTransferObjects(loggedInInfo,
                    visible(loggedInInfo, providerDao.getActiveProviders()));

            AbstractSearchResponse<ProviderTo1> response = new AbstractSearchResponse<ProviderTo1>();
            response.setContent(providers);
            response.setTimestamp(new Date());
            response.setTotal(response.getContent().size());

            logger.info("Successfully retrieved {} providers as JSON", response.getTotal());
            return response;
            
        } catch (Exception e) {
            logger.error("Error retrieving providers as JSON: {}", e.getMessage(), e);
            throw new RestInternalServerErrorException();
        }
    }

        /**
         * Retrieves a specific provider by ID.
         *
         * @param id The provider ID
         * @return ProviderTransfer object
         */
        @GetMapping(value = "/provider/{id}",
                produces = {MediaType.APPLICATION_XML_VALUE, MediaType.APPLICATION_JSON_VALUE})
        public ProviderTransfer getProvider(@PathVariable("id") String id) {
            logger.debug("Retrieving provider {}", LogSafe.sanitize(id));

            Provider provider = providerDao.getProvider(id);
            if (provider == null) {
                logger.warn("Provider not found: {}", LogSafe.sanitize(id)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                throw new RestNotFoundException();
            }

            logger.info("Successfully retrieved provider: {}", LogSafe.sanitize(id)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return ProviderTransfer.toTransfer(visible(getLoggedInInfo(), provider));
        }

    /**
     * Retrieves the currently logged-in provider.
     *
     * @return JSON representation of the logged-in provider, or 404 if none
     */
    @GetMapping(value = "/provider/me", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> getLoggedInProvider() {
        try {
            logger.debug("Retrieving logged-in provider");
            Provider provider = getLoggedInInfo().getLoggedInProvider();

            if (provider == null) {
                // build a JSON error payload
                ObjectNode error = objectMapper.createObjectNode();
                error.put("error", "Provider not found");
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                               .contentType(MediaType.APPLICATION_JSON)
                               .body(error.toString());
            }

            // serialize the provider to JSON
            String body = objectMapper.valueToTree(provider).toString();

            logger.info("Successfully retrieved logged-in provider: {}", provider.getProviderNo());
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(body);
        }
        catch (RestHttpException e) {
            throw e;
        }
        catch (Exception e) {
            logger.error("Error retrieving logged-in provider: {}", e.getMessage(), e);
            throw new RestInternalServerErrorException();
        }
    }


    /**
     * Retrieves a provider as JSON by ID.
     *
     * @param id The provider ID
     * @return JSON representation of the provider
     */
    @GetMapping(value = "/providerjson/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    public String getProviderAsJSON(@PathVariable("id") String id) {
        logger.debug("Retrieving provider {} as JSON", LogSafe.sanitize(id));

        Provider provider = providerDao.getProvider(id);
        if (provider == null) {
            logger.warn("Provider not found: {}", LogSafe.sanitize(id)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            throw new RestNotFoundException();
        }

        logger.info("Successfully retrieved provider {} as JSON", LogSafe.sanitize(id)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        return objectMapper.valueToTree(visible(getLoggedInInfo(), provider)).toString();
    }


    @GetMapping("/providers/bad")
    public ResponseEntity<Void> getBadRequest() {
        return ResponseEntity.badRequest().build();
    }

    /**
     * Searches for providers based on criteria.
     *
     * @param json            Search criteria
     * @param startIndex      Starting index for pagination
     * @param itemsToReturn   Number of items to return
     * @return AbstractSearchResponse containing search results
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @PostMapping(value = "/providers/search",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public AbstractSearchResponse<ProviderTo1> search(
        @RequestBody(required = false) ObjectNode json,
        @RequestParam(value = "startIndex", required = false) Integer startIndex,
        @RequestParam(value = "itemsToReturn", required = false) Integer itemsToReturn
    ) {
        try {
            logger.debug("Searching providers");

            // 1) Validate and coerce 'active'
            Boolean active = null;
            if (json.has("active")) {
                JsonNode activeNode = json.get("active");
                if (activeNode.isBoolean()) {
                    active = activeNode.asBoolean();
                } else if (activeNode.isTextual()) {
                    // ASCII-strict on purpose: equalsIgnoreCase() folds Unicode lookalikes,
                    // so "fal\u017Fe" (LATIN SMALL LETTER LONG S) would be accepted as "false"
                    // and silently select inactive providers instead of returning 400.
                    String s = activeNode.asText().trim().toLowerCase(Locale.ROOT);
                    if ("true".equals(s))      active = true;
                    else if ("false".equals(s)) active = false;
                    else throw new RestBadRequestException("Invalid 'active' value");
                } else {
                    throw new RestBadRequestException("'active' must be a boolean");
                }
            }

            // 2) Sanitize 'searchTerm'
            String term = null;
            if (json.has("searchTerm")) {
                term = json.has("searchTerm") ? json.get("searchTerm").asText() : null;
                if (term != null) {
                    term = term.replaceAll("[^\\w\\s\\-\\.]", "").trim();
                    if (term.length() > 100) {
                        throw new RestBadRequestException("Search term too long");
                    }
                }
            }

            // 3) Pagination defaults
            int start = (startIndex == null ? 0 : startIndex);
            int count = (itemsToReturn == null ? 5000 : itemsToReturn);

            // 4) Delegate to manager/DAO using sanitized inputs
            LoggedInInfo loggedInInfo = getLoggedInInfo();
            List<Provider> results = providerManager.search(
                loggedInInfo, term, active, start, count);

            // build response...
            AbstractSearchResponse<ProviderTo1> resp = new AbstractSearchResponse<>();
            resp.setContent(
                new ProviderConverter().getAllAsTransferObjects(loggedInInfo, visible(loggedInInfo, results))
            );
            resp.setTotal(resp.getContent().size());
            return resp;

        } catch (RestHttpException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error searching providers", e);
            throw new RestInternalServerErrorException();
        }
    }


    @GetMapping(value = "/getRecentDemographicsViewed", produces = MediaType.APPLICATION_JSON_VALUE)
    public PatientListApptBean getRecentDemographicsViewed(
            @RequestParam(value = "startIndex", required = false) Integer startIndex,
            @RequestParam(value = "itemsToReturn", required = false) Integer itemsToReturn) {
        List<Object[]> results = oscarLogManager.getRecentDemographicsViewedByProvider(getLoggedInInfo(), getLoggedInInfo().getLoggedInProviderNo(), startIndex, itemsToReturn);

        return convertRecentViewedDemographicsResults(results);
    }

    @GetMapping(value = "/getRecentDemographicsViewedAfterDateIncluded", produces = MediaType.APPLICATION_JSON_VALUE)
    public PatientListApptBean getRecentDemographicsViewed(
            @RequestParam(value = "startIndex", required = false) Integer startIndex,
            @RequestParam(value = "itemsToReturn", required = false) Integer itemsToReturn,
            @RequestParam(value = "date", required = false) String dateStr) {
        Date date = new Date(Long.parseLong(dateStr));
        List<Object[]> results = oscarLogManager.getRecentDemographicsViewedByProviderAfterDateIncluded(getLoggedInInfo(), getLoggedInInfo().getLoggedInProviderNo(), date, startIndex, itemsToReturn);

        return convertRecentViewedDemographicsResults(results);
    }

    private PatientListApptBean convertRecentViewedDemographicsResults(List<Object[]> results) {
        PatientListApptBean response = new PatientListApptBean();

        for (Object[] r : results) {
            Demographic d = demographicManager.getDemographic(getLoggedInInfo(), (Integer) r[0]);
            if (d != null) {
                PatientListApptItemBean item = new PatientListApptItemBean();
                item.setDemographicNo((Integer) r[0]);
                item.setDate((Date) r[1]);
                item.setName(d.getFormattedName());
                response.getPatients().add(item);
            }
        }

        return response;
    }

    @GetMapping(value = "/getActiveTeams", produces = MediaType.APPLICATION_JSON_VALUE)
    public AbstractSearchResponse<String> getActiveTeams() {
        // Team names feed the schedule's team filter; every booking role holds the appointment right.
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)) {
            throw new RestForbiddenException("missing required sec object (_appointment)");
        }
        List<String> teams = providerManager.getActiveTeams(loggedInInfo);

        AbstractSearchResponse<String> response = new AbstractSearchResponse<String>();

        response.setContent(teams);
        response.setTotal(response.getContent().size());
        return response;
    }

    @GetMapping(value = "/settings/get", produces = MediaType.APPLICATION_JSON_VALUE)
    public AbstractSearchResponse<ProviderSettings> getProviderSettings() {
        AbstractSearchResponse<ProviderSettings> response = new AbstractSearchResponse<ProviderSettings>();

        ProviderSettings settings = providerManager.getProviderSettings(getLoggedInInfo(), getLoggedInInfo().getLoggedInProviderNo());
        List<ProviderSettings> content = new ArrayList<ProviderSettings>();
        content.add(settings);
        response.setContent(content);
        response.setTotal(1);
        return response;
    }

    @PostMapping(value = "/settings/{providerNo}/save",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public RestResponse<String> saveProviderSettings(@RequestBody(required = false) ProviderSettings json,
            @PathVariable("providerNo") String providerNo) {
        // Prevent horizontal privilege escalation: a provider may only save their OWN settings. Without
        // this check any authenticated provider could rewrite another provider's preferences by passing
        // an arbitrary providerNo in the path. The GET sibling (/settings/get) is likewise scoped to the
        // session provider; cross-provider editing, if ever needed, belongs behind an explicit admin
        // endpoint. The full settings payload is no longer logged.
        String sessionProviderNo = getLoggedInInfo().getLoggedInProviderNo();
        if (providerNo == null || !providerNo.equals(sessionProviderNo)) {
            throw new RestForbiddenException("provider settings may only be saved for the authenticated provider");
        }
        if (json == null || !io.github.carlos_emr.carlos.utility.ConsultationWarningPeriod
                .isValid(json.getConsultationTimePeriodWarning())) {
            throw new RestBadRequestException("Invalid consultation warning period in months");
        }
        if (!AppointmentQuickLinks.validFormat(json.getAppointmentScreenQuickLinks())) {
            throw new RestBadRequestException("Invalid appointment quick link: use a web or local address of at most "
                    + ProviderPreference.QuickLink.URL_MAX_LENGTH + " characters and a name of at most "
                    + ProviderPreference.QuickLink.NAME_MAX_LENGTH);
        }
        if (!ProviderExt.signatureFits(json.getSignature())) {
            throw new RestBadRequestException("The signature is longer than "
                    + ProviderExt.SIGNATURE_MAX_LENGTH + " characters");
        }
        if (!ProviderPreference.defaultDxCodeFits(json.getDefaultDxCode())) {
            throw new RestBadRequestException("The default diagnostic code is longer than "
                    + ProviderPreference.DEFAULT_DX_CODE_MAX_LENGTH + " characters");
        }
        try {
            providerManager.updateProviderSettings(getLoggedInInfo(), providerNo, json);
        } catch (ProviderManager2.QuickLinkHttpsRequiredException refused) {
            throw RestHttpException.json(400, RestResponse.errorResponse(refused.getMessage()));
        }
        return RestResponse.successResponse(null);
    }

    @GetMapping(value = "/suggestProviderNo", produces = MediaType.APPLICATION_JSON_VALUE)
    public RestResponse<String> suggestProviderNo() {
        // A helper for adding a provider, which is an administrative task.
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)) {
            throw new RestForbiddenException("missing required sec object (_admin)");
        }
        List<Provider> providers = providerManager.getProviders(loggedInInfo, null);
        List<Integer> providerList = new ArrayList<Integer>();
        for (Provider h : providers) {
            try {
                String pn = h.getProviderNo();
                providerList.add(Integer.valueOf(pn));
            } catch (
                    Exception e) {/*empty*/} /*No need to do anything. Just want to avoid a NumberFormatException from provider numbers with alphanumeric Characters*/
        }

        String suggestProviderNo = "";
        for (Integer i = 1; i < 1000000; i++) {
            if (!providerList.contains(i)) {
                suggestProviderNo = i.toString();
                break;
            }
        }


        return RestResponse.successResponse(suggestProviderNo);
    }


    /**
     * The providers as this caller may see them: a provider's whole record goes to that provider and
     * to holders of the administrative read right; everyone else gets {@link #summaryOf(Provider)}.
     * A whole record includes its billing identifiers, as it always did; no billing right is consulted.
     */
    private List<Provider> visible(LoggedInInfo loggedInInfo, List<Provider> providers) {
        boolean admin = securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null);
        Provider caller = loggedInInfo.getLoggedInProvider();
        String self = caller == null ? null : caller.getProviderNo();
        List<Provider> visible = new ArrayList<Provider>(providers.size());
        for (Provider provider : providers) {
            visible.add(admin || (self != null && self.equals(provider.getProviderNo())) ? provider : summaryOf(provider));
        }
        return visible;
    }

    private Provider visible(LoggedInInfo loggedInInfo, Provider provider) {
        return visible(loggedInInfo, List.of(provider)).get(0);
    }

    /**
     * What a provider picker or a schedule list shows: number, names, specialty, status, team and
     * type. Contact, billing, licence and personal details stay with the whole record.
     */
    static Provider summaryOf(Provider provider) {
        Provider summary = new Provider();
        summary.setProviderNo(provider.getProviderNo());
        summary.setFirstName(provider.getFirstName());
        summary.setLastName(provider.getLastName());
        summary.setSpecialty(provider.getSpecialty());
        summary.setStatus(provider.getStatus());
        summary.setTeam(provider.getTeam());
        summary.setProviderType(provider.getProviderType());
        // ProviderConverter fills ProviderTo1.providerType from providerActivity.
        summary.setProviderActivity(provider.getProviderActivity());
        summary.setLastUpdateDate(null);
        return summary;
    }
}
