/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.openpdf.text.DocumentException;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationRequestListItemDTO;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao.Module;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequestArchive;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequestExt;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequestExtArchive;
import io.github.carlos_emr.carlos.commn.model.ConsultationResponse;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.consultations.ConsultationRequestSearchFilter;
import io.github.carlos_emr.carlos.consultations.ConsultationRequestSearchFilter.SORTDIR;
import io.github.carlos_emr.carlos.consultations.ConsultationResponseSearchFilter;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.webserv.rest.conversion.OtnEconsultConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationAttachment;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationRequestSearchResult;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationResponseSearchResult;
import io.github.carlos_emr.carlos.webserv.rest.to.model.OtnEconsult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationPDFCreator;

/**
 * Spring-managed implementation of the {@link ConsultationManager} interface.
 *
 * <p>Provides the business logic for consultation request/response management, including
 * search, CRUD, eConsult import, attachment handling,
 * PDF generation, and archiving. All patient data access is protected by
 * {@link SecurityInfoManager} privilege checks on the {@code _con} security object.
 *
 * @see ConsultationManager
 * @since 2014 (McMaster University)
 */
@Service
public class ConsultationManagerImpl implements ConsultationManager {

    @Autowired
    ConsultRequestDao consultationRequestDao;
    @Autowired
    ConsultationRequestDao consultationRequestDtoDao;
    @Autowired
    ConsultResponseDao consultationResponseDao;
    @Autowired
    ConsultationServiceDao serviceDao;
    @Autowired
    ProfessionalSpecialistDao professionalSpecialistDao;
    @Autowired
    ConsultDocsDao requestDocDao;
    @Autowired
    ConsultResponseDocDao responseDocDao;
    @Autowired
    PropertyDao propertyDao;
    @Autowired
    Hl7TextInfoDao hl7TextInfoDao;
    @Autowired
    ClinicDAO clinicDao;
    @Autowired
    private ConsultDocsDao consultDocsDao;

    @Autowired
    private FormsManager formsManager;
    @Autowired
    private NioFileManager nioFileManager;

    @Autowired
    DemographicManager demographicManager;
    @Autowired
    SecurityInfoManager securityInfoManager;
    @Autowired
    ConsultationRequestExtDao consultationRequestExtDao;
    @Autowired
    ConsultationRequestExtArchiveDao consultationRequestExtArchiveDao;
    @Autowired
    ConsultationRequestArchiveDao consultationRequestArchiveDao;
    @Autowired
    EReferAttachmentDao eReferAttachmentDao;
    @Autowired
    DocumentManager documentManager;
    @Autowired
    private DocumentAttachmentManager documentAttachmentManager;
    private AttachmentOwnershipService attachmentOwnershipService;

    private final Logger logger = MiscUtils.getLogger();

    // Setter-injected: the older collaborators above are still field-injected, and the tests
    // build this class through its no-arg constructor.
    @Autowired
    public void setAttachmentOwnershipService(AttachmentOwnershipService attachmentOwnershipService) {
        this.attachmentOwnershipService = attachmentOwnershipService;
    }

    public final String CON_REQUEST_ENABLED = "consultRequestEnabled";
    public final String CON_RESPONSE_ENABLED = "consultResponseEnabled";
    public final String ENABLED_YES = "Y";

    private boolean readableChart(LoggedInInfo actor, Integer patient) {
        return patient != null && patient > 0 && securityInfoManager.hasPrivilege(actor, "_con", "r", patient.toString())
                && securityInfoManager.isAllowedAccessToPatientRecord(actor, patient);
    }

    private record Visibility(int total, List<Integer> excluded, Set<Integer> readable) { }

    private Visibility visibility(LoggedInInfo actor, List<Object[]> counts) {
        var objects = new ArrayList<String>();
        objects.add("_con");
        for (var row : counts) {
            if (row[0] instanceof Integer patient && patient > 0) {
                objects.add("_con$" + patient);
                objects.add("_eChart$" + patient);
                objects.add("_demographic$" + patient);
            }
        }
        var access = securityInfoManager.readOnlySnapshot(actor, objects);
        var readable = new HashSet<Integer>();
        int total = 0;
        var excluded = new ArrayList<Integer>();
        for (var row : counts) {
            var patient = (Integer) row[0];
            if (patient != null && patient > 0 && access.hasPrivilege("_con", "r", patient.toString())
                    && access.isAllowedAccessToPatientRecord(patient)) {
                readable.add(patient);
                total = Math.addExact(total, Math.toIntExact(((Number) row[1]).longValue()));
            } else {
                excluded.add(patient);
            }
        }
        return new Visibility(total, excluded, readable);
    }

    @Override
    public List<ConsultationRequestSearchResult> search(LoggedInInfo loggedInInfo, ConsultationRequestSearchFilter filter) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        return convertRequestPage(loggedInInfo, consultationRequestDao.search(filter),
                patient -> readableChart(loggedInInfo, patient));
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public VisiblePage<ConsultationRequestSearchResult> searchPage(LoggedInInfo actor, ConsultationRequestSearchFilter filter) {
        checkPrivilege(actor, SecurityInfoManager.READ);
        var visible = visibility(actor, consultationRequestDao.countsByPatient(filter));
        if (visible.total() <= filter.getStartIndex() || filter.getNumToReturn() <= 0) {
            return new VisiblePage<>(List.of(), visible.total());
        }
        var rows = consultationRequestDao.search(filter, visible.excluded());
        return new VisiblePage<>(convertRequestPage(actor, rows, visible.readable()::contains), visible.total());
    }

    private List<ConsultationRequestSearchResult> convertRequestPage(LoggedInInfo loggedInInfo, List<Object[]> result,
            Predicate<Integer> readable) {
        var r = new ArrayList<ConsultationRequestSearchResult>();
        for (Object[] items : result) {
            ConsultationRequest consultRequest = (ConsultationRequest) items[0];
            Integer patient = consultRequest.getDemographicId();
            if (!readable.test(patient)) {
                continue;
            }
            LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.searchRequest", "id=" + consultRequest.getId());
            r.add(convertToRequestSearchResult(loggedInInfo, items));
        }
        return r;
    }

    @Override
    public List<ConsultationResponseSearchResult> search(LoggedInInfo loggedInInfo, ConsultationResponseSearchFilter filter) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        return convertResponsePage(loggedInInfo, consultationResponseDao.search(filter),
                patient -> readableChart(loggedInInfo, patient));
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public VisiblePage<ConsultationResponseSearchResult> searchPage(LoggedInInfo actor, ConsultationResponseSearchFilter filter) {
        checkPrivilege(actor, SecurityInfoManager.READ);
        var visible = visibility(actor, consultationResponseDao.countsByPatient(filter));
        if (visible.total() <= filter.getStartIndex() || filter.getNumToReturn() <= 0) {
            return new VisiblePage<>(List.of(), visible.total());
        }
        var rows = consultationResponseDao.search(filter, visible.excluded());
        return new VisiblePage<>(convertResponsePage(actor, rows, visible.readable()::contains), visible.total());
    }

    private List<ConsultationResponseSearchResult> convertResponsePage(LoggedInInfo loggedInInfo, List<Object[]> result,
            Predicate<Integer> readable) {
        var r = new ArrayList<ConsultationResponseSearchResult>();
        for (Object[] items : result) {
            ConsultationResponse consultResponse = (ConsultationResponse) items[0];
            Integer patient = consultResponse.getDemographicNo();
            if (!readable.test(patient)) {
                continue;
            }
            LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.searchResponse", "id=" + consultResponse.getId());
            r.add(convertToResponseSearchResult(loggedInInfo, items));
        }
        return r;
    }

    @Override
    public int getConsultationCount(ConsultationRequestSearchFilter filter) {
        return consultationRequestDao.getConsultationCount2(filter);
    }

    @Override
    public int getConsultationCount(ConsultationResponseSearchFilter filter) {
        return consultationResponseDao.getConsultationCount(filter);
    }

    @Override
    public boolean hasOutstandingConsultations(LoggedInInfo loggedInInfo, Integer demographicNo) {
        return hasOutstandingConsultations(loggedInInfo, demographicNo, new Date());
    }

    /**
     * Checks whether a patient has incomplete consultation requests strictly older than one
     * calendar month relative to the supplied {@code referenceDate}.
     *
     * @param loggedInInfo LoggedInInfo the current user's session info
     * @param demographicNo Integer the patient demographic number
     * @param referenceDate Date the reference timestamp used for threshold comparison
     * @return boolean {@code true} if at least one incomplete consultation referral exceeds one month
     */
    boolean hasOutstandingConsultations(LoggedInInfo loggedInInfo, Integer demographicNo, Date referenceDate) {
        //Outstanding consultations = Incomplete consultation requests > 1 month
        ConsultationRequestSearchFilter filter = new ConsultationRequestSearchFilter();
        filter.setDemographicNo(demographicNo);
        filter.setNumToReturn(100);
        filter.setSortDir(SORTDIR.asc);

        List<ConsultationRequestSearchResult> results = search(loggedInInfo, filter);
        boolean outstanding = false;
        for (ConsultationRequestSearchResult result : results) {
            if (isReferralOlderThanOneMonth(result.getReferralDate(), referenceDate)) {
                outstanding = true;
                break;
            }
        }
        return outstanding;
    }

    /**
     * Checks whether a consultation referral date is strictly more than one calendar month
     * earlier than the supplied reference date at calendar-date precision, advancing across
     * year boundaries (for example, December into the following January) without treating a
     * midnight-stored {@code TemporalType.DATE} referral as overdue on the threshold date itself.
     *
     * @param referralDate Date the consultation referral date to evaluate; may be {@code null}
     * @param referenceDate Date the comparison timestamp (typically current time); may be {@code null}
     * @return boolean {@code true} if both dates are non-null and {@code referenceDate}'s calendar date
     *         is strictly after {@code referralDate} plus one calendar month; {@code false} otherwise
     */
    static boolean isReferralOlderThanOneMonth(Date referralDate, Date referenceDate) {
        if (referralDate == null || referenceDate == null) {
            return false;
        }
        LocalDate referralLocalDate = toLocalDate(referralDate);
        LocalDate referenceLocalDate = toLocalDate(referenceDate);
        return referenceLocalDate.isAfter(referralLocalDate.plusMonths(1));
    }

    private static LocalDate toLocalDate(Date date) {
        if (date instanceof java.sql.Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        return Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    /**
     * Loads a request with associations initialized for detached detail rendering.
     * Audits the read only when the request exists.
     *
     * @param loggedInInfo authenticated caller whose consultation read privilege is checked
     * @param id consultation request identifier
     * @return the populated request, or {@code null} when absent
     * @throws SecurityException if the caller lacks consultation read privilege
     */
    @Override
    public ConsultationRequest getRequest(LoggedInInfo loggedInInfo, Integer id) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        ConsultationRequest request = consultationRequestDao.findWithAssociations(id);
        // An unknown id returns null to the caller; it is not audited as a successful read.
        if (request != null) {
            LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.getRequest", "id=" + request.getId());
        }

        return request;
    }

    /**
     * Retrieves a consultation response and audits the read when the response exists.
     *
     * @param loggedInInfo current authenticated session information
     * @param id consultation response identifier
     * @return the consultation response, or {@code null} when it does not exist; missing responses
     * are not recorded as successful reads
     * @since 2026-01-24
     */
    @Override
    public ConsultationResponse getResponse(LoggedInInfo loggedInInfo, Integer id) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        ConsultationResponse response = consultationResponseDao.find(id);
        // An unknown id returns null to the caller; it is not audited as a successful read.
        if (response != null) {
            LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.getResponse", "id=" + response.getId());
        }

        return response;
    }

    @Override
    public List<ConsultationServices> getConsultationServices() {
        List<ConsultationServices> services = serviceDao.findActive();
        for (ConsultationServices service : services) {
            if (service.getServiceDesc().equals(serviceDao.REFERRING_DOCTOR)) {
                services.remove(service);
                break;
            }
        }
        return services;
    }

    @Override
    public List<ProfessionalSpecialist> getReferringDoctorList() {
        ConsultationServices service = serviceDao.findReferringDoctorService(serviceDao.ACTIVE_ONLY);
        return (service == null) ? null : service.getSpecialists();
    }

    @Override
    public ProfessionalSpecialist getProfessionalSpecialist(Integer id) {
        return professionalSpecialistDao.find(id);
    }

    @Override
    @Transactional
    public void saveConsultationRequest(LoggedInInfo loggedInInfo, ConsultationRequest request) {
        if (request.getId() == null) { //new consultation request
            checkPrivilege(loggedInInfo, SecurityInfoManager.WRITE);

            ProfessionalSpecialist specialist = request.getProfessionalSpecialist();
            request.setProfessionalSpecialist(null);
            consultationRequestDao.persist(request);

            request.setProfessionalSpecialist(specialist);
            consultationRequestDao.merge(request);
        } else {
            checkPrivilege(loggedInInfo, SecurityInfoManager.UPDATE);

            consultationRequestDao.merge(request);
        }
        // Batch saves the provided extras if any exist
        if (!request.getExtras().isEmpty()) {
            saveOrUpdateExts(request.getId(), request.getExtras());
            // Sets the request's extras to all current extras with the updated information
            List<ConsultationRequestExt> extras = consultationRequestExtDao.getConsultationRequestExts(request.getId());
            request.setExtras(extras);
        }
        LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.saveConsultationRequest", "id=" + request.getId());
    }

    @Override
    public void saveConsultationResponse(LoggedInInfo loggedInInfo, ConsultationResponse response) {
        if (response.getId() == null) { //new consultation response
            checkPrivilege(loggedInInfo, SecurityInfoManager.WRITE);

            consultationResponseDao.persist(response);
        } else {
            checkPrivilege(loggedInInfo, SecurityInfoManager.UPDATE);

            consultationResponseDao.merge(response);
        }
        LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.saveConsultationResponse", "id=" + response.getId());
    }

    @Override
    public List<ConsultDocs> getConsultRequestDocs(LoggedInInfo loggedInInfo, Integer requestId) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        List<ConsultDocs> docs = requestDocDao.findByRequestId(requestId);
        LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.getConsultRequestDocs", "consult id=" + requestId);

        return docs;
    }

    @Override
    public List<ConsultResponseDoc> getConsultResponseDocs(LoggedInInfo loggedInInfo, Integer responseId) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        List<ConsultResponseDoc> docs = responseDocDao.findByResponseId(responseId);
        LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.getConsultResponseDocs", "consult id=" + responseId);

        return docs;
    }

    @Override
    public void saveConsultRequestDoc(LoggedInInfo loggedInInfo, ConsultDocs doc) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.UPDATE);

        if (doc.getId() == null) { //new consultation attachment
            requestDocDao.persist(doc);
        } else {
            requestDocDao.merge(doc); //only used for setting doc "deleted"
        }
        LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.saveConsultRequestDoc", "id=" + doc.getId());
    }

    @Override
    public void saveConsultResponseDoc(LoggedInInfo loggedInInfo, ConsultResponseDoc doc) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.UPDATE);

        if (doc.getId() == null) { //new consultation attachment
            responseDocDao.persist(doc);
        } else {
            responseDocDao.merge(doc); //only used for setting doc "deleted"
        }
        LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.saveConsultResponseDoc", "id=" + doc.getId());
    }

    @Override
    public void enableConsultRequestResponse(boolean conRequest, boolean conResponse) {
        Property consultRequestEnabled = new Property(CON_REQUEST_ENABLED);
        Property consultResponseEnabled = new Property(CON_RESPONSE_ENABLED);

        List<Property> results = propertyDao.findByName(CON_REQUEST_ENABLED);
        if (results.size() > 0) consultRequestEnabled = results.get(0);
        results = propertyDao.findByName(CON_RESPONSE_ENABLED);
        if (results.size() > 0) consultResponseEnabled = results.get(0);

        consultRequestEnabled.setValue(conRequest ? ENABLED_YES : null);
        consultResponseEnabled.setValue(conResponse ? ENABLED_YES : null);

        propertyDao.merge(consultRequestEnabled);
        propertyDao.merge(consultResponseEnabled);

        ConsultationServices referringDocService = serviceDao.findReferringDoctorService(serviceDao.WITH_INACTIVE);
        if (referringDocService == null) referringDocService = new ConsultationServices(serviceDao.REFERRING_DOCTOR);
        if (conResponse) referringDocService.setActive(serviceDao.ACTIVE);
        else referringDocService.setActive(serviceDao.INACTIVE);

        serviceDao.merge(referringDocService);
    }

    @Override
    public boolean isConsultRequestEnabled() {
        List<Property> results = propertyDao.findByName(CON_REQUEST_ENABLED);
        if (results.size() > 0 && ENABLED_YES.equals(results.get(0).getValue())) return true;
        return false;
    }

    @Override
    public boolean isConsultResponseEnabled() {
        List<Property> results = propertyDao.findByName(CON_RESPONSE_ENABLED);
        if (results.size() > 0 && ENABLED_YES.equals(results.get(0).getValue())) return true;
        return false;
    }

    /**
     * Import a PDF formatted OTN eConsult.
     *
     * @throws Exception
     */
    @Override
    public void importEconsult(LoggedInInfo loggedInInfo, OtnEconsult otnEconsult) throws Exception {
        checkPrivilege(loggedInInfo, SecurityInfoManager.WRITE);

        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.require(
                loggedInInfo, securityInfoManager, "_con", "w", otnEconsult.getDemographicNo());
        // convert to a CARLOS Document
        OtnEconsultConverter otnEconsultConverter = new OtnEconsultConverter();
        Document document = otnEconsultConverter.getAsDomainObject(loggedInInfo, otnEconsult);
        CtlDocumentPK ctlDocumentPk = new CtlDocumentPK(Module.DEMOGRAPHIC.getName(), otnEconsult.getDemographicNo(), null);
        CtlDocument ctlDocument = new CtlDocument();
        ctlDocument.setStatus("A");
        ctlDocument.setId(ctlDocumentPk);

        // save the document
        document = documentManager.addDocument(loggedInInfo, document, ctlDocument);

        if (document == null) {
            throw new Exception("Unknown exception during document save");
        }

        LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.importEconsult", "eConsult saved for demographic " + otnEconsult.getDemographicNo());

    }

    @Override
    public List<Document> getEconsultDocuments(LoggedInInfo loggedInInfo, int demographicNo) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        return documentManager.getDemographicDocumentsByDocumentType(loggedInInfo, demographicNo, DocumentDao.DocumentType.ECONSULT);
    }

    /**
     * Gets attachments for use on an eReferral for the provided demographic number. It only gets the oldest prepped attachments within the past hour.
     *
     * @param loggedInInfo  The current user's logged in info
     * @param request       The HttpRequest for printing any forms
     * @param response      The HttpResponse for printing any forms
     * @param demographicNo The demographic number to get the attachments for
     * @return List of ConsultationAttachments containing the file name and data and the attachment id and type,
     * @throws PDFGenerationException Thrown if an error occurs while generating pdf
     */
    @Override
    public List<ConsultationAttachment> getEReferAttachments(LoggedInInfo loggedInInfo, HttpServletRequest request, HttpServletResponse response, Integer demographicNo) throws PDFGenerationException {
        return renderEReferAttachments(loggedInInfo, demographicNo, false);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(rollbackFor = PDFGenerationException.class)
    public List<ConsultationAttachment> consumeEReferAttachments(LoggedInInfo actor, Integer demographicNo)
            throws PDFGenerationException {
        return renderEReferAttachments(actor, demographicNo, true);
    }

    private List<ConsultationAttachment> renderEReferAttachments(LoggedInInfo loggedInInfo, Integer demographicNo, boolean consume)
            throws PDFGenerationException {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        // The patient number comes from the REST caller, so the role-level check above is not
        // enough: the caller must also be allowed to read this patient's consultations and chart
        // before any queued attachment is loaded or rendered.
        if (demographicNo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("missing required sec object (_con)");
        }

        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.HOUR_OF_DAY, -1);
        if (consume && !securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo)) {
            throw new SecurityException("Missing consultation write access");
        }
        LogAction.addLogSynchronous(loggedInInfo, consume ? "ConsultationManager.consumeEReferAttachments"
                : "ConsultationManager.getEReferAttachments", "demographicNo=" + demographicNo);
        EReferAttachment eReferAttachment = consume
                ? eReferAttachmentDao.lockOldestByDemographic(demographicNo, calendar.getTime())
                : eReferAttachmentDao.getRecentByDemographic(demographicNo, calendar.getTime());
        if (eReferAttachment == null) {
            return Collections.emptyList();
        }

        Set<String> ownedAttachmentKeys = findOwnedEReferAttachmentKeys(eReferAttachment, demographicNo);

        List<ConsultationAttachment> consultationAttachments = new ArrayList<>();
        int droppedAttachments = 0;
        for (EReferAttachmentData eReferAttachmentData : eReferAttachment.getAttachments()) {
            if (!ownedAttachmentKeys.contains(eReferAttachmentKey(eReferAttachmentData.getLabType(), eReferAttachmentData.getLabId()))) {
                // Defence in depth for issue #3867: never render and send a record that is not this
                // patient's, including rows queued before ERefer2Action verified ownership.
                droppedAttachments++;
                continue;
            }
            try {
                ConsultationAttachment consultationAttachment = null;
                switch (eReferAttachmentData.getLabType()) {
                    case ConsultDocs.DOCTYPE_EFORM:
                        Path eFormPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.EFORM, eReferAttachmentData.getLabId());
                        String eFormName = String.format("EForm_%03d.pdf", eReferAttachmentData.getLabId());
                        consultationAttachment = new ConsultationAttachment(eReferAttachmentData.getLabId(), DocumentType.EFORM.getType(), eFormName, Files.readAllBytes(eFormPDFPath));
                        break;
                    case ConsultDocs.DOCTYPE_DOC:
                        Path eDocPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.DOC, eReferAttachmentData.getLabId());
                        String eDocName = String.format("Doc_%03d.pdf", eReferAttachmentData.getLabId());
                        consultationAttachment = new ConsultationAttachment(eReferAttachmentData.getLabId(), DocumentType.DOC.getType(), eDocName, Files.readAllBytes(eDocPDFPath));
                        break;
                    case ConsultDocs.DOCTYPE_LAB:
                        Path labPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.LAB, eReferAttachmentData.getLabId());
                        String labName = String.format("Lab_%03d.pdf", eReferAttachmentData.getLabId());
                        consultationAttachment = new ConsultationAttachment(eReferAttachmentData.getLabId(), DocumentType.LAB.getType(), labName, Files.readAllBytes(labPDFPath));
                        break;
                    case ConsultDocs.DOCTYPE_HRM:
                        Path hrmPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.HRM, eReferAttachmentData.getLabId());
                        String hrmName = String.format("HRM_%03d.pdf", eReferAttachmentData.getLabId());
                        consultationAttachment = new ConsultationAttachment(eReferAttachmentData.getLabId(), DocumentType.HRM.getType(), hrmName, Files.readAllBytes(hrmPDFPath));
                        break;
                    // Checkout the comment in ConsultationWebService:getEReferAttachments() for more details
                    // case ConsultDocs.DOCTYPE_FORM:
                    // 	Path formPDFPath = formsManager.renderForm(request, response, eReferAttachmentData.getLabId(), demographicNo);
                    // 	String formName = String.format("Form_%03d.pdf", eReferAttachmentData.getLabId());
                    // 	consultationAttachment = new ConsultationAttachment(eReferAttachmentData.getLabId(), DocumentType.FORM.getType(), formName, Files.readAllBytes(formPDFPath));
                    // 	break;
                    default:
                        break;
                }
                if (consultationAttachment != null) {
                    consultationAttachments.add(consultationAttachment);
                }
            } catch (IOException e) {
                throw new PDFGenerationException("Attachment " + eReferAttachmentData.getLabType() + " " + eReferAttachmentData.getLabId() + " encountered an error while generating the file data", e);
            }
        }

        if (droppedAttachments > 0) {
            logger.warn("Dropped {} Ocean eReferral attachment(s) not owned by the requested patient", droppedAttachments);
        }

        if (consume && !consultationAttachments.isEmpty() && droppedAttachments == 0
                && consultationAttachments.size() == eReferAttachment.getAttachments().size()) {
            eReferAttachment.setArchived(true);
            eReferAttachmentDao.merge(eReferAttachment);
        } else if (consume && !eReferAttachment.getAttachments().isEmpty()) {
            throw new SecurityException("Incomplete referral batch");
        }
        return consultationAttachments;
    }

    /**
     * Returns the {@code type:id} keys of the queued eReferral attachments that belong to the
     * requested patient, with one batched ownership lookup per attachment type.
     *
     * <p>The queued row must itself be for the requested patient; otherwise nothing is owned.
     * Types without an ownership source (forms, unknown codes) are never owned; the renderer
     * skips those anyway.</p>
     */
    private Set<String> findOwnedEReferAttachmentKeys(EReferAttachment eReferAttachment, Integer demographicNo) {
        if (demographicNo == null || !demographicNo.equals(eReferAttachment.getDemographicNo())
                || eReferAttachment.getAttachments() == null) {
            return Collections.emptySet();
        }
        Map<DocumentType, Set<Integer>> idsByType = new EnumMap<>(DocumentType.class);
        for (EReferAttachmentData data : eReferAttachment.getAttachments()) {
            DocumentType type = documentTypeForCode(data.getLabType());
            if (type != null && data.getLabId() != null) {
                idsByType.computeIfAbsent(type, k -> new HashSet<>()).add(data.getLabId());
            }
        }
        Set<String> owned = new HashSet<>();
        for (Map.Entry<DocumentType, Set<Integer>> entry : idsByType.entrySet()) {
            for (Integer id : attachmentOwnershipService.findOwnedIds(entry.getKey(), demographicNo, entry.getValue())) {
                owned.add(eReferAttachmentKey(entry.getKey().getType(), id));
            }
        }
        return owned;
    }

    private static DocumentType documentTypeForCode(String code) {
        for (DocumentType type : DocumentType.values()) {
            if (type.getType().equals(code)) {
                return type;
            }
        }
        return null;
    }

    private static String eReferAttachmentKey(String typeCode, Integer id) {
        return typeCode + ":" + id;
    }

    /**
     * Maps a raw JPA projection array to a ConsultationRequestSearchResult DTO.
     * Array indices match the DAO SELECT column order: [0]=ConsultationRequest,
     * [1]=ProfessionalSpecialist, [2]=ConsultationServices, [3]=Demographic, [4]=Provider.
     *
     * @param items Object[] the JPA projection row
     * @return ConsultationRequestSearchResult the populated DTO
     */
    private ConsultationRequestSearchResult convertToRequestSearchResult(LoggedInInfo loggedInInfo, Object[] items) {
        ConsultationRequestSearchResult result = new ConsultationRequestSearchResult();

        ConsultationRequest consultRequest = (ConsultationRequest) items[0];
        ProfessionalSpecialist professionalSpecialist = (ProfessionalSpecialist) items[1];
        ConsultationServices consultationServices = (ConsultationServices) items[2];
        Demographic demographic = (Demographic) items[3];
        Provider provider = (Provider) items[4];


        result.setAppointmentDate(joinDateAndTime(consultRequest.getAppointmentDate(), consultRequest.getAppointmentTime()));
        result.setConsultantSnapshot(io.github.carlos_emr.carlos.webserv.rest.conversion.EmbeddedRecordSnapshots.professionalSpecialist(loggedInInfo, professionalSpecialist));
        result.setDemographicSnapshot(io.github.carlos_emr.carlos.webserv.rest.conversion.EmbeddedRecordSnapshots.demographic(loggedInInfo, demographic));
        result.setId(consultRequest.getId());
        result.setLastFollowUp(consultRequest.getFollowUpDate());
        result.setMrpSnapshot(io.github.carlos_emr.carlos.webserv.rest.conversion.EmbeddedRecordSnapshots.provider(loggedInInfo, provider));
        result.setReferralDate(consultRequest.getReferralDate());
        result.setServiceName(consultationServices == null ? null : consultationServices.getServiceDesc());
        result.setStatus(consultRequest.getStatus());
        result.setUrgency(consultRequest.getUrgency());

        if (consultRequest.getSendTo() != null && !consultRequest.getSendTo().isEmpty() && !consultRequest.getSendTo().equals("-1")) {
            result.setTeamName(consultRequest.getSendTo());
        }

        return result;
    }

    /**
     * Maps a raw JPA projection array to a ConsultationResponseSearchResult DTO.
     * Array indices match the DAO SELECT column order: [0]=ConsultationResponse,
     * [1]=ProfessionalSpecialist, [2]=Demographic, [3]=Provider.
     *
     * @param items Object[] the JPA projection row
     * @return ConsultationResponseSearchResult the populated DTO
     */
    private ConsultationResponseSearchResult convertToResponseSearchResult(LoggedInInfo loggedInInfo, Object[] items) {
        ConsultationResponseSearchResult result = new ConsultationResponseSearchResult();

        ConsultationResponse consultResponse = (ConsultationResponse) items[0];
        ProfessionalSpecialist professionalSpecialist = (ProfessionalSpecialist) items[1];
        Demographic demographic = (Demographic) items[2];
        Provider provider = (Provider) items[3];


        result.setAppointmentDate(joinDateAndTime(consultResponse.getAppointmentDate(), consultResponse.getAppointmentTime()));
        result.setReferringDoctorSnapshot(io.github.carlos_emr.carlos.webserv.rest.conversion.EmbeddedRecordSnapshots.professionalSpecialist(loggedInInfo, professionalSpecialist));
        result.setDemographicSnapshot(io.github.carlos_emr.carlos.webserv.rest.conversion.EmbeddedRecordSnapshots.demographic(loggedInInfo, demographic));
        result.setId(consultResponse.getId());
        result.setLastFollowUp(consultResponse.getFollowUpDate());
        result.setProviderSnapshot(io.github.carlos_emr.carlos.webserv.rest.conversion.EmbeddedRecordSnapshots.provider(loggedInInfo, provider));
        result.setReferralDate(consultResponse.getReferralDate());
        result.setResponseDate(consultResponse.getResponseDate());
        result.setStatus(consultResponse.getStatus());
        result.setUrgency(consultResponse.getUrgency());

        if (consultResponse.getSendTo() != null && !consultResponse.getSendTo().isEmpty() && !consultResponse.getSendTo().equals("-1")) {
            result.setTeamName(consultResponse.getSendTo());
        }

        return result;
    }

    /**
     * Merges date-only and time-only Date values into a single Date. The legacy schema
     * stores appointment date and time in separate columns; this combines them.
     *
     * @param date Date the date component (year, month, day)
     * @param time Date the time component (hour, minute, second)
     * @return Date the combined date-time, or null if either input is null
     */
    private Date joinDateAndTime(Date date, Date time) {

        if (date == null || time == null) {
            return null;
        }
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);

        Calendar timeCal = Calendar.getInstance();
        timeCal.setTime(time);

        cal.set(Calendar.HOUR_OF_DAY, timeCal.get(Calendar.HOUR_OF_DAY));
        cal.set(Calendar.MINUTE, timeCal.get(Calendar.MINUTE));
        cal.set(Calendar.SECOND, timeCal.get(Calendar.SECOND));

        return cal.getTime();
    }

    /**
     * Verifies the current user has the specified privilege on the consultation
     * security object ("_con"). Throws RuntimeException if access is denied.
     *
     * @param loggedInInfo LoggedInInfo the current user session
     * @param privilege String the privilege level (SecurityInfoManager.READ, WRITE, etc.)
     */
    private void checkPrivilege(LoggedInInfo loggedInInfo, String privilege) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", privilege, null)) {
            throw new RuntimeException("Access Denied");
        }
    }

    @Override
    public List<ProfessionalSpecialist> findByService(LoggedInInfo loggedInInfo, String serviceName) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        List<ProfessionalSpecialist> results = professionalSpecialistDao.findByService(serviceName);

        LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.findByService", "serviceName" + serviceName);


        return results;
    }

    @Override
    public List<ProfessionalSpecialist> findByServiceId(LoggedInInfo loggedInInfo, Integer serviceId) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        List<ProfessionalSpecialist> results = professionalSpecialistDao.findByServiceId(serviceId);

        LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.findByServiceId", "serviceId" + serviceId);


        return results;
    }

    @Override
    public List<ConsultDocs> getAttachedDocumentsByType(LoggedInInfo loggedInInfo, Integer consultRequestId, String docType) {
        return consultDocsDao.findByRequestIdDocType(consultRequestId, docType);
    }

    @Override
    public Path renderConsultationForm(HttpServletRequest request) throws PDFGenerationException {
        Path path = null;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream();) {
            ConsultationPDFCreator consultationPDFCreator = new ConsultationPDFCreator(request, outputStream);
            consultationPDFCreator.printPdf(loggedInInfo);
            path = nioFileManager.saveTempFile("temporaryPDF" + new Date().getTime(), outputStream);
        } catch (IOException | DocumentException e) {
            throw new PDFGenerationException("An error occurred while creating the pdf of the consultation request", e);
        }
        return path;
    }

    @Override
    public List<EctFormData.PatientForm> getAttachedForms(LoggedInInfo loggedInInfo, int consultRequestId, int demographicNo) {
        // Consultation readers may not be allowed to read clinical forms. All consultation
        // screens and packet builders use this filtered list; the omission notice compares it
        // with the stored relationships without exposing or rendering those forms.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ,
                Integer.toString(demographicNo))) {
            return Collections.emptyList();
        }
        return filterAttachedForms(loggedInInfo, demographicNo,
                getAttachedDocumentsByType(loggedInInfo, consultRequestId, ConsultDocs.DOCTYPE_FORM));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<EctFormData.PatientForm> getAttachedForms(LoggedInInfo loggedInInfo, int consultRequestId,
            int demographicNo, List<ConsultDocs> attachedForms) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ,
                Integer.toString(demographicNo))) {
            return Collections.emptyList();
        }
        return filterAttachedForms(loggedInInfo, demographicNo, attachedForms);
    }

    private List<EctFormData.PatientForm> filterAttachedForms(LoggedInInfo loggedInInfo, int demographicNo,
            List<ConsultDocs> attachedForms) {
        List<EctFormData.PatientForm> filteredForms = new ArrayList<>(attachedForms.size());
        /*
         * Sure wish we didn't have to do this.  It's the only option without having to refactor a
         * whole string of dated code.
         */
        List<EctFormData.PatientForm> allForms = formsManager.getEncounterFormsbyDemographicNumber(loggedInInfo, demographicNo, true, true);
        Map<String, EctFormData.PatientForm> formById = new HashMap<>(allForms.size());
        for (EctFormData.PatientForm form : allForms) {
            formById.put(form.getFormId(), form);
        }

        for (ConsultDocs attached : attachedForms) {
            EctFormData.PatientForm form = formById.get(String.valueOf(attached.getDocumentNo()));
            if (form != null) {
                filteredForms.add(form);
            }
        }

        return filteredForms;
    }

    @Override
    public List<EFormData> getAttachedEForms(String requestId) {
        return EFormUtil.listPatientEformsCurrentAttachedToConsult(requestId);
    }

    @Override
    public ArrayList<HashMap<String, ? extends Object>> getAttachedHRMDocuments(LoggedInInfo loggedInInfo, String demographicNo, String requestId) {
        return getAttachedHRMDocuments(loggedInInfo, demographicNo, requestId,
                getAttachedDocumentsByType(loggedInInfo, Integer.parseInt(requestId), ConsultDocs.DOCTYPE_HRM));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ArrayList<HashMap<String, ? extends Object>> getAttachedHRMDocuments(LoggedInInfo loggedInInfo,
            String demographicNo, String requestId, List<ConsultDocs> attachedHRMDocuments) {
        // An optional attachment lookup is not an attempted direct HRM access. Match HRMUtil's
        // global gate without generating a false denial audit during an ordinary consult view.
        if (attachedHRMDocuments.isEmpty()
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, (String) null)) {
            return new ArrayList<>();
        }
        //TODO: refactor HRMUtil so that it's possible to call a function, pass in a particular HRM ID, and return the same information for that HRM that listHRMDocuments does
        //		once this is done, would be possible to simply iterate over attachedHRMDocuments
        //		In the absence of the above refactoring, the following gets the full listHRMDocuments and then filters for only the items that are actually attached to the consult
        ArrayList<HashMap<String, ? extends Object>> allHRMDocuments = HRMUtil.listHRMDocuments(loggedInInfo, "report_date", false, demographicNo, false);
        ArrayList<HashMap<String, ? extends Object>> filteredHRMDocuments = new ArrayList<>(attachedHRMDocuments.size());
        Map<Integer, HashMap<String, ? extends Object>> hrmDocumentById = new HashMap<>(allHRMDocuments.size());
        for (HashMap<String, ? extends Object> hrmDocument : allHRMDocuments) {
            Integer hrmDocumentId = getHrmDocumentId(hrmDocument);
            if (hrmDocumentId != null) {
                hrmDocumentById.put(hrmDocumentId, hrmDocument);
            }
        }

        for (ConsultDocs attachedHRMDocument : attachedHRMDocuments) {
            HashMap<String, ? extends Object> hrmDocument = hrmDocumentById.get(attachedHRMDocument.getDocumentNo());
            if (hrmDocument != null) {
                filteredHRMDocuments.add(hrmDocument);
            }
        }
        //return the subset of listHRMDocuments that is attached
        return filteredHRMDocuments;
    }

    /**
     * Extracts and normalizes the HRM document ID stored in a listHRMDocuments map entry.
     *
     * <p>The legacy HRM utility may return IDs as either {@link Number} or {@link String}
     * values depending on the backing query path, so this helper converts both forms into
     * a consistent {@link Integer} key for map-based lookups.</p>
     *
     * @param hrmDocument Map<String, ? extends Object> the HRM document entry returned by HRMUtil
     * @return Integer the normalized HRM document ID, or {@code null} when the entry has no usable ID
     * @since 2026-04-17
     */
    private Integer getHrmDocumentId(Map<String, ? extends Object> hrmDocument) {
        Object hrmDocumentId = hrmDocument.get("id");
        if (hrmDocumentId instanceof Number) {
            return ((Number) hrmDocumentId).intValue();
        }
        if (hrmDocumentId instanceof String) {
            try {
                return Integer.valueOf((String) hrmDocumentId);
            } catch (NumberFormatException e) {
                logger.debug("Invalid HRM document ID format encountered");
                return null;
            }
        }
        return null;
    }

    @Override
    @Transactional
    public void archiveConsultationRequest(Integer requestId) {
        ConsultationRequest c = consultationRequestDao.findWithAssociations(requestId);
        if (c != null) {
            List<ConsultationRequestExt> exts = consultationRequestExtDao.getConsultationRequestExts(requestId);

            ConsultationRequestArchive a = new ConsultationRequestArchive();
            a.setAllergies(c.getAllergies());
            a.setAppointmentDate(c.getAppointmentDate());
            a.setAppointmentInstructions(c.getAppointmentInstructions());
            a.setAppointmentTime(c.getAppointmentTime());
            a.setClinicalInfo(c.getClinicalInfo());
            a.setConcurrentProblems(c.getConcurrentProblems());
            a.setCurrentMeds(c.getCurrentMeds());
            a.setDemographicId(c.getDemographicId());
            a.setFdid(c.getFdid());
            a.setFollowUpDate(c.getFollowUpDate());
            a.setLastUpdateDate(c.getLastUpdateDate());
            a.setLetterheadAddress(c.getLetterheadAddress());
            a.setLetterheadFax(c.getLetterheadFax());
            a.setLetterheadName(c.getLetterheadName());
            a.setLetterheadPhone(c.getLetterheadPhone());
            a.setLookupListItem(c.getLookupListItem());
            a.setPatientWillBook(c.isPatientWillBook());
            //	a.setProfessionalSpecialist(c.getProfessionalSpecialist());
            a.setProviderNo(c.getProviderNo());
            a.setReasonForReferral(c.getReasonForReferral());
            a.setReferralDate(c.getReferralDate());
            a.setRequestId(requestId);
            a.setSendTo(c.getSendTo());
            a.setServiceId(c.getServiceId());
            a.setSignatureImg(c.getSignatureImg());
            a.setSiteName(c.getSiteName());
            a.setSource(c.getSource());
            a.setStatus(c.getStatus());
            a.setStatusText(c.getStatusText());
            a.setUrgency(c.getUrgency());


            consultationRequestArchiveDao.persist(a);

            if (c.getProfessionalSpecialist() != null) {
                ProfessionalSpecialist professionalSpecialist = professionalSpecialistDao.find(c.getProfessionalSpecialist().getId());
                if (professionalSpecialist != null) {
                    a.setProfessionalSpecialist(professionalSpecialist);
                    consultationRequestArchiveDao.merge(a);
                }
            }


            //List<ConsultationRequestExtArchive> aExts = new ArrayList<ConsultationRequestExtArchive>();
            for (ConsultationRequestExt e : exts) {
                ConsultationRequestExtArchive aext = new ConsultationRequestExtArchive();
                aext.setDateCreated(e.getDateCreated());
                aext.setKey(e.getKey());
                aext.setOriginalId(e.getId());
                aext.setRequestId(requestId);
                aext.setValue(e.getValue());
                aext.setConsultationRequestArchiveId(a.getId());
                //aExts.add(aext);

                consultationRequestExtArchiveDao.persist(aext);
            }
        }
    }

    /**
     * Saves or updates consultation request extras depending on if the key already exists in the table
     *
     * @param requestId The id of the consultation request the extras are linked to
     * @param extras    A list of extras to save or update
     */
    @Override
    public void saveOrUpdateExts(int requestId, List<ConsultationRequestExt> extras) {
        List<ConsultationRequestExt> existingExtras = consultationRequestExtDao.getConsultationRequestExts(requestId);
        Map<String, ConsultationRequestExt> extraMap = getExtsAsMap(existingExtras);
        List<ConsultationRequestExt> newExtras = new ArrayList<>();

        for (ConsultationRequestExt extra : extras) {
            extra.setRequestId(requestId);

            // If the map contains the key then the extra already exists and will be updated, else saves a new one
            ConsultationRequestExt savedExtra = extraMap.get(extra.getKey());
            if (savedExtra != null) {
                // If the value isn't the same, update it
                if (!savedExtra.getValue().equals(extra.getValue())) {
                    savedExtra.setValue(extra.getValue());
                    consultationRequestExtDao.merge(savedExtra);
                }
            } else {
                extra.setDateCreated(new Date());
                newExtras.add(extra);
            }
        }

        // If there are new extras, batch persists them
        if (!newExtras.isEmpty()) {
            consultationRequestExtDao.batchPersistAtomically(newExtras);
        }
    }

    @Override
    public Map<String, ConsultationRequestExt> getExtsAsMap(List<ConsultationRequestExt> extras) {
        Map<String, ConsultationRequestExt> extraMap = new HashMap<>();

        for (ConsultationRequestExt extra : extras) {
            extraMap.put(extra.getKey(), extra);
        }

        return extraMap;
    }

    @Override
    public Map<String, String> getExtValuesAsMap(List<ConsultationRequestExt> extras) {
        Map<String, String> extraMap = new HashMap<>();

        for (ConsultationRequestExt extra : extras) {
            extraMap.put(extra.getKey(), extra.getValue());
        }

        return extraMap;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ConsultationRequestListItemDTO> getConsultationDTOs(LoggedInInfo loggedInInfo, Integer demographicId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, demographicId)) {
            throw new SecurityException("missing required sec object (_con)");
        }
        List<ConsultationRequestListItemDTO> results = consultationRequestDtoDao.findConsultationDTOsByDemographicId(demographicId);
        LogAction.addLogSynchronous(loggedInInfo, "ConsultationManager.getConsultationDTOs",
                "demographicId=" + demographicId);
        return results;
    }
}
