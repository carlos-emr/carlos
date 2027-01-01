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
package io.github.carlos_emr.carlos.webserv.rest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormReportToolDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.PreventionReport;
import io.github.carlos_emr.carlos.commn.dao.PreventionReportDao;
import io.github.carlos_emr.carlos.commn.model.DemographicSets;
import io.github.carlos_emr.carlos.commn.model.EFormReportTool;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DemographicSetsManager;
import io.github.carlos_emr.carlos.managers.EFormReportToolManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prev.reports.Report;
import io.github.carlos_emr.carlos.prev.reports.ReportBuilder;
import io.github.carlos_emr.carlos.report.data.AgeMonthsParser;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.web.PatientListApptBean;
import io.github.carlos_emr.carlos.web.PatientListApptItemBean;
import io.github.carlos_emr.carlos.webserv.rest.conversion.EFormReportToolConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.AbstractSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.RestResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.EFormReportToolTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MenuItemTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PreventionSearchTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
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

@Component
@RequestMapping(value = "/reporting", consumes = MediaType.APPLICATION_JSON_VALUE)
public class ReportingService extends AbstractServiceImpl {
    private static Logger logger = MiscUtils.getLogger();

    /** Shared, thread-safe ObjectMapper (safe after configuration). */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    //private static final Logger logger = MiscUtils.getLogger();

    @Autowired
    DemographicSetsManager demographicSetsManager;

    @Autowired
    DemographicManager demographicManager;

    @Autowired
    EFormReportToolManager eformReportToolManager;

    @Autowired
    private EFormDao eformDao;

    @Autowired
    PreventionReportDao preventionReportDao;

    @Autowired
    SecurityInfoManager securityInfoManager;

    @Autowired
    private OscarAppointmentDao appointmentDao;

    @Autowired
    private BillingONCHeader1Dao billingONCHeader1Dao;

    @Autowired
    private ProviderDao providerDao;

    @Autowired
    private FormsDao formsDao;

    @Autowired
    private DemographicArchiveDao demographicArchiveDao;

    /**
     * Security objects gating this service's three sub-resources. They are deliberately
     * distinct: demographic-set queries belong to the general reporting module ({@code _report},
     * matching {@code PatientSetController}); the eForm report tool is an admin utility
     * ({@code _admin.eformreporttool}, already enforced by {@code EFormReportToolManager} — the
     * checks here are defense-in-depth at the REST entry point); and prevention reports belong to
     * the prevention module ({@code _prevention}, matching the page that hosts them,
     * {@code PreventionReporting.jsp}). See issue #2798.
     */
    private static final String SECOBJ_REPORT = "_report";
    private static final String SECOBJ_EFORM_REPORT_TOOL = "_admin.eformreporttool";
    private static final String SECOBJ_PREVENTION = "_prevention";

    @GetMapping(value = "/demographicSets/list", produces = MediaType.APPLICATION_JSON_VALUE)
    public AbstractSearchResponse<String> listDemographicSets() {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_REPORT, "r", null)) {
            throw new SecurityException("missing required sec object (" + SECOBJ_REPORT + ")");
        }
        AbstractSearchResponse<String> response = new AbstractSearchResponse<String>();

        response.setContent(demographicSetsManager.getNames(getLoggedInInfo()));
        response.setTotal(response.getContent().size());

        return (response);
    }

    /**
     * Returns the rows of the named patient set that the caller may see, the name given in the
     * path. A set whose name holds a character the path cannot carry, such as a literal {@code %}
     * (whose {@code %25} escape {@code CanonicalRequestPathFilter} refuses) or a {@code /}, is read
     * with {@link #getDemographicSetByQueryName(String)} instead.
     *
     * @param name the patient-set name
     * @return the permitted rows and their count
     */
    @GetMapping(value = "/demographicSets/demographicSet/{name}", produces = MediaType.APPLICATION_JSON_VALUE)
    @org.springframework.transaction.annotation.Transactional(readOnly = true,
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public AbstractSearchResponse<DemographicSets> getDemographicSetByName(@PathVariable("name") String name) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_REPORT, "r", null)) {
            throw new SecurityException("missing required sec object (" + SECOBJ_REPORT + ")");
        }
        return demographicSetResponse(name);
    }

    /**
     * Returns the rows of the named patient set that the caller may see, the name given as the
     * {@code name} query parameter. Set names are free text, as {@link #listDemographicSets()}
     * lists them, and the query string carries any of them: unlike the path, it is not judged by
     * {@code CanonicalRequestPathFilter}. Same report privilege and per-patient filtering as the
     * path form.
     *
     * @param name the patient-set name; missing or empty answers 400
     * @return the permitted rows and their count
     */
    @GetMapping(value = "/demographicSets/demographicSet", produces = MediaType.APPLICATION_JSON_VALUE)
    @org.springframework.transaction.annotation.Transactional(readOnly = true,
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public AbstractSearchResponse<DemographicSets> getDemographicSetByQueryName(
            @RequestParam(value = "name", required = false) String name) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_REPORT, "r", null)) {
            throw new SecurityException("missing required sec object (" + SECOBJ_REPORT + ")");
        }
        if (name == null || name.isEmpty()) {
            throw new RestBadRequestException("name is required");
        }
        return demographicSetResponse(name);
    }

    private AbstractSearchResponse<DemographicSets> demographicSetResponse(String name) {
        AbstractSearchResponse<DemographicSets> response = new AbstractSearchResponse<DemographicSets>();

        var permitted = authorizedDemographicSet(name);
        response.setContent(permitted.rows());
        response.setTotal(permitted.total());

        return (response);
    }

    @PostMapping(value = "/demographicSets/patientList",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    // Name enrichment may synchronously audit a health-care-team lookup when
    // the patient has no MRP. Keep that audit in this request's transaction.
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class,
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public PatientListApptBean getAsPatientList(@RequestBody(required = false) JsonNode json) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_REPORT, "r", null)) {
            throw new SecurityException("missing required sec object (" + SECOBJ_REPORT + ")");
        }

        PatientListApptBean response = new PatientListApptBean();

        if (json.has("name") && json.get("name").asText().length() > 0) {

            for (DemographicSets demographicSet : authorizedDemographicSet(json.get("name").asText()).rows()) {
                PatientListApptItemBean item = new PatientListApptItemBean();
                item.setDemographicNo(demographicSet.getDemographicNo());
                item.setName(demographicManager.getDemographicFormattedName(getLoggedInInfo(), item.getDemographicNo()));
                response.getPatients().add(item);
            }
        }

        return (response);
    }

    private io.github.carlos_emr.carlos.webserv.rest.util.PatientApiPages.Page<DemographicSets> authorizedDemographicSet(String name) {
        return io.github.carlos_emr.carlos.webserv.rest.util.PatientApiPages.read(
                getLoggedInInfo(), securityInfoManager, SECOBJ_REPORT, 0, 0,
                (offset, limit) -> demographicSetsManager.getByNamePage(getLoggedInInfo(), name, offset, limit),
                DemographicSets::getDemographicNo, DemographicSets::getId, "_demographic");
    }

    /**
     * EFromReportTool is a utility for taking a snapshot of key-value pair data from saved eforms
     * to a new table for easier querying. need _admin.eformreporttool sec object.
     *
     * @return
     */
    @GetMapping(value = "/eformReportTool/list", produces = MediaType.APPLICATION_JSON_VALUE)
    public AbstractSearchResponse<EFormReportToolTo1> eformReportToolList() {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_EFORM_REPORT_TOOL, "r", null)) {
            throw new SecurityException("missing required sec object (" + SECOBJ_EFORM_REPORT_TOOL + ")");
        }

        List<EFormReportTool> results = eformReportToolManager.findAll(getLoggedInInfo(), 0, EFormReportToolDao.MAX_LIST_RETURN_SIZE);

        EFormReportToolConverter converter = new EFormReportToolConverter(true, true, eformDao, eformReportToolManager);

        AbstractSearchResponse<EFormReportToolTo1> response = new AbstractSearchResponse<EFormReportToolTo1>();

        response.setContent(converter.getAllAsTransferObjects(getLoggedInInfo(), results));
        response.setTotal(response.getContent().size());

        return (response);
    }


    @PostMapping(value = "/eformReportTool/add",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public RestResponse<String> addEFormReportTool(@RequestBody(required = false) EFormReportToolTo1 json) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_EFORM_REPORT_TOOL, "w", null)) {
            return RestResponse.errorResponse("Access Denied");
        }

        if (StringUtils.isEmpty(json.getName()) || json.getEformId() == 0) {
            return RestResponse.errorResponse("Need required fields");
        }

        EFormReportToolConverter converter = new EFormReportToolConverter();

        try {
            eformReportToolManager.addNew(getLoggedInInfo(), converter.getAsDomainObject(getLoggedInInfo(), json));
        } catch (IllegalArgumentException e) {
            return RestResponse.errorResponse(e.getMessage());
        }

        return RestResponse.successResponse(null);
    }

    @PostMapping(value = "/eformReportTool/populate",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public RestResponse<String> populateEFormReportTool(@RequestBody(required = false) EFormReportToolTo1 json) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_EFORM_REPORT_TOOL, "w", null)) {
            return RestResponse.errorResponse("Access Denied");
        }

        eformReportToolManager.populateReportTable(getLoggedInInfo(), json.getId());

        return RestResponse.successResponse(null);
    }


    @PostMapping(value = "/eformReportTool/remove",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public RestResponse<String> removeEFormReportTool(@RequestBody(required = false) EFormReportToolTo1 json) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_EFORM_REPORT_TOOL, "w", null)) {
            return RestResponse.errorResponse("Access Denied");
        }

        eformReportToolManager.remove(getLoggedInInfo(), json.getId());

        return RestResponse.successResponse(null);
    }

    @PostMapping(value = "/eformReportTool/markLatest",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public RestResponse<String> markLatestEFormReportTool(@RequestBody(required = false) EFormReportToolTo1 json) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_EFORM_REPORT_TOOL, "w", null)) {
            return RestResponse.errorResponse("Access Denied");
        }

        eformReportToolManager.markLatest(getLoggedInInfo(), json.getId());

        return RestResponse.successResponse(null);
    }


    @PostMapping(value = "/preventionReport/saveNew",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public RestResponse<String> saveNewPreventionReport(@RequestBody(required = false) PreventionSearchTo1 preventionSearch) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_PREVENTION, "w", null)) {
            return RestResponse.errorResponse("Access Denied");
        }
        try {
            if (preventionSearch == null) {
                return RestResponse.errorResponse("Invalid age criterion");
            }
            AgeMonthsParser.requireAgeBound(preventionSearch.getAge1());
            AgeMonthsParser.requireAgeBound(preventionSearch.getAge2());
        } catch (IllegalArgumentException invalidAge) {
            return RestResponse.errorResponse("Invalid age criterion");
        }
        ObjectMapper mapper = OBJECT_MAPPER;
        try {
            String jsonStr = mapper.writeValueAsString(preventionSearch);
            PreventionReport pr = new PreventionReport();
            pr.setReportName(preventionSearch.getReportName());
            pr.setJson(jsonStr);
            pr.setProviderNo(getLoggedInInfo().getLoggedInProviderNo());
            pr.setUuid(UUID.randomUUID().toString());
            preventionReportDao.persist(pr);
            return RestResponse.successResponse("" + pr.getId());
        } catch (Exception e) {
            logger.error("Error saving prevention report", e);
            return RestResponse.errorResponse("Error saving prevention report");
        }
    }

    @GetMapping(value = "/preventionReport/getList",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public List<MenuItemTo1> getPreventionReports() {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_PREVENTION, "r", null)) {
            throw new SecurityException("missing required sec object (" + SECOBJ_PREVENTION + ")");
        }
        List<MenuItemTo1> returnList = new ArrayList<MenuItemTo1>();
        List<PreventionReport> list = preventionReportDao.getPreventionReports();
        for (PreventionReport pr : list) {
            MenuItemTo1 item = new MenuItemTo1();
            item.setId(pr.getId());
            item.setLabel("(" + pr.getId() + ") " + pr.getReportName());
            returnList.add(item);
        }

        return (returnList);
    }


    /**
     * Runs the prevention report for the given parsed search config. Overridable so unit tests can
     * exercise the success and empty-result paths without invoking {@link ReportBuilder}.
     */
    protected Report buildPreventionReport(LoggedInInfo loggedInInfo, String providerNo, PreventionSearchTo1 search) {
        try {
            return new ReportBuilder(demographicManager, appointmentDao, billingONCHeader1Dao, providerDao,
                    formsDao, securityInfoManager, demographicArchiveDao).runReport(loggedInInfo, providerNo, search);
        } catch (io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException review) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.CONFLICT)
                    .contentType(MediaType.TEXT_PLAIN)
                    .body("Prevention timing requires review before this report can run."));
        }
    }

    @PostMapping(value = "/preventionReport/runReport/{id}",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> runPreventionReport(@PathVariable("id") Integer id,
            @RequestBody(required = false) JsonNode jSONObject) { // will need to change providers to an ojbect
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_PREVENTION, "r", null)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("{\"Error\":\"Access Denied\"}");
        }
        Report report = null;
        //Next thing to do is to save the JSON object to the database
        String providerNo = jSONObject.has("providerNo") ? jSONObject.get("providerNo").asText() : "";

        if (StringUtils.isEmpty(providerNo)) {
            providerNo = getLoggedInInfo().getLoggedInProviderNo();
        }

        PreventionReport pr = preventionReportDao.find(id);
        if (pr == null) {
            logger.warn("Prevention report not found id={}", id);
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("{\"Error\":\"Prevention report not found\"}");
        }
        ObjectMapper mapper = OBJECT_MAPPER;
        try {
            if (logger.isDebugEnabled()) {
                String reportJson = pr.getJson();
                logger.debug("Loaded prevention report id={} jsonLength={}", id,
                        reportJson != null ? reportJson.length() : 0);
            }
            PreventionSearchTo1 preventionSearchTo1 = mapper.readValue(pr.getJson(), PreventionSearchTo1.class);
            report = buildPreventionReport(getLoggedInInfo(), providerNo, preventionSearchTo1);
            if (!pr.isActive()) {
                report.setActive(false);
            }
        } catch (RestHttpException response) {
            throw response;
        } catch (Exception e) {
            logger.error("Error running prevention report id={} trace={}", id,
                    io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(e));
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("{\"Error\":\"Error building report\"}");
        }

        if (report == null) {
            logger.warn("Prevention report build returned no result id={}", id);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("{\"Error\":\"Error building report\"}");
        }
        return ResponseEntity.ok(report);
    }

    @PostMapping(value = "/preventionReport/getReport/{id}",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> getPreventionReport(@PathVariable("id") Integer id,
            @RequestBody(required = false) JsonNode jSONObject) { // will need to change providers to an ojbect
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_PREVENTION, "r", null)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("{\"Error\":\"Access Denied\"}");
        }
        PreventionReport pr = preventionReportDao.find(id);
        if (pr == null) {
            logger.warn("Prevention report not found id={}", id);
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("{\"Error\":\"Prevention report not found\"}");
        }
        // json is a nullable column; readValue((String) null, ...) throws an unchecked
        // IllegalArgumentException that the narrow catch below would NOT handle, so guard it here.
        String reportJson = pr.getJson();
        if (reportJson == null) {
            logger.warn("Prevention report has no JSON payload id={}", id);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("{\"Error\":\"Error get Search Config\"}");
        }
        ObjectMapper mapper = OBJECT_MAPPER;
        try {
            if (logger.isDebugEnabled()) {
                logger.debug("Loaded prevention report id={} jsonLength={}", id, reportJson.length());
            }
            PreventionSearchTo1 preventionSearchTo1 = mapper.readValue(reportJson, PreventionSearchTo1.class);
            return ResponseEntity.ok(preventionSearchTo1);
        } catch (JsonProcessingException e) {
            // Intentionally narrower than runPreventionReport's catch(Exception): the only
            // non-Jackson failure here (null JSON) is guarded above, and readValue(String, Class)
            // reports parse/mapping problems as JsonProcessingException, so a broad catch would
            // only mask unrelated runtime bugs.
            logger.error("Error parsing prevention report JSON id={} trace={}", id,
                    io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(e));
        }

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("{\"Error\":\"Error get Search Config\"}");
    }

    @PostMapping(value = "/preventionReport/dectivateReport/{id}",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> getPreventionReport(@PathVariable("id") Integer id) { // will need to change providers to an ojbect
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_PREVENTION, "w", null)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("{\"Error\":\"Access Denied\"}");
        }
        PreventionReport pr = preventionReportDao.find(id);
        if (pr == null) {
            logger.warn("Prevention report not found id={}", id);
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("{\"Error\":\"Prevention report not found\"}");
        }
        pr.setActive(false);
        preventionReportDao.merge(pr);

        return ResponseEntity.ok("{\"Message\":\"report deactivated\"}");
    }


}
