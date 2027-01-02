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
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.labs.LabIdAndType;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.db.ArchiveDeletedRecords;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.util.LabVersionChain;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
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

    private static MDSResultsData newMdsResultsData() {
        return new MDSResultsData(
                SpringUtils.getBean(ConsultDocsDao.class),
                SpringUtils.getBean(ConsultResponseDocDao.class),
                SpringUtils.getBean(LabPatientPhysicianInfoDao.class),
                SpringUtils.getBean(PatientLabRoutingDao.class),
                SpringUtils.getBean(EFormDocsDao.class),
                SpringUtils.getBean(LabTestResultsDao.class),
                SpringUtils.getBean(ProviderLabRoutingDao.class),
                SpringUtils.getBean(MdsMSHDao.class));
    }

    private static PathnetResultsData newPathnetResultsData() {
        return new PathnetResultsData(
                SpringUtils.getBean(ConsultDocsDao.class),
                SpringUtils.getBean(ConsultResponseDocDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MessageDao.class),
                SpringUtils.getBean(Hl7MshDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObrDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObxDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7OrcDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao.class),
                SpringUtils.getBean(EFormDocsDao.class),
                SpringUtils.getBean(PatientLabRoutingDao.class));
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
        MDSResultsData mDSData = newMdsResultsData();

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
            PathnetResultsData pathData = newPathnetResultsData();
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
        MDSResultsData mDSData = newMdsResultsData();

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
            PathnetResultsData pathData = newPathnetResultsData();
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
        MDSResultsData mDSData = newMdsResultsData();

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
            PathnetResultsData pathData = newPathnetResultsData();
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
        MDSResultsData mDSData = newMdsResultsData();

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
                PathnetResultsData pathData = newPathnetResultsData();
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
        MDSResultsData mDSData = newMdsResultsData();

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
                PathnetResultsData pathData = newPathnetResultsData();
                ArrayList<LabResultData> pathLabs = pathData.populatePathnetResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
                labs.addAll(pathLabs);
            }
            if (hl7text != null && hl7text.trim().equals("yes")) {

                ArrayList<LabResultData> hl7Labs = Hl7textResultsData.populateHl7ResultsData(providerNo, demographicNo, patientFirstName, patientLastName, patientHealthNumber, status, null);
                labs.addAll(hl7Labs);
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

    public static ReportChainUpdate updateReportStatusWithOlderVersionsDetailed(int labNo, String providerNo,
            char status, String comment, String labType, boolean skipCommentOnUpdate, String multiId) {
        return updateReportChain(labNo, providerNo, status, comment, labType, skipCommentOnUpdate, multiId);
    }

    private static ReportChainUpdate updateReportChain(int labNo, String providerNo, char status, String comment,
            String labType, boolean skipCommentOnUpdate, String multiId) {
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
                labNo, providerNo, status, comment, labType, skipCommentOnUpdate, multiId));
    }

    private static ReportChainUpdate updateReportChainInTransaction(int labNo, String providerNo, char status,
                                                       String comment, String labType,
                                                       boolean skipCommentOnUpdate, String multiId) {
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
            Hl7textResultsData.retainReviewedPatient(labNo, versions,
                    SpringUtils.getBean(PatientLabRoutingDao.class));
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
    public static List<Integer> olderVersionsOf(int labNo, String labType, String multiId) {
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
                ArchiveDeletedRecords adr = new ArchiveDeletedRecords(SpringUtils.getBean(TableModificationDao.class));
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
                                ProviderLabRouting p = new ProviderLabRouting(providerLabRoutingDao,
                                        SpringUtils.getBean(PlatformTransactionManager.class));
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

    private static void lockStoredDocument(int id) {
        if (SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class).findForPageMutation(id) == null) {
            throw new SecurityException("Document is not available");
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
            if ("CML".equals(lab.labType)) chain = newMdsResultsData().getMatchingCMLLabs(lab.getSegmentID());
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
            case "MDS" -> newMdsResultsData().getMatchingLabs(labNo, true);
            case "CML" -> newMdsResultsData().getMatchingCMLLabs(labNo, true);
            case "BCP" -> newPathnetResultsData().getMatchingLabs(labNo, true);
            default -> throw new IllegalArgumentException("Unsupported lab source");
        };
    }

    /**
     * Resolves all versions for a write operation, using strict CML lookup.
     *
     * @param labNo String selected report identifier
     * @param labType String source-qualified lab type
     * @return String comma-separated matching lab identifiers
     */
    public String getMatchingLabsForWrite(String labNo, String labType) {
        return "CML".equals(labType) ? getMatchingLabsForMutation(labNo, labType) : getMatchingLabs(labNo, labType);
    }

    public String getMatchingLabs(String lab_no, String lab_type) {
        String labs = null;
        if (lab_type.equals(LabResultData.HL7TEXT)) {
            labs = Hl7textResultsData.getMatchingLabs(lab_no);
        } else if (lab_type.equals(LabResultData.MDS)) {
            MDSResultsData data = newMdsResultsData();
            labs = data.getMatchingLabs(lab_no);
        } else if (lab_type.equals((LabResultData.EXCELLERIS))) {
            PathnetResultsData data = newPathnetResultsData();
            labs = data.getMatchingLabs(lab_no);
        } else if (lab_type.equals(LabResultData.CML)) {
            MDSResultsData data = newMdsResultsData();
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
        MDSResultsData mDSData = newMdsResultsData();
        PathnetResultsData pathData = newPathnetResultsData();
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
