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
package io.github.carlos_emr.carlos.commn.dao;

import org.springframework.beans.factory.annotation.Autowired;
import jakarta.persistence.LockModeType;
import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;

import java.util.Collections;
import java.util.List;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.Document;
import org.springframework.stereotype.Repository;

@Repository
@SuppressWarnings("unchecked")
public class ConsultDocsDaoImpl extends AbstractDaoImpl<ConsultDocs> implements ConsultDocsDao {
    private static final String DEMOGRAPHIC_MODULE = "demographic";
    private static final String PARAM_DOC_TYPE = "docType";

    private static final String EFORM_OR_DOCUMENT_UNAVAILABLE_CONDITION =
            "(cd.docType = :eformType AND ("
                    + "NOT EXISTS (SELECT e.id FROM EFormData e WHERE e.id = cd.documentNo) "
                    // Deleting an eForm only clears its status (EFormData.current), as deleting a
                    // document sets status 'D'; both are left out and named. Patient-independent
                    // eForms never go into a consult packet, so they are named too.
                    + "OR EXISTS (SELECT e.id FROM EFormData e WHERE e.id = cd.documentNo "
                    + "AND (e.current = false OR e.patientIndependent = true)) "
                    + "OR EXISTS (SELECT e.id FROM EFormData e, ConsultationRequest cr "
                    + "WHERE e.id = cd.documentNo AND cr.id = cd.requestId AND (e.patientIndependent IS NULL OR e.patientIndependent = false) "
                    + "AND (e.demographicId IS NULL OR e.demographicId <> cr.demographicId))"
                    + ")) "
                    + "OR "
                    + "(cd.docType = :documentType AND ("
                    + "NOT EXISTS (SELECT d.documentNo FROM Document d WHERE d.documentNo = cd.documentNo) "
                    + "OR EXISTS (SELECT d.documentNo FROM Document d "
                    + "WHERE d.documentNo = cd.documentNo AND d.status = :deletedDocumentStatus) "
                    + "OR NOT EXISTS (SELECT ctl.id.documentNo FROM CtlDocument ctl, Document d, ConsultationRequest cr "
                    + "WHERE ctl.id.documentNo = cd.documentNo AND d.documentNo = cd.documentNo AND cr.id = cd.requestId "
                    + "AND d.status = ctl.status AND d.status <> :deletedDocumentStatus "
                    + "AND ctl.id.module = :demographicModule AND ctl.id.moduleId = cr.demographicId)"
                    + "))";

    /*
     * An HRM report is listed for the consult only through a match to the consult's patient that
     * points at an existing report, the same join HRMDocumentToDemographicDao.findByDemographicNo
     * makes for the render. A report that is gone, or was re-matched to another patient, fails it.
     */
    private static final String HRM_UNAVAILABLE_CONDITION =
            "(cd.docType = :hrmType AND NOT EXISTS (SELECT link.id FROM HRMDocumentToDemographic link, HRMDocument h, ConsultationRequest cr "
                    + "WHERE cr.id = cd.requestId AND link.hrmDocumentId = cd.documentNo AND h.id = link.hrmDocumentId "
                    + "AND link.demographicNo = cr.demographicId))";

    private static final String UNAVAILABLE_ACTIVE_CONSULT_ATTACHMENTS_QUERY =
            "SELECT cd FROM ConsultDocs cd "
                    + "WHERE cd.deleted IS NULL "
                    + "AND cd.requestId = :requestId "
                    + "AND EXISTS (SELECT cr.id FROM ConsultationRequest cr WHERE cr.id = cd.requestId) "
                    // Labs are not named here: an unavailable lab stays listed on the consult form by its
                    // source-qualified key until it is selected again, and print and fax refuse it.
                    + "AND (" + EFORM_OR_DOCUMENT_UNAVAILABLE_CONDITION + " OR "
                    + HRM_UNAVAILABLE_CONDITION
                    + ") "
                    // A stable order, so every screen lists the same attachments the same way.
                    + "ORDER BY cd.docType, cd.documentNo";

    private final PatientLabRoutingDao patientLabRoutingDao;

    @Autowired
    public ConsultDocsDaoImpl(PatientLabRoutingDao patientLabRoutingDao) {
        super(ConsultDocs.class);
        this.patientLabRoutingDao = patientLabRoutingDao;
    }

    @Override
    public void persist(AbstractModel<?> model) {
        ConsultDocs attachment = (ConsultDocs) model;
        if (ConsultDocs.DOCTYPE_LAB.equals(attachment.getDocType())) {
            var owner = entityManager.find(ConsultationRequest.class,
                    attachment.getRequestId());
            if (owner == null || owner.getDemographicId() == null) {
                throw new IllegalArgumentException("Lab attachment parent is missing");
            }
            String selection = attachment.getLabType() == null ? Integer.toString(attachment.getDocumentNo())
                    : attachment.getLabType() + ":" + attachment.getDocumentNo();
            var reference = LabAttachmentReference.resolve(
                    selection, owner.getDemographicId(), patientLabRoutingDao);
            attachment.setLabType(reference.source());
        }
        super.persist(model);
    }

    public List<ConsultDocs> findByRequestIdDocNoDocType(Integer requestId, Integer documentNo, String docType) {
        String sql = "select x from ConsultDocs x where x.requestId=?1 and x.documentNo=?2 and x.docType=?3 and x.deleted is NULL";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, requestId);
        query.setParameter(2, documentNo);
        query.setParameter(3, docType);

        List<ConsultDocs> results = query.getResultList();
        return results;
    }

    public List<ConsultDocs> findByRequestIdDocType(Integer requestId, String docType) {
        String sql = "select x from ConsultDocs x where x.requestId=?1 and x.docType=?2 and x.deleted is NULL";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, requestId);
        query.setParameter(2, docType);

        List<ConsultDocs> results = query.getResultList();
        if (results == null) {
            return Collections.emptyList();
        }
        return results;
    }

    public List<ConsultDocs> findByRequestId(Integer requestId) {
        String sql = "select x from ConsultDocs x where x.requestId=?1 and x.deleted is NULL";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, requestId);

        List<ConsultDocs> results = query.getResultList();
        return results;
    }

    @Override
    public List<Object[]> findLabs(Integer consultationId) {
        Query q = entityManager.createQuery("SELECT cd, plr FROM ConsultDocs cd, PatientLabRouting plr WHERE plr.labNo = cd.documentNo AND plr.labType = cd.labType AND EXISTS (select owner.id from ConsultationRequest owner where owner.id = cd.requestId and owner.demographicId = plr.demographicNo) AND cd.requestId = :consultationId AND cd.docType = :docType AND cd.deleted IS NULL ORDER BY cd.documentNo");
        q.setParameter("consultationId", consultationId);
        q.setParameter(PARAM_DOC_TYPE, ConsultDocs.DOCTYPE_LAB);
        return q.getResultList();
    }

    @Override
    public List<ConsultDocs> findUnavailableActiveConsultAttachments(Integer requestId) {
        Query query = entityManager.createQuery(UNAVAILABLE_ACTIVE_CONSULT_ATTACHMENTS_QUERY);
        setUnavailableActiveConsultAttachmentsParameters(query);
        query.setParameter("requestId", requestId);
        return query.getResultList();
    }

    private void setUnavailableActiveConsultAttachmentsParameters(Query query) {
        query.setParameter("eformType", ConsultDocs.DOCTYPE_EFORM);
        query.setParameter("documentType", ConsultDocs.DOCTYPE_DOC);
        query.setParameter("deletedDocumentStatus", Document.STATUS_DELETED);
        query.setParameter("demographicModule", DEMOGRAPHIC_MODULE);
        query.setParameter("hrmType", ConsultDocs.DOCTYPE_HRM);
    }

    @Override
    public List<ConsultDocs> findByRequestIdDocTypeForUpdate(Integer id, String docType) {
        return entityManager.createQuery("select x from ConsultDocs x where x.requestId = :id and x.docType = :docType and x.deleted is null", ConsultDocs.class)
                .setParameter("id", id).setParameter(PARAM_DOC_TYPE, docType)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
    }

    @Override
    public List<ConsultDocs> findActiveByAttachedDocumentForUpdate(String docType, Integer documentNo) {
        // Ordered by id, so concurrent callers lock the rows in the same order.
        return entityManager.createQuery("select x from ConsultDocs x where x.docType = :docType"
                        + " and x.documentNo = :documentNo and x.deleted is null order by x.id", ConsultDocs.class)
                .setParameter(PARAM_DOC_TYPE, docType).setParameter("documentNo", documentNo)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
    }

    @Override
    public List<ConsultDocs> findActiveEFormLinksForUpdate(Integer fdid, int patient) {
        // Legacy packets can contain dangling document numbers. Only the owning
        // patient's active attachments may follow a revision of this form.
        return entityManager.createQuery("select x from ConsultDocs x where x.docType = :docType"
                        + " and x.documentNo = :fdid and x.deleted is null"
                        + " and exists (select owner.id from ConsultationRequest owner"
                        + " where owner.id = x.requestId and owner.demographicId = :patient)"
                        + " order by x.id", ConsultDocs.class)
                .setParameter("docType", ConsultDocs.DOCTYPE_EFORM)
                .setParameter("fdid", fdid).setParameter("patient", patient)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
    }
}
