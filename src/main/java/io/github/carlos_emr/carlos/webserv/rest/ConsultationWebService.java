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

import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import java.util.EnumSet;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDao;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentSelectionAccess;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.commn.dao.OutboundEmailArchiveDao;
import java.util.Objects;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.email.archive.OutboundEmailArchiveDocumentGuard;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.ConsultationResponse;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.consultations.ConsultationRequestSearchFilter;
import io.github.carlos_emr.carlos.consultations.ConsultationResponseSearchFilter;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ConsultationRequestConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ConsultationRequestExtConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ConsultationResponseConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ConsultationServiceConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.DemographicConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.DocumentConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ProfessionalSpecialistConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.AbstractSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.RestResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.ReferralResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationAttachmentTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationRequestExtTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationRequestSearchResult;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationRequestTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationResponseSearchResult;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationResponseTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.FaxConfigTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.LetterheadTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.OtnEconsult;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ProfessionalSpecialistTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.demographic.data.RxInformation;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.util.ConversionUtils;

@Path("/consults")
@Component("consultationWebService")
@Consumes(MediaType.APPLICATION_JSON)
public class ConsultationWebService extends AbstractServiceImpl {

    Pattern namePtrn = Pattern.compile("sorting\\[(\\w+)\\]");

    private PatientLabRoutingDao patientLabRoutingDao;

    private AttachmentSelectionAccess attachmentSelectionAccess;

    private ConsultationRequestDao consultationRequestDao;

    private ConsultResponseDao consultationResponseDao;

    private PlatformTransactionManager transactionManager;

    @Autowired
    ConsultationManager consultationManager;

    @Autowired
    OutboundEmailArchiveDao outboundEmailArchiveDao;

    @Autowired
    CaseManagementManager caseManagementManager;

    @Autowired
    DemographicManager demographicManager;

    private DemographicDao demographicDao;

    @Autowired
    private DocumentManager documentManager;

    private AttachmentOwnershipService attachmentOwnershipService;

    private SecurityInfoManager securityInfoManager;

    @Autowired
    ProviderDao providerDao;

    @Autowired
    FaxConfigDao faxConfigDao;

    @Autowired
    ClinicDAO clinicDAO;

    @Autowired
    UserPropertyDAO userPropertyDAO;

    @Autowired
    ConsultationServiceDao consultationServiceDao;

    private ConsultationRequestConverter requestConverter = new ConsultationRequestConverter();
    private ConsultationRequestExtConverter consultationRequestExtConverter = new ConsultationRequestExtConverter();
    private ConsultationResponseConverter responseConverter = new ConsultationResponseConverter();
    private ConsultationServiceConverter serviceConverter = new ConsultationServiceConverter();
    private ProfessionalSpecialistConverter specialistConverter = new ProfessionalSpecialistConverter();
    private DemographicConverter demographicConverter = new DemographicConverter();

    // Collaborators added with the attachment and chart-access checks are setter-injected. The
    // older fields are still field-injected, and the tests build this class through its
    // no-arg constructor, so moving to constructor injection is a separate whole-class change.
    @Autowired
    public void setPatientLabRoutingDao(PatientLabRoutingDao patientLabRoutingDao) {
        this.patientLabRoutingDao = patientLabRoutingDao;
    }

    @Autowired
    public void setAttachmentSelectionAccess(AttachmentSelectionAccess attachmentSelectionAccess) {
        this.attachmentSelectionAccess = attachmentSelectionAccess;
    }

    @Autowired
    public void setConsultationRequestDao(ConsultationRequestDao consultationRequestDao) {
        this.consultationRequestDao = consultationRequestDao;
    }

    @Autowired
    public void setConsultationResponseDao(ConsultResponseDao consultationResponseDao) {
        this.consultationResponseDao = consultationResponseDao;
    }

    @Autowired
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    @Autowired
    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = demographicDao;
    }

    @Autowired
    public void setAttachmentOwnershipService(AttachmentOwnershipService attachmentOwnershipService) {
        this.attachmentOwnershipService = attachmentOwnershipService;
    }

    @Autowired
    public void setSecurityInfoManager(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }


    /********************************
     * Consultation Request methods *
     ********************************/
    @POST
    @Path("/searchRequests")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    public AbstractSearchResponse<ConsultationRequestSearchResult> searchRequests(ObjectNode json) {
        AbstractSearchResponse<ConsultationRequestSearchResult> rp = new AbstractSearchResponse<ConsultationRequestSearchResult>();

        LoggedInInfo actor = getLoggedInInfo();
        if (actor == null || !securityInfoManager.hasPrivilege(actor, "_con", "r", (String) null)) {
            throw new SecurityException("missing required sec object (_con)");
        }
        var filter = convertRequestJSON(json);
        var page = consultationManager.searchPage(actor, filter);
        rp.setContent(page.items());
        rp.setTotal(page.total());
        return rp;
    }

    /**
     * Loads a stored request for a positive ID, or initializes a new request for
     * the supplied demographic for a nonpositive ID. Includes form choice lists.
     *
     * @param requestId existing request ID, or a nonpositive ID for a new request
     * @param demographicId patient identifier used when initializing a new request
     * @param datesAsTimestamp whether date values should serialize as timestamps
     * @return the request details and form choices
     * @throws WebApplicationException with HTTP 400 if {@code requestId} is omitted or the applicable
     * demographic is missing or non-positive, HTTP 403 if the caller cannot read that patient's
     * consultations or chart, or HTTP 404 if a positive ID is not found
     */
    @GET
    @Path("/getRequest")
    @Produces(MediaType.APPLICATION_JSON)
    public ConsultationRequestTo1 getRequest(@QueryParam("requestId") Integer requestId, @QueryParam("demographicId") Integer demographicId, @DefaultValue("false") @QueryParam("datesAsTimestamp") boolean datesAsTimestamp) {
        ConsultationRequestTo1 request = new ConsultationRequestTo1();

        if (requestId == null) {
            throw new WebApplicationException(Response.status(Response.Status.BAD_REQUEST).build());
        }
        if (requestId > 0) {
            ConsultationRequest stored = getRequiredRequest(requestId);
            // Authorize against the stored consultation's patient, never the demographicId parameter.
            requireConsultationReadPrivilege(stored.getDemographicId());
            request = requestConverter.getAsTransferObject(getLoggedInInfo(), stored);
            request.setAttachments(getRequestAttachments(requestId, request.getDemographicId(), ConsultationAttachmentTo1.ATTACHED));
        } else {
            requireConsultationReadPrivilege(demographicId);
            request.setDemographicId(demographicId);

            RxInformation rx = new RxInformation();
            String info = rx.getAllergies(getLoggedInInfo(), demographicId.toString());
            if (StringUtils.isNotBlank(info)) request.setAllergies(info);
            info = rx.getCurrentMedication(demographicId.toString());
            if (StringUtils.isNotBlank(info)) request.setCurrentMeds(info);
        }

        request.setLetterheadList(getLetterheadList());
        request.setFaxList(getFaxList());
        request.setServiceList(serviceConverter.getAllAsTransferObjects(getLoggedInInfo(), consultationManager.getConsultationServices()));
        request.setSendToList(providerDao.getActiveTeams());
        request.setProviderNo(getLoggedInInfo().getLoggedInProviderNo());

        if (datesAsTimestamp) {
            // Converts the dates to dates that appear as unix timestamps when returned
            if (request.getReferralDate() != null) {
                request.setReferralDate(new Date(request.getReferralDate().getTime()));
            }
            if (request.getAppointmentDate() != null) {
                request.setAppointmentDate(new Date(request.getAppointmentDate().getTime()));
            }
            if (request.getAppointmentTime() != null) {
                request.setAppointmentTime(new Date(request.getAppointmentTime().getTime()));
            }
            if (request.getFollowUpDate() != null) {
                request.setFollowUpDate(new Date(request.getFollowUpDate().getTime()));
            }
        }

        return request;
    }

    private ConsultationRequest getRequiredRequest(Integer requestId) {
        ConsultationRequest stored = consultationManager.getRequest(getLoggedInInfo(), requestId);
        if (stored == null) {
            throw new WebApplicationException(Response.status(Response.Status.NOT_FOUND)
                    .entity("Consultation request not found").build());
        }
        return stored;
    }

    @GET
    @Path("/getRequestAttachments")
    @Produces(MediaType.APPLICATION_JSON)
    public List<ConsultationAttachmentTo1> getRequestAttachments(@QueryParam("requestId") Integer requestId, @QueryParam("demographicId") Integer demographicIdInt, @QueryParam("attached") boolean attached) {
        List<ConsultationAttachmentTo1> attachments = new ArrayList<ConsultationAttachmentTo1>();
        if (requestId == null) {
            throw new WebApplicationException(Response.status(Response.Status.BAD_REQUEST).build());
        }
        // Issue #3867: for a stored consultation the patient is the stored one, not the parameter,
        // and attached rows (looked up by consultation id alone) are listed only while they belong
        // to that patient, so a legacy foreign row is never returned.
        Integer ownerDemographicNo = demographicIdInt;
        if (requestId > 0) {
            ownerDemographicNo = getRequiredRequest(requestId).getDemographicId();
        }
        requireConsultationReadPrivilege(ownerDemographicNo);
        String demographicId = ownerDemographicNo.toString();

        List<EDoc> edocs = EDocUtil.listDocs(getLoggedInInfo(), demographicId, requestId.toString(), attached);
        if (attached) {
            edocs = attachmentOwnershipService.retainAttachable(DocumentType.DOC, ownerDemographicNo, edocs, EDoc::getDocId);
        }
        getDocuments(edocs, attached, attachments);

        List<EFormData> eforms = EFormUtil.listPatientEFormsShowLatestOnly(demographicId);
        getEformsForRequest(eforms, attached, attachments, requestId);

        List<LabResultData> labs = new CommonLabResultData().populateLabResultsData(getLoggedInInfo(), demographicId, requestId.toString(), attached);
        if (attached) {
            labs = attachmentOwnershipService.retainAttachable(DocumentType.LAB, ownerDemographicNo, labs, LabResultData::getSegmentID);
        }
        getLabs(labs, demographicId, attached, attachments);

        return attachments;
    }

    /**
     * Creates a consultation for a caller with {@code _con} write privilege, both role-level and
     * for the submitted patient, plus access to that patient's chart. The consultation and its
     * attachments are written in one transaction.
     *
     * @param data consultation request to create; outbound archive eDoc attachments are refused
     * @return the created consultation; HTTP 400 for invalid input or an invalid attachment
     *         selection, or HTTP 403 when a privilege or chart access is missing or an archive eDoc
     *         or restricted attachment is submitted (both roll the transaction back)
     */
    @POST
    @Path("/createConsultation")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response createConsultation(ConsultationRequestTo1 data) {
        try {
            return new TransactionTemplate(transactionManager)
                    .execute(status -> createConsultationInTransaction(data));
        } catch (SecurityException e) {
            return Response.status(Response.Status.FORBIDDEN).entity("Consultation attachment access denied").build();
        } catch (IllegalArgumentException e) {
            return Response.status(Response.Status.BAD_REQUEST).entity("Invalid consultation request or attachment selection; reload and try again").build();
        }
    }

    private Response createConsultationInTransaction(ConsultationRequestTo1 data) {
        if (data == null) throw new IllegalArgumentException("Consultation request is required");
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        requireConsultationPrivilege(loggedInInfo, SecurityInfoManager.WRITE);

        if (data.getId() != null) {
            return Response.status(Response.Status.BAD_REQUEST).entity("Please use /updateConsultation service for existing consultations").build();
        }
        if (data.getDemographicId() == null || data.getDemographicId() <= 0) {
            return Response.status(Response.Status.BAD_REQUEST).entity("Invalid demographicId").build();
        }
        requirePatientConsultWrite(loggedInInfo, data.getDemographicId(), SecurityInfoManager.WRITE);
        // Lock the patient before writing the parent or locking links, as in eForm revisions.
        if (demographicDao.findForUpdate(data.getDemographicId()) == null) {
            return Response.status(Response.Status.BAD_REQUEST).entity("Invalid demographicId").build();
        }
        if (data.getReferralDate() == null || data.getServiceId() == null || data.getUrgency() == null || data.getStatus() == null) {
            return Response.status(Response.Status.BAD_REQUEST).entity("required fields: \"referralDate\", \"serviceId\", \"urgency\", \"status\"").build();
        }
        assertNoOutboundEmailArchiveAttachments(data.getAttachments());

        ConsultationRequest request = requestConverter.getAsDomainObject(loggedInInfo, data);

        request.setProfessionalSpecialist(data.getProfessionalSpecialist() == null ? null : consultationManager.getProfessionalSpecialist(data.getProfessionalSpecialist().getId()));
        consultationManager.saveConsultationRequest(loggedInInfo, request);
        data.setId(request.getId());

        List<ConsultationRequestExtTo1> updatedExtras = consultationRequestExtConverter.getAllAsTransferObjects(loggedInInfo, request.getExtras());
        data.setExtras(updatedExtras);

        //save attachments
        saveRequestAttachments(data);

        return Response.ok().entity(data).build();
    }

    /**
     * Updates a consultation for a caller with {@code _con} update privilege, both role-level and
     * for the consultation's patient, plus access to that patient's chart. The consultation stays
     * with its stored patient, and it and its attachments are written in one transaction.
     *
     * @param data consultation request to update; outbound archive eDoc attachments are refused
     * @return the updated consultation; HTTP 400 for invalid input, a patient change or an invalid
     *         attachment selection, HTTP 403 when a privilege or chart access is missing or an
     *         archive eDoc or restricted attachment is submitted, or HTTP 404 when the consultation
     *         does not exist (each rolls the transaction back)
     */
    @POST
    @Path("/updateConsultation")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response updateConsultation(ConsultationRequestTo1 data) {
        try {
            return new TransactionTemplate(transactionManager)
                    .execute(status -> updateConsultationInTransaction(data));
        } catch (jakarta.ws.rs.NotFoundException e) {
            // Thrown inside the transaction so it rolls back; reported as the endpoint's 404 response.
            return Response.status(Response.Status.NOT_FOUND).entity("Consultation request not found").build();
        } catch (SecurityException e) {
            return Response.status(Response.Status.FORBIDDEN).entity("Consultation attachment access denied").build();
        } catch (IllegalArgumentException e) {
            return Response.status(Response.Status.BAD_REQUEST).entity("Invalid consultation request or attachment selection; reload and try again").build();
        }
    }

    private Response updateConsultationInTransaction(ConsultationRequestTo1 data) {
        if (data == null) throw new IllegalArgumentException("Consultation request is required");
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        requireConsultationPrivilege(loggedInInfo, SecurityInfoManager.UPDATE);

        if (data.getId() == null) {
            return Response.status(Response.Status.BAD_REQUEST).entity("Please use /createConsultation service for new consultations").build();
        }
        if (data.getDemographicId() == null || data.getDemographicId() <= 0) {
            return Response.status(Response.Status.BAD_REQUEST).entity("Invalid demographicId").build();
        }
        requirePatientConsultWrite(loggedInInfo, data.getDemographicId(), SecurityInfoManager.UPDATE);
        // Lock the patient before writing the parent or locking links, as in eForm revisions.
        if (demographicDao.findForUpdate(data.getDemographicId()) == null) {
            return Response.status(Response.Status.BAD_REQUEST).entity("Invalid demographicId").build();
        }
        if (data.getReferralDate() == null || data.getServiceId() == null || data.getUrgency() == null || data.getStatus() == null) {
            return Response.status(Response.Status.BAD_REQUEST).entity("required fields: \"referralDate\" \"serviceId\" \"urgency\" \"status\"").build();
        }
        assertNoOutboundEmailArchiveAttachments(data.getAttachments());

        ConsultationRequest stored = consultationManager.getRequest(loggedInInfo, data.getId());
        if (stored == null) {
            throw new jakarta.ws.rs.NotFoundException("Consultation request not found");
        }
        ConsultationRequest request = requestConverter.getAsDomainObject(loggedInInfo, data, stored);

        request.setProfessionalSpecialist(data.getProfessionalSpecialist() == null ? null : consultationManager.getProfessionalSpecialist(data.getProfessionalSpecialist().getId()));
        consultationManager.saveConsultationRequest(loggedInInfo, request);

        // An omitted or null selection leaves attachments unchanged; an empty submitted set detaches
        // ordinary attachments (outbound email archive eDocs are always preserved).
        if (data.hasAttachmentSelection() && data.getAttachments() != null) {
            saveRequestAttachments(data);
        }

        // Sets the extras, if any exist, to the data being returned so the user gets all up to date info
        if (!request.getExtras().isEmpty()) {
            List<ConsultationRequestExtTo1> extraTs = consultationRequestExtConverter.getAllAsTransferObjects(loggedInInfo, request.getExtras());
            data.setExtras(extraTs);
        }

        return Response.ok().entity(data).build();
    }

    @POST
    @Path("/saveRequest")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response saveRequest(ConsultationRequestTo1 data) {
        if (data == null) throw new jakarta.ws.rs.BadRequestException("Consultation request is required");
        Response response = null;

        if (data.getId() == null) { //new consultation request
            response = createConsultation(data);
        } else {
            response = updateConsultation(data);
        }

        return response;
    }

    /********************************
     * Consultation Response methods *
     ********************************/
    @POST
    @Path("/searchResponses")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    public AbstractSearchResponse<ConsultationResponseSearchResult> searchResponses(ObjectNode json) {
        AbstractSearchResponse<ConsultationResponseSearchResult> rp = new AbstractSearchResponse<ConsultationResponseSearchResult>();

        LoggedInInfo actor = getLoggedInInfo();
        if (actor == null || !securityInfoManager.hasPrivilege(actor, "_con", "r", (String) null)) {
            throw new SecurityException("missing required sec object (_con)");
        }
        var filter = convertResponseJSON(json);
        var page = consultationManager.searchPage(actor, filter);
        rp.setContent(page.items());
        rp.setTotal(page.total());
        return rp;
    }

    /**
     * Retrieves an existing consultation response or initializes data for a new response.
     *
     * <p>A positive {@code responseId} loads the stored response and authorizes access against
     * that response's demographic, regardless of the caller-supplied {@code demographicNo}.
     * A non-positive {@code responseId} initializes a new response for the supplied demographic;
     * an omitted one is rejected.
     *
     * @param responseId existing response identifier, or non-positive to initialize a new response
     * @param demographicNo demographic used only when initializing a new response
     * @return populated consultation response transfer object
     * @throws WebApplicationException with HTTP 400 when {@code responseId} is omitted or the
     * applicable demographic is missing or non-positive, HTTP 403 when consultation read or chart
     * access is denied, or HTTP 404 when a positive {@code responseId} does not exist
     * @since 2026-01-24
     */
    @GET
    @Path("/getResponse")
    @Produces(MediaType.APPLICATION_JSON)
    public ConsultationResponseTo1 getResponse(@QueryParam("responseId") Integer responseId, @QueryParam("demographicNo") Integer demographicNo) {
        ConsultationResponseTo1 response = new ConsultationResponseTo1();

        // A read must name its response: an omitted responseId is a malformed request (#4045), while
        // a non-positive one initializes a new response for the supplied demographic.
        if (responseId == null) {
            throw new WebApplicationException(
                    Response.status(Response.Status.BAD_REQUEST).entity("responseId is required").build());
        }
        if (responseId > 0) {
            ConsultationResponse responseD = getAuthorizedConsultationResponse(responseId);
            demographicNo = responseD.getDemographicNo();

            response = responseConverter.getAsTransferObject(getLoggedInInfo(), responseD);

            ProfessionalSpecialist referringDoctorD = consultationManager.getProfessionalSpecialist(responseD.getReferringDocId());
            response.setReferringDoctor(specialistConverter.getAsTransferObject(getLoggedInInfo(), referringDoctorD));

            response.setAttachments(getResponseAttachmentsForAuthorizedResponse(
                    responseId, demographicNo, ConsultationAttachmentTo1.ATTACHED));
        } else {
            requireConsultationReadPrivilege(demographicNo);
            response.setProviderNo(getLoggedInInfo().getLoggedInProviderNo());
            RxInformation rx = new RxInformation();
            String info = rx.getAllergies(getLoggedInInfo(), demographicNo.toString());
            if (StringUtils.isNotBlank(info)) response.setAllergies(info);
            info = rx.getCurrentMedication(demographicNo.toString());
            if (StringUtils.isNotBlank(info)) response.setCurrentMeds(info);
        }

        Demographic demographicD = demographicManager.getDemographicWithExt(getLoggedInInfo(), demographicNo);
        response.setDemographic(demographicConverter.getAsTransferObject(getLoggedInInfo(), demographicD));

        response.setLetterheadList(getLetterheadList());
        response.setReferringDoctorList(getReferringDoctorList());
        response.setFaxList(getFaxList());
        response.setSendToList(providerDao.getActiveTeams());

        return response;
    }

    /**
     * Retrieves the documents, eForms, and labs associated with a consultation response.
     *
     * <p>The response's persisted demographic is the authorization source. The
     * {@code demographicNoInt} query parameter is retained for API compatibility and is not
     * trusted for authorization.
     *
     * @param responseId positive consultation response identifier
     * @param demographicNoInt legacy caller-supplied demographic; not used for authorization
     * @param attached whether to return attached or available attachment candidates
     * @return consultation attachment transfer objects for the requested response
     * @throws WebApplicationException with HTTP 400 when {@code responseId} or the stored
     * demographic is invalid, HTTP 403 when consultation read or chart access is denied, or
     * HTTP 404 when the response does not exist
     * @since 2026-01-24
     */
    @GET
    @Path("/getResponseAttachments")
    @Produces(MediaType.APPLICATION_JSON)
    public List<ConsultationAttachmentTo1> getResponseAttachments(@QueryParam("responseId") Integer responseId, @QueryParam("demographicNo") Integer demographicNoInt, @QueryParam("attached") boolean attached) {
        if (responseId == null || responseId <= 0) {
            throw new WebApplicationException(
                    Response.status(Response.Status.BAD_REQUEST).entity("responseId is required").build());
        }
        ConsultationResponse responseD = getAuthorizedConsultationResponse(responseId);
        return getResponseAttachmentsForAuthorizedResponse(responseId, responseD.getDemographicNo(), attached);
    }

    private List<ConsultationAttachmentTo1> getResponseAttachmentsForAuthorizedResponse(
            Integer responseId, Integer resolvedDemographicNo, boolean attached) {

        List<ConsultationAttachmentTo1> attachments = new ArrayList<ConsultationAttachmentTo1>();
        String demographicNo = resolvedDemographicNo.toString();

        List<EDoc> edocList = EDocUtil.listResponseDocs(getLoggedInInfo(), demographicNo, responseId.toString(), attached);
        if (attached) {
            // Issue #3867: attached rows are looked up by response id alone, so list them only while
            // they belong to the stored response's patient.
            edocList = attachmentOwnershipService.retainAttachable(DocumentType.DOC, resolvedDemographicNo, edocList, EDoc::getDocId);
        }
        getDocuments(edocList, attached, attachments);

        List<EFormData> eformList = EFormUtil.listPatientEFormsShowLatestOnly(demographicNo);
        getEformsForResponse(eformList, attached, attachments, responseId);

        List<LabResultData> labs = new CommonLabResultData().populateLabResultsDataConsultResponse(getLoggedInInfo(), demographicNo, responseId.toString(), attached);
        if (attached) {
            labs = attachmentOwnershipService.retainAttachable(DocumentType.LAB, resolvedDemographicNo, labs, LabResultData::getSegmentID);
        }
        getLabs(labs, demographicNo, attached, attachments);

        return attachments;
    }

    /**
     * Creates or updates a consultation response.
     *
     * @param data response to save; outbound archive eDoc attachments are refused
     * @return the saved response
     * @throws jakarta.ws.rs.ForbiddenException if the caller lacks write privilege for a new
     *         response or update privilege for an existing one (role-level or for the owning
     *         patient), cannot access that patient's chart, or attaches an archive eDoc or a
     *         restricted attachment
     * @throws jakarta.ws.rs.BadRequestException if the response, its patient or an attachment
     *         selection is invalid; the transaction is rolled back
     */
    @POST
    @Path("/saveResponse")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public ConsultationResponseTo1 saveResponse(ConsultationResponseTo1 data) {
        try {
            return new TransactionTemplate(transactionManager)
                    .execute(status -> saveResponseInTransaction(data));
        } catch (SecurityException e) {
            throw new jakarta.ws.rs.ForbiddenException("Consultation attachment access denied");
        } catch (IllegalArgumentException e) {
            throw new jakarta.ws.rs.BadRequestException("Invalid consultation response or attachment selection; reload and try again");
        }
    }

    private ConsultationResponseTo1 saveResponseInTransaction(ConsultationResponseTo1 data) {
        if (data == null) throw new IllegalArgumentException("Consultation response is required");
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        // Role-level check first, so an unauthorized caller learns nothing about stored responses or
        // archive attachments; the patient-scoped check follows once the owning patient is known.
        requireConsultationPrivilege(loggedInInfo,
                data.getId() == null ? SecurityInfoManager.WRITE : SecurityInfoManager.UPDATE);
        assertNoOutboundEmailArchiveAttachments(data.getAttachments());
        ConsultationResponse stored = null;
        Integer patient;
        if (data.getId() == null) { //new consultation response
            patient = data.getDemographic() == null ? null : data.getDemographic().getDemographicNo();
        } else {
            stored = consultationManager.getResponse(loggedInInfo, data.getId());
            if (stored == null) throw new IllegalArgumentException("Consultation response is unavailable");
            // The stored patient owns the response; the converter rejects a different submitted one.
            patient = stored.getDemographicNo();
        }
        if (patient == null || patient <= 0) throw new IllegalArgumentException("Invalid consultation response patient");
        requirePatientConsultWrite(loggedInInfo, patient, stored == null ? SecurityInfoManager.WRITE : SecurityInfoManager.UPDATE);
        // Serialize with eForm revisions before changing the response or locking its links.
        if (demographicDao.findForUpdate(patient) == null) {
            throw new IllegalArgumentException("Unknown consultation response patient");
        }

        ConsultationResponse response = stored == null
                ? responseConverter.getAsDomainObject(loggedInInfo, data)
                : responseConverter.getAsDomainObject(loggedInInfo, data, stored);
        consultationManager.saveConsultationResponse(loggedInInfo, response);
        if (data.getId() == null) data.setId(response.getId());

        //save attachments
        saveResponseAttachments(data);

        return data;
    }

    @GET
    @Path("/getReferralPathwaysByService")
    @Produces(MediaType.APPLICATION_JSON)
    public ReferralResponse getReferralPathwaysByService(@QueryParam("serviceName") String serviceName) {
        ReferralResponse response = new ReferralResponse();

        List<ProfessionalSpecialist> specs = consultationManager.findByService(getLoggedInInfo(), serviceName);
        ConsultationServices cs = consultationServiceDao.findByDescription(serviceName);
        if (cs != null) {
            response.getServices().add(serviceConverter.getAsTransferObject(getLoggedInInfo(), cs));
        }

        ProfessionalSpecialistConverter converter = new ProfessionalSpecialistConverter();
        response.setSpecialists(converter.getAllAsTransferObjects(getLoggedInInfo(), specs));

        return response;
    }

    @GET
    @Path("/getProfessionalSpecialist")
    @Produces(MediaType.APPLICATION_JSON)
    public ProfessionalSpecialistTo1 getProfessionalSpecialist(@QueryParam("specId") Integer specId) {

        ProfessionalSpecialist ps = consultationManager.getProfessionalSpecialist(specId);
        if (ps != null) {
            ProfessionalSpecialistConverter converter = new ProfessionalSpecialistConverter();
            return converter.getAsTransferObject(getLoggedInInfo(), ps);
        }

        return null;
    }

    /**
     * Imports an Ontario Telemedicine Network (OTN) eConsult record into the local EMR.
     *
     * <p>Validates the econsult data and demographic association, then delegates to
     * the consultation manager for persistence. Error details are logged server-side
     * only; clients receive a generic error message to avoid leaking internal state.</p>
     *
     * @param data OtnEconsult the econsult payload including demographic number and file name
     * @return RestResponse with success confirmation or a generic error message
     */
    @POST
    @Path("/importEconsult")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public RestResponse<String> importEconsult(OtnEconsult data) {
        if (data == null || data.getDemographicNo() <= 0 || data.getContents() == null || data.getContents().length == 0) {
            return RestResponse.errorResponse("Invalid or missing econsult data.");
        }
        LoggedInInfo actor = getLoggedInInfo();
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.require(
                actor, securityInfoManager, "_con", "w", data.getDemographicNo());
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.require(
                actor, securityInfoManager, "_newCasemgmt.documents", "w", data.getDemographicNo());
        if (org.apache.cxf.phase.PhaseInterceptorChain.getCurrentMessage() != null) {
            var request = getHttpServletRequest();
            if (request != null && Boolean.FALSE.equals(request.getAttribute(
                    io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes.DOCUMENT_WRITE_GRANTED))) {
                throw new jakarta.ws.rs.ForbiddenException("insufficient_scope");
            }
        }
        try {
            consultationManager.importEconsult(actor, data);
            return RestResponse.successResponse("File " + data.getFileName() + " imported.");
        } catch (Exception e) {
            MiscUtils.getLogger().error("Unable to import econsult file");
            return RestResponse.errorResponse("Unable to import econsult file.");
        }
    }

    /**
     * Hands the patient's oldest queued Ocean eReferral batch to the Ocean toolbar and archives it.
     *
     * <p>Ocean's hosted {@code OscarToolbar.js} (loaded by {@code js/custom/ocean/conreq.js}) fetches
     * this URL with GET and is not ours to change. The batch must therefore be consumed on that GET:
     * if it stayed queued, the oldest-first lookup would keep handing the same batch to every later
     * referral for this patient within the hour, so a second referral would carry the first one's
     * attachments. The GET runs the same write-checked, row-locked consumption as the POST form.</p>
     *
     * @param demographicNo Integer the patient whose queued batch is wanted
     * @param httpServletRequest HttpServletRequest unused; kept for the published resource signature
     * @param httpServletResponse HttpServletResponse unused; kept for the published resource signature
     * @return Response 200 with the rendered attachments, 400, 403 or a generic 500
     */
    @GET
    @Path("/getEReferAttachments")
    @Produces(MediaType.APPLICATION_JSON)
    public Response getEReferAttachments(@QueryParam("demographicNo") Integer demographicNo, @Context HttpServletRequest httpServletRequest, @Context HttpServletResponse httpServletResponse) {
        return consumeEReferAttachments(demographicNo);
    }

    /**
     * Consumes the patient's oldest queued Ocean eReferral batch: renders it and archives it in one
     * transaction, so the same batch is never handed out twice.
     *
     * @param demographicNo Integer the patient whose queued batch is wanted
     * @return Response 200 with the rendered attachments, 400, 403 or a generic 500
     */
    @POST
    @Path("/getEReferAttachments")
    @Produces(MediaType.APPLICATION_JSON)
    public Response consumeEReferAttachments(@QueryParam("demographicNo") Integer demographicNo) {
        try {
            requireConsultationReadPrivilege(demographicNo);
            requireGlobalConsultationReadPrivilege();
        } catch (WebApplicationException denied) {
            return denied.getResponse();
        }
        try {
            var attachments = consultationManager.consumeEReferAttachments(getLoggedInInfo(), demographicNo);
            return Response.ok(attachments).header("Cache-Control", "private, no-store").build();
        } catch (SecurityException denied) {
            return Response.status(Response.Status.FORBIDDEN).build();
        } catch (Exception failure) {
            MiscUtils.getLogger().error("Referral attachment consumption failed ({})",
                    failure.getClass().getSimpleName());
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR)
                    .entity("Unable to generate referral attachments").build();
        }
    }

    /*******************
     * private methods *
     *******************/

    /**
     * Resolves a stored response after enforcing both the manager's global consultation
     * privilege and the response's patient-specific privilege at the REST boundary.
     */
    private ConsultationResponse getAuthorizedConsultationResponse(Integer responseId) {
        requireGlobalConsultationReadPrivilege();

        ConsultationResponse response = consultationManager.getResponse(getLoggedInInfo(), responseId);
        if (response == null) {
            throw new WebApplicationException(
                    Response.status(Response.Status.NOT_FOUND).entity("Consultation response not found").build());
        }

        // Resolve authorization from the persisted response rather than trusting a caller-supplied
        // demographic, so a forged responseId cannot expose another patient's consultation data.
        requireConsultationReadPrivilege(response.getDemographicNo());
        return response;
    }

    /**
     * Maps the manager's global consultation read requirement to a controlled REST response.
     */
    private void requireGlobalConsultationReadPrivilege() {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_con", "r", (String) null)) {
            LogAction.addLogSynchronous(getLoggedInInfo(),
                    "ConsultationWebService.consultationReadDenied", "scope=global");
            throw new WebApplicationException(Response.status(Response.Status.FORBIDDEN).build());
        }
    }

    /**
     * Enforces patient-level read access to consultation data for the given demographic.
     *
     * <p>Guards the consultation response and attachment endpoints so a patient's
     * consultation responses, attached documents and eReferral attachments cannot be
     * read by supplying an arbitrary {@code demographicNo}.
     *
     * <p>Both the patient-scoped {@code _con} read privilege and access to the patient's chart are
     * required (issue #3867): the role-level check in the manager is not enough.
     *
     * @param demographicNo the demographic whose consultation data is being requested.
     * @throws WebApplicationException with HTTP 400 when {@code demographicNo} is missing or
     * non-positive, or HTTP 403 when the current user lacks {@code _con} read access or chart access
     */
    private void requireConsultationReadPrivilege(Integer demographicNo) {
        if (demographicNo == null) {
            throw new WebApplicationException(
                    Response.status(Response.Status.BAD_REQUEST).entity("demographicNo is required").build());
        }
        if (demographicNo <= 0) {
            throw new WebApplicationException(
                    Response.status(Response.Status.BAD_REQUEST).entity("demographicNo must be positive").build());
        }
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_con", "r", demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(getLoggedInInfo(), demographicNo)) {
            LogAction.addLogSynchronous(getLoggedInInfo(),
                    "ConsultationWebService.consultationReadDenied", "demographicNo=" + demographicNo);
            throw new WebApplicationException(Response.status(Response.Status.FORBIDDEN).build());
        }
    }

    private Date convertJSONDate(String val) {
        try {
            return jakarta.xml.bind.DatatypeConverter.parseDateTime(val).getTime();
        } catch (Exception e) {
            MiscUtils.getLogger().warn("Error parsing date - " + val);
        }
        return null;
    }

    /**
     * Reads a provider-number filter value as text. Provider numbers are string identifiers whose
     * leading zeros are significant ({@code "000001"} is not {@code "1"}), so the value is never
     * routed through {@code asInt()}. Absent, JSON-null, blank and the legacy {@code 0} "any MRP"
     * sentinel all map to null (no filter).
     */
    private static String readProviderNo(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asText().trim();
        if (value.isEmpty() || "0".equals(value)) {
            return null;
        }
        return value;
    }

    private ConsultationRequestSearchFilter convertRequestJSON(ObjectNode json) {
        ConsultationRequestSearchFilter filter = new ConsultationRequestSearchFilter();

        filter.setAppointmentEndDate(convertJSONDate(json.get("appointmentEndDate") != null ? json.get("appointmentEndDate").asText() : null));
        filter.setAppointmentStartDate(convertJSONDate(json.get("appointmentStartDate") != null ? json.get("appointmentStartDate").asText() : null));
        filter.setDemographicNo(json.get("demographicNo") != null ? json.get("demographicNo").asInt() : null);
        filter.setMrpNo(readProviderNo(json.get("mrpNo")));
        // Issue #3976: same Consultant filter as the Consultations list page (specialist specId).
        filter.setConsultantId(json.get("consultantId") != null ? json.get("consultantId").asInt() : null);
        filter.setNumToReturn(json.path("numToReturn").asInt(20));
        filter.setReferralEndDate(convertJSONDate(json.get("referralEndDate") != null ? json.get("referralEndDate").asText() : null));
        filter.setReferralStartDate(convertJSONDate(json.get("referralStartDate") != null ? json.get("referralStartDate").asText() : null));
        filter.setStartIndex(json.path("startIndex").asInt(0));
        filter.setStatus(json.get("status") != null ? json.get("status").asInt() : null);
        filter.setTeam(json.get("team") != null ? json.get("team").asText() : null);

        ObjectNode params = (ObjectNode) json.get("params");
        if (params != null) {
            Iterator<String> fieldNames = params.fieldNames();
            while (fieldNames.hasNext()) {
                String key = fieldNames.next();
                Matcher nameMtchr = namePtrn.matcher(key);
                if (nameMtchr.find()) {
                    String var = nameMtchr.group(1);
                    filter.setSortMode(ConsultationRequestSearchFilter.SORTMODE.valueOf(var));
                    filter.setSortDir(ConsultationRequestSearchFilter.SORTDIR.valueOf(params.get(key).asText()));
                }
            }
        }
        return filter;
    }

    private ConsultationResponseSearchFilter convertResponseJSON(ObjectNode json) {
        ConsultationResponseSearchFilter filter = new ConsultationResponseSearchFilter();

        filter.setAppointmentEndDate(convertJSONDate(json.get("appointmentEndDate") != null ? json.get("appointmentEndDate").asText() : null));
        filter.setAppointmentStartDate(convertJSONDate(json.get("appointmentStartDate") != null ? json.get("appointmentStartDate").asText() : null));
        filter.setDemographicNo(json.get("demographicNo") != null ? json.get("demographicNo").asInt() : null);
        filter.setMrpNo(readProviderNo(json.get("mrpNo")));
        filter.setNumToReturn(json.path("numToReturn").asInt(20));
        filter.setReferralEndDate(convertJSONDate(json.get("referralEndDate") != null ? json.get("referralEndDate").asText() : null));
        filter.setReferralStartDate(convertJSONDate(json.get("referralStartDate") != null ? json.get("referralStartDate").asText() : null));
        filter.setResponseEndDate(convertJSONDate(json.get("responseEndDate") != null ? json.get("responseEndDate").asText() : null));
        filter.setResponseStartDate(convertJSONDate(json.get("responseStartDate") != null ? json.get("responseStartDate").asText() : null));
        filter.setStartIndex(json.path("startIndex").asInt(0));
        filter.setStatus(json.get("status") != null ? json.get("status").asInt() : null);
        filter.setTeam(json.get("team") != null ? json.get("team").asText() : null);

        ObjectNode params = (ObjectNode) json.get("params");
        if (params != null) {
            java.util.Iterator<String> fieldNames = params.fieldNames();
            while (fieldNames.hasNext()) {
                String key = fieldNames.next();
                Matcher nameMtchr = namePtrn.matcher(key);
                if (nameMtchr.find()) {
                    String var = nameMtchr.group(1);
                    filter.setSortMode(ConsultationResponseSearchFilter.SORTMODE.valueOf(var));
                    filter.setSortDir(ConsultationResponseSearchFilter.SORTDIR.valueOf(params.get(key).asText()));
                }
            }
        }
        return filter;
    }

    private List<LetterheadTo1> getLetterheadList() {
        List<LetterheadTo1> letterheadList = new ArrayList<LetterheadTo1>();

        //clinic letterhead
        Clinic clinic = clinicDAO.getClinic();
        LetterheadTo1 letterhead = new LetterheadTo1(clinic.getClinicName(), clinic.getClinicName());

        String clinicPhone = StringUtils.trimToEmpty(clinic.getClinicPhone());
        String clinicAddress = buildAddress(clinic.getClinicAddress(), clinic.getClinicCity(), clinic.getClinicProvince(), clinic.getClinicPostal());

        letterhead.setPhone(clinicPhone);
        letterhead.setAddress(clinicAddress);

        letterheadList.add(letterhead);

        //providers letterheads
        //- find non-empty phone/address in the following priority:
        //- 1) UserProperty ("property" table)
        //- 2) Provider
        //- 3) Clinic
        List<Provider> providerList = providerDao.getActiveProviders();
        for (Provider provider : providerList) {
            String providerNo = provider.getProviderNo();
            if (providerNo.equals("-1")) continue; //skip user "system"

            letterhead = new LetterheadTo1(providerNo, provider.getFormattedName());

            String propValue = readProperty(providerNo, "rxPhone");
            if (propValue != null) {
                letterhead.setPhone(propValue);
            } else if (StringUtils.isNotBlank(provider.getWorkPhone())) {
                letterhead.setPhone(provider.getWorkPhone().trim());
            } else {
                letterhead.setPhone(clinicPhone);
            }

            propValue = readProperty(providerNo, "rxAddress");
            if (propValue != null) {
                letterhead.setAddress(buildAddress(propValue, readProperty(providerNo, "rxCity"), readProperty(providerNo, "rxProvince"), readProperty(providerNo, "rxPostal")));
            } else if (StringUtils.isNotBlank(provider.getAddress())) {
                letterhead.setAddress(provider.getAddress().trim());
            } else {
                letterhead.setAddress(clinicAddress);
            }

            letterheadList.add(letterhead);
        }

        return letterheadList;
    }

    private List<FaxConfigTo1> getFaxList() {
        // Only active accounts are usable send lines, and the provider account id (faxUser —
        // for SRFax this is the API access_id) is a credential-adjacent value no consultation
        // client needs; expose the fax number only (mirrors FaxManagerImpl.getFaxGatewayAccounts).
        List<FaxConfigTo1> faxList = new ArrayList<FaxConfigTo1>();
        List<FaxConfig> faxConfigList = FaxRouting.supportedAccounts(faxConfigDao.findAll(null, null));
        for (FaxConfig faxConfig : faxConfigList) {
            if (!faxConfig.isActive()) {
                continue;
            }
            FaxConfigTo1 faxConfigTo1 = new FaxConfigTo1();
            faxList.add(faxConfigTo1);
            faxConfigTo1.setFaxNumber(faxConfig.getFaxNumber());
        }
        return faxList;
    }

    private List<ProfessionalSpecialistTo1> getReferringDoctorList() {
        List<ProfessionalSpecialistTo1> refDocList = new ArrayList<ProfessionalSpecialistTo1>();

        List<ProfessionalSpecialist> list = consultationManager.getReferringDoctorList();
        if (list != null) {
            for (ProfessionalSpecialist specialist : list) {
                refDocList.add(specialistConverter.getAsTransferObject(getLoggedInInfo(), specialist));
            }
        }
        return refDocList;
    }

    private String buildAddress(String address, String city, String province, String postal) {
        address = StringUtils.trimToEmpty(address) + " " + StringUtils.trimToEmpty(city);
        address = StringUtils.trimToEmpty(address) + " " + StringUtils.trimToEmpty(province);
        address = StringUtils.trimToEmpty(address) + " " + StringUtils.trimToEmpty(postal);
        return StringUtils.trimToEmpty(address);
    }

    private String readProperty(String providerNo, String key) {
        UserProperty prop = userPropertyDAO.getProp(providerNo, key);
        if (prop != null) return StringUtils.trimToNull(prop.getValue());
        else return null;
    }

    private void getDocuments(List<EDoc> edocs, boolean attached, List<ConsultationAttachmentTo1> attachments) {
        for (EDoc edoc : edocs) {
            String url = "documentManager/ManageDocument?method=display&doc_no=" + edoc.getDocId();
            attachments.add(new ConsultationAttachmentTo1(ConversionUtils.fromIntString(edoc.getDocId()), ConsultationAttachmentTo1.TYPE_DOC, attached, edoc.getDescription(), url));
        }
    }

    private void getLabs(List<LabResultData> labs, String demographicNo, boolean attached, List<ConsultationAttachmentTo1> attachments) {
        for (LabResultData lab : labs) {
            String displayName = lab.isAttachmentUnavailable() ? lab.getLabel() : lab.getDiscipline() + " " + lab.getDateTime();

            String url = null;
            if (lab.isMDS())
                url = "oscarMDS/ViewSegmentDisplay?demographicId=" + demographicNo + "&segmentID=" + lab.getSegmentID();
            else if (lab.isCML())
                url = "lab/CA/ON/ViewCMLDisplay?demographicId=" + demographicNo + "&segmentID=" + lab.getSegmentID();
            else if (lab.isHL7TEXT())
                url = "lab/CA/ALL/ViewLabDisplay?demographicId=" + demographicNo + "&segmentID=" + lab.getSegmentID();
            else url = "lab/CA/BC/ViewLabDisplay?demographicId=" + demographicNo + "&segmentID=" + lab.getSegmentID();

            ConsultationAttachmentTo1 attachment = new ConsultationAttachmentTo1(
                    ConversionUtils.fromIntString(lab.getSegmentID()), ConsultationAttachmentTo1.TYPE_LAB,
                    attached, lab.isAttachmentUnavailable() ? lab.getLabel() : displayName,
                    lab.isAttachmentUnavailable() ? null : url);
            attachment.setLabType(lab.getLabType());
            attachments.add(attachment);
        }
    }

    private void getEformsForRequest(List<EFormData> eforms, boolean attached, List<ConsultationAttachmentTo1> attachments, Integer consultId) {
        List<ConsultDocs> docs = consultationManager.getConsultRequestDocs(getLoggedInInfo(), consultId);
        List<Integer> docNos = new ArrayList<Integer>();
        if (docs != null) {
            for (ConsultDocs doc : docs) {
                if (doc.getDocType().equals(ConsultDocs.DOCTYPE_EFORM)) docNos.add(doc.getDocumentNo());
            }
        }
        getEforms(eforms, attached, attachments, docNos);
    }

    private void getEformsForResponse(List<EFormData> eforms, boolean attached, List<ConsultationAttachmentTo1> attachments, Integer consultId) {
        List<ConsultResponseDoc> docs = consultationManager.getConsultResponseDocs(getLoggedInInfo(), consultId);
        List<Integer> docNos = new ArrayList<Integer>();
        if (docs != null) {
            for (ConsultResponseDoc doc : docs) {
                if (doc.getDocType().equals(ConsultResponseDoc.DOCTYPE_EFORM)) docNos.add(doc.getDocumentNo());
            }
        }
        getEforms(eforms, attached, attachments, docNos);
    }

    private void getEforms(List<EFormData> eforms, boolean attached, List<ConsultationAttachmentTo1> attachments, List<Integer> docNos) {
        for (EFormData eform : eforms) {
            boolean found = false;
            for (Integer docNo : docNos) {
                if (eform.getId().equals(docNo)) {
                    found = true;
                    break;
                }
            }
            if (attached == found) {
                //if attached is wanted and attached found		OR
                //if detached is wanted and attached not found
                String url = "eform/efmshowform_data?fdid=" + eform.getId();
                String displayName = eform.getFormName() + " " + eform.getFormDate();
                attachments.add(new ConsultationAttachmentTo1(ConversionUtils.fromIntString(eform.getId()), ConsultationAttachmentTo1.TYPE_EFORM, attached, displayName, url));
            }
        }
    }

    private void saveRequestAttachments(ConsultationRequestTo1 request) {
        if (request.getAttachments() == null) return;
        // Authenticate the parent read before acquiring its lock, then use its stored patient.
        consultationManager.getRequest(getLoggedInInfo(), request.getId());
        ConsultationRequest owner = consultationRequestDao.lockForAttachmentSync(request.getId());
        if (owner == null || owner.getDemographicId() == null || owner.getDemographicId() <= 0
                || !owner.getDemographicId().equals(request.getDemographicId())) {
            throw new IllegalArgumentException("Consultation request has no matching patient");
        }
        List<ConsultDocs> storedDocs = consultationManager.getConsultRequestDocs(getLoggedInInfo(), request.getId());
        if (storedDocs == null) throw new IllegalArgumentException("Consultation attachments are unavailable");
        Map<DocumentType, Set<String>> existing = new EnumMap<>(DocumentType.class);
        for (ConsultDocs row : storedDocs) {
            addSelection(existing, row.getDocType(), row.getDocumentNo(), row.getLabType());
        }
        Set<DocumentType> restricted = validateAttachments(owner.getDemographicId(), request.getAttachments(), existing, true);
        // Validate every selection before creating even an uploaded document or changing rows.
        List<ConsultDocs> currentDocs = new ArrayList<>(storedDocs);
        currentDocs.removeIf(row -> restricted.contains(DocumentType.fromType(row.getDocType())));

        // Resolve archive preservation before creating any uploaded eDocs. If the archive lookup
        // fails, the request aborts without leaving a newly-created but unattached document behind.
        Set<Integer> preservedArchiveDocumentNos = findOutboundEmailArchiveDocumentNos(
                currentDocs.stream()
                        .filter(Objects::nonNull)
                        .filter(doc -> ConsultDocs.DOCTYPE_DOC.equals(doc.getDocType()))
                        .map(ConsultDocs::getDocumentNo)
                        .toList());

        List<ConsultationAttachmentTo1> goodAttachments = new ArrayList<>();
        for (ConsultationAttachmentTo1 attachment : request.getAttachments()) {

            if (attachment.getDocument() != null && attachment.getDocument().getId() == null) {
                if (StringUtils.isNotEmpty(attachment.getDocument().getFileName()) && attachment.getDocument().getFileContents().length > 0) {
                    try {
                        attachment.getDocument().setDemographicNo(request.getDemographicId());
                        DocumentConverter documentConverter = new DocumentConverter();
                        LoggedInInfo loggedInInfo = getLoggedInInfo();
                        if (StringUtils.isEmpty(attachment.getDocument().getSource())) {
                            attachment.getDocument().setSource("REST API");
                        }
                        Document document = documentConverter.getAsDomainObject(loggedInInfo, attachment.getDocument());
                        document = documentManager.createDocument(loggedInInfo, document, attachment.getDocument().getDemographicNo(), attachment.getDocument().getProviderNo(), attachment.getDocument().getFileContents());
                        attachment.setDocumentNo(document.getDocumentNo());
                        attachment.getDocument().setId(document.getDocumentNo());
                        goodAttachments.add(attachment);
                    } catch (FileValidationException e) {
                        MiscUtils.getLogger().warn("saveRequestAttachments: invalid attachment filename");
                        markAttachmentSaveFailure(goodAttachments, attachment, "Invalid attachment filename");
                    } catch (IOException e) {
                        if (isFileValidationFailure(e)) {
                            MiscUtils.getLogger().warn("saveRequestAttachments: invalid attachment filename");
                            markAttachmentSaveFailure(goodAttachments, attachment, "Invalid attachment filename");
                        } else {
                            MiscUtils.getLogger().warn("saveRequestAttachments: Could not create document for attachment", e);
                            markAttachmentSaveFailure(goodAttachments, attachment, "Attachment could not be saved");
                        }
                    }
                }
            } else {
                goodAttachments.add(attachment);
            }
        }
        request.setAttachments(goodAttachments);

        List<ConsultationAttachmentTo1> newAttachments = request.getAttachments();
        List<String> uniqueAttachments = new ArrayList<>();
        //compare current & new, remove from current list the unchanged ones - no need to update them
        for (ConsultationAttachmentTo1 newAtth : newAttachments) {
            if (newAtth.getValidationError() != null
                    || restricted.contains(DocumentType.fromType(newAtth.getDocumentType()))) {
                continue;
            }
            if (uniqueAttachments.contains(attachmentIdentity(newAtth))) {
                continue;
            }
            uniqueAttachments.add(attachmentIdentity(newAtth));

            boolean isNew = true;
            for (ConsultDocs doc : currentDocs) {
                if (doc.getDocType().equals(newAtth.getDocumentType()) && doc.getDocumentNo() == newAtth.getDocumentNo()
                        && (!"L".equals(doc.getDocType()) || java.util.Objects.equals(
                                doc.getLabType() == null ? "UNRESOLVED" : doc.getLabType(), newAtth.getLabType()))) {
                    currentDocs.remove(doc);
                    isNew = false;
                    break;
                }
            }
            if (isNew) { //save the new attachment
                ConsultDocs row = new ConsultDocs(request.getId(), newAtth.getDocumentNo(), newAtth.getDocumentType(), getLoggedInInfo().getLoggedInProviderNo());
                row.setLabType("L".equals(newAtth.getDocumentType()) ? newAtth.getLabType() : null);
                consultationManager.saveConsultRequestDoc(getLoggedInInfo(), row);
            }
        }

        //update what remains in current docs, they are detached (set delete)
        for (ConsultDocs doc : currentDocs) {
            if (!isPreservedArchiveDocument(doc.getDocType(), doc.getDocumentNo(), preservedArchiveDocumentNos)) {
                // Only omitted attachments are dirty: unchanged managed entities must stay active.
                doc.setDeleted(ConsultDocs.DELETED);
                consultationManager.saveConsultRequestDoc(getLoggedInInfo(), doc);
            }
        }
    }

    private void saveResponseAttachments(ConsultationResponseTo1 response) {
        List<ConsultationAttachmentTo1> newAttachments = response.getAttachments();
        if (newAttachments == null) return;
        consultationManager.getResponse(getLoggedInInfo(), response.getId());
        ConsultationResponse owner = consultationResponseDao.lockForAttachmentSync(response.getId());
        if (owner == null || owner.getDemographicNo() == null || owner.getDemographicNo() <= 0) {
            throw new IllegalArgumentException("Consultation response has no patient");
        }
        List<ConsultResponseDoc> storedDocs = consultationManager.getConsultResponseDocs(getLoggedInInfo(), response.getId());
        if (storedDocs == null) throw new IllegalArgumentException("Consultation attachments are unavailable");
        Map<DocumentType, Set<String>> existing = new EnumMap<>(DocumentType.class);
        for (ConsultResponseDoc row : storedDocs) {
            addSelection(existing, row.getDocType(), row.getDocumentNo(), row.getLabType());
        }
        Set<DocumentType> restricted = validateAttachments(owner.getDemographicNo(), newAttachments, existing, false);
        List<ConsultResponseDoc> currentDocs = new ArrayList<>(storedDocs);
        currentDocs.removeIf(row -> restricted.contains(DocumentType.fromType(row.getDocType())));

        Set<Integer> preservedArchiveDocumentNos = findOutboundEmailArchiveDocumentNos(
                currentDocs.stream()
                        .filter(Objects::nonNull)
                        .filter(doc -> ConsultResponseDoc.DOCTYPE_DOC.equals(doc.getDocType()))
                        .map(ConsultResponseDoc::getDocumentNo)
                        .toList());

        // Compare each source-qualified selection once; duplicate checkboxes must not
        // create duplicate rows or consume an already-matched existing attachment again.
        java.util.Set<String> uniqueAttachments = new java.util.HashSet<>();
        for (ConsultationAttachmentTo1 newAtth : newAttachments) {
            if (restricted.contains(DocumentType.fromType(newAtth.getDocumentType()))) continue;
            String identity = attachmentIdentity(newAtth);
            if (!uniqueAttachments.add(identity)) continue;
            boolean isNew = true;
            for (ConsultResponseDoc doc : currentDocs) {
                if (doc.getDocType().equals(newAtth.getDocumentType()) && doc.getDocumentNo() == newAtth.getDocumentNo()
                        && (!"L".equals(doc.getDocType()) || java.util.Objects.equals(
                                doc.getLabType() == null ? "UNRESOLVED" : doc.getLabType(), newAtth.getLabType()))) {
                    currentDocs.remove(doc);
                    isNew = false;
                    break;
                }
            }
            if (isNew) { //save the new attachment
                ConsultResponseDoc row = new ConsultResponseDoc(response.getId(), newAtth.getDocumentNo(), newAtth.getDocumentType(), getLoggedInInfo().getLoggedInProviderNo());
                row.setLabType("L".equals(newAtth.getDocumentType()) ? newAtth.getLabType() : null);
                consultationManager.saveConsultResponseDoc(getLoggedInInfo(), row);
            }
        }

        //update what remains in current docs, they are detached (set delete)
        for (ConsultResponseDoc doc : currentDocs) {
            if (!isPreservedArchiveDocument(doc.getDocType(), doc.getDocumentNo(), preservedArchiveDocumentNos)) {
                // Only omitted attachments are dirty: unchanged managed entities must stay active.
                doc.setDeleted(ConsultResponseDoc.DELETED);
                consultationManager.saveConsultResponseDoc(getLoggedInInfo(), doc);
            }
        }
    }

    private static boolean isPreservedArchiveDocument(String documentType, Integer documentNo,
            Set<Integer> preservedDocumentNos) {
        return ConsultDocs.DOCTYPE_DOC.equals(documentType) && preservedDocumentNos.contains(documentNo);
    }

    private static String attachmentIdentity(ConsultationAttachmentTo1 attachment) {
        return attachment.getDocumentType() + ":"
                + ("L".equals(attachment.getDocumentType()) ? attachment.getLabType() : "")
                + ":" + attachment.getDocumentNo();
    }

    private static void addSelection(Map<DocumentType, Set<String>> selection, String code, int id, String labType) {
        DocumentType type = DocumentType.fromType(code);
        if (type == null || id <= 0) throw new IllegalArgumentException("Invalid attachment type or identifier");
        String value = type == DocumentType.LAB ? LabAttachmentReference.stored(labType, id).key() : Integer.toString(id);
        selection.computeIfAbsent(type, ignored -> new LinkedHashSet<>()).add(value);
    }

    /** Validate the complete replacement, including removals, before any attachment write. */
    private Set<DocumentType> validateAttachments(int patient, List<ConsultationAttachmentTo1> attachments,
            Map<DocumentType, Set<String>> existing, boolean allowUploads) {
        Map<DocumentType, Set<String>> selected = new EnumMap<>(DocumentType.class);
        for (ConsultationAttachmentTo1 attachment : attachments) {
            if (attachment == null) throw new IllegalArgumentException("Attachment is required");
            if (attachment.getDocument() != null && attachment.getDocument().getId() == null) {
                if (!allowUploads || !"D".equals(attachment.getDocumentType())) {
                    throw new IllegalArgumentException("Only request documents support uploads");
                }
                attachmentSelectionAccess.requireRead(getLoggedInInfo(), DocumentType.DOC, patient);
                continue;
            }
            addSelection(selected, attachment.getDocumentType(), attachment.getDocumentNo(), attachment.getLabType());
        }
        Set<DocumentType> restricted = EnumSet.noneOf(DocumentType.class);
        for (DocumentType type : DocumentType.values()) {
            if (!attachmentSelectionAccess.validate(getLoggedInInfo(), type, patient,
                    selected.getOrDefault(type, Set.of()), existing.getOrDefault(type, Set.of()))) {
                restricted.add(type);
            }
        }
        for (ConsultationAttachmentTo1 attachment : attachments) {
            if (!"L".equals(attachment.getDocumentType()) || restricted.contains(DocumentType.LAB)) continue;
            String source = attachment.getLabType();
            String key = LabAttachmentReference.stored(source, attachment.getDocumentNo()).key();
            if (LabAttachmentReference.UNRESOLVED.equals(source)
                    && existing.getOrDefault(DocumentType.LAB, Set.of()).contains(key)) continue;
            String value = source == null ? Integer.toString(attachment.getDocumentNo()) : key;
            attachment.setLabType(LabAttachmentReference.resolve(value, patient, patientLabRoutingDao).source());
        }
        return restricted;
    }

    /**
     * Requires patient-scoped consultation write/update rights and chart access before a REST save
     * touches that patient's consultation. The manager only checks the role-level privilege.
     *
     * @throws SecurityException mapped by the save endpoints to HTTP 403
     */
    private void requirePatientConsultWrite(LoggedInInfo loggedInInfo, int demographicNo, String privilege) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", privilege, demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("missing required sec object (_con)");
        }
    }

    private void markAttachmentSaveFailure(List<ConsultationAttachmentTo1> attachments,
                                           ConsultationAttachmentTo1 attachment,
                                           String validationError) {
        attachment.setValidationError(validationError);
        attachments.add(attachment);
    }

    private static boolean isFileValidationFailure(Throwable throwable) {
        while (throwable != null) {
            if (throwable instanceof FileValidationException) {
                return true;
            }
            throwable = throwable.getCause();
        }
        return false;
    }

    private void requireConsultationPrivilege(LoggedInInfo loggedInInfo, String privilege) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", privilege, null)) {
            throw new SecurityException("missing required sec object (_con)");
        }
    }

    /**
     * Refuses an attempt to attach an outbound email archive eDoc to a consultation.
     *
     * <p>Consultation attachments are stored as links to eDocs, so an archive artifact can be
     * named here like any other document. Attaching one puts a legal record of patient email into
     * a referral package that is then faxed or printed to a third party, outside the access
     * controls and audit trail the archive workflow enforces.</p>
     *
     * <p>Only {@code TYPE_DOC} attachments name an eDoc; other types cannot be archives and are
     * filtered out before the query.</p>
     */
    private void assertNoOutboundEmailArchiveAttachments(List<ConsultationAttachmentTo1> attachments) {
        if (attachments == null || attachments.isEmpty()) {
            return;
        }
        List<Integer> documentNos = attachments.stream()
                .filter(Objects::nonNull)
                .filter(attachment -> ConsultationAttachmentTo1.TYPE_DOC.equals(attachment.getDocumentType()))
                .map(ConsultationAttachmentTo1::getDocumentNo)
                .toList();
        if (documentNos.isEmpty()) {
            return;
        }
        if (!findOutboundEmailArchiveDocumentNos(documentNos).isEmpty()) {
            throw new SecurityException(OutboundEmailArchiveDocumentGuard.REFUSAL_MESSAGE);
        }
    }

    /**
     * Resolves archive-owned eDocs in one query, normalizing the DAO's legacy nullable contract.
     *
     * <p>Consultation attachment updates replace the relationship set. Archive eDocs are hidden
     * from the ordinary attachment picker, so they are normally absent from the submitted set;
     * preserving their existing relationship here prevents that omission from becoming a silent
     * detach outside the controlled archive workflow.</p>
     */
    private Set<Integer> findOutboundEmailArchiveDocumentNos(List<Integer> documentNos) {
        if (documentNos == null || documentNos.isEmpty()) {
            return Set.of();
        }
        Set<Integer> archiveDocumentNos = outboundEmailArchiveDao.findExistingDocumentNos(documentNos);
        return archiveDocumentNos != null ? archiveDocumentNos : Set.of();
    }
}
