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

package io.github.carlos_emr.carlos.documentManager;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.dao.*;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao.Module;
import io.github.carlos_emr.carlos.email.archive.OutboundEmailArchiveDocumentGuard;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.CtlDocType;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerDocs;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.ca.all.AcknowledgementData;
import io.github.carlos_emr.carlos.mds.data.ReportStatus;
import io.github.carlos_emr.carlos.util.ConversionUtils;

import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

// all SQL statements here
public final class EDocUtil {

    private static ConsultDocsDao consultDocsDao = null;
    private static DocumentDao documentDao = null;
    private static Logger logger = MiscUtils.getLogger();
    private static ProgramManager2 programManager2 = null;
    private static PartialDateDao partialDateDao = null;
    private static EFormDocsDao eformDocsDao = null;

    private static ConsultDocsDao getConsultDocsDao() {
        if (consultDocsDao == null) {
            consultDocsDao = SpringUtils.getBean(ConsultDocsDao.class);
        }
        return consultDocsDao;
    }

    private static DocumentDao getDocumentDao() {
        if (documentDao == null) {
            documentDao = SpringUtils.getBean(DocumentDao.class);
        }
        return documentDao;
    }

    private static ProgramManager2 getProgramManager2() {
        if (programManager2 == null) {
            programManager2 = SpringUtils.getBean(ProgramManager2.class);
        }
        return programManager2;
    }

    private static PartialDateDao getPartialDateDao() {
        if (partialDateDao == null) {
            partialDateDao = SpringUtils.getBean(PartialDateDao.class);
        }
        return partialDateDao;
    }

    private static EFormDocsDao getEformDocsDao() {
        if (eformDocsDao == null) {
            eformDocsDao = SpringUtils.getBean(EFormDocsDao.class);
        }
        return eformDocsDao;
    }

    public static final String PUBLIC = "public";
    public static final String PRIVATE = "private";

    public enum EDocSort {
        DATE("d.updatedatetime DESC, d.updatedatetime DESC"),
        DESCRIPTION("d.docdesc, d.updatedatetime DESC"),
        DOCTYPE("d.doctype, d.updatedatetime DESC"),
        CREATOR("d.doccreator, d.updatedatetime DESC"),
        RESPONSIBLE("d.responsible, d.updatedatetime DESC"),
        OBSERVATIONDATE("d.observationdate DESC, d.updatedatetime DESC"),
        CONTENTDATE("d.contentdatetime DESC, d.updatedatetime DESC"),
        CONTENTTYPE("d.contenttype, d.updatedatetime DESC"),
        REVIEWER("d.reviewer, d.updatedatetime DESC");

        private String value;

        private EDocSort(String value) {
            this.value = value;
        }

        public String getValue() {
            return value;
        }

    }

    public static final String SORT_DATE = "d.updatedatetime DESC, d.updatedatetime DESC";
    public static final String SORT_DESCRIPTION = "d.docdesc, d.updatedatetime DESC";
    public static final String SORT_DOCTYPE = "d.doctype, d.updatedatetime DESC";
    public static final String SORT_CREATOR = "d.doccreator, d.updatedatetime DESC";
    public static final String SORT_RESPONSIBLE = "d.responsible, d.updatedatetime DESC";
    public static final String SORT_OBSERVATIONDATE = "d.observationdate DESC, d.updatedatetime DESC";
    public static final String SORT_CONTENTDATE = "d.contentdatetime DESC, d.updatedatetime DESC";
    public static final String SORT_CONTENTTYPE = "d.contenttype, d.updatedatetime DESC";
    public static final String SORT_REVIEWER = "d.reviewer, d.updatedatetime DESC";

    public static final boolean ATTACHED = true;
    public static final boolean UNATTACHED = false;

    public static final String DMS_DATE_FORMAT = "yyyy/MM/dd";
    public static final String REVIEW_DATETIME_FORMAT = "yyyy/MM/dd HH:mm:ss";
    public static final String CONTENT_DATETIME_FORMAT = "yyyy-MM-dd HH:mm:ss";

    /**
     * Checks if the module represents a provider document module.
     * Supports both "provider" (legacy) and "providers" for backwards compatibility.
     * Comparison is case-insensitive to handle inconsistent casing in legacy code.
     *
     * @param module String the module name to check
     * @return boolean true if the module is "provider" or "providers" (case-insensitive), false otherwise
     * @since 2026-01-28
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static boolean isProviderModule(String module) {
        return "provider".equalsIgnoreCase(module) || "providers".equalsIgnoreCase(module);
    }

    /**
     * Returns a list of module values to use in database queries for backwards compatibility.
     * For provider modules, returns both "provider" (legacy) and "providers" to handle
     * databases that may have either value in the module column.
     * All values are normalized to lowercase to ensure consistent matching.
     *
     * @param module String the module name from the request
     * @return List&lt;String&gt; containing lowercase module values to query for
     * @throws IllegalArgumentException if module is null
     * @since 2026-01-28
     */
    public static List<String> getModulesForQuery(String module) {
        if (module == null) {
            throw new IllegalArgumentException("module cannot be null for query");
        }
        List<String> modules = new ArrayList<String>();
        if (isProviderModule(module)) {
            modules.add("provider");
            modules.add("providers");
        } else {
            modules.add(module);
        }
        return modules;
    }

    // Collaborator beans are resolved lazily (per call) instead of in static-final field
    // initializers, so merely loading EDocUtil (e.g. Mockito.mockStatic in a unit test) no longer
    // fetches from the Spring context at class-load time. SpringUtils.getBean returns the cached
    // singleton, so the per-call cost is a map lookup and behavior is unchanged.
    private static ProgramManager programManager() { return SpringUtils.getBean(ProgramManager.class); }
    private static CaseManagementNoteLinkDAO caseManagementNoteLinkDao() { return SpringUtils.getBean(CaseManagementNoteLinkDAO.class); }
    private static CaseManagementNoteDAO caseManagementNoteDao() { return SpringUtils.getBean(CaseManagementNoteDAO.class); }
    private static TicklerDocsDao ticklerDocsDao() { return SpringUtils.getBean(TicklerDocsDao.class); }
    private static TicklerManager ticklerManager() { return SpringUtils.getBean(TicklerManager.class); }
    private static SecurityInfoManager securityInfoManager() { return SpringUtils.getBean(SecurityInfoManager.class); }
    private static ProviderDao providerDao() { return SpringUtils.getBean(ProviderDao.class); }
    private static CtlDocTypeDao ctldoctypedao() { return SpringUtils.getBean(CtlDocTypeDao.class); }
    private static DemographicManager demographicManager() { return SpringUtils.getBean(DemographicManager.class); }
    private static CtlDocumentDao ctlDocumentDao() { return SpringUtils.getBean(CtlDocumentDao.class); }
    private static OutboundEmailArchiveDao outboundEmailArchiveDao() { return SpringUtils.getBean(OutboundEmailArchiveDao.class); }

    public static String getProviderName(String providerNo) {
        if (providerNo == null || providerNo.length() == 0) {
            return "";
        }
        Provider p = providerDao().getProvider(providerNo);
        if (p != null) {
            return p.getLastName().toUpperCase() + ", " + p.getFirstName().toUpperCase();
        }
        return "";
    }

    public static String getDemographicName(LoggedInInfo loggedInInfo, String demographicNo) {
        if (demographicNo == null || demographicNo.length() == 0) {
            return "";
        }
        Demographic d = demographicManager().getDemographic(loggedInInfo, demographicNo);
        if (d != null) {
            return d.getLastName().toUpperCase() + ", " + d.getFirstName().toUpperCase();
        }
        return "";
    }

    public static Provider getProvider(String providerNo) {
        if (providerNo == null || providerNo.length() == 0) {
            return null;
        }
        return providerDao().getProvider(providerNo);
    }

    public static ArrayList<String> getDoctypesByStatus(String module, String[] statuses) {
        ArrayList<String> doctypes = new ArrayList<String>();
        List<CtlDocType> result = ctldoctypedao().findByStatusAndModule(statuses, module);
        for (CtlDocType obj : result) {
            doctypes.add(obj.getDocType());
        }

        return doctypes;
    }

    public static ArrayList<String> getDoctypes(String module) {
        return getDoctypesByStatus(module, new String[]{"A", "H", "I"});
    }

    public static ArrayList<String> getActiveDocTypes(String module) {
        return getDoctypesByStatus(module, new String[]{"A"});
    }

    public static String getDocStatus(String module, String doctype) {
        List<CtlDocType> result = ctldoctypedao().findByDocTypeAndModule(doctype, module);
        String status = "";
        for (CtlDocType obj : result) {
            status = obj.getStatus();
        }
        return status;
    }

    public static void addCaseMgmtNoteLink(CaseManagementNoteLink cmnl) {
        caseManagementNoteLinkDao().save(cmnl);
        logger.debug("ADD CASEMGMT NOTE LINK : Id=" + cmnl.getId());
    }

    /**
     * @return the new documentId
     */
    public static String addDocumentSQL(EDoc newDocument) {
        if (newDocument == null) {
            throw new IllegalArgumentException("Document is required");
        }
        assertNotOutboundEmailArchiveFileName(newDocument.getFileName());
        Document doc = new Document();
        doc.setDoctype(newDocument.getType());
        doc.setDocClass(newDocument.getDocClass());
        doc.setDocSubClass(newDocument.getDocSubClass());
        doc.setDocdesc(newDocument.getDescription());
        doc.setDocxml(newDocument.getHtml());
        doc.setDocfilename(newDocument.getFileName());
        doc.setDoccreator(newDocument.getCreatorId());
        doc.setSource(newDocument.getSource());
        doc.setSourceFacility(newDocument.getSourceFacility());
        doc.setResponsible(newDocument.getResponsibleId());
        doc.setProgramId(newDocument.getProgramId());
        doc.setUpdatedatetime(newDocument.getDateTimeStampAsDate());
        doc.setCdsContentPrecision(newDocument.getCdsContentPrecision());
        doc.setContentdatetime(newDocument.getContentDateTime());
        doc.setStatus(newDocument.getStatus());
        doc.setContenttype(newDocument.getContentType());
        doc.setPublic1(ConversionUtils.fromIntString(newDocument.getDocPublic()));
        doc.setObservationdate(MyDateFormat.getSysDate(newDocument.getObservationDate()));
        doc.setNumberofpages(newDocument.getNumberOfPages());
        doc.setAppointmentNo(newDocument.getAppointmentNo());
        doc.setRestrictToProgram(newDocument.isRestrictToProgram());
        getDocumentDao().persist(doc);

        Integer document_no = doc.getId();

        CtlDocumentPK cdpk = new CtlDocumentPK();
        CtlDocument cd = new CtlDocument();
        cd.setId(cdpk);
        String moduleValue = newDocument.getModule();
        if (moduleValue == null) {
            throw new IllegalArgumentException("module cannot be null");
        }
        cdpk.setModule(moduleValue.toLowerCase(Locale.ROOT));
        cdpk.setDocumentNo(document_no);
        cd.getId().setModuleId(ConversionUtils.fromIntString(newDocument.getModuleId()));
        cd.setStatus(String.valueOf(newDocument.getStatus()));
        ctlDocumentDao().persist(cd);

        return document_no.toString();
    }

    //new method to let the user add a new DocumentType into the database
    public static void addDocTypeSQL(String docType, String module, String status) {
        if (module == null) {
            throw new IllegalArgumentException("module cannot be null");
        }
        CtlDocType ctldoctype = new CtlDocType();
        ctldoctype.setDocType(docType);
        ctldoctype.setModule(module.toLowerCase(Locale.ROOT));
        ctldoctype.setStatus(status);
        ctldoctypedao().persist(ctldoctype);
    }

    public static void changeDocTypeStatusSQL(String docType, String module, String status) {
        ctldoctypedao().changeDocType(docType, module, status);
    }

    /**
     * new method to let the user add a new DocumentType into the database
     */
    public static void addDocTypeSQL(String docType, String module) {
        ctldoctypedao().addDocType(docType, module);
    }

    public static void detachDocConsult(String docNo, String consultId) {
        assertNotOutboundEmailArchiveDocument(docNo);
        List<ConsultDocs> consultDocs = getConsultDocsDao().findByRequestIdDocNoDocType(ConversionUtils.fromIntString(consultId), ConversionUtils.fromIntString(docNo), ConsultDocs.DOCTYPE_DOC);
        for (ConsultDocs consultDoc : consultDocs) {
            consultDoc.setDeleted("Y");
            getConsultDocsDao().merge(consultDoc);
        }
    }

    public static void detachDocEForm(String docNo, String consultId) {
        assertNotOutboundEmailArchiveDocument(docNo);
        List<EFormDocs> eformDocs = getEformDocsDao().findByFdidIdDocNoDocType(ConversionUtils.fromIntString(consultId), ConversionUtils.fromIntString(docNo), EFormDocs.DOCTYPE_DOC);
        for (EFormDocs eformDoc : eformDocs) {
            eformDoc.setDeleted("Y");
            getEformDocsDao().merge(eformDoc);
        }
    }

    public static void attachDocConsult(String providerNo, String docNo, String consultId) {
        assertNotOutboundEmailArchiveDocument(docNo);
        ConsultDocs consultDoc = new ConsultDocs();
        consultDoc.setRequestId(ConversionUtils.fromIntString(consultId));
        consultDoc.setDocumentNo(ConversionUtils.fromIntString(docNo));
        consultDoc.setDocType(ConsultDocs.DOCTYPE_DOC);
        consultDoc.setAttachDate(new Date());
        consultDoc.setProviderNo(providerNo);
        getConsultDocsDao().persist(consultDoc);
    }

    public static void attachDocEForm(String providerNo, String docNo, String consultId) {
        assertNotOutboundEmailArchiveDocument(docNo);
        EFormDocs eformDoc = new EFormDocs();
        eformDoc.setFdid(ConversionUtils.fromIntString(consultId));
        eformDoc.setDocumentNo(ConversionUtils.fromIntString(docNo));
        eformDoc.setDocType(ConsultDocs.DOCTYPE_DOC);
        eformDoc.setAttachDate(new Date());
        eformDoc.setProviderNo(providerNo);
        getEformDocsDao().persist(eformDoc);
    }

    public static void editDocumentSQL(EDoc newDocument, boolean doReview) {
        if (newDocument == null) {
            throw new IllegalArgumentException("Document is required");
        }
        assertNotOutboundEmailArchiveDocument(newDocument.getDocId());
        assertNotOutboundEmailArchiveFileName(newDocument.getFileName());

        Document doc = getDocumentDao().find(ConversionUtils.fromIntString(newDocument.getDocId()));
        if (doc != null) {
            doc.setDoctype(newDocument.getType());
            doc.setDocClass(newDocument.getDocClass());
            doc.setDocSubClass(newDocument.getDocSubClass());
            doc.setDocdesc(newDocument.getDescription());
            doc.setSource(newDocument.getSource());
            doc.setSourceFacility(newDocument.getSourceFacility());
            doc.setDocxml(newDocument.getHtml());
            doc.setResponsible(newDocument.getResponsibleId());
            doc.setPublic1(ConversionUtils.fromIntString(newDocument.getDocPublic()));
            if (doReview) {
                doc.setReviewer(newDocument.getReviewerId());
                doc.setReviewdatetime(ConversionUtils.fromDateString(newDocument.getReviewDateTime(), "yyyy/MM/dd HH:mm:ss"));
                if (doc.getReviewdatetime() == null) {
                    doc.setReviewdatetime(ConversionUtils.fromDateString(newDocument.getReviewDateTime(), "yyyy-MM-dd HH:mm:ss"));
                }
            } else {
                doc.setReviewer(null);
                doc.setReviewdatetime(null);
                doc.setUpdatedatetime(newDocument.getDateTimeStampAsDate());
                doc.setObservationdate(MyDateFormat.getSysDate(newDocument.getObservationDate()));
            }
            if (newDocument.getFileName().length() > 0) {
                doc.setDocfilename(newDocument.getFileName());
                doc.setContenttype(newDocument.getContentType());
                // Content time is read-only in this metadata editor. Preserve the imported
                // source value even when an EDoc constructor populated an upload-time default.
                if (doc.getCdsContentPrecision()==null) doc.setContentdatetime(newDocument.getContentDateTime());
                // The replacement's page count, as adding a document stores it (0 when it is not a PDF);
                // the inbox view, the document display and Split read it.
                doc.setNumberofpages(newDocument.getNumberOfPages());
            }

            doc.setAbnormal(Boolean.parseBoolean(newDocument.getAbnormal()));
            doc.setReceivedDate(MyDateFormat.getSysDate(newDocument.getReceivedDate()));
            getDocumentDao().merge(doc);
        }
    }


    /**
     * Fetches all consult documents attached to specific consultation
     */
    //Consultation Request fetch documents
    public static ArrayList<EDoc> listDocs(LoggedInInfo loggedInInfo, String demoNo, String requestId, boolean attached) {
        List<Object[]> docs = getDocumentDao().findDocsAndConsultDocsByConsultId(ConversionUtils.fromIntString(requestId));
        List<Object[]> ctlDocs = null;
        if (!attached) {
            ctlDocs = getDocumentDao().findCtlDocsAndDocsByModuleAndModuleId(Module.DEMOGRAPHIC, ConversionUtils.fromIntString(demoNo));
        }
        return withoutOutboundEmailArchiveDocuments(
                documentProgramFiltering(loggedInInfo, listDocs(loggedInInfo, attached, docs, ctlDocs)));
    }

    public static ArrayList<EDoc> listDocsAttachedToEForm(LoggedInInfo loggedInInfo, String demoNo, String requestId, boolean attached) {
        if (StringUtils.isEmpty(requestId)) {
            return new ArrayList<EDoc>();
        }
        List<Object[]> docs = getDocumentDao().findDocsAndEFormDocsByFdid(ConversionUtils.fromIntString(requestId));
        List<Object[]> ctlDocs = null;
        if (!attached) {
            ctlDocs = getDocumentDao().findCtlDocsAndDocsByModuleAndModuleId(Module.DEMOGRAPHIC, ConversionUtils.fromIntString(demoNo));
        }
        return withoutOutboundEmailArchiveDocuments(
                documentProgramFiltering(loggedInInfo, listDocs(loggedInInfo, attached, docs, ctlDocs)));
    }

    //Consultation Response fetch documents
    public static ArrayList<EDoc> listResponseDocs(LoggedInInfo loggedInInfo, String demoNo, String responseId, boolean attached) {
        List<Object[]> docs = getDocumentDao().findDocsAndConsultResponseDocsByConsultId(ConversionUtils.fromIntString(responseId));
        List<Object[]> ctlDocs = null;
        if (!attached) {
            ctlDocs = getDocumentDao().findCtlDocsAndDocsByModuleAndModuleId(Module.DEMOGRAPHIC, ConversionUtils.fromIntString(demoNo));
        }
        return withoutOutboundEmailArchiveDocuments(
                documentProgramFiltering(loggedInInfo, listDocs(loggedInInfo, attached, docs, ctlDocs)));
    }

    private static ArrayList<EDoc> listDocs(LoggedInInfo loggedInInfo, boolean attached, List<Object[]> docs, List<Object[]> ctlDocs) {
        ArrayList<EDoc> resultDocs = new ArrayList<EDoc>();
        ArrayList<EDoc> attachedDocs = new ArrayList<EDoc>();

        for (Object[] o : docs) {
            Document d = (Document) o[0];

            EDoc currentdoc = new EDoc();
            currentdoc.setDocId("" + d.getDocumentNo());
            currentdoc.setDescription(d.getDocdesc());
            currentdoc.setFileName(d.getDocfilename());
            currentdoc.setContentType(d.getContenttype());
            currentdoc.setCreatorId(d.getDoccreator());
            currentdoc.setSource(d.getSource());
            currentdoc.setSourceFacility(d.getSourceFacility());
            currentdoc.setResponsibleId(d.getResponsible());
            if (d.getProgramId() != null) {
                currentdoc.setProgramId(d.getProgramId());
            }
            if (d.getAppointmentNo() != null) {
                currentdoc.setAppointmentNo(d.getAppointmentNo());
            }
            currentdoc.setType(d.getDoctype());
            currentdoc.setStatus(d.getStatus());
            currentdoc.setObservationDate(d.getObservationdate());
            currentdoc.setReviewerId(d.getReviewer());
            currentdoc.setReviewDateTime(ConversionUtils.toTimestampString(d.getReviewdatetime()));
            currentdoc.setReviewDateTimeDate(d.getReviewdatetime());
            currentdoc.setCdsContentPrecision(d.getCdsContentPrecision());
            currentdoc.setContentDateTime(d.getContentdatetime());

            if (d.isRestrictToProgram() != null) {
                currentdoc.setRestrictToProgram(d.isRestrictToProgram());
            }

            attachedDocs.add(currentdoc);
        }

        if (attached) { //listing attached documents only
            resultDocs = attachedDocs;
        } else { //remove attached documents from full document list
            for (Object[] o : ctlDocs) {
                Document d = (Document) o[1];

                EDoc currentdoc = new EDoc();
                currentdoc.setDocId("" + d.getDocumentNo());
                currentdoc.setDescription(d.getDocdesc());
                currentdoc.setFileName(d.getDocfilename());
                currentdoc.setContentType(d.getContenttype());
                currentdoc.setCreatorId(d.getDoccreator());
                currentdoc.setSource(d.getSource());
                currentdoc.setSourceFacility(d.getSourceFacility());
                currentdoc.setResponsibleId(d.getResponsible());
                if (d.getProgramId() != null) {
                    currentdoc.setProgramId(d.getProgramId());
                }
                if (d.getAppointmentNo() != null) {
                    currentdoc.setAppointmentNo(d.getAppointmentNo());
                }
                currentdoc.setType(d.getDoctype());
                currentdoc.setStatus(d.getStatus());
                currentdoc.setObservationDate(d.getObservationdate());
                currentdoc.setReviewerId(d.getReviewer());
                currentdoc.setReviewDateTime(ConversionUtils.toTimestampString(d.getReviewdatetime()));
                currentdoc.setReviewDateTimeDate(d.getReviewdatetime());
                currentdoc.setCdsContentPrecision(d.getCdsContentPrecision());
                currentdoc.setContentDateTime(d.getContentdatetime());
                currentdoc.setRestrictToProgram(d.isRestrictToProgram());

                if (!attachedDocs.contains(currentdoc)) resultDocs.add(currentdoc);
            }
        }

        if (CarlosProperties.getInstance().getBooleanProperty("FILTER_ON_FACILITY", "true")) {
            resultDocs = documentFacilityFiltering(loggedInInfo, resultDocs);
        }

        return resultDocs;
    }

    /**
     * End Fetches consult documents
     */


    public static ArrayList<EDoc> listDocs(LoggedInInfo loggedInInfo, String module, String moduleid, String docType, String publicDoc, EDocSort sort) {
        return listDocs(loggedInInfo, module, moduleid, docType, publicDoc, sort, "active");
    }

    public static EDoc getEDocFromDocId(String docId) {
        EDoc currentdoc = new EDoc();
        assertNotOutboundEmailArchiveDocument(docId);
        DocumentDao dao = SpringUtils.getBean(DocumentDao.class);

        for (Object[] o : dao.findCtlDocsAndDocsByDocNo(ConversionUtils.fromIntString(docId))) {
            Document d = (Document) o[0];
            CtlDocument c = (CtlDocument) o[1];
            assertNotOutboundEmailArchiveFileName(d.getDocfilename());

            currentdoc.setModule(c.getId().getModule());
            currentdoc.setModuleId("" + c.getId().getModuleId());
            currentdoc.setDocId("" + d.getDocumentNo());
            currentdoc.setDescription(d.getDocdesc());
            currentdoc.setType(d.getDoctype());
            currentdoc.setDocClass(d.getDocClass());
            currentdoc.setDocSubClass(d.getDocSubClass());
            currentdoc.setCreatorId(d.getDoccreator());
            currentdoc.setSource(d.getSource());
            currentdoc.setSourceFacility(d.getSourceFacility());
            currentdoc.setResponsibleId(d.getResponsible());
            if (d.getProgramId() != null) {
                currentdoc.setProgramId(d.getProgramId());
            }
            if (d.getAppointmentNo() != null) {
                currentdoc.setAppointmentNo(d.getAppointmentNo());
            }
            currentdoc.setDateTimeStampAsDate(d.getUpdatedatetime());
            currentdoc.setDateTimeStamp(ConversionUtils.toTimestampString(d.getUpdatedatetime()));
            currentdoc.setFileName(d.getDocfilename());
            currentdoc.setStatus(d.getStatus());
            currentdoc.setContentType(d.getContenttype());
            currentdoc.setObservationDate(d.getObservationdate());
            currentdoc.setReviewerId(d.getReviewer());
            currentdoc.setReviewDateTime(ConversionUtils.toTimestampString(d.getReviewdatetime()));
            currentdoc.setReviewDateTimeDate(d.getReviewdatetime());
            currentdoc.setCdsContentPrecision(d.getCdsContentPrecision());
            currentdoc.setContentDateTime(d.getContentdatetime());
            currentdoc.setAbnormal(String.valueOf(d.isAbnormal()));
        }

        return currentdoc;
    }

    public static ArrayList<EDoc> listDocsPreviewInbox(List<String> docIds) {

        ArrayList<EDoc> resultDocs = new ArrayList<EDoc>();
        for (String docId : docIds) {
            if (isOutboundEmailArchiveDocumentId(docId)) {
                continue;
            }
            EDoc currentdoc = new EDoc();
            currentdoc = getEDocFromDocId(docId);
            resultDocs.add(currentdoc);
        }
        return withoutOutboundEmailArchiveDocuments(resultDocs);
    }

    public static ArrayList<EDoc> listDocs(LoggedInInfo loggedInInfo, String module, String moduleid, String docType, String publicDoc, EDocSort sort, String viewstatus) {

        boolean includePublic = publicDoc.equals(PUBLIC);
        boolean includeDeleted = viewstatus.equals("deleted");
        boolean includeActive = viewstatus.equals("active");
        List<Object[]> documents = getDocumentDao().findDocuments(module, moduleid, docType, includePublic, includeDeleted, includeActive, sort, null);

        ArrayList<EDoc> resultDocs = new ArrayList<EDoc>();
        for (Object[] o : documents) {
            Document d = (Document) o[1];
            EDoc currentdoc = toEDoc(d);
            resultDocs.add(currentdoc);
        }

        if (CarlosProperties.getInstance().getBooleanProperty("FILTER_ON_FACILITY", "true")) {
            resultDocs = documentFacilityFiltering(loggedInInfo, resultDocs);
        }

        //filter by program.
        resultDocs = documentProgramFiltering(loggedInInfo, resultDocs);

        return withoutOutboundEmailArchiveDocuments(resultDocs);
    }

    public static List<EDoc> listAllDemographicDocsSince(LoggedInInfo loggedInInfo, int demographicNo, Date since) {

        List<Document> documents = getDocumentDao().findByDemographicUpdateDate(demographicNo, since);

        List<EDoc> edocList = new ArrayList<EDoc>();
        for (Document document : documents) {
            EDoc edoc = toEDoc(document);
            edocList.add(edoc);
        }

        if (CarlosProperties.getInstance().getBooleanProperty("FILTER_ON_FACILITY", "true")) {
            edocList = documentFacilityFiltering(loggedInInfo, edocList);
        }

        return withoutOutboundEmailArchiveDocuments(edocList);
    }

    public static ArrayList<EDoc> listDocsSince(LoggedInInfo loggedInInfo, String module, String moduleid, String docType, String publicDoc, EDocSort sort, String viewstatus, Date since) {

        boolean includePublic = publicDoc.equals(PUBLIC);
        boolean includeDeleted = viewstatus.equals("deleted");
        boolean includeActive = viewstatus.equals("active");


        List<Object[]> documents = getDocumentDao().findDocuments(module, moduleid, docType, includePublic, includeDeleted, includeActive, sort, since);

        ArrayList<EDoc> resultDocs = new ArrayList<EDoc>();
        for (Object[] o : documents) {
            Document d = (Document) o[1];
            EDoc currentdoc = toEDoc(d);
            resultDocs.add(currentdoc);
        }

        if (CarlosProperties.getInstance().getBooleanProperty("FILTER_ON_FACILITY", "true")) {
            resultDocs = documentFacilityFiltering(loggedInInfo, resultDocs);
        }

        return withoutOutboundEmailArchiveDocuments(resultDocs);
    }

    public static ArrayList<Integer> listDemographicIdsSince(Date since) {
        return (ArrayList<Integer>) getDocumentDao().findDemographicIdsSince(since);
    }


    private static EDoc toEDoc(Document d) {
        EDoc currentdoc = new EDoc();
        currentdoc.setDocId(d.getId().toString());
        currentdoc.setDescription(d.getDocdesc());
        currentdoc.setFileName(d.getDocfilename());
        currentdoc.setContentType(d.getContenttype());
        currentdoc.setCreatorId(d.getDoccreator());
        currentdoc.setSource(d.getSource());
        currentdoc.setSourceFacility(d.getSourceFacility());
        currentdoc.setResponsibleId(d.getResponsible());
        currentdoc.setProgramId(d.getProgramId());
        currentdoc.setAppointmentNo(d.getAppointmentNo());
        currentdoc.setType(d.getDoctype());
        currentdoc.setStatus(d.getStatus());
        currentdoc.setObservationDate(ConversionUtils.toDateString(d.getObservationdate()));
        currentdoc.setReviewerId(d.getReviewer());
        currentdoc.setReviewDateTime(ConversionUtils.toDateString(d.getReviewdatetime()));
        currentdoc.setReviewDateTimeDate(d.getReviewdatetime());
        currentdoc.setDateTimeStamp(ConversionUtils.toDateString(d.getUpdatedatetime()));
        currentdoc.setDateTimeStampAsDate(d.getUpdatedatetime());
        currentdoc.setDocClass(d.getDocClass());
        currentdoc.setDocSubClass(d.getDocSubClass());
        currentdoc.setCdsContentPrecision(d.getCdsContentPrecision());
        currentdoc.setContentDateTime(d.getContentdatetime());
        if (d.isRestrictToProgram() != null && d.isRestrictToProgram()) {
            currentdoc.setRestrictToProgram(true);
        }
        currentdoc.setAbnormal(String.valueOf(d.isAbnormal()));
        return currentdoc;
    }

    public ArrayList<EDoc> getUnmatchedDocuments(String creator, String responsible, Date startDate, Date endDate, boolean unmatchedDemographics) {
        ArrayList<EDoc> list = new ArrayList<EDoc>();

        DocumentDao dao = SpringUtils.getBean(DocumentDao.class);

        for (Object[] o : dao.findCtlDocsAndDocsByModuleCreatorResponsibleAndDates(Module.DEMOGRAPHIC, creator, responsible, startDate, endDate, unmatchedDemographics)) {
            Document d = (Document) o[0];
            CtlDocument c = (CtlDocument) o[1];

            EDoc currentdoc = new EDoc();
            currentdoc.setModule(c.getId().getModule());
            currentdoc.setModuleId("" + c.getId().getModuleId());
            currentdoc.setDocId("" + d.getDocumentNo());
            currentdoc.setDescription(d.getDocdesc());
            currentdoc.setType(d.getDoctype());
            currentdoc.setCreatorId(d.getDoccreator());
            currentdoc.setSource(d.getSource());
            currentdoc.setSourceFacility(d.getSourceFacility());
            currentdoc.setResponsibleId(d.getResponsible());
            if (d.getProgramId() != null) {
                currentdoc.setProgramId(d.getProgramId());
            }
            if (d.getAppointmentNo() != null) {
                currentdoc.setAppointmentNo(d.getAppointmentNo());
            }
            currentdoc.setDateTimeStamp(ConversionUtils.toTimestampString(d.getUpdatedatetime()));
            currentdoc.setFileName(d.getDocfilename());
            currentdoc.setStatus(d.getStatus());
            currentdoc.setContentType(d.getContenttype());
            currentdoc.setObservationDate(d.getObservationdate());
            currentdoc.setCdsContentPrecision(d.getCdsContentPrecision());
            currentdoc.setContentDateTime(d.getContentdatetime());

            list.add(currentdoc);
        }

        return withoutOutboundEmailArchiveDocuments(list);
    }

    private static ArrayList<EDoc> documentFacilityFiltering(LoggedInInfo loggedInInfo, List<EDoc> eDocs) {
        ArrayList<EDoc> results = new ArrayList<EDoc>();

        for (EDoc eDoc : eDocs) {
            Integer programId = eDoc.getProgramId();
            if (programManager().hasAccessBasedOnCurrentFacility(loggedInInfo, programId)) results.add(eDoc);
        }

        return results;
    }

    /*
     * 1) is the patient in my program domain
     */
    private static ArrayList<EDoc> documentProgramFiltering(LoggedInInfo loggedInInfo, List<EDoc> eDocs) {
        ArrayList<EDoc> results = new ArrayList<EDoc>();

        List<ProgramProvider> ppList = getProgramManager2().getProgramDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());

        for (EDoc eDoc : eDocs) {

            if (!eDoc.isRestrictToProgram() || eDoc.getProgramId() == null || eDoc.getProgramId().intValue() == -1) {
                results.add(eDoc);
                continue;
            }

            for (ProgramProvider pp : ppList) {
                if (pp.getProgramId().intValue() == eDoc.getProgramId().intValue()) {
                    results.add(eDoc);
                    continue;
                }
            }
        }

        return results;
    }

    public static ArrayList<EDoc> listDemoDocs(LoggedInInfo loggedInInfo, String moduleid) {
        DocumentDao dao = SpringUtils.getBean(DocumentDao.class);
        ArrayList<EDoc> resultDocs = new ArrayList<EDoc>();
        for (Object[] o : dao.findConstultDocsDocsAndProvidersByModule(Module.DEMOGRAPHIC, ConversionUtils.fromIntString(moduleid))) {
            Document d = (Document) o[0];

            EDoc currentdoc = new EDoc();
            currentdoc.setDocId("" + d.getDocumentNo());
            currentdoc.setType(d.getDoctype());
            currentdoc.setFileName(d.getDocfilename());
            currentdoc.setCreatorId(d.getDoccreator());
            currentdoc.setSource(d.getSource());
            currentdoc.setSourceFacility(d.getSourceFacility());
            currentdoc.setResponsibleId(d.getResponsible());
            currentdoc.setDocClass(d.getDocClass());
            currentdoc.setDocSubClass(d.getDocSubClass());
            if (d.getProgramId() != null) {
                currentdoc.setProgramId(d.getProgramId());
            }
            if (d.getAppointmentNo() != null) {
                currentdoc.setAppointmentNo(d.getAppointmentNo());
            }
            currentdoc.setDateTimeStamp(ConversionUtils.toTimestampString(d.getUpdatedatetime()));
            currentdoc.setContentType(d.getContenttype());
            currentdoc.setObservationDate(d.getObservationdate());
            currentdoc.setReviewerId(d.getReviewer());
            currentdoc.setReviewDateTime(ConversionUtils.toTimestampString(d.getReviewdatetime()));
            currentdoc.setReviewDateTimeDate(d.getReviewdatetime());
            currentdoc.setCdsContentPrecision(d.getCdsContentPrecision());
            currentdoc.setContentDateTime(d.getContentdatetime());
            resultDocs.add(currentdoc);
        }

        if (CarlosProperties.getInstance().getBooleanProperty("FILTER_ON_FACILITY", "true")) {
            resultDocs = documentFacilityFiltering(loggedInInfo, resultDocs);
        }

        return withoutOutboundEmailArchiveDocuments(resultDocs);
    }

    public static List<String> listModules() {
        CtlDocTypeDao dao = SpringUtils.getBean(CtlDocTypeDao.class);
        return dao.findModules();
    }

    public static EDoc getDoc(String documentNo) {
        EDoc currentdoc = new EDoc();
        assertNotOutboundEmailArchiveDocument(documentNo);
        DocumentDao dao = SpringUtils.getBean(DocumentDao.class);

        for (Object[] o : dao.findCtlDocsAndDocsByDocNo(ConversionUtils.fromIntString(documentNo))) {
            Document d = (Document) o[0];
            CtlDocument c = (CtlDocument) o[1];
            assertNotOutboundEmailArchiveFileName(d.getDocfilename());

            currentdoc.setModule("" + c.getId().getModule());
            currentdoc.setModuleId("" + c.getId().getModuleId());
            currentdoc.setDocId("" + d.getDocumentNo());
            currentdoc.setDescription(d.getDocdesc());
            currentdoc.setType(d.getDoctype());
            currentdoc.setDocClass(d.getDocClass());
            currentdoc.setDocSubClass(d.getDocSubClass());
            currentdoc.setCreatorId(d.getDoccreator());
            currentdoc.setResponsibleId(d.getResponsible());
            currentdoc.setSource(d.getSource());
            currentdoc.setSourceFacility(d.getSourceFacility());
            currentdoc.setDateTimeStampAsDate(d.getUpdatedatetime());
            currentdoc.setDateTimeStamp(ConversionUtils.toTimestampString(d.getUpdatedatetime()));
            currentdoc.setFileName(d.getDocfilename());
            currentdoc.setDocPublic("" + d.getPublic1());
            currentdoc.setObservationDate(d.getObservationdate());
            currentdoc.setReviewerId(d.getReviewer());
            currentdoc.setReviewDateTime(ConversionUtils.toTimestampString(d.getReviewdatetime()));
            currentdoc.setReviewDateTimeDate(d.getReviewdatetime());
            currentdoc.setHtml(d.getDocxml());
            currentdoc.setStatus(d.getStatus());
            currentdoc.setContentType(d.getContenttype());
            currentdoc.setNumberOfPages(d.getNumberofpages()==null?0:d.getNumberofpages());
            currentdoc.setCdsContentPrecision(d.getCdsContentPrecision());
            currentdoc.setContentDateTime(d.getContentdatetime());

            currentdoc.setReceivedDate(d.getReceivedDate());
            if (d.isRestrictToProgram() != null) {
                currentdoc.setRestrictToProgram(d.isRestrictToProgram());
            }
            currentdoc.setAbnormal(String.valueOf(d.isAbnormal()));

        }

        return currentdoc;
    }

    public String getDocumentName(String id) {
        assertNotOutboundEmailArchiveDocument(id);
        Document d = getDocumentDao().find(ConversionUtils.fromIntString(id));
        if (d != null) {
            assertNotOutboundEmailArchiveFileName(d.getDocfilename());
            return d.getDocfilename();
        }
        return null;
    }

    public static void undeleteDocument(String documentNo) {
        assertNotOutboundEmailArchiveDocument(documentNo);
        CtlDocument cd = ctlDocumentDao().getCtrlDocument(ConversionUtils.fromIntString(documentNo));
        String status = "";
        if (cd != null) {
            status = cd.getStatus();
        }

        Document d = getDocumentDao().find(ConversionUtils.fromIntString(documentNo));
        // A missing or blank control-row status cannot be indexed; leave the document as is.
        if (d != null && status != null && !status.isEmpty()) {
            d.setStatus(status.charAt(0));
            d.setUpdatedatetime(MyDateFormat.getSysDate(getDmsDateTime()));
            getDocumentDao().merge(d);
        }
    }

    public static void deleteDocument(String documentNo) {
        assertNotOutboundEmailArchiveDocument(documentNo);
        Document d = getDocumentDao().find(ConversionUtils.fromIntString(documentNo));
        if (d != null) {
            d.setStatus('D');
            d.setUpdatedatetime(MyDateFormat.getSysDate(getDmsDateTime()));
            getDocumentDao().merge(d);
            withdrawSavedSummaries(d.getDocumentNo(), ctlDocumentDao().getCtrlDocument(d.getDocumentNo()));
        }
    }

    /**
     * A deleted document keeps no saved AI summary (S2): undeleting it later means summarizing it again. The
     * document's own delete has already committed, so a failure here is logged, not thrown: the rows stay unreadable
     * meanwhile, because the summary page refuses a deleted document before it reads one.
     */
    private static void withdrawSavedSummaries(Integer documentNo, CtlDocument link) {
        if (documentNo == null || link == null || !link.isDemographicDocument() || link.getId().getModuleId() == null) return;
        try {
            SpringUtils.getBean(io.github.carlos_emr.carlos.clinical.summary.SavedDocumentSummaryService.class)
                    .withdrawDocumentIfEnabled(documentNo, link.getId().getModuleId(),
                            io.github.carlos_emr.carlos.clinical.summary.SavedSummaryWithdrawalListener.Reason.DOCUMENT_DELETED);
        } catch (RuntimeException failure) {
            logger.warn("Saved AI summaries of a deleted document were not withdrawn ({})", failure.getClass().getSimpleName());
        }
    }

    /**
     * Derives the on-disk name used by the incoming-document refile queues.
     * Stored document names normally begin with a fourteen-character timestamp;
     * legacy short names are preserved intact.
     */
    private static String getRefiledDocumentFileName(String documentFileName) {
        String destFileName = documentFileName;
        if (destFileName.length() > 18) {
            destFileName = destFileName.substring(14);
        }
        return "R" + destFileName;
    }

    private static String getStoredDocumentBaseName(String documentFileName) {
        if (documentFileName.indexOf('\0') >= 0) {
            throw new FileValidationException("Invalid filename");
        }

        int separatorIndex = Math.max(
                documentFileName.lastIndexOf('/'), documentFileName.lastIndexOf('\\'));
        String baseName = documentFileName.substring(separatorIndex + 1);
        return PathValidationUtils.validatePathComponent(baseName, "stored document filename");
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public static void refileDocument(String documentNo, String queueId) throws Exception {

        File sourceBaseDir = new File(CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"));
        int parsedDocumentNo = parsePositiveId(documentNo, "documentNo");
        assertNotOutboundEmailArchiveDocument(parsedDocumentNo);
        Document d = getDocumentDao().find(parsedDocumentNo);
        if (d == null) {
            throw new FileNotFoundException("Document not found");
        }
        assertNotOutboundEmailArchiveFileName(d.getDocfilename());
        if (d.getDocfilename() == null || d.getDocfilename().trim().isEmpty()) {
            // HTML-only documents have no stored file, so there is nothing to refile.
            throw new FileNotFoundException("Document has no stored file");
        }
        File sourceFile = PathValidationUtils.validateExistingPath(
                new File(sourceBaseDir, d.getDocfilename()), sourceBaseDir);

        File destFile = prepareRefileDestination(sourceFile, queueId);

        try {
            copyRefiledDocument(sourceFile, destFile);
        } catch (IOException e) {
            // File-system exception messages can contain document filenames or paths.
            logger.error("Unable to copy refiled document ({})", e.getClass().getSimpleName());
            throw e;
        }
    }

    /**
     * Validates the queue before creating its lazily initialized refile directory.
     * The old FileUtils copy created parent directories implicitly; Files.copy does
     * not, so the first refile into a new queue otherwise fails.
     */
    static File prepareRefileDestination(File sourceFile, String queueId) {
        int parsedQueueId = parsePositiveId(queueId, "queueId");
        if (SpringUtils.getBean(QueueDao.class).find(parsedQueueId) == null) {
            throw new IllegalArgumentException("Queue not found");
        }

        String destPath = IncomingDocUtil.getAndCreateIncomingDocumentFilePath(queueId, "Refile");
        File destBaseDir = PathValidationUtils.validateConfiguredDirectory(
                destPath, "incoming refile directory");
        return PathValidationUtils.validatePath(
                getRefiledDocumentFileName(sourceFile.getName()), destBaseDir);
    }

    private static int parsePositiveId(String value, String label) {
        if (value == null || !value.matches("[1-9][0-9]*")) {
            throw new IllegalArgumentException(label + " must be a positive integer");
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(label + " must be a positive integer", e);
        }
    }

    /**
     * Copies a refiled document without an exists-then-copy race. The default
     * {@link Files#copy(Path, Path, java.nio.file.CopyOption...)} behavior fails
     * when the destination already exists, including when another request creates
     * it between path validation and the copy.
     */
    static void copyRefiledDocument(File sourceFile, File destFile) throws IOException {
        if (!Files.isRegularFile(sourceFile.toPath())) {
            throw new IOException("Source document is not a regular file");
        }
        Files.copy(sourceFile.toPath(), destFile.toPath(), StandardCopyOption.COPY_ATTRIBUTES);
    }

    public static String getDmsDateTime() {
        String nowDateR = UtilDateUtilities.DateToString(new Date(), "yyyy/MM/dd");
        String nowTimeR = UtilDateUtilities.DateToString(new Date(), "HH:mm:ss");
        String dateTimeStamp = nowDateR + " " + nowTimeR;
        return dateTimeStamp;
    }

    public static Date getDmsDateTimeAsDate() {
        return new Date();
    }

    public static int addDocument(String demoNo, String docFileName, String docDesc, String docType, String docClass, String docSubClass, String contentType, String contentDateTime, String observationDate, String updateDateTime, String docCreator, String responsible) {
        return addDocument(demoNo, docFileName, docDesc, docType, docClass, docSubClass, contentType, contentDateTime, observationDate, updateDateTime, docCreator, responsible, null, null, null);
    }

    public static int addDocument(String demoNo, String docFileName, String docDesc, String docType, String docClass, String docSubClass, String contentType, String contentDateTime, String observationDate, String updateDateTime, String docCreator, String responsible, String reviewer, String reviewDateTime) {
        return addDocument(demoNo, docFileName, docDesc, docType, docClass, docSubClass, contentType, contentDateTime, observationDate, updateDateTime, docCreator, responsible, reviewer, reviewDateTime, null, null, null);
    }

    public static int addDocument(String demoNo, String docFileName, String docDesc, String docType, String docClass, String docSubClass, String contentType, String contentDateTime, String observationDate, String updateDateTime, String docCreator, String responsible, String reviewer, String reviewDateTime, String source) {
        return addDocument(demoNo, docFileName, docDesc, docType, docClass, docSubClass, contentType, contentDateTime, observationDate, updateDateTime, docCreator, responsible, reviewer, reviewDateTime, source, null, null);
    }

    public static int addDocument(String demoNo, String docFileName, String docDesc, String docType, String docClass, String docSubClass, String contentType, String contentDateTime, String observationDate, String updateDateTime, String docCreator, String responsible, String reviewer, String reviewDateTime, String source, String sourceFacility, String receivedDate) {
        assertNotOutboundEmailArchiveFileName(docFileName);

        Document doc = new Document();
        doc.setDoctype(docType);
        doc.setDocClass(docClass);
        doc.setDocSubClass(docSubClass);
        doc.setDocdesc(docDesc);
        doc.setDocfilename(docFileName);
        doc.setDoccreator(docCreator);
        doc.setResponsible(responsible);
        doc.setUpdatedatetime(MyDateFormat.getSysDate(updateDateTime));
        doc.setStatus('A');
        doc.setContenttype(contentType);
        doc.setPublic1(0);
        doc.setObservationdate(MyDateFormat.getSysDate(observationDate));
        doc.setReviewer(reviewer);
        doc.setReviewdatetime(MyDateFormat.getSysDate(reviewDateTime));
        doc.setContentdatetime(MyDateFormat.getSysDate(contentDateTime));
        doc.setSource(source);
        doc.setSourceFacility(sourceFacility);
        doc.setNumberofpages(1);
        doc.setReceivedDate(getPartialDateDao().StringToDate(receivedDate));

        getDocumentDao().persist(doc);

        getPartialDateDao().setPartialDate(PartialDate.DOC, doc.getId(), PartialDate.DOC_RECEIVEDDATE, getPartialDateDao().getFormat(receivedDate));


        if (doc.getDocumentNo() > 0) {
            CtlDocumentPK cdpk = new CtlDocumentPK();
            CtlDocument cd = new CtlDocument();
            cd.setId(cdpk);
            cdpk.setModule("demographic");
            cdpk.setDocumentNo(doc.getDocumentNo());
            cd.getId().setModuleId(ConversionUtils.fromIntString(demoNo));
            cd.setStatus(String.valueOf('A'));
            ctlDocumentDao().persist(cd);

        }

        if (!EDocUtil.getDoctypes("demographic").contains(docType)) {
            EDocUtil.addDocTypeSQL(docType, "demographic");
        }

        return doc.getDocumentNo() != null ? doc.getDocumentNo() : 0;
    }

    // private static String getLastDocumentNo() {
    public static String getLastDocumentNo() {
        DocumentDao dao = SpringUtils.getBean(DocumentDao.class);
        return "" + dao.findMaxDocNo();
    }

    public static String getLastDocumentDesc() {
        String docNumber = EDocUtil.getLastDocumentNo();
        if (isOutboundEmailArchiveDocumentId(docNumber)) {
            return null;
        }
        DocumentDao dao = SpringUtils.getBean(DocumentDao.class);
        Document d = dao.find(ConversionUtils.fromIntString(docNumber));
        if (d != null && !isOutboundEmailArchiveFileName(d.getDocfilename())) {
            return d.getDocdesc();
        }
        return null;
    }

    public static byte[] getFile(String fpath) {
        byte[] fdata = null;
        try (var fis = new FileInputStream(validateResolvedDocumentOrTempFile(fpath))) {
            // Read to end of file: a single read(byte[]) into a length-sized buffer may stop short
            // and leave the tail zero-filled (#3027).
            fdata = fis.readAllBytes();
        } catch (IOException | NullPointerException | SecurityException ex) {
            // An unreadable or rejected document leaves the result empty. A failure during
            // close leaves any complete bytes already read available to the caller.
            logger.error("Error: {}", LogSafe.exceptionTrace(ex));
        }
        return fdata;
    }

    // add for inbox manager

    public static boolean getDocReviewFlag(String docId) {
        boolean flag = false;
        return flag;
    }

    public static boolean getDocUrgentFlag(String docId) {
        boolean flag = false;
        return flag;
    }

    // get noteId from tableId
    public static Long getNoteIdFromDocId(Long docId) {
        Long noteId = 0L;
        CaseManagementNoteLink cmnLink = caseManagementNoteLinkDao().getLastLinkByTableId(CaseManagementNoteLink.DOCUMENT, docId);
        if (cmnLink != null) noteId = cmnLink.getNoteId();
        return noteId;
    }

    // get tableId from noteId when table_name is document
    public static Long getTableIdFromNoteId(Long noteId) {
        Long tableId = 0L;
        CaseManagementNoteLink cmnLink = caseManagementNoteLinkDao().getLastLinkByNote(noteId);
        if (cmnLink != null && cmnLink.getTableName().equals(CaseManagementNoteLink.DOCUMENT)) {
            tableId = cmnLink.getTableId();
        }
        return tableId;
    }

    // get document from its note
    public static EDoc getDocFromNote(Long noteId) {
        EDoc doc = new EDoc();
        Long docIdL = getTableIdFromNoteId(noteId);
        if (docIdL > 0L) {
            Integer docId = docIdL.intValue();
            if (OutboundEmailArchiveDocumentGuard.isArchiveDocument(outboundEmailArchiveDao(), docId)) {
                return doc;
            }

            DocumentDao dao = SpringUtils.getBean(DocumentDao.class);
            Document d = dao.find(docId);
            if (d != null && !isOutboundEmailArchiveFileName(d.getDocfilename())) {
                doc.setDocId("" + d.getDocumentNo());
                doc.setFileName(d.getDocfilename());
                doc.setStatus(d.getStatus());
            }

        }
        return doc;
    }

    public static void subtractOnePage(String docId) {
        assertNotOutboundEmailArchiveDocument(docId);
        Document doc = getDocumentDao().find(ConversionUtils.fromIntString(docId));
        doc.setNumberofpages(doc.getNumberofpages() - 1);

        getDocumentDao().merge(doc);
    }

    /**
     * Builds the tickler section of the document-information fragment
     * ({@code ManageDocument2Action#doViewDocumentInfo}), which writes it into the page as HTML.
     * Each message is stored text, so it is HTML-encoded with the null-safe {@link SafeEncode}:
     * a tickler with no message prints an empty line, not the word {@code null} (issue #3057).
     *
     * @return {@code <br>}-prefixed encoded messages of the readable ticklers still filed under
     *         the document's patients, or an empty string
     */
    public static String getHtmlTicklers(LoggedInInfo loggedInInfo, String docId) {
        assertNotOutboundEmailArchiveDocument(docId);

        // Attachments live in ticklerdocs (#3984); the legacy tickler_link rows were backfilled.
        Integer documentNo = Integer.valueOf(docId);
        List<TicklerDocs> attachments = ticklerDocsDao().findByDocument(documentNo, TicklerDocs.DOCTYPE_DOC);
        StringBuilder htmlTickler = new StringBuilder();

        if (attachments != null && !attachments.isEmpty()) {
            // The document's patients now: a tickler attached before the document was re-filed
            // belongs to another patient and is not this document's tickler any more.
            java.util.Set<Integer> documentPatients = new java.util.HashSet<Integer>();
            List<CtlDocument> filings = ctlDocumentDao().findByDocumentNoAndModule(documentNo, "demographic");
            if (filings != null) {
                for (CtlDocument filing : filings) {
                    if (filing.getId() != null) {
                        documentPatients.add(filing.getId().getModuleId());
                    }
                }
            }
            for (TicklerDocs attachment : attachments) {
                Tickler t = ticklerManager().getTickler(loggedInInfo, attachment.getTicklerId());
                if (t == null || !documentPatients.contains(t.getDemographicNo())) {
                    continue;
                }
                // getTickler proves the global _tickler right only; this is reached from an
                // _edoc-gated page, and a patient-specific denial takes precedence, so the
                // message is only rendered when the caller may read ticklers for that patient.
                if (securityInfoManager().hasPrivilege(loggedInInfo, "_tickler", SecurityInfoManager.READ,
                        String.valueOf(t.getDemographicNo()))) {
                    htmlTickler.append("<br>").append(SafeEncode.forHtml(t.getMessage()));
                }
            }
        }
        return htmlTickler.toString();
    }

    /**
     * Builds the acknowledgement section of the document-information fragment. The provider name,
     * timestamp and comment are stored values and are HTML-encoded with the null-safe
     * {@link SafeEncode}, so a missing one prints as nothing (issue #3057); the status label comes
     * from {@code oscarResources}.
     *
     * @return one {@code <br>}-terminated line per acknowledgement, or an empty string
     */
    public static String getHtmlAcknowledgement(Locale locale, String docId) {
        assertNotOutboundEmailArchiveDocument(docId);

        ArrayList<ReportStatus> ackList = AcknowledgementData.getAcknowledgements("DOC", docId);
        StringBuilder htmlAcknowledgement = new StringBuilder();
        ResourceBundle props = ResourceBundle.getBundle("oscarResources", locale);
        for (ReportStatus report : ackList) {
            htmlAcknowledgement.append(SafeEncode.forHtml(report.getProviderName())).append(": ");
            String ackStatus = report.getStatus();
            if ("A".equals(ackStatus)) {
                ackStatus = props.getString("dms.documentBrowser.msgAcknowledgedOn");
            } else if ("F".equals(ackStatus)) {
                ackStatus = props.getString("dms.documentBrowser.msgFileButNotAcknowledgedOn");
            } else {
                ackStatus = props.getString("dms.documentBrowser.msgNotAcknowledgeSince");
            }

            htmlAcknowledgement.append(ackStatus);
            htmlAcknowledgement.append(' ').append(SafeEncode.forHtml(report.getTimestamp())).append(' ');

            htmlAcknowledgement.append(SafeEncode.forHtml(report.getComment())).append("<br>");
        }

        return htmlAcknowledgement.toString();
    }

    /**
     * Returns the latest revision of the note annotating a document, HTML-encoded with the
     * null-safe {@link SafeEncode} for the document-information fragment (issue #3057). The
     * document's own note (provider {@code -1}) is not an annotation.
     *
     * @return the encoded annotation, or an empty string when there is none
     */
    public static String getHtmlAnnotation(String docId) {
        assertNotOutboundEmailArchiveDocument(docId);

        Long tableId = 0L;
        String note = "";

        if (docId != null && docId.trim().length() > 0) {
            tableId = Long.valueOf(docId);
        }

        CaseManagementNoteLink cmnLink = caseManagementNoteLinkDao().getLastLinkByTableId(CaseManagementNoteLink.DOCUMENT, tableId);
        CaseManagementNote p_cmn = null;
        if (cmnLink != null) {
            p_cmn = caseManagementNoteDao().getNote(cmnLink.getNoteId());
            //get the most recent previous note from uuid.
            p_cmn = caseManagementNoteDao().getMostRecentNote(p_cmn.getUuid());
        }

        //if get providers no is -1, it's a document note.
        if (p_cmn != null && p_cmn.getProviderNo().equals("-1")) {
            p_cmn = null;
        }  //don't use document note as annotation.

        if (p_cmn != null) {
            note = SafeEncode.forHtml(p_cmn.getNote());
        }
        return note;
    }

    /**
     * Reads content of the specified file with.
     *
     * @param fileName Name of the file to use for saving the content
     * @return Returns the content of the file
     * @throws IOException IOException is thrown in case file can not be read
     */
    public static byte[] readContent(String fileName) throws IOException {
        InputStream is = null;
        try {
            is = new BufferedInputStream(new FileInputStream(validateResolvedDocumentOrTempFile(fileName)));
            return is.readAllBytes();
        } catch (OutboundEmailArchiveSecurityException e) {
            // Not folded into IOException below: an archive refusal is an authorization outcome, not a
            // missing file. A caller seeing IOException would report and audit the wrong thing.
            throw e;
        } catch (SecurityException e) {
            // Honour the declared throws IOException: a rejected document path surfaces as a checked
            // IOException rather than an unchecked SecurityException callers are not expecting. Throwing
            // here also leaves is null, so the finally below must null-guard before closing.
            throw new IOException("Unable to resolve document file", e);
        } finally {
            try {
                if (is != null) is.close();
            } catch (IOException e) {
                logger.error("Unable to close output stream: {}", LogSafe.exceptionTrace(e));
            }
        }
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private static File validateResolvedDocumentOrTempFile(String fileName) {
        File resolvedFile = new File(resolvePath(fileName));
        File documentDir = PathValidationUtils.resolveConfiguredDirectory(
                CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
        File trustedFile;
        // resolvePath has already canonicalized the target. Check the allowed-temp branch
        // before the document-only validator, which logs every containment rejection.
        if (PathValidationUtils.isInAllowedTempDirectory(resolvedFile)) {
            trustedFile = PathValidationUtils.resolveTrustedPath(resolvedFile);
        } else {
            trustedFile = PathValidationUtils.validateExistingPath(resolvedFile, documentDir);
        }
        // Guarded here rather than in each caller: this resolver is the single point every raw
        // document-file read passes through, and the name is only trustworthy once it has been
        // resolved and containment-checked above.
        assertNotOutboundEmailArchiveFileName(trustedFile.getName());
        return trustedFile;
    }

    /**
     * Saves content to the OSCAR document directory as a file with the specified name.
     * File with the same name will be overwritten.
     *
     * @param fileName Name of the file to use for saving the content
     * @param content  Content to be saved into the file
     * @throws IOException       IOException is thrown in case of any save errors
     * @throws SecurityException if the fileName contains path traversal sequences
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public static void writeDocContent(String fileName, byte[] content) throws IOException {
        assertNotOutboundEmailArchiveFileName(fileName);
        String docDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        File docDirFile = new File(docDir);
        File file = PathValidationUtils.validatePath(fileName, docDirFile);
        // validatePath intentionally strips path components from legacy caller input. Check the
        // resolved basename as well, otherwise "ignored-directory/<archive-name>" misses the
        // check above and then resolves to the protected archive file in DOCUMENT_DIR.
        assertNotOutboundEmailArchiveFileName(file.getName());
        writeContent(file.getAbsolutePath(), content);
    }

    /**
     * Resolves file name for the specified OSCAR file into the absolute path on the file system.
     *
     * @param fileName OSCAR file name.
     * @return Returns the absolute path on the file system.
     * @throws SecurityException if the resolved path is outside allowed directories
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public static String resolvePath(String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) {
            throw new IllegalArgumentException("File name cannot be null or empty");
        }

        try {
            String docDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
            File documentDir = PathValidationUtils.resolveConfiguredDirectory(docDir, "DOCUMENT_DIR");

            // Determine the input file - if relative, resolve against document directory
            Path inputPath = Paths.get(fileName);
            File inputFile;
            if (inputPath.isAbsolute()) {
                inputFile = inputPath.toFile();
            } else {
                // Relative path - resolve against document directory
                inputFile = new File(documentDir, fileName);
            }

            // Get the canonical path to resolve any symbolic links or relative paths
            File canonicalFile = inputFile.getCanonicalFile();

            // Preserve the existing allowed-temp policy, checking its canonical target before
            // the document-only validator logs a rejection. Operate on that same canonical file.
            if (PathValidationUtils.isInAllowedTempDirectory(canonicalFile)) {
                return canonicalFile.getPath();
            }
            try {
                return PathValidationUtils.validateExistingPath(canonicalFile, documentDir).getPath();
            } catch (SecurityException e) {
                logger.error("Security violation: Attempted to access file outside allowed directory");
                throw new SecurityException("Access denied: File is outside the allowed directories");
            }
        } catch (IOException e) {
            logger.error("Error resolving file path (exceptionType={})", e.getClass().getSimpleName());
            throw new SecurityException("Unable to resolve file path securely", e);
        }
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private static void writeContent(String fileName, byte[] content) throws IOException {
        String docDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        File docDirFile = new File(docDir);

        // Use PathValidationUtils to validate and get safe file path
        File targetFile;
        try {
            targetFile = PathValidationUtils.validatePath(fileName, docDirFile);
        } catch (SecurityException e) {
            throw new SecurityException("Invalid filename: " + fileName);
        }

        Path docDirPath = docDirFile.toPath().toAbsolutePath().normalize();
        Path targetPath = targetFile.toPath();

        // Additional symlink protection for existing files
        try {
            // toRealPath() follows symlinks and gives you the actual path
            Path realPath = targetPath.toRealPath();

            // Now check if the REAL path is still within docDir using PathValidationUtils
            PathValidationUtils.validateExistingPath(realPath.toFile(), docDirPath.toRealPath().toFile());
        } catch (NoSuchFileException e) {
            // File doesn't exist yet (for new files), check the parent directory
            Path parentPath = targetPath.getParent();
            if (parentPath != null && Files.exists(parentPath)) {
                Path realParentPath = parentPath.toRealPath();
                PathValidationUtils.validateExistingPath(realParentPath.toFile(), docDirPath.toRealPath().toFile());
            }
        }

        OutputStream os = null;
        try {
            if (!targetFile.exists()) {
                targetFile.createNewFile();
            }
            os = new BufferedOutputStream(new FileOutputStream(targetFile));
            os.write(content);
            os.flush();
        } finally {
            if (os != null) {
                try {
                    os.close();
                } catch (IOException e) {
                    logger.error("Unable to close output stream: {}", LogSafe.exceptionTrace(e));
                }
            }
        }
    }

    /**
     * Get the number of pages in a PDF file.
     * This is handy when the number of pages in a PDF document is unknown.
     * <p>
     * Returns 0 on error.
     * <p>
     * PDF only! Other file types will return 0
     *
     * @param fileName
     * @return number of pages
     * @throws IOException
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public static int getPDFPageCount(String fileName) {
        int pagecount = 0;

        if (fileName == null || fileName.trim().isEmpty()) {
            return 0;
        }

        try {
            // For absolute paths, check if file exists first before security validation
            // This handles stale data from different environments gracefully
            Path inputPath = Paths.get(fileName);
            if (inputPath.isAbsolute() && !Files.exists(inputPath)) {
                logger.debug("File not found (may be from different environment)");
                return 0;
            }
            // resolvePath validates the path is within allowed directories, including temp directories.
            String resolvedPath = resolvePath(fileName);
            Path path = Paths.get(resolvedPath);

            if (Files.exists(path)) {
                try (PDDocument pdf = Loader.loadPDF(path.toFile())) {
                    pagecount = pdf.getNumberOfPages();
                } catch (IOException e) {
                    logger.error("Could not read PDF file (exceptionType={})", e.getClass().getSimpleName());
                }
            } else {
                logger.warn("File not found for page count.");
            }
        } catch (SecurityException e) {
            logger.error("Security violation: Attempted to access file outside allowed directory (exceptionType={})", e.getClass().getSimpleName());
            // Return 0 to indicate error without exposing security details
        } catch (IllegalArgumentException e) {
            logger.error("Invalid file name provided (exceptionType={})", e.getClass().getSimpleName());
            // Return 0 to indicate error
        }

        return pagecount;
    }

	/**
	 * Checks whether the given document has already been refiled into the specified queue.
	 *
	 * <p>Pass the document's stored filename ({@code docfilename}), not its description:
	 * {@link #refileDocument(String, String)} derives the refiled name from the filename, so
	 * anything else compares two unrelated strings and reports every document as not refiled.</p>
	 *
	 * <p>This is a read-only predicate evaluated for every queue while document views render,
	 * so it answers {@code false} instead of throwing when the queue has no refile directory
	 * yet or the name cannot be resolved. A real refile still validates and fails loudly.</p>
	 *
	 * @see #refileDocument(String, String)
	 * @param documentFileName The document's stored filename.
	 * @param queueId  The ID of the queue where the document might have been refiled.
	 * @return {@code true} if a document with the refiled name exists in the queue's refile directory,
	 * {@code false} otherwise, including when the queue has no refile directory yet.
	 */
	public static boolean isDocumentAlreadyRefiledInQueue(String documentFileName, int queueId) {
		if (documentFileName == null || documentFileName.trim().isEmpty()) {
			// HTML documents carry no filename, so there is nothing that could have been refiled.
			return false;
		}

		try {
			String destPath = IncomingDocUtil.getIncomingDocumentFilePath(String.valueOf(queueId), "Refile");
			PathValidationUtils.validateConfiguredDirectory(
					CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR"),
					"incoming document root");
			// Canonicalize through the trusted-directory helper instead of reconstructing the
			// already validated path at the filesystem probe. This preserves lazy-directory
			// behavior while making the containment boundary explicit to static analysis.
			File destDir = PathValidationUtils.resolveConfiguredDirectory(
					destPath, "incoming refile directory");
			if (!destDir.isDirectory()) {
				// Nothing has ever been refiled into this queue. Validating the missing directory
				// as a misconfiguration threw out of showDocument.jsp, which calls this in a loop
				// over every queue, so a single never-used queue broke viewing any document.
				return false;
			}

			// Resolve the refiled name exactly the way refileDocument writes it. Normalizing here
			// (spaces to underscores, parentheses dropped) looked for a name that was never
			// written, so documents refiled under such names were reported as not refiled.
			File destFile = PathValidationUtils.validatePath(
					getRefiledDocumentFileName(getStoredDocumentBaseName(documentFileName)), destDir);
			return destFile.exists();
		} catch (FileValidationException e) {
			// A stored name the validator rejects (a blocked final extension, say) is not a
			// refile match. Configuration and containment failures deliberately stay loud.
			logger.warn("Refile lookup rejected a queued name ({}), reporting not refiled",
					e.getClass().getSimpleName());
			return false;
		}
	}

    // --- outbound email archive guard -----------------------------------------------------------
    // EDocUtil is the legacy static gateway to nearly every eDoc operation, so an archived patient
    // email is reachable from most of it. These helpers let the operations below refuse one.

    private static final String OUTBOUND_ARCHIVE_MESSAGE =
            OutboundEmailArchiveDocumentGuard.REFUSAL_MESSAGE;

    /**
     * Marks an archive refusal so it survives handlers that translate SecurityException.
     *
     * <p>{@link #readContent(String)} historically converts a rejected filesystem path from
     * SecurityException into IOException. An archive refusal must not be folded into that: it is
     * an authorization outcome, not a missing file, and a caller that sees IOException would
     * report the wrong thing to the user and log the wrong thing for audit. The distinct subtype
     * lets that handler rethrow this while still converting genuine path rejections.</p>
     */
    private static final class OutboundEmailArchiveSecurityException extends SecurityException {
        private static final long serialVersionUID = 1L;

        private OutboundEmailArchiveSecurityException(String message) {
            super(message);
        }
    }

    private static void assertNotOutboundEmailArchiveDocument(Integer documentNo) {
        if (OutboundEmailArchiveDocumentGuard.isArchiveDocument(outboundEmailArchiveDao(), documentNo)) {
            throw new OutboundEmailArchiveSecurityException(OUTBOUND_ARCHIVE_MESSAGE);
        }
    }

    private static void assertNotOutboundEmailArchiveDocument(String documentId) {
        if (OutboundEmailArchiveDocumentGuard.isArchiveDocument(outboundEmailArchiveDao(), documentId)) {
            throw new OutboundEmailArchiveSecurityException(OUTBOUND_ARCHIVE_MESSAGE);
        }
    }

    private static void assertNotOutboundEmailArchiveFileName(String fileName) {
        if (isOutboundEmailArchiveFileName(fileName)) {
            throw new OutboundEmailArchiveSecurityException(OUTBOUND_ARCHIVE_MESSAGE);
        }
    }

    private static boolean isOutboundEmailArchiveFileName(String fileName) {
        return OutboundEmailArchiveDocumentGuard.isArchiveFileName(outboundEmailArchiveDao(), fileName);
    }

    private static boolean isOutboundEmailArchiveDocumentId(String documentId) {
        return OutboundEmailArchiveDocumentGuard.isArchiveDocument(outboundEmailArchiveDao(), documentId);
    }

    /**
     * Removes archive-owned eDocs from legacy listings in one batch query.
     *
     * <p>The JSP document browser, consultation picker, eForm picker and several REST summaries
     * still list through this static utility rather than {@code DocumentManager}. Filtering here
     * keeps those surfaces from presenting an archive as an ordinary clinical document, while a
     * per-document guard remains the backstop for callers that name an id directly.</p>
     */
    static ArrayList<EDoc> withoutOutboundEmailArchiveDocuments(List<EDoc> documents) {
        if (documents == null || documents.isEmpty()) {
            return new ArrayList<>();
        }

        List<Integer> documentNos = new ArrayList<>();
        for (EDoc document : documents) {
            Integer documentNo = archiveListingDocumentNo(document);
            if (documentNo != null) {
                documentNos.add(documentNo);
            }
        }

        Set<Integer> archiveDocumentNos = outboundEmailArchiveDao().findExistingDocumentNos(documentNos);
        if (archiveDocumentNos == null || archiveDocumentNos.isEmpty()) {
            return new ArrayList<>(documents);
        }

        ArrayList<EDoc> filtered = new ArrayList<>();
        for (EDoc document : documents) {
            Integer documentNo = archiveListingDocumentNo(document);
            if (documentNo == null || !archiveDocumentNos.contains(documentNo)) {
                filtered.add(document);
            }
        }
        return filtered;
    }
    /** Malformed legacy listing IDs remain visible for their normal caller validation. */
    private static Integer archiveListingDocumentNo(EDoc document) {
        if (document == null || document.getDocId() == null) {
            return null;
        }
        try {
            return Integer.valueOf(document.getDocId().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

}
