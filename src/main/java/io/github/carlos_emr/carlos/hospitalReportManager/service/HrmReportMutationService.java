/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.service;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmDocumentSubClassDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Clean-room transactional service implementing all 11 inline HRM report-viewer mutations,
 * including Spec-Authorized Behavioral Fixes {@code #6928} ({@code W2B-D10-06} unclaimed
 * placeholder preservation on {@code removeProvider}, and {@code MED1-D10-07} blank comment
 * rejection on {@code addComment}).
 *
 * @since 2026-12-18
 */
public class HrmReportMutationService {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String MSG_SUCCESS = "Success";
    private static final String MSG_ERROR = "Error encountered";

    private final SecurityInfoManager securityInfoManager;
    private final HRMDocumentDao hrmDocumentDao;
    private final HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final HRMDocumentCommentDao hrmDocumentCommentDao;
    private final HrmDocumentSubClassDao hrmDocumentSubClassDao;
    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;
    private final HrmProviderRoutingService hrmProviderRoutingService;
    private final MrpRoutingService mrpRoutingService;
    private final PlatformTransactionManager transactionManager;

    public HrmReportMutationService(
            SecurityInfoManager securityInfoManager,
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HRMDocumentCommentDao hrmDocumentCommentDao,
            HrmDocumentSubClassDao hrmDocumentSubClassDao,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            HrmProviderRoutingService hrmProviderRoutingService,
            MrpRoutingService mrpRoutingService,
            PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.hrmDocumentDao = hrmDocumentDao;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
        this.hrmDocumentCommentDao = hrmDocumentCommentDao;
        this.hrmDocumentSubClassDao = hrmDocumentSubClassDao;
        this.demographicDao = demographicDao;
        this.providerDao = providerDao;
        this.hrmProviderRoutingService = hrmProviderRoutingService;
        this.mrpRoutingService = mrpRoutingService;
        this.transactionManager = transactionManager;
    }

    /**
     * Structured JSON response emitted by {@link HrmReportMutationService}.
     */
    public record MutationResult(int httpStatus, Map<String, Object> body) {
        public static MutationResult ok() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("success", true);
            m.put("message", MSG_SUCCESS);
            return new MutationResult(HttpServletResponse.SC_OK, m);
        }

        public static MutationResult error(int httpStatus, String message) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("success", false);
            m.put("message", message);
            return new MutationResult(httpStatus, m);
        }
    }

    public MutationResult makeIndependent(String rawReportId) {
        Integer reportId = HRMReportAccess.number(rawReportId);
        if (reportId == null || reportId <= 0) {
            return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        }
        try {
            boolean updated = Boolean.TRUE.equals(txTemplate().execute(status -> {
                HRMDocument doc = hrmDocumentDao.findForUpdate(reportId);
                if (doc == null) {
                    return false;
                }
                Integer parent = doc.getParentReport();
                if (parent != null && !parent.equals(reportId)) {
                    doc.setParentReport(null);
                    hrmDocumentDao.merge(doc);
                } else {
                    List<HRMDocument> children = hrmDocumentDao.getAllChildrenOf(reportId);
                    if (children != null && !children.isEmpty()) {
                        HRMDocument promoted = children.get(0);
                        promoted.setParentReport(null);
                        hrmDocumentDao.merge(promoted);
                        for (int i = 1; i < children.size(); i++) {
                            HRMDocument sibling = children.get(i);
                            sibling.setParentReport(promoted.getId());
                            hrmDocumentDao.merge(sibling);
                        }
                    }
                }
                return true;
            }));
            return updated ? MutationResult.ok() : MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        } catch (RuntimeException e) {
            logger.error("HRM makeIndependent failed ({})", e.getClass().getSimpleName());
            return MutationResult.error(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, MSG_ERROR);
        }
    }

    public MutationResult signOff(String[] reportIds, String[] signedOffValues, String providerNo) {
        if (reportIds == null || reportIds.length != 1
                || signedOffValues == null || signedOffValues.length != 1) {
            return signOffError(HttpServletResponse.SC_BAD_REQUEST);
        }
        Integer reportId = HRMReportAccess.number(reportIds[0]);
        Integer signedOff = HRMReportAccess.number(signedOffValues[0]);
        if (reportId == null || reportId <= 0 || signedOff == null || (signedOff != 0 && signedOff != 1)) {
            return signOffError(HttpServletResponse.SC_BAD_REQUEST);
        }
        HRMDocument existing;
        try {
            existing = hrmDocumentDao.find(reportId.intValue());
        } catch (RuntimeException e) {
            logger.error("HRM signOff lookup failed ({})", e.getClass().getSimpleName());
            return signOffError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        if (existing == null) {
            return signOffError(HttpServletResponse.SC_BAD_REQUEST);
        }
        try {
            Integer cleared = txTemplate().execute(status -> {
                HRMDocument locked = hrmDocumentDao.findForUpdate(reportId);
                if (locked == null) {
                    return null;
                }
                return hrmProviderRoutingService.setSignedOff(reportId, providerNo, signedOff, new Date());
            });
            if (cleared == null) {
                return signOffError(HttpServletResponse.SC_BAD_REQUEST);
            }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("success", true);
            body.put("message", MSG_SUCCESS);
            body.put("clearedCount", cleared);
            return new MutationResult(HttpServletResponse.SC_OK, body);
        } catch (RuntimeException e) {
            logger.error("HRM signOff failed ({})", e.getClass().getSimpleName());
            return signOffError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    public MutationResult assignProvider(String rawReportId, String providerNo) {
        Integer reportId = HRMReportAccess.number(rawReportId);
        if (reportId == null || reportId <= 0 || providerNo == null || providerNo.isBlank()) {
            return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        }
        HRMDocument existing;
        try {
            existing = hrmDocumentDao.find(reportId.intValue());
        } catch (RuntimeException e) {
            logger.error("HRM assignProvider lookup failed ({})", e.getClass().getSimpleName());
            return MutationResult.error(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, MSG_ERROR);
        }
        if (existing == null) {
            return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        }
        try {
            Boolean ok = txTemplate().execute(status -> {
                HRMDocument locked = hrmDocumentDao.findForUpdate(reportId);
                if (locked == null) {
                    return false;
                }
                hrmProviderRoutingService.assignProvider(reportId, providerNo.trim());
                return true;
            });
            return Boolean.TRUE.equals(ok)
                    ? MutationResult.ok()
                    : MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        } catch (RuntimeException e) {
            logger.error("HRM assignProvider failed ({})", e.getClass().getSimpleName());
            return MutationResult.error(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, MSG_ERROR);
        }
    }

    public MutationResult removeProvider(String rawMappingId) {
        Integer mappingId = HRMReportAccess.number(rawMappingId);
        if (mappingId == null || mappingId <= 0) {
            return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        }
        try {
            HRMDocumentToProvider mapping = hrmDocumentToProviderDao.find(mappingId.intValue());
            if (mapping == null || mapping.getHrmDocumentId() == null) {
                return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
            }
            int docId = mapping.getHrmDocumentId();
            txTemplate().executeWithoutResult(status -> {
                hrmDocumentDao.findForUpdate(docId);
                hrmDocumentToProviderDao.remove(mappingId);
                // Spec-Authorized Fix #6928 (W2B-D10-06): keep an unclaimed "-1" placeholder
                // whenever deleting the last routing row would strand the report out of all inboxes.
                List<HRMDocumentToProvider> remaining = hrmDocumentToProviderDao.findByHrmDocumentId(docId);
                if (remaining == null || remaining.isEmpty()) {
                    HRMDocumentToProvider unclaimed = new HRMDocumentToProvider();
                    unclaimed.setHrmDocumentId(docId);
                    unclaimed.setProviderNo(HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO);
                    unclaimed.setSignedOff(0);
                    hrmDocumentToProviderDao.persist(unclaimed);
                }
            });
            return MutationResult.ok();
        } catch (RuntimeException e) {
            logger.error("HRM removeProvider failed ({})", e.getClass().getSimpleName());
            return MutationResult.error(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, MSG_ERROR);
        }
    }

    public MutationResult assignDemographic(LoggedInInfo loggedInInfo, String rawReportId, String rawDemographicNo) {
        Integer reportId = HRMReportAccess.number(rawReportId);
        Integer patientId = HRMReportAccess.number(rawDemographicNo);
        if (reportId == null || reportId <= 0 || patientId == null || patientId <= 0) {
            return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        }
        if (!HRMReportAccess.mayReadPatient(securityInfoManager, loggedInInfo, patientId)) {
            return MutationResult.error(HttpServletResponse.SC_FORBIDDEN, MSG_ERROR);
        }
        Demographic patient;
        try {
            patient = demographicDao.getDemographicById(patientId);
        } catch (RuntimeException e) {
            logger.error("HRM assignDemographic patient lookup failed ({})", e.getClass().getSimpleName());
            return MutationResult.error(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, MSG_ERROR);
        }
        if (patient == null) {
            return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        }
        try {
            record AssignOutcome(boolean mrpRouted, List<Map<String, Object>> providers) { }
            AssignOutcome outcome = txTemplate().execute(status -> {
                HRMDocument locked = hrmDocumentDao.findForUpdate(reportId);
                if (locked == null) {
                    return null;
                }
                // Bulk delete existing links with NO swallowed exception.
                hrmDocumentToDemographicDao.deleteByHrmDocumentId(reportId);
                HRMDocumentToDemographic link = new HRMDocumentToDemographic();
                link.setHrmDocumentId(reportId);
                link.setDemographicNo(patientId);
                link.setTimeAssigned(new Date());
                hrmDocumentToDemographicDao.merge(link);
                boolean routed = mrpRoutingService.routeMatchedHrmToMrp(
                        reportId, patientId, loggedInInfo.getLoggedInProviderNo());
                List<Map<String, Object>> providers = readProviderPayloads(reportId);
                return new AssignOutcome(routed, providers);
            });
            if (outcome == null) {
                return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
            }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("success", true);
            body.put("message", MSG_SUCCESS);
            body.put("mrpRouted", outcome.mrpRouted());
            body.put("providers", outcome.providers());
            return new MutationResult(HttpServletResponse.SC_OK, body);
        } catch (RuntimeException e) {
            logger.error("HRM assignDemographic failed ({})", e.getClass().getSimpleName());
            return MutationResult.error(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, MSG_ERROR);
        }
    }

    public MutationResult removeDemographic(LoggedInInfo loggedInInfo, String rawReportId) {
        Integer reportId = HRMReportAccess.number(rawReportId);
        if (reportId == null || reportId <= 0) {
            return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        }
        try {
            List<Map<String, Object>> providers = txTemplate().execute(status -> {
                HRMDocument locked = hrmDocumentDao.findForUpdate(reportId);
                if (locked == null) {
                    return null;
                }
                hrmDocumentToDemographicDao.deleteByHrmDocumentId(reportId);
                mrpRoutingService.routeMatchedHrmToMrp(reportId, null, loggedInInfo.getLoggedInProviderNo());
                return readProviderPayloads(reportId);
            });
            if (providers == null) {
                return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
            }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("success", true);
            body.put("message", MSG_SUCCESS);
            body.put("providers", providers);
            return new MutationResult(HttpServletResponse.SC_OK, body);
        } catch (RuntimeException e) {
            logger.error("HRM removeDemographic failed ({})", e.getClass().getSimpleName());
            return MutationResult.error(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, MSG_ERROR);
        }
    }

    public MutationResult makeActiveSubClass(String rawReportId, String rawSubClassId) {
        Integer reportId = HRMReportAccess.number(rawReportId);
        Integer subClassId = HRMReportAccess.number(rawSubClassId);
        if (reportId == null || reportId <= 0 || subClassId == null || subClassId <= 0) {
            return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        }
        try {
            Boolean updated = txTemplate().execute(status -> {
                hrmDocumentDao.findForUpdate(reportId);
                HRMDocumentSubClass target = hrmDocumentSubClassDao.find(subClassId.intValue());
                if (target == null || !Integer.valueOf(reportId).equals(target.getHrmDocumentId())) {
                    return false;
                }
                hrmDocumentSubClassDao.deactivateAllForDocument(reportId);
                hrmDocumentSubClassDao.refresh(target);
                target.setActive(true);
                hrmDocumentSubClassDao.merge(target);
                return true;
            });
            return Boolean.TRUE.equals(updated)
                    ? MutationResult.ok()
                    : MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        } catch (RuntimeException e) {
            logger.error("HRM makeActiveSubClass failed ({})", e.getClass().getSimpleName());
            return MutationResult.error(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, MSG_ERROR);
        }
    }

    public MutationResult addComment(String rawReportId, String providerNo, String commentText) {
        Integer reportId = HRMReportAccess.number(rawReportId);
        // Spec-Authorized Fix #6928 (MED1-D10-07): reject null or blank comment text with HTTP 400.
        if (reportId == null || reportId <= 0 || commentText == null || commentText.isBlank()) {
            return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        }
        try {
            HRMDocumentComment comment = new HRMDocumentComment();
            comment.setHrmDocumentId(reportId);
            comment.setProviderNo(providerNo);
            comment.setComment(commentText);
            comment.setCommentTime(new Date());
            comment.setDeleted(Boolean.FALSE);
            hrmDocumentCommentDao.persist(comment);
            return MutationResult.ok();
        } catch (RuntimeException e) {
            logger.error("HRM addComment failed ({})", e.getClass().getSimpleName());
            return MutationResult.error(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, MSG_ERROR);
        }
    }

    public MutationResult deleteComment(String rawCommentId) {
        Integer commentId = HRMReportAccess.number(rawCommentId);
        if (commentId == null || commentId <= 0) {
            return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        }
        try {
            hrmDocumentCommentDao.deleteComment(commentId);
            return MutationResult.ok();
        } catch (RuntimeException e) {
            logger.error("HRM deleteComment failed ({})", e.getClass().getSimpleName());
            return MutationResult.error(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, MSG_ERROR);
        }
    }

    public MutationResult setDescription(String rawReportId, String description, Locale locale) {
        if (!HRMDocument.descriptionFits(description)) {
            Locale effectiveLocale = locale == null ? Locale.CANADA : locale;
            String tooLongMsg = ResourceBundle.getBundle("oscarResources", effectiveLocale)
                    .getString("dms.error.descriptionTooLong");
            return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, tooLongMsg);
        }
        Integer reportId = HRMReportAccess.number(rawReportId);
        if (reportId == null || reportId <= 0) {
            return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        }
        try {
            HRMDocument document = hrmDocumentDao.find(reportId.intValue());
            if (document == null) {
                return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
            }
            document.setDescription(description == null ? "" : description);
            hrmDocumentDao.merge(document);
            return MutationResult.ok();
        } catch (RuntimeException e) {
            logger.error("HRM setDescription failed ({})", e.getClass().getSimpleName());
            return MutationResult.error(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, MSG_ERROR);
        }
    }

    public MutationResult updateCategory(String rawReportId, String rawCategoryId) {
        Integer reportId = HRMReportAccess.number(rawReportId);
        Integer categoryId = HRMReportAccess.number(rawCategoryId);
        if (reportId == null || reportId <= 0 || categoryId == null) {
            return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
        }
        try {
            HRMDocument document = hrmDocumentDao.find(reportId.intValue());
            if (document == null) {
                return MutationResult.error(HttpServletResponse.SC_BAD_REQUEST, MSG_ERROR);
            }
            document.setHrmCategoryId(categoryId);
            hrmDocumentDao.merge(document);
            return MutationResult.ok();
        } catch (RuntimeException e) {
            logger.error("HRM updateCategory failed ({})", e.getClass().getSimpleName());
            return MutationResult.error(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, MSG_ERROR);
        }
    }

    private List<Map<String, Object>> readProviderPayloads(int reportId) {
        List<HRMDocumentToProvider> rows = hrmDocumentToProviderDao.findByHrmDocumentIdNoSystemUser(reportId);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        List<Map<String, Object>> list = new ArrayList<>(rows.size());
        for (HRMDocumentToProvider row : rows) {
            if (row == null || HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO.equals(row.getProviderNo())) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", row.getId());
            item.put("name", resolveProviderName(row.getProviderNo()));
            boolean signed = Integer.valueOf(1).equals(row.getSignedOff());
            item.put("signedOff", signed);
            item.put("signedOffTimestamp", row.getSignedOffTimestamp() == null ? "" : fmt.format(row.getSignedOffTimestamp()));
            list.add(item);
        }
        return list;
    }

    private String resolveProviderName(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return "";
        }
        Provider provider = providerDao.getProvider(providerNo);
        if (provider == null) {
            return providerNo;
        }
        String formatted = provider.getFormattedName();
        return (formatted == null || formatted.isBlank()) ? providerNo : formatted;
    }

    private static MutationResult signOffError(int httpStatus) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", false);
        body.put("message", MSG_ERROR);
        body.put("clearedCount", 0);
        return new MutationResult(httpStatus, body);
    }

    private TransactionTemplate txTemplate() {
        return new TransactionTemplate(transactionManager);
    }
}
