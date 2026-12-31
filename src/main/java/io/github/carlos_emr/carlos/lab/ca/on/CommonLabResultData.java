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


package io.github.carlos_emr.carlos.lab.ca.on;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;


import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.utility.*;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MshDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportAudit;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.labs.LabIdAndType;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.db.ArchiveDeletedRecords;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.service.LabFilingService;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.lab.ca.all.util.LabVersionChain;
import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.PathnetResultsData;
import io.github.carlos_emr.carlos.mds.data.MDSResultsData;
import io.github.carlos_emr.carlos.mds.data.ReportStatus;
import io.github.carlos_emr.carlos.util.ConversionUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class CommonLabResultData {

    private static Logger logger = MiscUtils.getLogger();

    public static final boolean ATTACHED = true;
    public static final boolean UNATTACHED = false;

    public static final String NOT_ASSIGNED_PROVIDER_NO = "0";

    private static PatientLabRoutingDao patientLabRoutingDao = SpringUtils.getBean(PatientLabRoutingDao.class);
    private static ProviderLabRoutingDao providerLabRoutingDao = SpringUtils.getBean(ProviderLabRoutingDao.class);
    private static QueueDocumentLinkDao queueDocumentLinkDao = SpringUtils.getBean(QueueDocumentLinkDao.class);
    private static SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    public CommonLabResultData() {

    }

    //Populate Lab data for consultation request
    public ArrayList<LabResultData> populateLabResultsData(LoggedInInfo loggedInInfo, String demographicNo, String reqId, boolean attach) {
        return populateLabResultsData(loggedInInfo, demographicNo, reqId, attach, false);
    }

    public ArrayList<LabResultData> populateLabResultsDataEForm(LoggedInInfo loggedInInfo, String demographicNo, String reqId, boolean attach) {
        return populateLabResultsDataEForm(loggedInInfo, demographicNo, reqId, attach, false);
    }

    //Populate Lab data for consultation response
    public ArrayList<LabResultData> populateLabResultsDataConsultResponse(LoggedInInfo loggedInInfo, String demographicNo, String respId, boolean attach) {
        return populateLabResultsData(loggedInInfo, demographicNo, respId, attach, true);
    }

    //Populate Lab data for consultation (private shared method)
    private ArrayList<LabResultData> populateLabResultsData(LoggedInInfo loggedInInfo, String demographicNo, String consultId, boolean attach, boolean isConsultResponse) {
        ArrayList<LabResultData> labs = new ArrayList<LabResultData>();
        MDSResultsData mDSData = new MDSResultsData();

        CarlosProperties op = CarlosProperties.getInstance();

        String cml = op.getProperty("CML_LABS");
        String mds = op.getProperty("MDS_LABS");
        String pathnet = op.getProperty("PATHNET_LABS");
        String hl7text = op.getProperty("HL7TEXT_LABS");
        String epsilon = op.getProperty("Epsilon_LABS");

        if (cml != null && cml.trim().equals("yes")) {
            ArrayList<LabResultData> cmlLabs = isConsultResponse ?
                    mDSData.populateCMLResultsDataConsultResponse(demographicNo, consultId, attach) :
                    mDSData.populateCMLResultsData(demographicNo, consultId, attach);
            labs.addAll(cmlLabs);
        }
        if (epsilon != null && epsilon.trim().equals("yes")) {
            ArrayList<LabResultData> cmlLabs = isConsultResponse ?
                    mDSData.populateCMLResultsDataConsultResponse(demographicNo, consultId, attach) :
                    mDSData.populateCMLResultsData(demographicNo, consultId, attach);
            labs.addAll(cmlLabs);
        }

        if (mds != null && mds.trim().equals("yes")) {
            ArrayList<LabResultData> mdsLabs = isConsultResponse ?
                    mDSData.populateMDSResultsDataConsultResponse(demographicNo, consultId, attach) :
                    mDSData.populateMDSResultsData(demographicNo, consultId, attach);
            labs.addAll(mdsLabs);
        }
        if (pathnet != null && pathnet.trim().equals("yes")) {
            PathnetResultsData pathData = new PathnetResultsData();
            ArrayList<LabResultData> pathLabs = isConsultResponse ?
                    pathData.populatePathnetResultsDataConsultResponse(demographicNo, consultId, attach) :
                    pathData.populatePathnetResultsData(demographicNo, consultId, attach);
            labs.addAll(pathLabs);
        }
        if (hl7text != null && hl7text.trim().equals("yes")) {
            ArrayList<LabResultData> hl7Labs = isConsultResponse ?
                    Hl7textResultsData.populateHL7ResultsDataConsultResponse(demographicNo, consultId, attach) :
                    Hl7textResultsData.populateHL7ResultsData(demographicNo, consultId, attach);
            labs.addAll(hl7Labs);
        }

        if (attach && isConsultResponse && consultId != null && !consultId.isBlank()) {
            var rows = SpringUtils.getBean(ConsultResponseDocDao.class)
                    .findByResponseId(Integer.valueOf(consultId));
            for (var row : rows) if ("L".equals(row.getDocType())) addUnavailableAttachment(labs, row.getLabType(), row.getDocumentNo());
        }
        if (attach && !isConsultResponse && consultId != null && !consultId.isBlank()) {
            var rows = SpringUtils.getBean(ConsultDocsDao.class)
                    .findByRequestIdDocType(Integer.valueOf(consultId), "L");
            for (var row : rows) addUnavailableAttachment(labs, row.getLabType(), row.getDocumentNo());
        }
        return labs;
    }


    private ArrayList<LabResultData> populateLabResultsDataEForm(LoggedInInfo loggedInInfo, String demographicNo, String fdid, boolean attach, boolean isConsultResponse) {
        ArrayList<LabResultData> labs = new ArrayList<LabResultData>();
        MDSResultsData mDSData = new MDSResultsData();

        if (StringUtils.isEmpty(fdid)) {
            return labs;
        }

        CarlosProperties op = CarlosProperties.getInstance();

        String cml = op.getProperty("CML_LABS");
        String mds = op.getProperty("MDS_LABS");
        String pathnet = op.getProperty("PATHNET_LABS");
        String hl7text = op.getProperty("HL7TEXT_LABS");
        String epsilon = op.getProperty("Epsilon_LABS");

        if (cml != null && cml.trim().equals("yes")) {
            ArrayList<LabResultData> cmlLabs = mDSData.populateCMLResultsDataEForm(demographicNo, fdid, attach);
            labs.addAll(cmlLabs);
        }
        if (epsilon != null && epsilon.trim().equals("yes")) {
            ArrayList<LabResultData> cmlLabs = mDSData.populateCMLResultsDataEForm(demographicNo, fdid, attach);
            labs.addAll(cmlLabs);
        }

        if (mds != null && mds.trim().equals("yes")) {
            ArrayList<LabResultData> mdsLabs = mDSData.populateMDSResultsDataEForm(demographicNo, fdid, attach);
            labs.addAll(mdsLabs);
        }
        if (pathnet != null && pathnet.trim().equals("yes")) {
            PathnetResultsData pathData = new PathnetResultsData();
            ArrayList<LabResultData> pathLabs = pathData.populatePathnetResultsDataEForm(demographicNo, fdid, attach);
            labs.addAll(pathLabs);
        }
        if (hl7text != null && hl7text.trim().equals("yes")) {
            ArrayList<LabResultData> hl7Labs = Hl7textResultsData.populateHL7ResultsDataEForm(demographicNo, fdid, attach);
            labs.addAll(hl7Labs);
        }

        if (attach) {
            var rows = SpringUtils.getBean(EFormDocsDao.class)
                    .findByFdidIdDocType(Integer.valueOf(fdid), "L");
            for (var row : rows) addUnavailableAttachment(labs, row.getLabType(), row.getDocumentNo());
        }
        return labs;
    }


    private static void addUnavailableAttachment(List<LabResultData> labs, String source, int id) {
        String key = LabAttachmentReference.stored(source, id).key();
        if (labs.stream().anyMatch(lab -> key.equals(lab.getAttachmentKey()))) return;
        LabResultData missing = new LabResultData(source == null
                ? LabAttachmentReference.UNRESOLVED : source);
        missing.labType = source == null ? LabAttachmentReference.UNRESOLVED : source;
        missing.segmentID = String.valueOf(id);
        missing.labPatientId = String.valueOf(id);
        missing.label = "Lab attachment unavailable: select the lab again to confirm its source before printing";
        missing.description = "";
        missing.setAttachmentUnavailable(true);
        labs.add(missing);
    }

    public ArrayList<LabResultData> populateLabResultsData(LoggedInInfo loggedInInfo, String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, Date startDate, Date endDate) {
        return new ArrayList<>(populateLabResultsData(loggedInInfo, providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, startDate, endDate, null));
    }

    /**
     * As above, additionally keeping only labs whose routing row changed at or after
     * {@code acknowledgedSince}; see {@link Hl7TextInfoDao#findLabAndDocsViaMagic}. Only the paged
     * path, which the inbox pages use, takes this bound, the dates and {@code isAbnormal}. A page
     * holds up to {@code pageSize} reports of each lab type the clinic has turned on.
     *
     * @param acknowledgedSince inclusive lower bound on the routing row's timestamp, or null for none
     */
    public List<LabResultData> populateLabResultsData(LoggedInInfo loggedInInfo, String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, Date startDate, Date endDate, Date acknowledgedSince) {

        ArrayList<LabResultData> labs = new ArrayList<LabResultData>();
        MDSResultsData mDSData = new MDSResultsData();

        CarlosProperties op = CarlosProperties.getInstance();

        String cml = op.getProperty("CML_LABS");
        String mds = op.getProperty("MDS_LABS");
        String pathnet = op.getProperty("PATHNET_LABS");
        String hl7text = op.getProperty("HL7TEXT_LABS");


        if (!isPaged && cml != null && cml.trim().equals("yes")) {
            ArrayList<LabResultData> cmlLabs = mDSData.populateCMLResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
            labs.addAll(cmlLabs);
        }

        if (!isPaged && mds != null && mds.trim().equals("yes")) {
            ArrayList<LabResultData> mdsLabs = mDSData.populateMDSResultsData2(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
            labs.addAll(mdsLabs);

        }
        if (!isPaged && pathnet != null && pathnet.trim().equals("yes")) {
            PathnetResultsData pathData = new PathnetResultsData();
            ArrayList<LabResultData> pathLabs = pathData.populatePathnetResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
            labs.addAll(pathLabs);
        }

        if (hl7text != null && hl7text.trim().equals("yes")) {
            if (isPaged) {
                List<LabResultData> hl7Labs = Hl7textResultsData.populateHl7ResultsData(providerNo, demographicNo, patientFirstName, patientLastName,
                        patientHealthNumber, status, true, page, pageSize, mixLabsAndDocs, isAbnormal, startDate, endDate, acknowledgedSince);
                labs.addAll(hl7Labs);
            } else {
                ArrayList<LabResultData> hl7Labs = Hl7textResultsData.populateHl7ResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
                labs.addAll(hl7Labs);
            }

        }

        List<LegacyLabInboxDao.Source> legacySources = isPaged ? LegacyLabInboxDao.Source.listed() : List.of();
        if (!legacySources.isEmpty()) {
            boolean patientSearch = !StringUtils.isAllEmpty(patientFirstName, patientLastName, patientHealthNumber);
            boolean providerSearch = !StringUtils.isEmpty(providerNo) && !"-1".equals(providerNo);
            String abnormalStatus = isAbnormal == null ? "all" : isAbnormal ? "abnormalOnly" : "normalOnly";
            var filter = new InboxCategoryDao.Filter(patientLastName, patientFirstName, patientHealthNumber, patientSearch,
                    providerSearch, providerNo, "U".equals(status) ? "" : status, abnormalStatus,
                    ConversionUtils.toDateString(startDate), ConversionUtils.toDateString(endDate),
                    SpringUtils.getBean(InboxDateSearchTypeResolver.class).resolve());
            // As for HL7 labs: a search for one patient, or for labs of no provider, names no status.
            boolean showStatus = demographicNo == null && !NOT_ASSIGNED_PROVIDER_NO.equals(providerNo);
            LegacyLabInboxDao legacyLabs = SpringUtils.getBean(LegacyLabInboxDao.class);
            for (LegacyLabInboxDao.Source source : legacySources) {
                for (LegacyLabInboxDao.Row row : legacyLabs.findPage(source, filter, demographicNo, acknowledgedSince,
                        page == null ? 0 : page, pageSize == null ? 20 : pageSize)) {
                    LabResultData lab = readInboxLab(source.labType(), row);
                    lab.acknowledgedStatus = showStatus ? row.status() : "U";
                    labs.add(lab);
                }
            }
        }
        return labs;
    }

    /** Reads the details of one inbox row; a report that cannot be read keeps its place in the list. */
    private LabResultData readInboxLab(String labType, LegacyLabInboxDao.Row row) {
        LabResultData lab = getLab(new LabIdAndType(row.labNo(), labType));
        if (lab == null) {
            lab = LabResultData.unavailable(labType);
            lab.segmentID = String.valueOf(row.labNo());
        }
        lab.abn = row.abnormal();
        if (row.abnormal()) {
            // The value of an abnormal HL7 lab, which the lists show; these types have no such value.
            lab.resultStatus = "A";
        }
        if (row.received() != null) {
            lab.dateTime = ConversionUtils.toTimestampString(row.received());
        }
        return lab;
    }

    public ArrayList<LabResultData> populateLabResultsData(LoggedInInfo loggedInInfo, String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String ackStatus, String docScanStatus, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal) {
        return populateLabResultsData(loggedInInfo, providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, ackStatus, isPaged, page, pageSize, mixLabsAndDocs, isAbnormal, null, null);
    }

    public ArrayList<LabResultData> populateLabResultsData(LoggedInInfo loggedInInfo, String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status) {
        return populateLabResultsData(loggedInInfo, providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, "I");
    }

    public ArrayList<LabResultData> populateLabResultsDataInboxIndexPage(LoggedInInfo loggedInInfo, String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, String scannedDocStatus) {
        ArrayList<LabResultData> labs = new ArrayList<LabResultData>();
        MDSResultsData mDSData = new MDSResultsData();

        CarlosProperties op = CarlosProperties.getInstance();

        String cml = op.getProperty("CML_LABS");
        String mds = op.getProperty("MDS_LABS");
        String pathnet = op.getProperty("PATHNET_LABS");
        String hl7text = op.getProperty("HL7TEXT_LABS");
        String epsilon = op.getProperty("Epsilon_LABS");

        if (scannedDocStatus != null && (scannedDocStatus.equals("N") || scannedDocStatus.equals("I") || scannedDocStatus.equals(""))) {

            if (epsilon != null && epsilon.trim().equals("yes")) {
                ArrayList<LabResultData> cmlLabs = mDSData.populateEpsilonResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
                labs.addAll(cmlLabs);
            }

            if (cml != null && cml.trim().equals("yes")) {
                ArrayList<LabResultData> cmlLabs = mDSData.populateCMLResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
                labs.addAll(cmlLabs);
            }
            if (mds != null && mds.trim().equals("yes")) {
                ArrayList<LabResultData> mdsLabs = mDSData.populateMDSResultsData2(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
                labs.addAll(mdsLabs);
            }
            if (pathnet != null && pathnet.trim().equals("yes")) {
                PathnetResultsData pathData = new PathnetResultsData();
                ArrayList<LabResultData> pathLabs = pathData.populatePathnetResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
                labs.addAll(pathLabs);
            }
            if (hl7text != null && hl7text.trim().equals("yes")) {

                ArrayList<LabResultData> hl7Labs = Hl7textResultsData.populateHl7ResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
                labs.addAll(hl7Labs);
            }
        }

        if (scannedDocStatus != null && (scannedDocStatus.equals("O") || scannedDocStatus.equals("I") || scannedDocStatus.equals(""))) {

            DocumentResultsDao documentResultsDao = (DocumentResultsDao) SpringUtils.getBean(DocumentResultsDao.class);
            ArrayList<LabResultData> docs = documentResultsDao.populateDocumentResultsDataOfAllProviders(providerNo, demographicNo, status);
            labs.addAll(docs);
        }

        return labs;
    }

    // get documents that are specific providers to show in that providers's inbox
    public ArrayList<LabResultData> populateLabResultsData2(LoggedInInfo loggedInInfo, String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, String scannedDocStatus) {
        ArrayList<LabResultData> labs = new ArrayList<LabResultData>();
        labs = populateLabsData(loggedInInfo, providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, scannedDocStatus);
        labs.addAll(populateDocumentDataSpecificProvider(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, scannedDocStatus));
        return labs;
    }

    // return documents specific to this providers only, doesn't include documents that are not linked to any providers
    public ArrayList<LabResultData> populateDocumentDataSpecificProvider(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, String scannedDocStatus) {
        ArrayList<LabResultData> labs = new ArrayList<LabResultData>();
        if (scannedDocStatus != null && (scannedDocStatus.equals("O") || scannedDocStatus.equals("I") || scannedDocStatus.equals(""))) {
            DocumentResultsDao documentResultsDao = (DocumentResultsDao) SpringUtils.getBean(DocumentResultsDao.class);
            ArrayList<LabResultData> docs = documentResultsDao.populateDocumentResultsDataLinkToProvider(providerNo, demographicNo, status);
            return docs;
        }
        return labs;
    }

    public ArrayList<LabResultData> populateDocumentData(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, String scannedDocStatus) {
        ArrayList<LabResultData> labs = new ArrayList<LabResultData>();
        if (scannedDocStatus != null && (scannedDocStatus.equals("O") || scannedDocStatus.equals("I") || scannedDocStatus.equals(""))) {
            DocumentResultsDao documentResultsDao = (DocumentResultsDao) SpringUtils.getBean(DocumentResultsDao.class);
            ArrayList<LabResultData> docs = documentResultsDao.populateDocumentResultsData(providerNo, demographicNo, status);
            return docs;
        }
        return labs;
    }

    public ArrayList<LabResultData> populateLabsData(LoggedInInfo loggedInInfo, String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, String scannedDocStatus) {
        ArrayList<LabResultData> result = new ArrayList<LabResultData>();
        List<Integer> ids = new ArrayList<Integer>();
        Integer parentId = ConversionUtils.fromIntString(demographicNo);
        ids.add(parentId);

        DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
        ids.addAll(demographicManager.getMergedDemographicIds(loggedInInfo, parentId));

        for (Integer id : ids) {
            result.addAll(pleaseRefactorMe(providerNo, id.toString(), patientFirstName, patientLastName, patientHealthNumber, status, scannedDocStatus));
        }

        return result;
    }

    private ArrayList<LabResultData> pleaseRefactorMe(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, String scannedDocStatus) {
        ArrayList<LabResultData> labs = new ArrayList<LabResultData>();
        MDSResultsData mDSData = new MDSResultsData();

        CarlosProperties op = CarlosProperties.getInstance();

        String cml = op.getProperty("CML_LABS");
        String mds = op.getProperty("MDS_LABS");
        String pathnet = op.getProperty("PATHNET_LABS");
        String hl7text = op.getProperty("HL7TEXT_LABS");
        String epsilon = op.getProperty("Epsilon_LABS");
        String spire = op.getProperty("Spire_LABS");

        if (scannedDocStatus != null && (scannedDocStatus.equals("N") || scannedDocStatus.equals("I") || scannedDocStatus.equals(""))) {

            if (epsilon != null && epsilon.trim().equals("yes")) {
                ArrayList<LabResultData> cmlLabs = mDSData.populateEpsilonResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
                labs.addAll(cmlLabs);
            }

            if (cml != null && cml.trim().equals("yes")) {
                ArrayList<LabResultData> cmlLabs = mDSData.populateCMLResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
                labs.addAll(cmlLabs);
            }
            if (mds != null && mds.trim().equals("yes")) {
                ArrayList<LabResultData> mdsLabs = mDSData.populateMDSResultsData2(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
                labs.addAll(mdsLabs);
            }
            if (pathnet != null && pathnet.trim().equals("yes")) {
                PathnetResultsData pathData = new PathnetResultsData();
                ArrayList<LabResultData> pathLabs = pathData.populatePathnetResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
                labs.addAll(pathLabs);
            }
            if (hl7text != null && hl7text.trim().equals("yes")) {

                ArrayList<LabResultData> hl7Labs = Hl7textResultsData.populateHl7ResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
                labs.addAll(hl7Labs);
            }

            if (spire != null && spire.trim().equals("yes")) {
                //SpireResultsData spireData = new SpireResultsData();
                //ArrayList<LabResultData> spireLabs = spireData.populateSpireResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status);
                //labs.addAll(spireLabs);
            }
        }
        return labs;
    }

    public ArrayList<LabResultData> populateLabResultsData(LoggedInInfo loggedInInfo, String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, String scannedDocStatus) {
        ArrayList<LabResultData> labs = new ArrayList<LabResultData>();
        labs = populateLabsData(loggedInInfo, providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, scannedDocStatus);
        return labs;
    }

    /**
     * Acknowledges one lab report and files every OLDER version of the same lab.
     *
     * <p>Labs arrive as a chain of versions that share an accession number (preliminary, final,
     * corrected). The inbox collapses that chain to a single row for the newest version, so
     * acknowledging only the version the clinician opened leaves the older rows at status
     * {@code N}: the collapsed row simply re-appears pointing at the previous version and the
     * lab looks like it was never acknowledged. Filing the older versions is what actually
     * clears the item from the inbox, and BOTH acknowledge paths (the Acknowledge button and a
     * lab macro) must do it, or they disagree about what an acknowledgement means.
     *
     * <p>Newer versions are deliberately left alone. A corrected result that arrived after this
     * one is a NEW clinical fact and has to stay in the inbox until somebody reads it.
     *
     * @param labNo the version the clinician reviewed; acknowledged as {@code A}
     * @param providerNo acknowledging provider (session-derived, never client-supplied)
     * @param comment acknowledgement comment, may be null or empty
     * @param labType routing lab type, e.g. {@code HL7} or {@code DOC}
     * @param skipCommentOnUpdate true to leave an existing comment untouched
     * @param multiId the client's comma-separated version chain, oldest first; may be null
     */
    public static int acknowledgeReport(int labNo, String providerNo, String comment, String labType,
                                        boolean skipCommentOnUpdate, String multiId) {
        return updateReportStatusWithOlderVersions(labNo, providerNo, 'A', comment, labType,
                skipCommentOnUpdate, multiId);
    }

    /**
     * Applies {@code status} to one lab report and files every OLDER version of the same lab.
     *
     * <p>Splitting this out from {@link #acknowledgeReport} keeps the status-update endpoint's
     * long-standing behaviour intact: it filed the preceding versions for whatever status it
     * was given, not only for an acknowledgement, and a filing that dropped that step would
     * leave the older versions NEW and put the collapsed row straight back in the inbox — the
     * same defect this routine exists to prevent.
     *
     * @param labNo the version the clinician acted on
     * @param providerNo acting provider (session-derived, never client-supplied)
     * @param status status to apply to {@code labNo}; older versions are filed as {@code F}
     *               unless this provider has already acknowledged them
     * @param comment comment for {@code labNo}, may be null or empty
     * @param labType routing lab type, e.g. {@code HL7} or {@code DOC}
     * @param skipCommentOnUpdate true to leave an existing comment untouched
     * @param multiId the client's version chain, retained for caller compatibility but not trusted
     * @return how many of this provider's routing rows this call took OUT of the NEW state.
     *         The inbox counters count NEW routing rows, not the collapsed list rows, so a
     *         caller adjusting them live has to know this number rather than assume one per
     *         acknowledged item. Rows that were already filed, rows this call creates, and —
     *         when {@code status} is itself {@code N} — the reviewed row are all excluded,
     *         because none of them leaves a total the badge was counting.
     */
    public static int updateReportStatusWithOlderVersions(int labNo, String providerNo, char status,
                                                          String comment, String labType,
                                                          boolean skipCommentOnUpdate, String multiId) {
        return updateReportStatusWithOlderVersionsDetailed(labNo, providerNo, status, comment,
                labType, skipCommentOnUpdate, multiId).clearedCount();
    }

    /**
     * What one acknowledgement did, as the transaction saw it: the routing rows it cleared from
     * NEW and the ids of the versions it touched, so the inbox can update exactly those rows.
     * Every older version is filed with the acknowledged one.
     *
     * @param patient the patient whose chart had the reviewed report, or {@code null} for a report without one. A caller
     *                that logs the review takes it from here: as soon as the transaction has ended, somebody else can
     *                move the report to another chart.
     */
    public record ReportChainUpdate(int clearedCount, List<Integer> affectedVersionIds, String patient) {
        public ReportChainUpdate {
            affectedVersionIds = List.copyOf(affectedVersionIds);
        }
    }

    /** Both interactive acknowledgement paths must carry the authenticated actor into the transaction. */
    public static ReportChainUpdate updateReviewedReportStatus(int labNo, LoggedInInfo actor, char status,
            String comment, String labType, boolean skipCommentOnUpdate, String multiId) {
        if (actor == null || StringUtils.isBlank(actor.getLoggedInProviderNo())) {
            throw new SecurityException("Missing authenticated provider");
        }
        return updateReportChain(labNo, actor.getLoggedInProviderNo(), status, comment,
                labType, skipCommentOnUpdate, multiId, actor);
    }

    public static ReportChainUpdate updateReportStatusWithOlderVersionsDetailed(int labNo, String providerNo,
            char status, String comment, String labType, boolean skipCommentOnUpdate, String multiId) {
        return updateReportChain(labNo, providerNo, status, comment, labType, skipCommentOnUpdate, multiId, null);
    }

    private static ReportChainUpdate updateReportChain(int labNo, String providerNo, char status, String comment,
            String labType, boolean skipCommentOnUpdate, String multiId, LoggedInInfo actor) {
        // Static legacy callers cannot receive a Spring @Transactional proxy. Start an outer
        // REQUIRED transaction explicitly so all routing/archive DAO calls join one unit.
        TransactionTemplate transaction =
                new TransactionTemplate(
                        SpringUtils.getBean(PlatformTransactionManager.class));
        // MariaDB 11.8 enables snapshot isolation: a REPEATABLE_READ snapshot taken
        // while resolving versions can reject rows committed before our lock is acquired.
        // Report locks serialize writers; each subsequent read must see their committed rows.
        transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        return transaction.execute(transactionStatus -> updateReportChainInTransaction(
                labNo, providerNo, status, comment, labType, skipCommentOnUpdate, multiId, actor));
    }

    private static ReportChainUpdate updateReportChainInTransaction(int labNo, String providerNo, char status,
                                                       String comment, String labType,
                                                       boolean skipCommentOnUpdate, String multiId, LoggedInInfo actor) {
        // Resolve the chain BEFORE the first write. Resolving it queries the database, and if
        // that fails after the reviewed row is already stamped, the caller reports a failure
        // while the acknowledgement is half-applied: the lab is acknowledged, its older
        // versions are still NEW, and the collapsed inbox row comes back. Failing here leaves
        // nothing written. The outer transaction also rolls back every routing/archive write
        // if any subsequent version fails, rather than leaving a partly filed chain.
        // Membership is fixed at this lookup: a report imported afterward is newly available
        // clinical information, even if its result date sorts before the reviewed report.
        // Do not silently expand the filing set while waiting for routing locks. Such a new
        // arrival stays NEW for review; report locks serialize writes to the selected members,
        // not accession-wide ingestion or future chain membership.
        List<Integer> olderLabNos = olderVersionsOf(labNo, labType, multiId);

        // Count the conditional UPDATE, never a preceding snapshot SELECT: two concurrent
        // acknowledgements must not both report clearing the same NEW routing row. Acquire
        // chain write locks in numeric order, including when callers reviewed different versions.
        java.util.SortedSet<Integer> versions = new java.util.TreeSet<>(olderLabNos);
        versions.add(labNo);
        if (LabResultData.DOCUMENT.equals(labType)) {
            versions.forEach(CommonLabResultData::lockStoredDocument);
        }
        for (Integer version : versions) {
            providerLabRoutingDao.lockRoutingReport(version);
        }
        if (LabResultData.HL7TEXT.equals(labType)) {
            var patients = Hl7textResultsData.retainReviewedPatient(labNo, versions,
                    SpringUtils.getBean(PatientLabRoutingDao.class));
            if (actor != null) LabFilingService.requirePatientAccess(securityInfoManager, actor, patients);
        }
        if (actor != null) {
            for (Integer version : versions) {
                requireReportWrite(actor, version, labType, null);
            }
        }
        int clearedFromNew = 0;
        for (Integer version : versions) {
            char destination = version == labNo ? status : 'F';
            if (destination != 'N') {
                clearedFromNew += providerLabRoutingDao.transitionNewRoutingRows(
                        version, labType, providerNo, destination);
            }
        }
        for (Integer version : versions) {
            if (version == labNo) {
                updateReportStatus(labNo, providerNo, status, comment, labType, skipCommentOnUpdate);
            } else {
                // The chain locks are held by this transaction. Preserve each acknowledged
                // routing row's audit data, including when duplicate routes have mixed states.
                updateReportStatusInTransaction(version, providerNo, 'F', "", labType, false, true);
            }
        }
        return new ReportChainUpdate(clearedFromNew, new java.util.ArrayList<>(versions), patientOf(labNo, labType));
    }

    /** The patient whose chart has the report. It stays the right one only while the caller holds the lock of the report. */
    private static String patientOf(int reportNo, String type) {
        if (!LabResultData.DOCUMENT.equals(type)) {
            return LabPatientAccess.auditPatient(patientLabRoutingDao, reportNo, type);
        }
        CtlDocument link = SpringUtils.getBean(CtlDocumentDao.class).getCtrlDocument(reportNo);
        return link != null && link.isDemographicDocument() && link.getId().getModuleId() > 0
                ? link.getId().getModuleId().toString() : null;
    }

    /**
     * Resolves the versions of {@code labNo} that are OLDER than it, oldest first.
     *
     * <p>For labs the chain is ALWAYS derived server side from the accession number and the
     * posted {@code multiID} is ignored. The display can sort generic HL7 reports by final
     * result count, whereas review requires the source's clinical ordering. A chain is not a hint here;
     * every id in it becomes a write to another lab's routing row.
     *
     * <p>The shared lookup also supports MDS, CML and BC PathNet. Documents and HRM reports
     * have no version chain; unknown types have no trusted lookup. None may fall back to a
     * posted chain: a forged chain containing the reviewed id could otherwise file unrelated
     * clinical records. A missing or unusable server chain files no additional versions.
     *
     * <p>Exact type match, not a case-insensitive one: the routing rows are looked up by this
     * same lab_type string, so accepting a spelling the lookup would miss buys nothing.
     */
    static List<Integer> olderVersionsOf(int labNo, String labType, String multiId) {
        if (LabResultData.HL7TEXT.equals(labType)) {
            return LabVersionChain.olderThan(labNo, Hl7textResultsData.getMatchingLabsForReview(String.valueOf(labNo)));
        }
        String chain = labType == null ? null
                : new CommonLabResultData().getMatchingLabsForWrite(String.valueOf(labNo), labType);
        return LabVersionChain.olderThan(labNo, chain);
    }

    public static boolean updateReportStatus(int labNo, String providerNo, char status, String comment, String labType) {
        return updateReportStatus(labNo, providerNo, status, comment, labType, false);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static boolean updateReportStatus(int labNo, String providerNo, char status, String comment, String labType, boolean skipCommentOnUpdate) {
        TransactionTemplate transaction =
                new TransactionTemplate(
                        SpringUtils.getBean(PlatformTransactionManager.class));
        transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        return Boolean.TRUE.equals(transaction.execute(transactionStatus -> {
            providerLabRoutingDao.lockRoutingReport(labNo);
            return updateReportStatusInTransaction(labNo, providerNo, status, comment, labType, skipCommentOnUpdate);
        }));
    }

    private static boolean updateReportStatusInTransaction(int labNo, String providerNo, char status,
                                                            String comment, String labType, boolean skipCommentOnUpdate) {
        return updateReportStatusInTransaction(labNo, providerNo, status, comment, labType,
                skipCommentOnUpdate, false);
    }

    private static boolean updateReportStatusInTransaction(int labNo, String providerNo, char status,
                                                            String comment, String labType, boolean skipCommentOnUpdate,
                                                            boolean preserveAcknowledged) {
        if (comment == null) {
            comment = "";
        }

        /*
         * Update an existing entry
         */
        List<ProviderLabRoutingModel> providerLabRoutingModelList = providerLabRoutingDao.findRoutingForUpdate(labNo, labType, providerNo);
        if (providerLabRoutingModelList != null && !providerLabRoutingModelList.isEmpty()) {
            for (ProviderLabRoutingModel providerLabRoutingModel : providerLabRoutingModelList) {
                // Automatic filing of an older version must not erase a prior acknowledgement.
                // Explicit status changes to the selected report keep their existing semantics.
                if (preserveAcknowledged && "A".equals(providerLabRoutingModel.getStatus())) {
                    continue;
                }
                providerLabRoutingModel.setStatus("" + status);

                //we don't want to clobber existing comments when filing labs
                String currentComment = providerLabRoutingModel.getComment();
                if (currentComment == null) {
                    currentComment = "";
                }

                // use the new incoming comment on these conditions.
                if (!skipCommentOnUpdate && !comment.isBlank()
                        && !comment.equals(currentComment)) {
                    // Clinical text is not a regular expression or replacement template.
                    providerLabRoutingModel.setComment(comment);
                }
                providerLabRoutingModel.setTimestamp(new Date());
                providerLabRoutingDao.merge(providerLabRoutingModel);
            }
        }

        /*
         * Add a new entry if it does not exist.
         * This could be an entry with a "0" providers number which indicates that it is unassigned.
         */
        else {
            ProviderLabRoutingModel providerLabRouting = new ProviderLabRoutingModel();
            providerLabRouting.setProviderNo(providerNo);
            providerLabRouting.setLabNo(labNo);
            providerLabRouting.setStatus(String.valueOf(status));
            providerLabRouting.setComment(comment);
            providerLabRouting.setLabType(labType);
            providerLabRouting.setTimestamp(new Date());
            providerLabRoutingDao.persist(providerLabRouting);
        }

        if (!"0".equals(providerNo)) {
            // The unassigned ("0") placeholder rows are now obsolete because the lab has been assigned
            // to a real provider, so they are deleted. Archive the EXACT rows being deleted (not the
            // provider-specific rows, which are kept) and fail closed if the archive fails: never
            // destroy a routing row without a successful audit copy. recordRowsToBeDeleted returns -1
            // on failure, >= 0 on success.
            List<ProviderLabRoutingModel> rowsToDelete =
                    providerLabRoutingDao.findRoutingForUpdate(labNo, labType, "0");
            if (rowsToDelete != null && !rowsToDelete.isEmpty()) {
                ArchiveDeletedRecords adr = new ArchiveDeletedRecords();
                int archived = adr.recordRowsToBeDeleted(rowsToDelete, "0", "providerLabRouting");
                if (archived < 0) {
                    // Fail closed on the CLEANUP only: leave the obsolete unassigned ("0") rows in
                    // place rather than delete them without an audit copy. The acknowledgement/status
                    // write above already persisted, so this is NOT an acknowledgement failure — the
                    // stale placeholder lingering is an operational residue, logged here for an
                    // operator, and must not be surfaced to the clinician as a failed filing (a real
                    // acknowledgement failure throws and is handled by the caller's catch).
                    logger.error("Provider-lab routing cleanup incomplete for lab {}: archival of the "
                            + "unassigned (provider-0) rows failed, so they are left in place to "
                            + "preserve the audit trail; the acknowledgement itself succeeded", labNo);
                    return Boolean.TRUE;
                }
                for (ProviderLabRoutingModel plr : rowsToDelete) {
                    providerLabRoutingDao.remove(plr.getId());
                }
            }
        }
        return Boolean.TRUE;
    }

    public ArrayList<ReportStatus> getStatusArray(String labId, String labType) {
        ArrayList<ReportStatus> statusArray = new ArrayList<ReportStatus>();
        ProviderLabRoutingDao dao = SpringUtils.getBean(ProviderLabRoutingDao.class);
        for (Object[] i : dao.getProviderLabRoutings(ConversionUtils.fromIntString(labId), labType)) {
            Provider p = (Provider) i[0];
            ProviderLabRoutingModel m = (ProviderLabRoutingModel) i[1];
            statusArray.add(new ReportStatus(p.getFullName(),
                    p.getProviderNo(),
                    descriptiveStatus(m.getStatus()),
                    m.getComment(),
                    ConversionUtils.toTimestampString(m.getTimestamp()),
                    labId));
        }
        return statusArray;
    }

    public String descriptiveStatus(String status) {
        switch (status.charAt(0)) {
            case 'A':
                return "Acknowledged";
            case 'F':
                return "Filed but not acknowledged";
            case 'U':
                return "N/A";
            default:
                return "Not Acknowledged";
        }
    }

    public static String searchPatient(String labNo, String labType) {
        PatientLabRoutingDao dao = SpringUtils.getBean(PatientLabRoutingDao.class);
        List<PatientLabRouting> routings = dao.findByLabNoAndLabType(ConversionUtils.fromIntString(labNo), labType);
        if (routings == null || routings.isEmpty()) {
            return "0";
        }

        return routings.get(0).getDemographicNo().toString();
    }

    public static boolean updatePatientLabRouting(String labNo, String demographicNo, String labType) {
        try {
            String chain = LabResultData.HL7TEXT.equals(labType) ? Hl7textResultsData.getMatchingLabsForPatientMatch(labNo)
                    : new CommonLabResultData().getMatchingLabsForWrite(labNo, labType);
            List<Integer> versions = java.util.Arrays.stream(chain.split(","))
                    .map(String::trim).map(Integer::valueOf).distinct().toList();
            return updatePatientLabRouting(versions, demographicNo, labType);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Could not resolve lab versions for patient matching", e);
            return false;
        }
    }

    /**
     * Saves the already resolved version chain without querying a different chain halfway through.
     * @param versions source-validated versions in clinical order, locked by the caller
     * @param demographicNo target patient identifier
     * @param labType source type
     * @return false on failure; the caller must roll back its surrounding transaction
     */
    public static boolean updatePatientLabRouting(List<Integer> versions, String demographicNo, String labType) {
        return updatePatientLabRouting(versions, demographicNo, labType, true);
    }

    /** Dynacare chart moves rebuild both charts after updating the selected report routes. */
    public static boolean updatePatientLabRouting(List<Integer> versions, String demographicNo, String labType,
                                                  boolean reconcileMeasurements) {
        try {
            if (versions == null || versions.isEmpty() || versions.stream().anyMatch(id -> id == null || id <= 0)) {
                return false;
            }
            String[] labArray = versions.stream().map(String::valueOf).toArray(String[]::new);
            for (int i = 0; i < labArray.length; i++) {

                // delete old entries
                for (PatientLabRouting p : patientLabRoutingDao.findByLabNoAndLabType(Integer.parseInt(labArray[i]), labType)) {
                    patientLabRoutingDao.remove(p.getId());
                }


                // add new entries
                PatientLabRouting plr = new PatientLabRouting();
                plr.setLabNo(Integer.parseInt(labArray[i]));
                plr.setDemographicNo(Integer.parseInt(demographicNo));
                plr.setLabType(labType);
                patientLabRoutingDao.persist(plr);

                if ("BCP".equals(labType)) {
                    var pidDao = SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao.class);
                    var linkDao = SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao.class);
                    for (var pid : pidDao.findByMessageId(Integer.parseInt(labArray[i]))) {
                        var link = linkDao.find(pid.getId());
                        if (link == null) {
                            link = new io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link();
                            link.setId(pid.getId());
                            link.setDemographicNo(Integer.parseInt(demographicNo));
                            link.setStatus("N");
                            linkDao.persist(link);
                        } else {
                            link.setDemographicNo(Integer.parseInt(demographicNo));
                            // Patient matching must not clear an existing clinical acknowledgement.
                            if (link.getStatus() == null || "P".equals(link.getStatus())) link.setStatus("N");
                            linkDao.merge(link);
                        }
                    }
                }

                if (CarlosProperties.getInstance().isPropertyActive("queens_resident_tagging")) {
                    DemographicCustDao demographicCustDao = SpringUtils.getBean(DemographicCustDao.class);
                    List<DemographicCust> demographicCust = demographicCustDao.findAllByDemographicNumber(Integer.parseInt(demographicNo));
                    if (demographicCust.size() > 0) {
                        ArrayList<String> residentIds = new ArrayList<String>();
                        residentIds.add(demographicCust.get(0).getMidwife());
                        residentIds.add(demographicCust.get(0).getNurse());
                        residentIds.add(demographicCust.get(0).getResident());

                        for (String residentId : residentIds) {
                            if (residentId != null && !residentId.equals("")) {
                                ProviderLabRouting p = new ProviderLabRouting();
                                p.routeMagic(Integer.parseInt(labArray[i]), residentId, labType);
                            }
                        }

                    }
                }


            }

            if (reconcileMeasurements) reconcileMatchedLabMeasurements(labArray, demographicNo, labType);

            // Every version is now routed to the patient; callers act on the match only on true.
            return true;

        } catch (Exception e) {
            Logger l = MiscUtils.getLogger();
            l.error("exception in CommonLabResultData.updatePatientLabRouting()", e);
            return false;
        }
    }

    /**
     * Moves imported measurements with their source result on a corrected patient match.
     * Re-importing every version duplicated current measurements and left the old patient's
     * values visible. Existing values and annotations are retained until a pending current version
     * is filed. Older measurements alone do not establish that a correction was filed.
     * Must join the patient-match transaction.
     */
    private static void reconcileMatchedLabMeasurements(String[] labIds, String demographicNo, String labType) {
        if (!LabResultData.HL7TEXT.equals(labType) || labIds.length == 0) return;
        var measurements = SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class);
        int patient = Integer.parseInt(demographicNo);
        String current = Hl7textResultsData.currentMeasurementVersion(labIds);
        boolean currentFiled = false;
        for (String id : labIds) {
            for (var measurement : measurements.findByValue("lab_no", id)) {
                if (current.equals(id)) currentFiled = true;
                if (!Integer.valueOf(patient).equals(measurement.getDemographicId())) {
                    measurements.reassignLabPatient(measurement, id, patient);
                }
            }
        }
        if (!currentFiled) {
            Hl7textResultsData.populateMeasurementsTable(current, demographicNo);
        }
    }

    /**
     * Forwards the selection to the providers named in one comma-separated value.
     *
     * @param flaggedLabs ArrayList&lt;String[]&gt; the selection, as [id, type] pairs
     * @param selectedProviders String the recipients' provider numbers, separated by commas
     * @param actor LoggedInInfo the signed-in user making the change, as for
     *        {@link #updateLabRouting(ArrayList, String[], LoggedInInfo)}
     * @return boolean true when the selection was routed; false when it was not and nothing was
     *         written
     * @throws SecurityException when the actor may not change a hospital report in the selection
     *         by the time its row is held; nothing was written
     * @throws RoutingNotConfirmedException when the commit failed after every write was made
     * @see #updateLabRouting(ArrayList, String[], LoggedInInfo)
     */
    public static boolean updateLabRouting(ArrayList<String[]> flaggedLabs, String selectedProviders,
                                           LoggedInInfo actor) {
        String[] providersArray;
        if (selectedProviders != null && selectedProviders.contains(",")) {
            providersArray = selectedProviders.split(",");
        } else {
            providersArray = new String[]{selectedProviders};
        }
        return updateLabRouting(flaggedLabs, providersArray, actor);
    }

    /**
     * Forwards every lab, document and hospital report of the selection to the providers, in
     * one transaction: all of it is routed or none of it is.
     *
     * @param flaggedLabs ArrayList&lt;String[]&gt; the selection, as [id, type] pairs
     * @param providersArray String[] the recipients' provider numbers
     * @param actor LoggedInInfo the signed-in user making the change. A hospital report is
     *        forwarded only for a user the HRM viewer would let assign it, and that is decided
     *        again once the report row is held; {@code null} forwards no hospital report
     * @return boolean true when the selection was routed; false when it was not and nothing was
     *         written
     * @throws SecurityException when the actor may not change a hospital report in the selection
     *         by the time its row is held; nothing was written
     * @throws RoutingNotConfirmedException when every write was made but the commit failed, so the
     *         selection may or may not have been routed
     */
    public static boolean updateLabRouting(ArrayList<String[]> flaggedLabs, String[] providersArray,
                                           LoggedInInfo actor) {
        return routeSelection(flaggedLabs, providersArray, actor, null);
    }

    /**
     * Sends the selection to a patient's most responsible provider: the inbox's Send to MRP.
     *
     * <p>Routes as {@link #updateLabRouting(ArrayList, String[], LoggedInInfo)} does, with one more
     * condition for a hospital report: once its row is held it must still be filed to the patient
     * whose MRP the caller looked up. A report unlinked from that patient and linked to another
     * while the request waited for the lock would otherwise go to the first patient's provider.
     * A lab must still be filed to that patient under its routing lock. A document can name the
     * patient selected on its metadata page.</p>
     *
     * @param flaggedLabs ArrayList&lt;String[]&gt; the selection, as [id, type] pairs
     * @param mrp String the provider number of the patient's most responsible provider
     * @param patient int the demographic number of the patient the request names, whose MRP
     *        {@code mrp} is
     * @param actor LoggedInInfo the signed-in user making the change
     * @return boolean true when the selection was routed; false when it was not and nothing was
     *         written
     * @throws SecurityException as for {@link #updateLabRouting(ArrayList, String[], LoggedInInfo)}
     * @throws HRMReportAccess.NotFiledToPatientException when a hospital report in the selection
     *         is not filed to {@code patient} by the time its row is held; nothing was written
     * @throws RoutingNotConfirmedException as for {@link #updateLabRouting(ArrayList, String[], LoggedInInfo)}
     */
    public static boolean sendToPatientMrp(ArrayList<String[]> flaggedLabs, String mrp, int patient,
                                           LoggedInInfo actor) {
        return routeSelection(flaggedLabs, new String[]{mrp}, actor, patient);
    }

    /**
     * The routing transaction behind {@link #updateLabRouting(ArrayList, String[], LoggedInInfo)}
     * and {@link #sendToPatientMrp}.
     *
     * @param expectedPatient the patient every lab or hospital report must be filed to once its
     *        row is held; {@code null} for a forward, which names no patient
     */
    private static boolean routeSelection(ArrayList<String[]> flaggedLabs, String[] providersArray,
                                          LoggedInInfo actor, Integer expectedPatient) {
        try {
            CommonLabResultData data = new CommonLabResultData();
            record ForwardVersion(int id, String type) { }
            List<ForwardVersion> versions = new ArrayList<>();
            List<List<Integer>> hl7Chains = new ArrayList<>();
            // Resolve the complete selection before any write. An uncertain CML chain cannot
            // forward only some versions, or leave earlier selections committed on refusal.
            for (String[] flaggedLab : flaggedLabs) {
                String chain = expectedPatient != null && LabResultData.HL7TEXT.equals(flaggedLab[1])
                        ? data.getMatchingLabsForMutation(flaggedLab[0], flaggedLab[1])
                        : data.getMatchingLabsForWrite(flaggedLab[0], flaggedLab[1]);
                var ids = java.util.Arrays.stream(chain.split(",")).map(Integer::valueOf).toList();
                if (LabResultData.HL7TEXT.equals(flaggedLab[1]) && ids.size() > 1) hl7Chains.add(ids);
                for (int id : ids) versions.add(new ForwardVersion(id, flaggedLab[1]));
            }
            var transaction = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
            transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
            boolean[] routed = {false};
            try {
                transaction.executeWithoutResult(status -> {
                    // Filing and acknowledgement lock the stored document before its routing row.
                    // Lock every selected document first, even for mixed document and lab forwards.
                    versions.stream().filter(version -> LabResultData.DOCUMENT.equals(version.type()))
                            .map(ForwardVersion::id).distinct().sorted().forEach(CommonLabResultData::lockStoredDocument);
                    // Hospital reports have their own numbers and their own routing table, so they
                    // take the report lock of that table and never the lab routing lock.
                    versions.stream().filter(version -> !LabResultData.HRM.equals(version.type()))
                            .map(ForwardVersion::id).distinct().sorted().forEach(providerLabRoutingDao::lockRoutingReport);
                    hl7Chains.forEach(CommonLabResultData::requireSingleHl7Chart);
                    List<Integer> hospitalReports = versions.stream()
                            .filter(version -> LabResultData.HRM.equals(version.type()))
                            .map(ForwardVersion::id).distinct().sorted().toList();
                    for (Integer report : hospitalReports) {
                        forwardHrmReport(report, providersArray, actor, expectedPatient);
                    }
                    ProviderLabRouting routing = new ProviderLabRouting();
                    for (ForwardVersion version : versions) {
                        if (LabResultData.HRM.equals(version.type())) continue;
                        requireReportWrite(actor, version.id(), version.type(), expectedPatient);
                        for (String provider : providersArray) routing.routeMagic(version.id(), provider, version.type());
                        for (ProviderLabRoutingModel unassigned : providerLabRoutingDao.findByLabNoAndLabTypeAndProviderNo(
                                version.id(), version.type(), "0")) {
                            providerLabRoutingDao.remove(unassigned.getId());
                        }
                    }
                    routed[0] = true;
                });
            } catch (RuntimeException commitFailure) {
                // Every write was made and the commit then failed. Unless the transaction was
                // marked rollback-only (then it certainly rolled back), the database may have
                // committed before its answer was lost: the outcome is not known.
                if (routed[0] && !(commitFailure instanceof UnexpectedRollbackException)) {
                    throw new RoutingNotConfirmedException(commitFailure);
                }
                throw commitFailure;
            }
            return true;
        } catch (RoutingNotConfirmedException unconfirmed) {
            throw unconfirmed;
        } catch (SecurityException | HRMReportAccess.NotFiledToPatientException | LabAssignmentReviewService.Changed refused) {
            // Refused under the report lock; the transaction is rolled back. This is the caller's
            // refusal or conflict to answer, not a routing failure.
            throw refused;
        } catch (Exception e) {
            Logger l = MiscUtils.getLogger();
            l.error("exception in CommonLabResultData.updateLabRouting()", e);
            return false;
        }
    }

    /**
     * A forward whose writes were all made but whose commit failed. The database may have committed
     * before its answer was lost, so the caller must not report the selection as not routed; a
     * repeat is safe, because routing a report to a provider who already has it changes nothing.
     */
    public static final class RoutingNotConfirmedException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        /** Wraps the commit failure; the message names no report and no provider. */
        public RoutingNotConfirmedException(Throwable commitFailure) {
            super("routing outcome is unconfirmed: the commit failed", commitFailure);
        }
    }

    /**
     * Forwards one hospital report, the way the HRM viewer's "assign provider" does (issue #6990).
     *
     * <p>The HRM inbox is read from {@code HRMDocumentToProvider} alone. A {@code providerLabRouting}
     * row for a hospital report is read by nothing, so writing one, as this path did for every
     * type, reported a forward that reached nobody. The recipient's own HRM forwarding rules apply
     * and the report's unclaimed rows are dropped, as for any assignment.</p>
     *
     * <p>Joins the caller's transaction and holds the report row until it ends. The caller has
     * authorized the selection ({@code HRMReportAccess.requireWrite}); access is decided again
     * under that lock, as for filing, because the report can be matched to another patient
     * between the caller's check and this write. So is the patient a Send to MRP named.</p>
     *
     * @param filedTo the patient the report must be filed to, or {@code null} when the caller
     *        names none
     * @throws IllegalArgumentException when the report does not exist: a routing row for no
     *         report breaks every later inbox load for its provider
     * @throws SecurityException when the actor may not change the report as it is now
     * @throws HRMReportAccess.NotFiledToPatientException when the report is not filed to
     *         {@code filedTo} as it is now
     */
    private static void forwardHrmReport(int report, String[] providers, LoggedInInfo actor, Integer filedTo) {
        if (SpringUtils.getBean(HRMDocumentDao.class).findForUpdate(report) == null) {
            throw new IllegalArgumentException("HRM report does not exist");
        }
        requireHrmWriteAccess(actor, report);
        if (filedTo != null) {
            HRMReportAccess.requireFiledTo(SpringUtils.getBean(HRMDocumentToDemographicDao.class), report, filedTo);
        }
        HrmProviderRoutingService routing = SpringUtils.getBean(HrmProviderRoutingService.class);
        HrmReportAudit audit = hrmReportAudit();
        String assignedBy = actor == null ? null : actor.getLoggedInProviderNo();
        for (String provider : providers) {
            audit.recordRouting(actor, LogConst.UPDATE, report, "provider " + provider + " assigned",
                    () -> routing.assignProvider(report, provider, assignedBy));
        }
    }

    private static HrmReportAudit hrmReportAudit() {
        return new HrmReportAudit(SpringUtils.getBean(HRMDocumentToDemographicDao.class),
                SpringUtils.getBean(HRMDocumentToProviderDao.class), SpringUtils.getBean(HRMDocumentDao.class));
    }

    public static boolean fileLabs(ArrayList<String[]> flaggedLabs, LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }
        return fileLabsChecked(flaggedLabs, loggedInInfo.getLoggedInProviderNo(), loggedInInfo);
    }

    /** Legacy non-document callers cannot supply the authenticated document-access context. */
    public static boolean fileLabs(ArrayList<String[]> flaggedLabs, String provider) {
        return fileLabsChecked(flaggedLabs, provider, null);
    }

    private static boolean fileLabsChecked(ArrayList<String[]> flaggedLabs, String provider, LoggedInInfo info) {
        if (flaggedLabs == null || flaggedLabs.isEmpty() || provider == null || provider.isBlank()) {
            throw new IllegalArgumentException("Missing filing selection");
        }
        // Validate and authorize the complete selection before any per-item commit.
        for (String[] selection : flaggedLabs) {
            if (selection == null || selection.length != 2
                    || !io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.positiveId(selection[0])
                    || !LabResultData.isReportType(selection[1])) {
                throw new IllegalArgumentException("Invalid filing selection");
            }
            if ("DOC".equals(selection[1])) requireDocumentFilingAccess(info, Integer.parseInt(selection[0]));
            if (LabResultData.HRM.equals(selection[1])) requireHrmWriteAccess(info, Integer.parseInt(selection[0]));
        }
        CommonLabResultData data = new CommonLabResultData();
        java.util.Map<String, String> cmlChains = new java.util.HashMap<>();
        for (String[] selection : flaggedLabs) {
            if ("CML".equals(selection[1])) {
                cmlChains.put(selection[0], data.getMatchingLabsForMutation(selection[0], "CML"));
            }
        }
        java.util.Map<String, List<Integer>> labVersions = new java.util.HashMap<>();
        for (String[] selection : flaggedLabs) {
            String type = selection[1];
            if ("DOC".equals(type) || LabResultData.HRM.equals(type)) continue;
            String matching = "CML".equals(type) ? cmlChains.get(selection[0])
                    : data.getMatchingLabsForWrite(selection[0], type);
            List<Integer> ids = java.util.stream.Stream.concat(java.util.stream.Stream.of(selection[0]),
                    matching == null || matching.isEmpty() ? java.util.stream.Stream.empty()
                            : java.util.Arrays.stream(matching.split(",")))
                    .map(Integer::valueOf).distinct().sorted().toList();
            labVersions.put(type + ":" + selection[0], ids);
            if (info != null) {
                var preflight = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
                preflight.executeWithoutResult(tx -> ids.forEach(id -> requireReportWrite(info, id, type, null)));
            }
        }
        boolean committed = false;
        for (String[] selection : flaggedLabs) {
            try {
                if ("DOC".equals(selection[1])) {
                    fileDocument(Integer.parseInt(selection[0]), provider, info);
                    committed = true;
                    continue;
                }
                if (LabResultData.HRM.equals(selection[1])) {
                    fileHrmReport(Integer.parseInt(selection[0]), provider, info);
                    committed = true;
                    continue;
                }
                fileLabChain(labVersions.get(selection[1] + ":" + selection[0]), provider, selection[1], info);
                committed = true;
            } catch (RuntimeException failure) {
                boolean accepted = committed || failure instanceof FilingFailure filing && filing.accepted();
                throw new FilingFailure(failure, accepted);
            }
        }
        return true;
    }

    /** All versions file together, including rollback when a later version fails. */
    private static void fileLabChain(List<Integer> versions, String provider, String type, LoggedInInfo actor) {
        var transaction = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        int[] completion = {-1};
        try {
            transaction.executeWithoutResult(status -> {
                completion[0] = org.springframework.transaction.support.TransactionSynchronization.STATUS_UNKNOWN;
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override public void afterCompletion(int result) { completion[0] = result; }
                        });
                versions.forEach(providerLabRoutingDao::lockRoutingReport);
                if (LabResultData.HL7TEXT.equals(type) && versions.size() > 1) requireSingleHl7Chart(versions);
                if (actor != null) versions.forEach(id -> requireReportWrite(actor, id, type, null));
                for (Integer version : versions) {
                    if (!updateReportStatus(version, provider, 'F', "", type)) {
                        throw new IllegalStateException("Lab filing was not confirmed");
                    }
                }
            });
        } catch (RuntimeException failure) {
            // A failed commit may have an unknown outcome. The caller must not silently retry it.
            throw new FilingFailure(failure, completion[0] != -1
                    && completion[0] != org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);
        }
    }

    /**
     * A patient match can change while a forward or filing waits for the report locks.
     * Check each selected chain separately under those locks, before writing any route.
     * A zero route may be the unmatched copy of a correction with the same HIN.
     */
    private static void requireSingleHl7Chart(List<Integer> versions) {
        var owners = patientLabRoutingDao.findDemographicNosByLabTypeAndLabNos(PatientLabRoutingDao.HL7, versions);
        Integer chart = null;
        for (var assignments : owners.values()) {
            if (assignments.size() != 1) throw new LabAssignmentReviewService.Changed();
            Integer patient = assignments.iterator().next();
            if (PatientLabRoutingDao.UNMATCHED.equals(patient)) continue;
            if (patient == null || patient < 0 || (chart != null && !chart.equals(patient))) {
                throw new LabAssignmentReviewService.Changed();
            }
            chart = patient;
        }
    }

    private static void lockStoredDocument(int id) {
        if (SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class).findForPageMutation(id) == null) {
            throw new SecurityException("Document is not available");
        }
    }

    /**
     * Recheck all stored owners while the caller holds the routing lock.
     *
     * <p>A lab with no patient owner (no routing row, or only {@link PatientLabRoutingDao#UNMATCHED}
     * rows left by an unlink) is a provider work queue item, not chart data: the inbox lists it
     * under role-level {@code _lab} read ({@code InboxReportAccessService}). Reviewing it
     * (acknowledge, file, comment) and forwarding it change provider routing rows only, so
     * role-level {@code _lab} write decides, as it did before patient checks were added here.
     * Without it, labDisplay's "acknowledge unmatched" prompt and the inbox File button fail with
     * 403 on every unmatched lab. A caller that names an {@code expectedPatient} is moving the
     * report to or within a chart and never takes this path.
     */
    private static void requireReportWrite(LoggedInInfo actor, int id, String type, Integer expectedPatient) {
        if (actor == null) {
            throw new SecurityException("Authenticated report context required");
        }
        if (LabResultData.DOCUMENT.equals(type)) {
            requireDocumentFilingAccess(actor, id);
            if (expectedPatient != null && !io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse
                    .mayChangeFiledPatient(securityInfoManager, actor, String.valueOf(id), expectedPatient.toString())) {
                throw new LabAssignmentReviewService.Changed();
            }
            return;
        }
        if (LabResultData.HRM.equals(type)) {
            if (SpringUtils.getBean(HRMDocumentDao.class).findForUpdate(id) == null) {
                throw new SecurityException("Report is not available");
            }
            requireHrmWriteAccess(actor, id);
            return;
        }
        var owners = patientLabRoutingDao.findByLabNoAndLabTypeForUpdate(id, type);
        if (expectedPatient != null && (owners.isEmpty()
                || owners.stream().anyMatch(owner -> !expectedPatient.equals(owner.getDemographicNo())))) {
            throw new LabAssignmentReviewService.Changed();
        }
        if (expectedPatient == null
                && owners.stream().allMatch(owner -> PatientLabRoutingDao.UNMATCHED.equals(owner.getDemographicNo()))) {
            if (!securityInfoManager.hasPrivilege(actor, "_lab", SecurityInfoManager.WRITE, (String) null)) {
                throw new SecurityException("missing required sec object (_lab)");
            }
            return;
        }
        if (owners.isEmpty() || owners.stream().anyMatch(owner ->
                owner.getDemographicNo() == null || owner.getDemographicNo() <= 0)) {
            throw new SecurityException("A filed report is required");
        }
        for (PatientLabRouting owner : owners) {
            Integer chart = owner.getDemographicNo();
            if (!securityInfoManager.hasPrivilege(actor, "_lab", SecurityInfoManager.WRITE, chart.toString())) {
                throw new SecurityException("missing required sec object (_lab)");
            }
            LabPatientAccess.requirePatient(securityInfoManager, actor, chart);
        }
    }

    /** Store a comment only after rechecking the current report and its patient assignment. */
    /**
     * Writes a comment after rechecking stored ownership under the report lock.
     *
     * @param id report identifier
     * @param actor authenticated reviewer
     * @param status review status
     * @param comment review text
     * @param type report type
     * @return whether the status change was confirmed
     * @throws SecurityException if any stored patient is inaccessible
     */
    public static boolean commentOnReviewedReport(int id, LoggedInInfo actor, char status, String comment, String type) {
        var transaction = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        return Boolean.TRUE.equals(transaction.execute(tx -> {
            if (LabResultData.DOCUMENT.equals(type)) lockStoredDocument(id);
            if (!LabResultData.HRM.equals(type)) providerLabRoutingDao.lockRoutingReport(id);
            requireReportWrite(actor, id, type, null);
            return updateReportStatus(id, actor.getLoggedInProviderNo(), status, comment, type);
        }));
    }

    private static void requireDocumentFilingAccess(LoggedInInfo info, int document) {
        if (info == null) throw new SecurityException("Authenticated document filing context required");
        io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(
                securityInfoManager, info, String.valueOf(document));
        for (QueueDocumentLink queue : queueDocumentLinkDao.getQueueFromDocument(document)) {
            if (queue.getStatus() != null && !"I".equals(queue.getStatus())) {
                io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.requireQueueAccess(
                        securityInfoManager, info, String.valueOf(queue.getQueueId()));
            }
        }
    }

    /**
     * A hospital report is changed from the Inbox under the HRM viewer's rules: {@code _hrm} write
     * and read access to every patient it is filed to. A caller with no authenticated user cannot
     * be decided for and is refused.
     */
    private static void requireHrmWriteAccess(LoggedInInfo info, int report) {
        HRMReportAccess.requireWrite(securityInfoManager, SpringUtils.getBean(HRMDocumentToDemographicDao.class), info, report);
    }

    /**
     * Files one hospital report: the acting provider signs it off, as the HRM viewer's "Sign-Off"
     * does (issue #6990).
     *
     * <p>The HRM inbox lists the reports whose {@code HRMDocumentToProvider} row is unsigned. The
     * lab status this path used to write for every type lives in {@code providerLabRouting},
     * which the HRM inbox never reads, so the report came back on the next refresh.</p>
     *
     * <p>One transaction per report, holding the report row. Access is decided again under that
     * lock, because the report can be matched to another patient between the selection check and
     * this write.</p>
     */
    private static void fileHrmReport(int report, String provider, LoggedInInfo info) {
        var transaction = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        transaction.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        int[] completion = {-1};
        try {
            transaction.executeWithoutResult(status -> {
                completion[0] = org.springframework.transaction.support.TransactionSynchronization.STATUS_UNKNOWN;
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override public void afterCompletion(int result) { completion[0] = result; }
                        });
                if (SpringUtils.getBean(HRMDocumentDao.class).findForUpdate(report) == null) {
                    throw new IllegalArgumentException("HRM report does not exist");
                }
                requireHrmWriteAccess(info, report);
                hrmReportAudit().recordRouting(info, LogConst.REVIEWED, report, "signed off", () ->
                        SpringUtils.getBean(HrmProviderRoutingService.class).setSignedOff(report, provider, 1, new Date()));
            });
        } catch (RuntimeException failure) {
            // Refused or rolled back is safe to report as not filed; an unknown commit outcome is not.
            throw new FilingFailure(failure, completion[0] != -1
                    && completion[0] != org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);
        }
    }

    private static void fileDocument(int document, String provider, LoggedInInfo info) {
        var transaction = new org.springframework.transaction.support.TransactionTemplate(
                SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        transaction.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        int[] completion = {-1};
        try {
            transaction.executeWithoutResult(status -> {
                completion[0] = org.springframework.transaction.support.TransactionSynchronization.STATUS_UNKNOWN;
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override public void afterCompletion(int result) { completion[0] = result; }
                        });
                Document source = SpringUtils.getBean(DocumentDao.class).findForPageMutation(document);
                if (source == null) throw new SecurityException("Document is not available");
                requireDocumentFilingAccess(info, document);
                if (!updateReportStatus(document, provider, 'F', "", "DOC")) {
                    throw new IllegalStateException("Document provider filing was not confirmed");
                }
                removeFromQueue(document, info);
            });
        } catch (RuntimeException failure) {
            throw new FilingFailure(failure, completion[0] != -1
                    && completion[0] != org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);
        }
    }

    /** Called only for an authorized DOC while its document row and transaction are held. */
    private static void removeFromQueue(Integer document, LoggedInInfo info) {
        List<QueueDocumentLink> queues = queueDocumentLinkDao.getQueueFromDocument(document);
        // Authorize the exact rows about to be changed, including a queue linked
        // by a legacy writer after the earlier authorization snapshot.
        for (QueueDocumentLink queue : queues) {
            if (queue.getStatus() != null && !"I".equals(queue.getStatus())) {
                io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.requireQueueAccess(
                        securityInfoManager, info, String.valueOf(queue.getQueueId()));
            }
        }
        for (QueueDocumentLink queue : queues) {
            if (queue.getStatus() != null && !"I".equals(queue.getStatus())) {
                queue.setStatus("I");
                queueDocumentLinkDao.merge(queue);
            }
        }
    }

    /** A batch can contain earlier committed items even if the latest item rolled back. */
    public static final class FilingFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final boolean accepted;
        public FilingFailure(RuntimeException cause, boolean accepted) { super("Filing was not confirmed", cause); this.accepted = accepted; }
        public boolean accepted() { return accepted; }
    }

    // //

    /**
     * Collapses visible HL7/CML versions without mixing the source-specific numeric ID spaces.
     * If the newest version is not in this patient/visibility result set, retain the newest one
     * that is present; a lookup must never make the patient's only visible report disappear.
     * Other sources retain their individual rows and never enter the HL7 lookup.
     * @param labs the reports already selected for this view
     * @return one visible report per resolved chain, preserving the input groups' order
     */
    public static ArrayList<LabResultData> latestVisibleVersions(List<LabResultData> labs) {
        java.util.Map<String, LabResultData> visible = new java.util.LinkedHashMap<>();
        for (LabResultData lab : labs) visible.putIfAbsent(lab.labType + ":" + lab.getSegmentID(), lab);
        var hl7Ids = visible.values().stream().filter(lab -> LabResultData.HL7TEXT.equals(lab.labType))
                .map(lab -> Integer.valueOf(lab.getSegmentID())).collect(java.util.stream.Collectors.toSet());
        var histories = hl7Ids.size() < 2 ? Hl7textResultsData.ListingVersions.EMPTY
                : Hl7textResultsData.preloadListingVersions(hl7Ids);
        var chartHistory = histories.forChart(hl7Ids);
        java.util.Set<String> seen = new java.util.HashSet<>();
        ArrayList<LabResultData> latest = new ArrayList<>();
        for (LabResultData lab : labs) {
            String prefix = lab.labType + ":";
            if (seen.contains(prefix + lab.getSegmentID())) continue;
            String chain = lab.getSegmentID();
            if ("CML".equals(lab.labType)) chain = new MDSResultsData().getMatchingCMLLabs(lab.getSegmentID());
            else if ("HL7".equals(lab.labType)) {
                try {
                    chain = chartHistory.apply(lab.getSegmentID());
                } catch (Hl7textResultsData.IncompleteCmlVersionChainException unavailable) {
                    // Keep every visible report instead of losing the entire patient list.
                    // Opening a report explains the missing chain; writes still use the
                    // strict lookup and cannot acknowledge/file a guessed single version.
                    logger.warn("CML version evidence is incomplete; retaining individual visible reports");
                }
            }
            List<String> ids = chain == null ? List.of() : java.util.Arrays.asList(chain.split(","));
            if (!ids.contains(lab.getSegmentID())) ids = List.of(lab.getSegmentID());
            LabResultData newestVisible = lab;
            for (String id : ids) {
                seen.add(prefix + id);
                LabResultData candidate = visible.get(prefix + id);
                if (candidate != null) newestVisible = candidate;
            }
            latest.add(newestVisible);
        }
        return latest;
    }

    /**
     * Resolves all versions for a mutation without hiding a failed source query behind one report id.
     * @param labNo selected report identifier
     * @param labType source-qualified lab type
     * @return the source's clinically ordered version chain
     */
    public String getMatchingLabsForMutation(String labNo, String labType) {
        return switch (labType) {
            case "HL7" -> Hl7textResultsData.getMatchingLabsForPatientMatch(labNo);
            case "MDS" -> new MDSResultsData().getMatchingLabs(labNo, true);
            case "CML" -> new MDSResultsData().getMatchingCMLLabs(labNo, true);
            case "BCP" -> new PathnetResultsData().getMatchingLabs(labNo, true);
            default -> throw new IllegalArgumentException("Unsupported lab source");
        };
    }

    private String getMatchingLabsForWrite(String labNo, String labType) {
        return "CML".equals(labType) ? getMatchingLabsForMutation(labNo, labType) : getMatchingLabs(labNo, labType);
    }

    public String getMatchingLabs(String lab_no, String lab_type) {
        String labs = null;
        if (lab_type.equals(LabResultData.HL7TEXT)) {
            labs = Hl7textResultsData.getMatchingLabs(lab_no);
        } else if (lab_type.equals(LabResultData.MDS)) {
            MDSResultsData data = new MDSResultsData();
            labs = data.getMatchingLabs(lab_no);
        } else if (lab_type.equals((LabResultData.EXCELLERIS))) {
            PathnetResultsData data = new PathnetResultsData();
            labs = data.getMatchingLabs(lab_no);
        } else if (lab_type.equals(LabResultData.CML)) {
            MDSResultsData data = new MDSResultsData();
            labs = data.getMatchingCMLLabs(lab_no);
        } else if (lab_type.equals(LabResultData.DOCUMENT)) {
            labs = lab_no; // one document is only linked to one patient.
        } else if (lab_type.equals(LabResultData.HRM)) {
            labs = lab_no;
        }

        return labs;
    }

    public String getDemographicNo(String labId, String labType) {
        return searchPatient(labId, labType);
    }

    public boolean isDocLinkedWithPatient(String labId, String labType) {
        CtlDocumentDao dao = SpringUtils.getBean(CtlDocumentDao.class);
        List<CtlDocument> docList = dao.findByDocumentNoAndModule(ConversionUtils.fromIntString(labId), "demographic");
        if (docList.isEmpty()) {
            return false;
        }

        String mi = ConversionUtils.toIntString(docList.get(0).getId().getModuleId());
        return mi != null && !mi.trim().equals("-1");
    }

    public boolean isLabLinkedWithPatient(String labId, String labType) {
        PatientLabRoutingDao dao = SpringUtils.getBean(PatientLabRoutingDao.class);
        PatientLabRouting routing = dao.findDemographics(labType, ConversionUtils.fromIntString(labId));
        if (routing == null)
            return false;

        String demo = ConversionUtils.toIntString(routing.getDemographicNo());
        return demo != null && !demo.trim().equals("0");
    }

    public boolean isHRMLinkedWithPatient(String labId, String labType) {
        boolean ret = false;
        try {
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao = (HRMDocumentToDemographicDao) SpringUtils.getBean(HRMDocumentToDemographicDao.class);
            List<HRMDocumentToDemographic> docToDemo = hrmDocumentToDemographicDao.findByHrmDocumentId(Integer.parseInt(labId));
            if (docToDemo != null && docToDemo.size() > 0) {
                ret = true;
            }
        } catch (Exception e) {
            logger.error("exception in isLabLinkedWithPatient ({})", e.getClass().getSimpleName());

        }
        return ret;
    }


    public int getAckCount(String labId, String labType) {
        if (labType.equals(LabResultData.HRM)) {
            HRMDocumentToProviderDao hrmDao = SpringUtils.getBean(HRMDocumentToProviderDao.class);
            Integer labIdInteger = Integer.parseInt(labId);
            return hrmDao.findSignedByHrmDocumentId(labIdInteger).size();
        } else {
            ProviderLabRoutingDao dao = SpringUtils.getBean(ProviderLabRoutingDao.class);
            return dao.findByStatusANDLabNoType(ConversionUtils.fromIntString(labId), labType, "A").size();
        }
    }

    public static void populateMeasurementsTable(String labId, String demographicNo, String labType) {
        if (labType.equals(LabResultData.HL7TEXT)) {
            // A patient match names the last version of the display order. Which version's results
            // become the measurements is decided by the same rule as at upload: for a source without
            // revision evidence that is the newest delivery, which a correction with fewer final
            // results is even though it sorts before the report it corrects.
            Hl7textResultsData.populateCurrentVersionMeasurements(labId, demographicNo);
        }
    }

    public List<LabIdAndType> getCmlAndEpsilonLabResultsSince(Integer demographicNo, Date updateDate) {
        LabPatientPhysicianInfoDao labPatientPhysicianInfoDao = (LabPatientPhysicianInfoDao) SpringUtils.getBean(LabPatientPhysicianInfoDao.class);

        //This case handles Epsilon and the old CML data
        List<Integer> ids = labPatientPhysicianInfoDao.getLabResultsSince(demographicNo, updateDate);
        List<LabIdAndType> results = new ArrayList<LabIdAndType>();

        for (Integer id : ids) {
            results.add(new LabIdAndType(id, "CML"));
        }
        return results;
    }

    public List<LabIdAndType> getMdsLabResultsSince(Integer demographicNo, Date updateDate) {
        MdsMSHDao mdsMSHDao = SpringUtils.getBean(MdsMSHDao.class);

        //This case handles old MDS data
        List<Integer> ids = mdsMSHDao.getLabResultsSince(demographicNo, updateDate);
        List<LabIdAndType> results = new ArrayList<LabIdAndType>();

        for (Integer id : ids) {
            results.add(new LabIdAndType(id, "MDS"));
        }
        return results;
    }

    public List<LabIdAndType> getPathnetResultsSince(Integer demographicNo, Date updateDate) {
        Hl7MshDao hl7MshDao = SpringUtils.getBean(Hl7MshDao.class);

        List<Integer> ids = hl7MshDao.getLabResultsSince(demographicNo, updateDate);
        List<LabIdAndType> results = new ArrayList<LabIdAndType>();

        for (Integer id : ids) {
            results.add(new LabIdAndType(id, "BCP"));
        }
        return results;
    }

    public List<LabIdAndType> getHl7ResultsSince(Integer demographicNo, Date updateDate) {
        Hl7TextMessageDao hl7TextMessageDao = SpringUtils.getBean(Hl7TextMessageDao.class);

        List<Integer> ids = hl7TextMessageDao.getLabResultsSince(demographicNo, updateDate);
        List<LabIdAndType> results = new ArrayList<LabIdAndType>();

        for (Integer id : ids) {
            results.add(new LabIdAndType(id, "HL7"));
        }
        return results;
    }

    public LabResultData getLab(LabIdAndType labIdAndType) {
        MDSResultsData mDSData = new MDSResultsData();
        PathnetResultsData pathData = new PathnetResultsData();
        List<LabResultData> resultsList = new ArrayList<LabResultData>();

        if ("Epsilon".equals(labIdAndType.getLabType())) {
            resultsList.addAll(mDSData.populateEpsilonResultsData(null, null, null, null, null, null, labIdAndType.getLabId()));
        } else if ("CML".equals(labIdAndType.getLabType())) {
            resultsList.addAll(mDSData.populateCMLResultsData(null, null, null, null, null, null, labIdAndType.getLabId()));
        } else if ("BCP".equals(labIdAndType.getLabType())) {
            resultsList.addAll(pathData.populatePathnetResultsData(null, null, null, null, null, null, labIdAndType.getLabId()));
        } else if ("MDS".equals(labIdAndType.getLabType())) {
            resultsList.addAll(mDSData.populateMDSResultsData2(null, null, null, null, null, null, labIdAndType.getLabId()));
        } else if ("HL7".equals(labIdAndType.getLabType())) {
            resultsList.addAll(Hl7textResultsData.populateHl7ResultsData(null, null, null, null, null, null, labIdAndType.getLabId()));
        }
        if (!resultsList.isEmpty()) {
            return resultsList.get(0);
        }
        return null;
    }

}
