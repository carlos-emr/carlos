/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.EFormReportToolDao;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Path("/reporting/")
@Component
@Consumes(MediaType.APPLICATION_JSON)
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
    PreventionReportDao preventionReportDao;

    @Autowired
    SecurityInfoManager securityInfoManager;

    /**
     * Security objects gating this service's three sub-resources. They are deliberately
     * distinct: demographic-set queries belong to the general reporting module ({@code _report},
     * matching {@code DemographicSetEdit2Action}); the eForm report tool is an admin utility
     * ({@code _admin.eformreporttool}, already enforced by {@code EFormReportToolManager} — the
     * checks here are defense-in-depth at the REST entry point); and prevention reports belong to
     * the prevention module ({@code _prevention}, matching the page that hosts them,
     * {@code PreventionReporting.jsp}). See issue #2798.
     */
    private static final String SECOBJ_REPORT = "_report";
    private static final String SECOBJ_EFORM_REPORT_TOOL = "_admin.eformreporttool";
    private static final String SECOBJ_PREVENTION = "_prevention";

    @GET
    @Path("/demographicSets/list")
    @Produces("application/json")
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
    @GET
    @Path("/demographicSets/demographicSet/{name}")
    @Produces("application/json")
    @org.springframework.transaction.annotation.Transactional(readOnly = true,
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public AbstractSearchResponse<DemographicSets> getDemographicSetByName(@PathParam("name") String name) {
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
    @GET
    @Path("/demographicSets/demographicSet")
    @Produces("application/json")
    @org.springframework.transaction.annotation.Transactional(readOnly = true,
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public AbstractSearchResponse<DemographicSets> getDemographicSetByQueryName(@QueryParam("name") String name) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_REPORT, "r", null)) {
            throw new SecurityException("missing required sec object (" + SECOBJ_REPORT + ")");
        }
        if (name == null || name.isEmpty()) {
            throw new BadRequestException("name is required");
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

    @POST
    @Path("/demographicSets/patientList")
    @Produces("application/json")
    @Consumes("application/json")
    // Name enrichment may synchronously audit a health-care-team lookup when
    // the patient has no MRP. Keep that audit in this request's transaction.
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class,
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public PatientListApptBean getAsPatientList(JsonNode json) {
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
    @GET
    @Path("/eformReportTool/list")
    @Produces("application/json")
    public AbstractSearchResponse<EFormReportToolTo1> eformReportToolList() {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_EFORM_REPORT_TOOL, "r", null)) {
            throw new SecurityException("missing required sec object (" + SECOBJ_EFORM_REPORT_TOOL + ")");
        }

        List<EFormReportTool> results = eformReportToolManager.findAll(getLoggedInInfo(), 0, EFormReportToolDao.MAX_LIST_RETURN_SIZE);

        EFormReportToolConverter converter = new EFormReportToolConverter(true, true);

        AbstractSearchResponse<EFormReportToolTo1> response = new AbstractSearchResponse<EFormReportToolTo1>();

        response.setContent(converter.getAllAsTransferObjects(getLoggedInInfo(), results));
        response.setTotal(response.getContent().size());

        return (response);
    }


    @POST
    @Path("/eformReportTool/add")
    @Produces("application/json")
    @Consumes("application/json")
    public RestResponse<String> addEFormReportTool(EFormReportToolTo1 json) {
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

    @POST
    @Path("/eformReportTool/populate")
    @Produces("application/json")
    @Consumes("application/json")
    public RestResponse<String> populateEFormReportTool(EFormReportToolTo1 json) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_EFORM_REPORT_TOOL, "w", null)) {
            return RestResponse.errorResponse("Access Denied");
        }

        eformReportToolManager.populateReportTable(getLoggedInInfo(), json.getId());

        return RestResponse.successResponse(null);
    }


    @POST
    @Path("/eformReportTool/remove")
    @Produces("application/json")
    @Consumes("application/json")
    public RestResponse<String> removeEFormReportTool(EFormReportToolTo1 json) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_EFORM_REPORT_TOOL, "w", null)) {
            return RestResponse.errorResponse("Access Denied");
        }

        eformReportToolManager.remove(getLoggedInInfo(), json.getId());

        return RestResponse.successResponse(null);
    }

    @POST
    @Path("/eformReportTool/markLatest")
    @Produces("application/json")
    @Consumes("application/json")
    public RestResponse<String> markLatestEFormReportTool(EFormReportToolTo1 json) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_EFORM_REPORT_TOOL, "w", null)) {
            return RestResponse.errorResponse("Access Denied");
        }

        eformReportToolManager.markLatest(getLoggedInInfo(), json.getId());

        return RestResponse.successResponse(null);
    }


    @POST
    @Path("/preventionReport/saveNew")
    @Produces("application/json")
    @Consumes("application/json")
    public RestResponse<String> saveNewPreventionReport(PreventionSearchTo1 preventionSearch) {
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

    @GET
    @Path("/preventionReport/getList")
    @Produces("application/json")
    @Consumes("application/json")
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
     * exercise the success and empty-result paths without initializing {@link ReportBuilder}, whose
     * static dependencies (resolved via {@code SpringUtils}) require a running Spring context.
     */
    protected Report buildPreventionReport(LoggedInInfo loggedInInfo, String providerNo, PreventionSearchTo1 search) {
        try {
            return new ReportBuilder().runReport(loggedInInfo, providerNo, search);
        } catch (io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException review) {
            throw new jakarta.ws.rs.WebApplicationException(jakarta.ws.rs.core.Response.status(409)
                    .type(jakarta.ws.rs.core.MediaType.TEXT_PLAIN_TYPE)
                    .entity("Prevention timing requires review before this report can run.").build());
        }
    }

    @POST
    @Path("/preventionReport/runReport/{id}")
    @Produces("application/json")
    @Consumes("application/json")
    public jakarta.ws.rs.core.Response runPreventionReport(@PathParam("id") Integer id, JsonNode jSONObject) { // will need to change providers to an ojbect
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_PREVENTION, "r", null)) {
            return jakarta.ws.rs.core.Response.status(jakarta.ws.rs.core.Response.Status.FORBIDDEN)
                    .entity("{\"Error\":\"Access Denied\"}").build();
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
            return jakarta.ws.rs.core.Response.status(404)
                    .entity("{\"Error\":\"Prevention report not found\"}").build();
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
        } catch (jakarta.ws.rs.WebApplicationException response) {
            throw response;
        } catch (Exception e) {
            logger.error("Error running prevention report id={} trace={}", id,
                    io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(e));
            return jakarta.ws.rs.core.Response.status(500).entity("{\"Error\":\"Error building report\"}").build();
        }

        if (report == null) {
            logger.warn("Prevention report build returned no result id={}", id);
            return jakarta.ws.rs.core.Response.status(500)
                    .entity("{\"Error\":\"Error building report\"}").build();
        }
        return jakarta.ws.rs.core.Response.ok(report).build();
    }

    @POST
    @Path("/preventionReport/getReport/{id}")
    @Produces("application/json")
    @Consumes("application/json")
    public jakarta.ws.rs.core.Response getPreventionReport(@PathParam("id") Integer id, JsonNode jSONObject) { // will need to change providers to an ojbect
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_PREVENTION, "r", null)) {
            return jakarta.ws.rs.core.Response.status(jakarta.ws.rs.core.Response.Status.FORBIDDEN)
                    .entity("{\"Error\":\"Access Denied\"}").build();
        }
        PreventionReport pr = preventionReportDao.find(id);
        if (pr == null) {
            logger.warn("Prevention report not found id={}", id);
            return jakarta.ws.rs.core.Response.status(404)
                    .entity("{\"Error\":\"Prevention report not found\"}").build();
        }
        // json is a nullable column; readValue((String) null, ...) throws an unchecked
        // IllegalArgumentException that the narrow catch below would NOT handle, so guard it here.
        String reportJson = pr.getJson();
        if (reportJson == null) {
            logger.warn("Prevention report has no JSON payload id={}", id);
            return jakarta.ws.rs.core.Response.status(500)
                    .entity("{\"Error\":\"Error get Search Config\"}").build();
        }
        ObjectMapper mapper = OBJECT_MAPPER;
        try {
            if (logger.isDebugEnabled()) {
                logger.debug("Loaded prevention report id={} jsonLength={}", id, reportJson.length());
            }
            PreventionSearchTo1 preventionSearchTo1 = mapper.readValue(reportJson, PreventionSearchTo1.class);
            return jakarta.ws.rs.core.Response.ok(preventionSearchTo1).build();
        } catch (JsonProcessingException e) {
            // Intentionally narrower than runPreventionReport's catch(Exception): the only
            // non-Jackson failure here (null JSON) is guarded above, and readValue(String, Class)
            // reports parse/mapping problems as JsonProcessingException, so a broad catch would
            // only mask unrelated runtime bugs.
            logger.error("Error parsing prevention report JSON id={} trace={}", id,
                    io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(e));
        }

        return jakarta.ws.rs.core.Response.status(500).entity("{\"Error\":\"Error get Search Config\"}").build();
    }

    @POST
    @Path("/preventionReport/dectivateReport/{id}")
    @Produces("application/json")
    @Consumes("application/json")
    public jakarta.ws.rs.core.Response getPreventionReport(@PathParam("id") Integer id) { // will need to change providers to an ojbect
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), SECOBJ_PREVENTION, "w", null)) {
            return jakarta.ws.rs.core.Response.status(jakarta.ws.rs.core.Response.Status.FORBIDDEN)
                    .entity("{\"Error\":\"Access Denied\"}").build();
        }
        PreventionReport pr = preventionReportDao.find(id);
        if (pr == null) {
            logger.warn("Prevention report not found id={}", id);
            return jakarta.ws.rs.core.Response.status(404)
                    .entity("{\"Error\":\"Prevention report not found\"}").build();
        }
        pr.setActive(false);
        preventionReportDao.merge(pr);

        return jakarta.ws.rs.core.Response.ok("{\"Message\":\"report deactivated\"}").build();
    }


}
