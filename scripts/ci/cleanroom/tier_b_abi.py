# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Declarative, strictly alphabetical, zero-taint minimal ABI stubs for all 29 Track 1 Tier B classes.

Every stub here was empirically verified against all non-target src/main, surviving src/test,
and slimmed Batch*CharacterizationTest callers on OpenJDK 25 + Hibernate 7.2.7:
  - ZERO private methods, ZERO private inner classes, ZERO non-@Id private fields/initializers,
    ZERO legacy constructor bodies (only synthetic `super(Entity.class);` on AbstractDaoImpl).
  - EXACTLY TWO package-private members across all 29 classes:
      1. EFormBrowserRenderPageServlet.RENDER_TOKEN_PARAM
      2. EFormRenderPdfHtmlComposer.referencedApCacheKeys(String)
  - ZERO non-contract protected members.
  - Strict @Id-only fields for 8 JPA entities + explicit 5-public-field exception on Hl7TextMessageInfo
    (direct public field reads in BioTestHandler & GDMLHandler).
  - Strictly alphabetical ordering of all enum constants, fields/constants, constructors, and methods.
"""
from __future__ import annotations

STUB_HEADER = """/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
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
    # ------------------------------------------------------------------ Batch 1 (4)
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
    # ------------------------------------------------------------------ Batch 2 (5)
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
        A,
        D,
        F,
        N,
        X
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
            String providerNo,
            String demographicNo,
            String patientFirstName,
            String patientLastName,
            String patientHealthNumber,
            String status,
            boolean isPaged,
            Integer page,
            Integer pageSize,
            boolean mixLabsAndDocs,
            Boolean isAbnormal,
            Date startDate,
            Date endDate,
            Date acknowledgedSince);

    default InboxDocumentResults readDocumentResults(
            String providerNo,
            String demographicNo,
            String firstName,
            String lastName,
            String healthNumber,
            String status,
            boolean paged,
            Integer page,
            Integer pageSize,
            boolean mixed,
            Boolean abnormal,
            Date start,
            Date end,
            Date acknowledgedSince) {
        return new InboxDocumentResults(
                populateDocumentResultsData(
                        providerNo,
                        demographicNo,
                        firstName,
                        lastName,
                        healthNumber,
                        status,
                        paged,
                        page,
                        pageSize,
                        mixed,
                        abnormal,
                        start,
                        end,
                        acknowledgedSince),
                0);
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

    public String getSendingFacilityId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSubClassNameMnemonic() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setCategoryName(String categoryName) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setSendingFacilityId(String sendingFacilityId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setSubClassNameMnemonic(String subClassNameMnemonic) {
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
import java.util.List;
import java.util.Set;

@Entity
public class HRMDocument extends AbstractModel<Integer> {
    public static final int DESCRIPTION_MAX_LENGTH = 255;
    public static final Comparator<HRMDocument> HRM_DATE_COMPARATOR = null;
    public static final Comparator<HRMDocument> HRM_TYPE_COMPARATOR = null;
    public static final Comparator<HRMDocument> REPORT_DATE_COMPARATOR = null;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public HRMDocument() {
    }

    public static boolean descriptionFits(String description) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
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

    public List<HRMDocumentToDemographic> getMatchedDemographics() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Set<HRMDocumentToProvider> getMatchedProviders() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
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

    public void setGender(String gender) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setHrmCategoryId(Integer hrmCategoryId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setMatchedDemographics(List<HRMDocumentToDemographic> matchedDemographics) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setReportDate(Date reportDate) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setReportFile(String reportFile) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setReportStatus(String reportStatus) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setReportType(String reportType) {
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

    public Integer getHrmDocumentId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public Integer getId() {
        return id;
    }

    public String getProviderNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public boolean isDeleted() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setHrmDocumentId(Integer hrmDocumentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setProviderNo(String providerNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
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

    public Integer getHrmDocumentId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public Integer getId() {
        return id;
    }

    public String getSendingFacilityId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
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

    public void setActive(boolean active) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setHrmDocumentId(Integer hrmDocumentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setSendingFacilityId(String sendingFacilityId) {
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

    public Integer getViewed() {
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

    public List<HRMCategory> findById(int id) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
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

    public void deleteComment(Integer commentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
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

    public List<HRMDocument> findAll() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<HRMDocument> findAll(int offset, int limit) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<Integer> findAllWithSameNoDemographicInfoHash(String hash) {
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
    public record PatientSearch(String firstName, String lastName, String hin) {
        public static PatientSearch from(String firstName, String lastName, String hin) {
            throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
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

import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import java.util.Calendar;
import java.util.List;

public class HRMReport {
    public HRMReport(OmdCds hrmReport) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public HRMReport(OmdCds root, String hrmReportFileLocation, String fileData) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<List<Object>> getAccompanyingSubclassList() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getAddressCity() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getAddressLine1() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getAddressLine2() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public byte[] getBinaryContent() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getCountrySubDivisionCode() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getDateOfBirthAsString() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getDeliverToUserId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getDeliveryToUserIdFormattedName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getFileExtension() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getFirstAccompanyingSubClass() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getFirstAccompanyingSubClassDateTime() {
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

    public Calendar getHCNExpiryDate() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getHCNProvinceCode() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getHCNVersion() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Integer getHrmDocumentId() {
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

    public String getPostalCode() {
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

    public String getZipCode() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public boolean isBinary() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setHrmDocumentId(Integer hrmDocumentId) {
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
import java.util.List;
import javax.xml.parsers.ParserConfigurationException;
import org.xml.sax.SAXException;

public class HRMReportParser {
    private HRMReportParser() {
    }

    public static String getAppropriateDateStringFromReport(HRMReport report) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static HRMReport parseReport(LoggedInInfo loggedInInfo, Integer hrmDocumentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static HRMReport parseReport(LoggedInInfo loggedInInfo, String hrmReportFileLocation) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static HRMReport parseReport(LoggedInInfo loggedInInfo, String hrmReportFileLocation, List<Throwable> errors) {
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
    public static final String DATE = null;
    public static final String TYPE = null;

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
    # ------------------------------------------------------------------ Batch 7 (1)
    "EctDisplayHRM2Action": _stub("""
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;

public class EctDisplayHRM2Action extends EctDisplayAction {
    public EctDisplayHRM2Action() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public EctDisplayHRM2Action(SecurityInfoManager securityInfoManager, OscarLogDao oscarLogDao) {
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
}
