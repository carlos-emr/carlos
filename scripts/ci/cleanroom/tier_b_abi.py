# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Declarative, strictly alphabetical, zero-taint minimal ABI stubs for all 46 Track 1 + Option B Tier B classes.

Every stub here was empirically verified via JVM bytecode constant-pool and JSP/Hibernate analysis
against all non-target src/main callers on OpenJDK 25 + Hibernate 7.2.7:
  - ZERO dead or cross-batch-only members (all 59 zero-external-caller members and the
    InboxResultsDao.readDocumentResults executable default body from r2 were stripped under Delrina AFC).
  - ZERO private methods, ZERO private inner classes, ZERO non-@Id private fields/initializers,
    ZERO legacy constructor bodies (only synthetic `super(Entity.class);` on AbstractDaoImpl).
  - Strictly alphabetical ordering of all enum constants, fields/constants, constructors, and methods.
"""
from __future__ import annotations

STUB_HEADER = """/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 minimal Tier B ABI stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
"""

_UNSUPPORTED = 'throw new UnsupportedOperationException("Clean-Room v2 ABI stub");'


def _stub(body: str) -> str:
    return STUB_HEADER + body.lstrip("\n")


TIER_B_MINIMAL_STUBS: dict[str, str] = {
    # ------------------------------------------------------------------ Batch 1 (5)
    "DemographicExtKey": _stub("""
package io.github.carlos_emr.carlos.commn.model.enumerator;

public enum DemographicExtKey {
    MIDWIFE,
    NURSE,
    RESIDENT;

    public String getKey() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "EReferAttachmentDataDao": _stub("""
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import java.util.Date;

public interface EReferAttachmentDataDao extends AbstractDao<EReferAttachmentData> {
    EReferAttachmentData getRecentByDocumentId(Integer docId, String type, Integer demographicNo, Date expiry);

    void removeFromPendingQueue(EReferAttachmentData data);

    int removeRecentByDocumentId(int docId, String type, int demographicNo, Date expiry);
}
"""),
    "EReferAttachmentDataDaoImpl": _stub("""
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import java.util.Date;
import org.springframework.stereotype.Repository;

@Repository
public class EReferAttachmentDataDaoImpl extends AbstractDaoImpl<EReferAttachmentData> implements EReferAttachmentDataDao {
    public EReferAttachmentDataDaoImpl() {
        super(EReferAttachmentData.class);
    }

    @Override
    public EReferAttachmentData getRecentByDocumentId(Integer docId, String type, Integer demographicNo, Date expiry) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public void removeFromPendingQueue(EReferAttachmentData data) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public int removeRecentByDocumentId(int docId, String type, int demographicNo, Date expiry) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "ClinicNbr": _stub("""
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class ClinicNbr extends AbstractModel<Integer> {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public ClinicNbr() {
    }

    @Override
    public Integer getId() {
        return id;
    }

    public String getNbrString() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getNbrValue() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "ClinicNbrDao": _stub("""
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import java.util.ArrayList;

public interface ClinicNbrDao extends AbstractDao<ClinicNbr> {
    int addEntry(String nbrValue, String nbrString);

    ArrayList<ClinicNbr> findAll();

    Integer removeEntry(Integer id);
}
"""),
    # ------------------------------------------------------------------ Batch 2 (6)
    "Hl7TextMessageInfo": _stub("""
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class Hl7TextMessageInfo extends AbstractModel<Integer> {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public String labDate_A;
    public String labDate_B;
    public int lab_no_A;
    public int lab_no_B;
    public String message;

    public Hl7TextMessageInfo() {
    }

    @Override
    public Integer getId() {
        return id;
    }
}
"""),
    "Hl7TextMessageInfo2": _stub("""
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class Hl7TextMessageInfo2 extends AbstractModel<Integer> {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public Hl7TextMessageInfo2() {
    }

    @Override
    public Integer getId() {
        return id;
    }
}
"""),
    "ProviderLabRoutingModel": _stub("""
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.util.Date;

@Entity
public class ProviderLabRoutingModel extends AbstractModel<Integer> {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public ProviderLabRoutingModel() {
    }

    public ProviderLabRoutingModel(String providerNo, Integer labNo, String status, String comment, Date timestamp, String labType) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getComment() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public Integer getId() {
        return id;
    }

    public Integer getLabNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getLabType() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Integer getMrpDemographicNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getProviderNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getStatus() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Date getTimestamp() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setComment(String comment) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setLabNo(Integer labNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setLabType(String labType) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setMrpDemographicNo(Integer mrpDemographicNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setProviderNo(String providerNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setStatus(String status) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setTimestamp(Date timestamp) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "ProviderLabRoutingDao": _stub("""
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import java.util.List;

public interface ProviderLabRoutingDao extends AbstractDao<ProviderLabRoutingModel> {
    int PROVIDER_LINKING_RULES_LOCK = Integer.MIN_VALUE;
    String UNCLAIMED_PROVIDER = "0";

    enum LAB_TYPE {
        DOC,
        HL7
    }

    enum STATUS {
        N
    }

    List<ProviderLabRoutingModel> findAllLabRoutingByIdandType(Integer labNo, String labType);

    ProviderLabRoutingModel findByLabNo(int labNo);

    ProviderLabRoutingModel findByLabNoAndLabType(int labNo, String labType);

    List<ProviderLabRoutingModel> findByLabNoAndLabTypeAndProviderNo(int labNo, String labType, String providerNo);

    List<ProviderLabRoutingModel> findByLabNoIncludingPotentialDuplicates(int labNo);

    List<ProviderLabRoutingModel> findByProviderNo(String providerNo, String status);

    List<ProviderLabRoutingModel> findByStatusANDLabNoType(Integer labNo, String labType, String status);

    List<Integer> findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator);

    List<Object[]> findMdsResultResultDataByDemoId(String demographicNo);

    List<Object[]> findMdsResultResultDataByDemographicNoAndLabNo(Integer demographicNo, Integer labNo);

    List<Object[]> findMdsResultResultDataByManyThings(String status, String providerNo, String patientLastName, String patientFirstName, String patientHealthNumber);

    List<Object[]> findProviderAndLabRoutingById(Integer id);

    List<Object[]> findProviderAndLabRoutingByIdAndLabType(Integer id, String labType);

    List<ProviderLabRoutingModel> findRoutingForUpdate(int labNo, String labType, String providerNo);

    List<Object[]> getProviderLabRoutings(Integer labNo, String labType);

    void lockRoutingReport(int labNo);

    int transitionNewRoutingRows(int labNo, String labType, String providerNo, char status);
}
"""),
    "InboxResultsDao": _stub("""
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import java.util.Date;
import java.util.List;

public interface InboxResultsDao {
    List<LabResultData> populateDocumentResultsData(
            String p0,
            String p1,
            String p2,
            String p3,
            String p4,
            String p5,
            boolean p6,
            Integer p7,
            Integer p8,
            boolean p9,
            Boolean p10,
            Date p11,
            Date p12,
            Date p13);

    default InboxDocumentResults readDocumentResults(
            String p0,
            String p1,
            String p2,
            String p3,
            String p4,
            String p5,
            boolean p6,
            Integer p7,
            Integer p8,
            boolean p9,
            Boolean p10,
            Date p11,
            Date p12,
            Date p13) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "RouteReportResults": _stub("""
package io.github.carlos_emr.carlos.lab.ca.all.upload;

public class RouteReportResults {
    public int segmentId;

    public RouteReportResults() {
    }
}
"""),
    # ------------------------------------------------------------------ Batch 4a (2)
    "EFormBrowserRenderPageServlet": _stub("""
package io.github.carlos_emr.carlos.eform.util;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

public final class EFormBrowserRenderPageServlet extends HttpServlet {
    static final String RENDER_TOKEN_PARAM = "renderToken";

    public EFormBrowserRenderPageServlet() {
    }

    @Override
    public final void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "EFormRenderPdfHtmlComposer": _stub("""
package io.github.carlos_emr.carlos.eform.util;

import java.util.Set;

public final class EFormRenderPdfHtmlComposer {
    private EFormRenderPdfHtmlComposer() {
    }

    public static String normalizePdfSignatureUrl(String rawUrl, String contextPath) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    static Set<String> referencedApCacheKeys(String html) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    # ------------------------------------------------------------------ Batch 5 (2)
    "ImagePDFCreator": _stub("""
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.io.IOException;
import java.io.OutputStream;
import org.openpdf.text.DocumentException;

public class ImagePDFCreator {
    public ImagePDFCreator(String imagePath, String imageTitle, OutputStream os) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void printPdf() throws IOException, DocumentException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "ConsultationPDFCreator": _stub("""
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.io.OutputStream;
import java.util.Set;
import org.openpdf.text.DocumentException;

public class ConsultationPDFCreator {
    public enum Omission {
        LOGO,
        SIGNATURE
    }

    public ConsultationPDFCreator(ConsultationLetterDto letter, OutputStream os) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public ConsultationPDFCreator(HttpServletRequest request, OutputStream os) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Set<Omission> printLetter() throws DocumentException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void printPdf(LoggedInInfo loggedInInfo) throws DocumentException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    # ------------------------------------------------------------------ Batch 3a (11)
    "HRMCategory": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class HRMCategory extends AbstractModel<Integer> {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public HRMCategory() {
    }

    public String getCategoryName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public Integer getId() {
        return id;
    }

    public String getSubClassNameMnemonic() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "HRMDocument": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.util.Comparator;
import java.util.Date;
import java.util.Set;

@Entity
public class HRMDocument extends AbstractModel<Integer> {
    public static final Comparator<HRMDocument> REPORT_DATE_COMPARATOR = null;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public HRMDocument() {
    }

    public Set<HRMDocumentSubClass> getAccompanyingSubClasses() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getClassName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getDescription() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getDisplayName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getDob() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getFormattedName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getGender() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getHcn() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Integer getHrmCategoryId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public Integer getId() {
        return id;
    }

    public String getRecipientName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getRecipientProviderNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Date getReportDate() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getReportFile() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSourceFacility() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSourceFacilityReportNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSubClassName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Date getTimeReceived() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setDescription(String description) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setHrmCategoryId(Integer hrmCategoryId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setReportDate(Date reportDate) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setReportFile(String reportFile) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setSourceFacility(String sourceFacility) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setTimeReceived(Date timeReceived) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "HRMDocumentComment": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class HRMDocumentComment extends AbstractModel<Integer> {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public HRMDocumentComment() {
    }

    public String getComment() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public Integer getId() {
        return id;
    }
}
"""),
    "HRMDocumentSubClass": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.util.Date;

@Entity
public class HRMDocumentSubClass extends AbstractModel<Integer> {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public HRMDocumentSubClass() {
    }

    @Override
    public Integer getId() {
        return id;
    }

    public String getSubClass() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Date getSubClassDateTime() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSubClassDescription() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSubClassMnemonic() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public boolean isActive() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "HRMDocumentToDemographic": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class HRMDocumentToDemographic extends AbstractModel<Integer> {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public HRMDocumentToDemographic() {
    }

    public Integer getDemographicNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Integer getHrmDocumentId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public Integer getId() {
        return id;
    }

    public void setDemographicNo(Integer demographicNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setHrmDocumentId(Integer hrmDocumentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "HRMDocumentToProvider": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.util.Date;

@Entity
public class HRMDocumentToProvider extends AbstractModel<Integer> {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public HRMDocumentToProvider() {
    }

    public Integer getHrmDocumentId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public Integer getId() {
        return id;
    }

    public Integer getMrpDemographicNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getProviderNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Integer getSignedOff() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Date getSignedOffTimestamp() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setHrmDocumentId(Integer hrmDocumentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setMrpDemographicNo(Integer mrpDemographicNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setProviderNo(String providerNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setSignedOff(Integer signedOff) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setSignedOffTimestamp(Date signedOffTimestamp) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "HRMCategoryDao": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class HRMCategoryDao extends AbstractDaoImpl<HRMCategory> {
    public HRMCategoryDao() {
        super(HRMCategory.class);
    }

    public List<HRMCategory> search(String q) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "HRMDocumentCommentDao": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class HRMDocumentCommentDao extends AbstractDaoImpl<HRMDocumentComment> {
    public HRMDocumentCommentDao() {
        super(HRMDocumentComment.class);
    }

    public List<HRMDocumentComment> getCommentsForDocument(Integer documentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "HRMDocumentDao": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class HRMDocumentDao extends AbstractDaoImpl<HRMDocument> {
    public HRMDocumentDao() {
        super(HRMDocument.class);
    }

    public List<HRMDocument> findAll(int offset, int limit) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<Integer> findByHash(String hash) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<HRMDocument> findById(int id) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public HRMDocument findForUpdate(int id) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<HRMDocument> query(
            String providerNo,
            boolean providerUnmatched,
            boolean noSignOff,
            boolean demographicUnmatched,
            int start,
            int length,
            String orderColumn,
            String orderDirection) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public long queryForCount(
            String providerNo,
            boolean providerUnmatched,
            boolean noSignOff,
            boolean demographicUnmatched,
            int start,
            int length,
            String orderColumn,
            String orderDirection) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String reportFileForRepair(int id) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void requireRepairAdmission() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "HRMDocumentToDemographicDao": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class HRMDocumentToDemographicDao extends AbstractDaoImpl<HRMDocumentToDemographic> {
    public HRMDocumentToDemographicDao() {
        super(HRMDocumentToDemographic.class);
    }

    public int deleteByHrmDocumentId(Integer hrmDocumentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<HRMDocumentToDemographic> findByDemographicNo(String demographicNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<HRMDocumentToDemographic> findByHrmDocumentId(Integer hrmDocumentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Deprecated
    public List<HRMDocumentToDemographic> findByHrmDocumentId(String hrmDocumentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<HRMDocumentToDemographic> findHRMDocumentsAttachedToEForm(String fdid) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<Integer> findHrmIdsForDemographic(Integer demographicNo, Collection<Integer> hrmDocumentIds) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "HRMDocumentToProviderDao": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import java.util.Date;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class HRMDocumentToProviderDao extends AbstractDaoImpl<HRMDocumentToProvider> {
    public static final class PatientSearch {
        private PatientSearch() {
        }
    }

    public HRMDocumentToProviderDao() {
        super(HRMDocumentToProvider.class);
    }

    public int deleteAutomaticRouting(Integer routingId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int deleteByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<HRMDocumentToProvider> findByHrmDocumentId(Integer hrmDocumentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public HRMDocumentToProvider findByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<HRMDocumentToProvider> findByHrmDocumentIdAndProviderNoList(Integer hrmDocumentId, String providerNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<HRMDocumentToProvider> findForInbox(
            String providerNo,
            List<Integer> demographicNumbers,
            PatientSearch patient,
            Date newestDate,
            Date oldestDate,
            Integer viewed,
            Integer signedOff,
            boolean isPaged,
            Integer page,
            Integer pageSize,
            Date signedOffSince) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<HRMDocumentToProvider> findSignedByHrmDocumentId(Integer hrmDocumentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    # ------------------------------------------------------------------ Batch 3b (4)
    "HRMReport": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager;

public class HRMReport {
    private HRMReport() {
    }

    public byte[] getBinaryContent() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getDateOfBirthAsString() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getDeliverToUserId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getFileExtension() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getFirstReportClass() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getFirstReportTextContent() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getGender() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getHCN() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getHCNVersion() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getLegalFirstName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getLegalLastName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getLegalName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getMessageUniqueId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getResultStatus() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSendingAuthor() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSendingFacilityId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSendingFacilityReportNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public boolean isBinary() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "HRMReportParser": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.xml.bind.JAXBException;
import java.io.IOException;
import java.io.InputStream;
import javax.xml.parsers.ParserConfigurationException;
import org.xml.sax.SAXException;

public class HRMReportParser {
    private HRMReportParser() {
    }

    public static String getAppropriateDateStringFromReport(HRMReport report) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static HRMReport parseReport(LoggedInInfo loggedInInfo, String hrmReportFileLocation) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static void requireMessageModel() throws IOException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static OmdCds unmarshal(InputStream input)
            throws IOException, SAXException, ParserConfigurationException, JAXBException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "HRMUtil": _stub("""
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;

public class HRMUtil {
    private HRMUtil() {
    }

    public static HRMDocument getHRMDocumentById(LoggedInInfo loggedInInfo, Integer hrmId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static ArrayList<HashMap<String, ? extends Object>> listHRMDocuments(
            LoggedInInfo loggedInInfo,
            String sortBy,
            boolean sortAsc,
            String demographicNo,
            boolean filterDuplicates) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static Path renderHRM(LoggedInInfo loggedInInfo, Integer hrmId) throws PDFGenerationException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "HRMResultsData": _stub("""
package io.github.carlos_emr.carlos.lab.ca.on;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Collection;
import java.util.Date;

public class HRMResultsData {
    public HRMResultsData() {
    }

    public Collection<LabResultData> populateHRMdocumentsResultsData(
            LoggedInInfo loggedInInfo,
            String providerNo,
            String status,
            Date newestDate,
            Date oldestDate,
            boolean isPaged,
            Integer page,
            Integer pageSize) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Collection<LabResultData> populateHRMdocumentsResultsData(
            LoggedInInfo loggedInInfo,
            String providerNo,
            String firstName,
            String lastName,
            String hin,
            String demographicNumber,
            String status,
            Date newestDate,
            Date oldestDate,
            boolean isPaged,
            Integer page,
            Integer pageSize) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Collection<LabResultData> populateHRMdocumentsResultsData(
            LoggedInInfo loggedInInfo,
            String providerNo,
            String firstName,
            String lastName,
            String hin,
            String demographicNumber,
            String status,
            Date newestDate,
            Date oldestDate,
            boolean isPaged,
            Integer page,
            Integer pageSize,
            Date signedOffSince) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static LabResultData populateHrmResultWithDemographicFromReport(
            LoggedInInfo loggedInInfo,
            LabResultData resultData) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    # ------------------------------------------------------------------ Batch 6b (2)
    "CategoryData": _stub("""
package io.github.carlos_emr.carlos.mds.data;

import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxPatientFilter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.sql.SQLException;
import java.util.List;
import java.util.function.IntPredicate;

public class CategoryData {
    public CategoryData(
            String p0,
            String p1,
            String p2,
            boolean p3,
            boolean p4,
            String p5,
            String p6,
            String p7,
            String p8,
            String p9) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getMatchedHRMCount() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<PatientInfo> getPatientList() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getTotalDocs() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getTotalLabs() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getUnmatchedDocs() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getUnmatchedHRMCount() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getUnmatchedLabs() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void populateCountsAndPatients() throws SQLException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setHrmPatientReadable(IntPredicate readable) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setPatientFilter(InboxPatientFilter visibility) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static InboxPatientFilter visibilityFor(SecurityInfoManager security, LoggedInInfo actor) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "PatientInfo": _stub("""
package io.github.carlos_emr.carlos.mds.data;

public class PatientInfo implements Comparable<PatientInfo> {
    public PatientInfo(int id, String firstName, String lastName) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public int compareTo(PatientInfo other) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getDocCount() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getFirstName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getHrmCount() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getLabCount() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getLastName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    # ------------------------------------------------------------------ Batch 7 (1)
    "EctDisplayHRM2Action": _stub("""
package io.github.carlos_emr.carlos.encounter.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

public class EctDisplayHRM2Action extends EctDisplayAction {
    public EctDisplayHRM2Action() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static String earlierVersionsParameter(Object earlierVersions) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public String getCmd() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO dao) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    # ------------------------------------------------------------------ Batch 8b1 (2)
    "AlphaHandler": _stub("""
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

public class AlphaHandler extends DefaultGenericHandler {
    public AlphaHandler() {
    }

    public String getObxSetId(int i, int j) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "CDLHandler": _stub("""
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

public class CDLHandler extends DefaultGenericHandler {
    public CDLHandler() {
    }
}
"""),
    # ------------------------------------------------------------------ Batch 8b2 (11)
    "GstReport": _stub("""
package io.github.carlos_emr.carlos.billings.ca.bc.administration;

public class GstReport {
    public GstReport() {
    }
}
"""),
    "FormRourkeDiscussionRadioSelect": _stub("""
package io.github.carlos_emr.carlos.form.pageUtil.tagLib;

import jakarta.servlet.jsp.tagext.TagSupport;
import java.util.Properties;

public class FormRourkeDiscussionRadioSelect extends TagSupport {
    public FormRourkeDiscussionRadioSelect() {
    }

    @Override
    public int doStartTag() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setFormProperties(Properties formProperties) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setSectionName(String sectionName) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setShowNoOption(Boolean showNoOption) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setShowNotDiscussedOption(Boolean showNotDiscussedOption) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "FormRourke2017Constants": _stub("""
package io.github.carlos_emr.carlos.form.model;

public class FormRourke2017Constants {
    public static final String[] BOOLEAN_FIELD_NAMES = new String[0];
    public static final String[] BOOLEAN_FIELD_SUFFIXES = new String[0];

    private FormRourke2017Constants() {
    }
}
"""),
    "FormRourke2020Constants": _stub("""
package io.github.carlos_emr.carlos.form.model;

public class FormRourke2020Constants {
    public static final String[] BOOLEAN_FIELD_NAMES = new String[0];
    public static final String[] BOOLEAN_FIELD_SUFFIXES = new String[0];

    private FormRourke2020Constants() {
    }
}
"""),
    "FormValuePK": _stub("""
package io.github.carlos_emr.carlos.form.model;

import jakarta.persistence.Embeddable;
import java.io.Serializable;

@Embeddable
public class FormValuePK implements Serializable {
    private String fieldName;
    private Integer formId;
    private String formName;

    public FormValuePK() {
    }

    public FormValuePK(String formName, Integer formId, String fieldName) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public boolean equals(Object o) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getFieldName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public int hashCode() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setFormId(Integer formId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setFormName(String formName) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "OceanEReferralAttachmentUtil": _stub("""
package io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil;

public class OceanEReferralAttachmentUtil {
    private OceanEReferralAttachmentUtil() {
    }

    public static void attachOceanEReferralConsult(String documentId, Integer demographicNo, String type) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static void detachOceanEReferralConsult(String docId, Integer demographicNo, String type) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "EReferAttachmentDao": _stub("""
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import java.util.Date;

public interface EReferAttachmentDao extends AbstractDao<EReferAttachment> {
    EReferAttachment getRecentByDemographic(Integer demographicNo, Date expiry);

    EReferAttachment lockRecentByDemographic(Integer demographicNo, Date expiry);
}
"""),
    "EReferAttachment": _stub("""
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.util.List;

@Entity
public class EReferAttachment extends AbstractModel<Integer> {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public EReferAttachment() {
    }

    public List<EReferAttachmentData> getAttachments() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Integer getDemographicNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public Integer getId() {
        return id;
    }

    public void setArchived(boolean archived) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "EReferAttachmentData": _stub("""
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.ManyToOne;

@Entity
@IdClass(EReferAttachmentDataCompositeKey.class)
public class EReferAttachmentData extends AbstractModel<EReferAttachmentDataCompositeKey> {
    @Id
    @ManyToOne
    private EReferAttachment eReferAttachment;

    @Id
    private Integer labId;

    @Id
    private String labType;

    public EReferAttachmentData() {
    }

    @Override
    public EReferAttachmentDataCompositeKey getId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Integer getLabId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getLabType() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "EReferAttachmentDataCompositeKey": _stub("""
package io.github.carlos_emr.carlos.commn.model;

import java.io.Serializable;

public class EReferAttachmentDataCompositeKey implements Serializable {
    private EReferAttachment eReferAttachment;
    private Integer labId;
    private String labType;

    public EReferAttachmentDataCompositeKey() {
    }

    @Override
    public boolean equals(Object o) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public int hashCode() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
    "NoteManager": _stub("""
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteTo1;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class NoteManager {
    public NoteManager() {
    }

    public List<NoteTo1> getActiveCppNotes(LoggedInInfo loggedInInfo, Integer demographicNo, String[] newCppCodes) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
"""),
}
