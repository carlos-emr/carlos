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
 * Modifications by CARLOS Contributors, 2026.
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

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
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
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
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
import io.github.carlos_emr.carlos.webserv.rest.util.RestAuditIdentifiers;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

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

@Component("consultationWebService")
@RequestMapping(value = "/consults", consumes = MediaType.APPLICATION_JSON_VALUE)
public class ConsultationWebService extends AbstractServiceImpl {

    Pattern namePtrn = Pattern.compile("sorting\\[(\\w+)\\]");

    @Autowired
    private PatientLabRoutingDao patientLabRoutingDao;

    @Autowired
    private AttachmentSelectionAccess attachmentSelectionAccess;

    @Autowired
    private ConsultationRequestDao consultationRequestDao;

    @Autowired
    private ConsultResponseDao consultationResponseDao;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    ConsultationManager consultationManager;

    @Autowired
    CaseManagementManager caseManagementManager;

    @Autowired
    DemographicManager demographicManager;

    @Autowired
    private DemographicDao demographicDao;

    @Autowired
    private DocumentManager documentManager;

    @Autowired
    private AttachmentOwnershipService attachmentOwnershipService;

    @Autowired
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


    /********************************
     * Consultation Request methods *
     ********************************/
    @PostMapping(value = "/searchRequests",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public AbstractSearchResponse<ConsultationRequestSearchResult> searchRequests(
            @RequestBody(required = false) ObjectNode json) {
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

    @GetMapping(value = "/getRequest", produces = MediaType.APPLICATION_JSON_VALUE)
    public ConsultationRequestTo1 getRequest(
            @RequestParam(value = "requestId", required = false) Integer requestId,
            @RequestParam(value = "demographicId", required = false) Integer demographicId,
            @RequestParam(value = "datesAsTimestamp", defaultValue = "false") boolean datesAsTimestamp) {
        ConsultationRequestTo1 request = new ConsultationRequestTo1();

        if (requestId == null) {
            throw new RestBadRequestException();
        }
        if (requestId > 0) {
            ConsultationRequest stored = consultationManager.getRequest(getLoggedInInfo(), requestId);
            if (stored == null) {
                throw new RestNotFoundException();
            }
            requirePatientConsultRead(stored.getDemographicId());
            request = requestConverter.getAsTransferObject(getLoggedInInfo(), stored);
            request.setAttachments(getRequestAttachments(requestId, request.getDemographicId(), ConsultationAttachmentTo1.ATTACHED));
        } else {
            requirePatientConsultRead(demographicId);
            request.setDemographicId(demographicId);
            // Only a new request starts with the caller; a stored one keeps the provider who referred.
            request.setProviderNo(getLoggedInInfo().getLoggedInProviderNo());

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

    @GetMapping(value = "/getRequestAttachments", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<ConsultationAttachmentTo1> getRequestAttachments(
            @RequestParam(value = "requestId", required = false) Integer requestId,
            @RequestParam(value = "demographicId", required = false) Integer demographicIdInt,
            @RequestParam(value = "attached", defaultValue = "false") boolean attached) {
        List<ConsultationAttachmentTo1> attachments = new ArrayList<ConsultationAttachmentTo1>();
        if (requestId == null) {
            throw new RestBadRequestException();
        }
        // Issue #3867: for a stored consultation the patient is the stored one, not the parameter,
        // and attached rows (looked up by consultation id alone) are listed only while they belong
        // to that patient, so a legacy foreign row is never returned.
        Integer ownerDemographicNo = demographicIdInt;
        if (requestId != null && requestId > 0) {
            ConsultationRequest stored = consultationManager.getRequest(getLoggedInInfo(), requestId);
            if (stored == null) {
                throw new RestNotFoundException();
            }
            ownerDemographicNo = stored.getDemographicId();
        }
        requirePatientConsultRead(ownerDemographicNo);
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

    @PostMapping(value = "/createConsultation",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> createConsultation(@RequestBody(required = false) ConsultationRequestTo1 data) {
        try {
            return new TransactionTemplate(transactionManager)
                    .execute(status -> createConsultationInTransaction(data));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Consultation attachment access denied");
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid consultation request or attachment selection; reload and try again");
        }
    }

    private ResponseEntity<?> createConsultationInTransaction(ConsultationRequestTo1 data) {
        if (data == null) throw new IllegalArgumentException("Consultation request is required");
        LoggedInInfo loggedInInfo = getLoggedInInfo();

        if (data.getId() != null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Please use /updateConsultation service for existing consultations");
        }
        if (data.getDemographicId() == null || data.getDemographicId() <= 0) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid demographicId");
        }
        requirePatientConsultWrite(loggedInInfo, data.getDemographicId(), SecurityInfoManager.WRITE);
        // Lock the patient before writing the parent or locking links, as in eForm revisions.
        if (demographicDao.findForUpdate(data.getDemographicId()) == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid demographicId");
        }
        if (data.getReferralDate() == null || data.getServiceId() == null || data.getUrgency() == null || data.getStatus() == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("required fields: \"referralDate\", \"serviceId\", \"urgency\", \"status\"");
        }

        ConsultationRequest request = requestConverter.getAsDomainObject(loggedInInfo, data);

        request.setProfessionalSpecialist(data.getProfessionalSpecialist() == null ? null : consultationManager.getProfessionalSpecialist(data.getProfessionalSpecialist().getId()));
        consultationManager.saveConsultationRequest(loggedInInfo, request);
        data.setId(request.getId());

        List<ConsultationRequestExtTo1> updatedExtras = consultationRequestExtConverter.getAllAsTransferObjects(loggedInInfo, request.getExtras());
        data.setExtras(updatedExtras);

        //save attachments
        saveRequestAttachments(data);

        return ResponseEntity.ok(data);
    }

    @PostMapping(value = "/updateConsultation",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> updateConsultation(@RequestBody(required = false) ConsultationRequestTo1 data) {
        try {
            return new TransactionTemplate(transactionManager)
                    .execute(status -> updateConsultationInTransaction(data));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Consultation attachment access denied");
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid consultation request or attachment selection; reload and try again");
        }
    }

    private ResponseEntity<?> updateConsultationInTransaction(ConsultationRequestTo1 data) {
        if (data == null) throw new IllegalArgumentException("Consultation request is required");
        LoggedInInfo loggedInInfo = getLoggedInInfo();

        if (data.getId() == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Please use /createConsultation service for new consultations");
        }
        if (data.getDemographicId() == null || data.getDemographicId() <= 0) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid demographicId");
        }
        requirePatientConsultWrite(loggedInInfo, data.getDemographicId(), SecurityInfoManager.UPDATE);
        // Lock the patient before writing the parent or locking links, as in eForm revisions.
        if (demographicDao.findForUpdate(data.getDemographicId()) == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid demographicId");
        }
        if (data.getReferralDate() == null || data.getServiceId() == null || data.getUrgency() == null || data.getStatus() == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("required fields: \"referralDate\" \"serviceId\" \"urgency\" \"status\"");
        }

        ConsultationRequest request = requestConverter.getAsDomainObject(loggedInInfo, data, consultationManager.getRequest(loggedInInfo, data.getId()));

        request.setProfessionalSpecialist(data.getProfessionalSpecialist() == null ? null : consultationManager.getProfessionalSpecialist(data.getProfessionalSpecialist().getId()));
        consultationManager.saveConsultationRequest(loggedInInfo, request);

        //save attachments
        if (data.hasAttachmentSelection() && data.getAttachments() != null) {
            saveRequestAttachments(data);
        }

        // Sets the extras, if any exist, to the data being returned so the user gets all up to date info
        if (!request.getExtras().isEmpty()) {
            List<ConsultationRequestExtTo1> extraTs = consultationRequestExtConverter.getAllAsTransferObjects(loggedInInfo, request.getExtras());
            data.setExtras(extraTs);
        }

        return ResponseEntity.ok(data);
    }

    @PostMapping(value = "/saveRequest",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> saveRequest(@RequestBody(required = false) ConsultationRequestTo1 data) {
        if (data == null) throw new RestBadRequestException("Consultation request is required");
        ResponseEntity<?> response = null;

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
    @PostMapping(value = "/searchResponses",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public AbstractSearchResponse<ConsultationResponseSearchResult> searchResponses(
            @RequestBody(required = false) ObjectNode json) {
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

    @GetMapping(value = "/getResponse", produces = MediaType.APPLICATION_JSON_VALUE)
    public ConsultationResponseTo1 getResponse(
            @RequestParam(value = "responseId", required = false) Integer responseId,
            @RequestParam(value = "demographicNo", required = false) Integer demographicNo) {
        ConsultationResponseTo1 response = new ConsultationResponseTo1();

        if (responseId == null) {
            throw new RestBadRequestException();
        }
        if (responseId > 0) {
            ConsultationResponse responseD = consultationManager.getResponse(getLoggedInInfo(), responseId);
            if (responseD == null) {
                throw new RestNotFoundException();
            }
            demographicNo = responseD.getDemographicNo();
            requirePatientConsultRead(demographicNo);
            response = responseConverter.getAsTransferObject(getLoggedInInfo(), responseD);

            // Older rows can name no referring doctor, or one that no longer exists.
            Integer referringDocId = responseD.getReferringDocId();
            ProfessionalSpecialist referringDoctorD = referringDocId == null
                    ? null : consultationManager.getProfessionalSpecialist(referringDocId);
            if (referringDoctorD != null) {
                response.setReferringDoctor(specialistConverter.getAsTransferObject(getLoggedInInfo(), referringDoctorD));
            }

            response.setAttachments(getResponseAttachments(responseId, demographicNo, ConsultationAttachmentTo1.ATTACHED));
        } else {
            requirePatientConsultRead(demographicNo);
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

    @GetMapping(value = "/getResponseAttachments", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<ConsultationAttachmentTo1> getResponseAttachments(
            @RequestParam(value = "responseId", required = false) Integer responseId,
            @RequestParam(value = "demographicNo", required = false) Integer demographicNoInt,
            @RequestParam(value = "attached", defaultValue = "false") boolean attached) {
        List<ConsultationAttachmentTo1> attachments = new ArrayList<ConsultationAttachmentTo1>();
        if (responseId == null) {
            throw new RestBadRequestException();
        }
        // Same rule as getRequestAttachments (issue #3867): the stored response's patient, and
        // attached rows only while they belong to that patient.
        Integer ownerDemographicNo = demographicNoInt;
        if (responseId != null && responseId > 0) {
            ConsultationResponse stored = consultationManager.getResponse(getLoggedInInfo(), responseId);
            if (stored == null) {
                throw new RestNotFoundException();
            }
            ownerDemographicNo = stored.getDemographicNo();
        }
        requirePatientConsultRead(ownerDemographicNo);
        String demographicNo = ownerDemographicNo.toString();

        List<EDoc> edocList = EDocUtil.listResponseDocs(getLoggedInInfo(), demographicNo, responseId.toString(), attached);
        if (attached) {
            edocList = attachmentOwnershipService.retainAttachable(DocumentType.DOC, ownerDemographicNo, edocList, EDoc::getDocId);
        }
        getDocuments(edocList, attached, attachments);

        List<EFormData> eformList = EFormUtil.listPatientEFormsShowLatestOnly(demographicNo);
        getEformsForResponse(eformList, attached, attachments, responseId);

        List<LabResultData> labs = new CommonLabResultData().populateLabResultsDataConsultResponse(getLoggedInInfo(), demographicNo, responseId.toString(), attached);
        if (attached) {
            labs = attachmentOwnershipService.retainAttachable(DocumentType.LAB, ownerDemographicNo, labs, LabResultData::getSegmentID);
        }
        getLabs(labs, demographicNo, attached, attachments);

        return attachments;
    }

    @PostMapping(value = "/saveResponse",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ConsultationResponseTo1 saveResponse(@RequestBody(required = false) ConsultationResponseTo1 data) {
        try {
            return new TransactionTemplate(transactionManager)
                    .execute(status -> saveResponseInTransaction(data));
        } catch (SecurityException e) {
            throw new RestForbiddenException("Consultation attachment access denied");
        } catch (IllegalArgumentException e) {
            throw new RestBadRequestException("Invalid consultation response or attachment selection; reload and try again");
        }
    }

    private ConsultationResponseTo1 saveResponseInTransaction(ConsultationResponseTo1 data) {
        if (data == null) throw new IllegalArgumentException("Consultation response is required");
        LoggedInInfo loggedInInfo = getLoggedInInfo();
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
        Integer referringDocId = data.getReferringDoctor() == null ? null : data.getReferringDoctor().getId();
        if (referringDocId == null || consultationManager.getProfessionalSpecialist(referringDocId) == null) {
            throw new IllegalArgumentException("Unknown referring doctor of the consultation response");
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

    @GetMapping(value = "/getReferralPathwaysByService", produces = MediaType.APPLICATION_JSON_VALUE)
    public ReferralResponse getReferralPathwaysByService(
            @RequestParam(value = "serviceName", required = false) String serviceName) {
        ReferralResponse response = new ReferralResponse();

        List<ProfessionalSpecialist> specs = consultationManager.findByService(getLoggedInInfo(), serviceName);
        ConsultationServices cs = consultationServiceDao.findByDescriptionWithSpecialists(serviceName);
        if (cs != null) {
            response.getServices().add(serviceConverter.getAsTransferObject(getLoggedInInfo(), cs));
        }

        ProfessionalSpecialistConverter converter = new ProfessionalSpecialistConverter();
        response.setSpecialists(converter.getAllAsTransferObjects(getLoggedInInfo(), specs));

        return response;
    }

    @GetMapping(value = "/getProfessionalSpecialist", produces = MediaType.APPLICATION_JSON_VALUE)
    public ProfessionalSpecialistTo1 getProfessionalSpecialist(
            @RequestParam(value = "specId", required = false) Integer specId) {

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
    @PostMapping(value = "/importEconsult",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public RestResponse<String> importEconsult(@RequestBody(required = false) OtnEconsult data) {
        if (data == null || data.getDemographicNo() <= 0 || data.getContents() == null || data.getContents().length == 0) {
            return RestResponse.errorResponse("Invalid or missing econsult data.");
        }
        LoggedInInfo actor = getLoggedInInfo();
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.require(
                actor, securityInfoManager, "_con", "w", data.getDemographicNo());
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.require(
                actor, securityInfoManager, "_newCasemgmt.documents", "w", data.getDemographicNo());
        if (RestRequestContext.current() != null) {
            var request = getHttpServletRequest();
            if (request != null && Boolean.FALSE.equals(request.getAttribute(
                    io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes.DOCUMENT_WRITE_GRANTED))) {
                throw new RestForbiddenException("insufficient_scope");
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
     * @return ResponseEntity 200 with the rendered attachments, 400, 403 or a generic 500
     */
    @GetMapping(value = "/getEReferAttachments", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> getEReferAttachments(
            @RequestParam(value = "demographicNo", required = false) Integer demographicNo,
            HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse) {
        return consumeEReferAttachments(demographicNo);
    }

    /**
     * Consumes the patient's oldest queued Ocean eReferral batch: renders it and archives it in one
     * transaction, so the same batch is never handed out twice.
     *
     * @param demographicNo Integer the patient whose queued batch is wanted
     * @return ResponseEntity 200 with the rendered attachments, 400, 403 or a generic 500
     */
    @PostMapping(value = "/getEReferAttachments", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> consumeEReferAttachments(
            @RequestParam(value = "demographicNo", required = false) Integer demographicNo) {
        if (demographicNo == null || demographicNo <= 0) return ResponseEntity.badRequest().build();
        try {
            var attachments = consultationManager.consumeEReferAttachments(getLoggedInInfo(), demographicNo);
            return ResponseEntity.ok().header("Cache-Control", "private, no-store").body(attachments);
        } catch (SecurityException denied) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (Exception failure) {
            MiscUtils.getLogger().error("Referral attachment consumption failed ({})",
                    failure.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Unable to generate referral attachments");
        }
    }

    /*******************
     * private methods *
     *******************/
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
            doc.setDeleted(ConsultDocs.DELETED);
            consultationManager.saveConsultRequestDoc(getLoggedInInfo(), doc);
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
            doc.setDeleted(ConsultResponseDoc.DELETED);
            consultationManager.saveConsultResponseDoc(getLoggedInInfo(), doc);
        }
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
                var http = RestRequestContext.current();
                if (http != null && Boolean.FALSE.equals(http.getAttribute(
                        io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes.DOCUMENT_WRITE_GRANTED))) {
                    throw new RestForbiddenException("insufficient_scope");
                }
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

    private void requirePatientConsultRead(Integer demographicNo) {
        if (demographicNo == null) {
            throw new RestBadRequestException();
        }
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new RestForbiddenException();
        }
        // The audit row must name this patient; the parameter of the call can be another one.
        RestAuditIdentifiers.patientOpened(demographicNo);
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
}
