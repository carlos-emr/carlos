/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.google.common.collect.Lists;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.documentManager.dto.DocumentListItemDTO;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.EDocUtil.EDocSort;

@Repository
public class DocumentDaoImpl extends AbstractDaoImpl<Document> implements DocumentDao {
    private static final int BATCH_SIZE = 500;

    @Override
    @Transactional(readOnly = true)
    public Set<Integer> findExistingDocumentNos(Collection<Integer> documentNos) {
        if (documentNos == null || documentNos.isEmpty()) {
            return Set.of();
        }
        List<Integer> distinctIds = documentNos.stream().filter(Objects::nonNull).distinct().toList();
        Set<Integer> existing = new HashSet<>();
        for (var batch : Lists.partition(distinctIds, BATCH_SIZE)) {
            existing.addAll(entityManager.createQuery(
                            "select d.documentNo from Document d where d.documentNo in :ids", Integer.class)
                    .setParameter("ids", batch).getResultList());
        }
        return existing;
    }

    @Override
    public List<Document> findInboxDocuments(java.util.Collection<Integer> ids) {
        if (ids.isEmpty()) return List.of();
        return entityManager.createQuery("select d from Document d where d.documentNo in :ids", Document.class)
                .setParameter("ids", ids).getResultList();
    }


    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.DOCUMENTS);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.DOCUMENTS);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        CdsExportPatientTableReadSupport.requireLocalDocumentAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.DOCUMENTS, patient);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        CdsExportPatientTableReadSupport.requireLocalDocumentAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.DOCUMENTS, patient, afterId, limit);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.SortedMap<Integer, Integer> readCdsExportProgramRestrictions(int patient) {
        return CdsExportPatientTableReadSupport.documentProgramRestrictions(entityManager, patient);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportFileRows(int patient) {
        CdsExportPatientTableReadSupport.requireLocalDocumentAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.DOCUMENT_FILES, patient);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportFileRowsAfter(int patient, Long afterId, int limit) {
        CdsExportPatientTableReadSupport.requireLocalDocumentAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.DOCUMENT_FILES, patient, afterId, limit);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        CdsExportPatientTableReadSupport.requireLocalDocumentAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.DOCUMENTS, patient, rowId, column, offset, length);
    }

    /** Description candidates, newest first: the first page. Both pages bind every value. */
    private static final String DESCRIPTION_CANDIDATES_FIRST_PAGE =
            "SELECT d FROM Document d WHERE d.status != 'D' AND d.docdesc LIKE ?1"
            + " AND d.docdesc IS NOT NULL AND d.docdesc <> ''"
            + " ORDER BY d.documentNo DESC";

    /** Later description pages continue below the last document number scanned (?2). */
    private static final String DESCRIPTION_CANDIDATES_NEXT_PAGE =
            "SELECT d FROM Document d WHERE d.status != 'D' AND d.docdesc LIKE ?1"
            + " AND d.docdesc IS NOT NULL AND d.docdesc <> '' AND d.documentNo < ?2"
            + " ORDER BY d.documentNo DESC";

    public DocumentDaoImpl() {
        super(Document.class);
    }

    @Override
    public java.util.List<io.github.carlos_emr.carlos.commn.model.DocumentReview> findCurrentReviewRows(Integer documentNo) {
        return entityManager.createQuery("SELECT r FROM DocumentReview r WHERE r.documentNo = :id",
                io.github.carlos_emr.carlos.commn.model.DocumentReview.class).setParameter("id", documentNo).getResultList();
    }

    @Override
    public void retireCurrentReviewRows(Integer documentNo) {
        for (var review : findCurrentReviewRows(documentNo)) entityManager.remove(review);
        var document = entityManager.find(Document.class, documentNo);
        if (document != null) document.getReviews().clear();
    }

    @Override
    public void updatePageCount(Integer documentNo, int pageCount) {
        if (documentNo == null || documentNo <= 0 || pageCount <= 0) throw new IllegalArgumentException("Invalid document page count");
        int changed = entityManager.createQuery("update Document d set d.numberofpages=:pages where d.documentNo=:id and d.status<>:deleted")
                .setParameter("pages", pageCount).setParameter("id", documentNo).setParameter("deleted", 'D').executeUpdate();
        if (changed != 1) throw new IllegalStateException("Document is no longer available");
        // JPQL bulk updates invalidate the second-level cache but bypass managed
        // instances. Refresh under the acquired row lock so later flushes cannot
        // write the caller's pre-wait metadata/classification back over another edit.
        Document current = entityManager.find(Document.class, documentNo);
        if (current != null) entityManager.refresh(current);
    }

    @Override
    public Document findForPageMutation(Integer documentNo) {
        Document document = entityManager.find(Document.class, documentNo, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (document != null) entityManager.refresh(document, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        return document;
    }

    @Override
    public List<Object[]> getCtlDocsAndDocsByDemoId(Integer demoId, Module moduleName, DocumentType docType) {
        Query query = entityManager.createQuery("SELECT c, d FROM CtlDocument c, Document d WHERE c.id.module = ?1 AND c.id.documentNo = d.documentNo AND d.doctype = ?2 AND c.id.moduleId = ?3");
        query.setParameter(1, moduleName.name().toLowerCase());
        query.setParameter(2, docType.name().toLowerCase());
        query.setParameter(3, demoId);
        return query.getResultList();

    }

    @Override
    public List<Document> findActiveByDocumentNo(Integer demoId) {
        String sql = "SELECT d FROM Document d where d.documentNo = ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demoId);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findCtlDocsAndDocsByModuleDocTypeAndModuleId(Module module, DocumentType docType,
                                                                       Integer moduleId) {
        Query query = entityManager.createQuery("SELECT c, d FROM CtlDocument c, Document d WHERE c.id.module = ?1 AND c.id.documentNo = d.documentNo AND d.doctype = ?2 AND c.id.moduleId = ?3");
        query.setParameter(1, module.getName());
        query.setParameter(2, docType.getName());
        query.setParameter(3, moduleId);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findCtlDocsAndDocsByModuleAndModuleId(Module module, Integer moduleId) {
        Query query = entityManager.createQuery("SELECT c, d FROM CtlDocument c, Document d WHERE d.status = c.status AND d.status != 'D' AND c.id.documentNo = d.documentNo AND c.id.module = ?1 AND c.id.moduleId = ?2");
        query.setParameter(1, module.getName());
        query.setParameter(2, moduleId);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findDocsAndConsultDocsByConsultId(Integer consultationId) {
        Query query = entityManager.createQuery("SELECT d, cd FROM Document d, ConsultDocs cd WHERE d.documentNo = cd.documentNo AND cd.requestId = ?1 AND cd.docType = ?2 AND cd.deleted IS NULL");
        query.setParameter(1, consultationId);
        query.setParameter(2, ConsultDocs.DOCTYPE_DOC);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findDocsAndEFormDocsByFdid(Integer fdid) {
        Query query = entityManager.createQuery("SELECT d, cd FROM Document d, EFormDocs cd WHERE d.documentNo = cd.documentNo AND cd.fdid = ?1 AND cd.docType = ?2 AND cd.deleted IS NULL");
        query.setParameter(1, fdid);
        query.setParameter(2, EFormDocs.DOCTYPE_DOC);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findDocsAndConsultResponseDocsByConsultId(Integer consultationId) {
        Query query = entityManager.createQuery("SELECT d, crd FROM Document d, ConsultResponseDoc crd WHERE d.documentNo = crd.documentNo AND crd.responseId = ?1 AND crd.docType = 'D' AND crd.deleted IS NULL");
        query.setParameter(1, consultationId);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findCtlDocsAndDocsByDocNo(Integer documentNo) {
        Query query = entityManager.createQuery("SELECT d, c FROM Document d, CtlDocument c WHERE c.id.documentNo = d.documentNo AND c.id.documentNo = ?1 ORDER BY d.observationdate DESC, d.updatedatetime DESC");
        query.setParameter(1, documentNo);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findCtlDocsAndDocsByModuleCreatorResponsibleAndDates(Module module, String providerNo,
                                                                               String responsible, Date from, Date to, boolean unmatchedDemographics) {
        String sql = "SELECT d, c FROM Document d, CtlDocument c WHERE c.documentNo = d.documentNo AND c.module= ?1 AND d.doccreator = ?2 AND d.responsible = ?3 AND d.updatedatetime >= ?4 AND d.updatedatetime <= ?5";
        if (unmatchedDemographics) {
            sql += " AND c.id.moduleId = -1 ";
        }
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, module.getName());
        query.setParameter(2, providerNo);
        query.setParameter(3, responsible);
        query.setParameter(4, from);
        query.setParameter(5, to);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findConstultDocsDocsAndProvidersByModule(Module module, Integer moduleId) {
        Query query = entityManager.createQuery("SELECT d, p, c FROM Document d, Provider p, CtlDocument c WHERE d.doccreator = p.providerNo AND d.id = c.id.documentNo AND (d.status IS NULL OR d.status <> 'D') AND (c.status IS NULL OR c.status <> 'D') AND c.id.module = ?1 AND c.id.moduleId = ?2");
        query.setParameter(1, module.getName());
        query.setParameter(2, moduleId);
        return query.getResultList();
    }

    @Override
    public Integer findMaxDocNo() {
        String sql = "select max(d.documentNo) from Document d";
        Query query = entityManager.createQuery(sql);
        List<Object> o = query.getResultList();
        if (o.isEmpty()) {
            return 0;
        }
        Object r = o.get(0);
        if (r == null) {
            return 0;
        }
        return (Integer) r;
    }

    @Override
    public Document getDocument(String documentNo) {
        Integer id = null;
        try {
            id = Integer.parseInt(documentNo);
        } catch (NumberFormatException e) {
            // ignore
            return null;
        }
        return find(id);
    }

    @SuppressWarnings("unchecked")
    @Override
    public Demographic getDemoFromDocNo(String docNo) {// return null if no demographic linked to this document
        Demographic d = null;
        Integer id = null;
        try {
            id = Integer.parseInt(docNo);
        } catch (NumberFormatException e) {
            // ignore
            return null;
        }

        String q = "select d from Demographic d, CtlDocument c where c.id.module='demographic'"
                + " and c.id.moduleId != -1 and c.id.moduleId=d.demographicNo and c.id.documentNo=?1 ";

        Query query = entityManager.createQuery(q);
        query.setParameter(1, id);

        List<Demographic> rs = query.getResultList();
        if (rs.size() > 0)
            d = rs.get(0);
        return d;
    }

    @Override
    public int getNumberOfDocumentsAttachedToAProviderDemographics(String providerNo, Date startDate, Date endDate) {
        Query query = entityManager.createNativeQuery(
                "select count(*) from ctl_document c, demographic d, document doc where c.module_id = d.demographic_no and c.document_no = doc.document_no   and d.provider_no = ?1 and doc.observationdate >= ?2 and doc.observationdate <= ?3 ");
        query.setParameter(1, providerNo);
        query.setParameter(2, new Timestamp(startDate.getTime()));
        query.setParameter(3, new Timestamp(endDate.getTime()));
        Number result = (Number) query.getSingleResult();
        if (result == null)
            return 0;
        return result.intValue();
    }

    @Override
    public void subtractPages(String documentNo, Integer i) {
        Document doc = getDocument(documentNo);
        if (doc != null) {
            doc.setNumberofpages(doc.getNumberofpages() - i);
            merge(doc);
        }
    }

    /**
     * Finds all documents for the specified demographic id
     *
     * @param demoNo
     */
    @Override
    public List<Document> findByDemographicId(String demoNo) {
        Integer id = null;
        try {
            id = Integer.parseInt(demoNo);
        } catch (NumberFormatException e) {
            // ignore
            return new ArrayList<Document>();
        }
        Query query = entityManager.createQuery(
                "SELECT DISTINCT d FROM Document d, CtlDocument c WHERE d.status = c.status AND d.status != 'D' AND c.id.documentNo=d.documentNo AND "
                        + "c.id.module='demographic' AND c.id.moduleId = ?1");
        query.setParameter(1, id);

        List<Document> result = query.getResultList();
        return result;
    }

    /**
     * @param module
     * @param moduleid
     * @param docType
     * @param includePublic
     * @param includeDeleted
     * @param includeActive
     * @return Returns a list containing array with CtlDocument and Document pairs
     * in the corresponding order.
     * @Deprecated Chop-chop. Please don't ask what this spagehtti does, better
     * don't use it.
     */
    @SuppressWarnings("unchecked")
    @Deprecated
    @Override
    public List<Object[]> findDocuments(String module, String moduleid, String docType, boolean includePublic,
                                        boolean includeDeleted, boolean includeActive, EDocSort sort, Date since) {
        Map<String, Object> params = new HashMap<String, Object>();

        Integer moduleIdInt = null;
        try {
            if (moduleid == null) {
                throw new IllegalArgumentException("moduleid cannot be null");
            }
            
            String cleanedModuleId = moduleid.trim();
            if (cleanedModuleId.isEmpty()) {
                throw new IllegalArgumentException("moduleid cannot be empty");
            }

            moduleIdInt = Integer.valueOf(cleanedModuleId);
            if (moduleIdInt <= 0) {
                throw new IllegalArgumentException("moduleid must be positive");
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("moduleid must be a valid integer, but got:" + moduleid, e);
        }

        List<String> modules = EDocUtil.getModulesForQuery(module);
        StringBuilder buf = new StringBuilder("SELECT DISTINCT c, d " +
                "FROM Document d, CtlDocument c " +
                "WHERE c.id.documentNo = d.id AND c.id.module IN :modules");
        params.put("modules", modules);

        boolean isShowingAllDocuments = docType == null || docType.equals("all") || docType.length() == 0;

        if (includePublic) {
            if (isShowingAllDocuments) {
                buf.append(" AND d.public1 = 1");
            } else {
                buf.append(" AND d.public1 = 1 AND d.doctype = :doctype");
                params.put("doctype", docType);
            }
        } else {
            if (isShowingAllDocuments) {
                buf.append(" AND c.id.moduleId = :moduleId AND d.public1 = 0");
                params.put("moduleId", moduleIdInt);
            } else {
                buf.append(" AND c.id.moduleId = :moduleId AND d.public1 = 0 AND d.doctype = :doctype");
                params.put("doctype", docType);
                params.put("moduleId", moduleIdInt);
            }
        }

        if (includeDeleted) {
            buf.append(" AND d.status = 'D'");
        } else if (includeActive) {
            buf.append(" AND d.status != 'D'");
        }

        if (since != null) {
            buf.append(" AND d.updatedatetime > :updatedatetime ");
            params.put("updatedatetime", since);
        }

        buf.append(" ORDER BY ").append(sort.getValue());

        Query query = entityManager.createQuery(buf.toString());
        for (String key : params.keySet()) {
            Object val = params.get(key);
            query.setParameter(key, val);
        }
        List<Object[]> result = query.getResultList();
        return result;

    }

    /**
     * @return results ordered by updatedatetime
     */
    @Override
    public List<Document> findByUpdateDateAndId(Date after, int afterId, int limit) {
        var query = entityManager.createQuery("""
                select x from Document x
                where x.updatedatetime > :after
                  or (x.updatedatetime = :after and x.documentNo > :afterId)
                order by x.updatedatetime, x.documentNo
                """, Document.class);
        query.setParameter("after", after);
        query.setParameter("afterId", afterId);
        setLimit(query, limit);
        return query.getResultList();
    }

    @Override
    public List<Document> findByUpdateDate(Date updatedAfterThisDateExclusive, int itemsToReturn) {
        String sql = "select x from Document x where x.updatedatetime>?1 order by x.updatedatetime";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, updatedAfterThisDateExclusive);
        setLimit(query, itemsToReturn);

        @SuppressWarnings("unchecked")
        List<Document> documents = query.getResultList();
        return documents;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Document> findByDemographicUpdateDate(Integer demographicId, Date updatedAfterThisDateInclusive) {
        String sql = "select d from "
                + modelClass.getSimpleName()
                + " d, CtlDocument c "
                + "where c.id.documentNo=d.documentNo "
                + "and c.id.module LIKE 'demographic' "
                + "AND c.id.moduleId = ?1 "
                + "and d.updatedatetime >= ?2";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicId);
        query.setParameter(2, updatedAfterThisDateInclusive);
        List<Document> documents = query.getResultList();
        if (documents == null) {
            documents = Collections.emptyList();
        }
        return documents;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Document> findByDemographicUpdateAfterDate(Integer demographicId, Date updatedAfterThisDate) {
        String sql = "select d from "
                + modelClass.getSimpleName()
                + " d, CtlDocument c "
                + "where c.id.documentNo=d.documentNo "
                + "and c.id.module LIKE 'demographic' "
                + "AND c.id.moduleId = ?1 "
                + "and d.updatedatetime > ?2";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicId);
        query.setParameter(2, updatedAfterThisDate);
        List<Document> documents = query.getResultList();
        if (documents == null) {
            documents = Collections.emptyList();
        }
        return documents;
    }

    /**
     * @return results ordered by updatedatetime
     */
    @Override
    public List<Document> findByProgramProviderDemographicUpdateDate(Integer programId, String providerNo,
                                                                     Integer demographicId, Date updatedAfterThisDateExclusive, int itemsToReturn) {
        return findByProgramProviderDemographicUpdateDateAndId(programId, providerNo, demographicId,
                updatedAfterThisDateExclusive, Integer.MAX_VALUE, itemsToReturn);
    }

    @Override
    public List<Document> findByProgramProviderDemographicUpdateDateAndId(Integer programId, String providerNo,
            Integer demographicId, Date after, int afterId, int limit) {
        var query = entityManager.createQuery("""
                select d from Document d, CtlDocument c
                where c.id.documentNo = d.documentNo and c.id.module = 'demographic'
                  and c.id.moduleId = :demographicId
                  and (d.programId = :programId or d.programId is null or d.programId = -1)
                  and d.doccreator = :providerNo
                  and (d.updatedatetime > :after or (d.updatedatetime = :after and d.documentNo > :afterId))
                order by d.updatedatetime, d.documentNo
                """, Document.class);
        query.setParameter("demographicId", demographicId);
        query.setParameter("programId", programId);
        query.setParameter("providerNo", providerNo);
        query.setParameter("after", after);
        query.setParameter("afterId", afterId);
        setLimit(query, limit);
        return query.getResultList();
    }

    // for integrator
    @Override
    public List<Integer> findDemographicIdsSince(Date since) {

        String sql = "SELECT DISTINCT c.id.moduleId "
                + "FROM Document d, CtlDocument c WHERE c.id.documentNo=d.documentNo AND c.id.module='demographic'";

        if (since != null) {
            sql += " AND d.updatedatetime > ?1";
        }

        Query query = entityManager.createQuery(sql);

        if (since != null) {
            query.setParameter(1, since);
        }
        @SuppressWarnings("unchecked")
        List<Integer> resultDocs = query.getResultList();

        return resultDocs;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Document> findByDoctype(String docType) {
        Query query = entityManager
                .createQuery("SELECT d FROM Document d WHERE d.doctype = ?1 AND d.status = 'A'");
        query.setParameter(1, docType);
        return query.getResultList();
    }

    @Override
    public List<Document> findByDoctypeAndProviderNo(String docType, String provider_no, Integer isPublic) {
        Query query = entityManager.createQuery(
                "SELECT d FROM Document d WHERE d.doctype = ?1 AND d.status = 'A' and d.doccreator=?2 and d.public1=?3 ORDER BY updatedatetime DESC");
        query.setParameter(1, docType);
        query.setParameter(2, provider_no);
        query.setParameter(3, isPublic);

        return query.getResultList();

    }

    @Override
    public List<Document> findByDemographicAndDoctype(int demographicId, DocumentType documentType) {
        Query query = entityManager.createNativeQuery(
                "SELECT d.* FROM document d, ctl_document c WHERE c.document_no = d.document_no AND d.doctype = ?1 AND d.status NOT LIKE 'D' AND c.module LIKE 'demographic' AND c.module_id = ?2",
                Document.class);
        query.setParameter(1, documentType.getName());
        query.setParameter(2, demographicId);

        @SuppressWarnings("unchecked")
        List<Document> results = query.getResultList();

        if (results == null) {
            results = Collections.emptyList();
        }

        return results;
    }

    @Override
    public List<Document> findActiveByDemographicId(int demographicId) {
        return findActiveByDemographicId(demographicId, null, 0);
    }

    @Override
    public List<Document> findActiveByDemographicId(int demographicId, Integer beforeDocumentNo, int limit) {
        if (demographicId <= 0 || (beforeDocumentNo != null && beforeDocumentNo <= 0)) {
            return Collections.emptyList();
        }
        // Match the two live ownership sources used by DocumentReference reads. IN keeps a
        // document with both links on a single page, without DISTINCT over the document body.
        String jpql = """
                SELECT d FROM Document d
                WHERE d.status NOT IN ('D', 'd') AND d.documentNo IN (
                    SELECT c.id.documentNo FROM CtlDocument c
                    WHERE c.id.module = 'demographic' AND c.id.moduleId = :demographicId
                      AND (c.status IS NULL OR c.status NOT IN ('D', 'd'))
                    UNION ALL
                    SELECT r.labNo FROM PatientLabRouting r
                    WHERE r.labType = 'DOC' AND r.demographicNo = :demographicId
                )
                """
                + (beforeDocumentNo != null ? "AND d.documentNo < :beforeDocumentNo " : "")
                + "ORDER BY d.documentNo DESC";
        jakarta.persistence.TypedQuery<Document> query = entityManager.createQuery(jpql, Document.class);
        query.setParameter("demographicId", demographicId);
        if (beforeDocumentNo != null) {
            query.setParameter("beforeDocumentNo", beforeDocumentNo);
        }
        if (limit > 0) {
            query.setMaxResults(limit);
        }
        return query.getResultList();
    }

    /** Raw legacy DAO lookup; callers remain responsible for clinical authorization. */
    public List<String> findDocumentDescriptions(String keyword) {
        if (keyword == null) {
            keyword = "%";
        }
        String jpql = "SELECT d.docdesc FROM Document d WHERE d.status != 'D' AND d.docdesc LIKE ?1 AND d.docdesc IS NOT NULL AND d.docdesc <> '' GROUP BY d.docdesc ORDER BY MAX(d.documentNo) DESC";
        Query query = entityManager.createQuery(jpql);
        query.setParameter(1, keyword);
        query.setMaxResults(20);
        return query.getResultList();
    }

    /** Newest-first candidate pages; authorization and distinct-result limits belong to the caller. */
    @Override
    public List<Document> findDocumentDescriptionCandidates(String keyword, Integer beforeDocumentNo, int limit) {
        if (limit <= 0 || limit > 100 || (beforeDocumentNo != null && beforeDocumentNo <= 0)) {
            throw new IllegalArgumentException("Invalid document description page");
        }
        Query query = beforeDocumentNo == null
                ? entityManager.createQuery(DESCRIPTION_CANDIDATES_FIRST_PAGE)
                : entityManager.createQuery(DESCRIPTION_CANDIDATES_NEXT_PAGE);
        query.setParameter(1, keyword == null ? "%" : keyword);
        if (beforeDocumentNo != null) query.setParameter(2, beforeDocumentNo);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    @Override
    public Document findByDemographicAndFilename(int demographicId, String fileName) {
        Query query = entityManager.createNativeQuery(
                "SELECT d.* FROM document d, ctl_document c WHERE c.document_no = d.document_no AND d.docfilename = ?1 AND d.status NOT LIKE 'D' AND c.module LIKE 'demographic' AND c.module_id = ?2",
                Document.class);
        query.setParameter(1, fileName);
        query.setParameter(2, demographicId);

        return getSingleResultOrNull(query);
    }

    /**
     * Returns lightweight document list DTOs for a demographic number.
     *
     * <p>Uses {@code c.id.documentNo}, {@code c.id.module}, {@code c.id.moduleId} to
     * traverse the {@code @EmbeddedId} on {@code CtlDocument}. Active (non-deleted)
     * documents only.</p>
     *
     * @param demographicNo Integer the patient demographic number
     * @return List&lt;DocumentListItemDTO&gt; ordered by observation date descending
     * @since 2026-04-11
     */
    @Override
    public List<DocumentListItemDTO> findDocumentDTOsByDemographicNo(Integer demographicNo) {
        Query query = entityManager.createQuery("""
                SELECT NEW io.github.carlos_emr.carlos.documentManager.dto.DocumentListItemDTO(
                    d.documentNo, d.doctype, d.docClass, d.docSubClass, d.docdesc,
                    d.docfilename, d.doccreator, d.responsible, d.source, d.status,
                    d.contenttype, d.contentdatetime, d.observationdate, d.reviewer,
                    d.reviewdatetime, d.numberofpages, d.appointmentNo, d.abnormal, d.cdsContentPrecision)
                FROM Document d
                WHERE d.documentNo IN (
                    SELECT c.id.documentNo FROM CtlDocument c
                    WHERE c.id.module = 'demographic' AND c.id.moduleId = :demoNo)
                AND d.status != 'D'
                ORDER BY d.observationdate DESC
                """);
        query.setParameter("demoNo", demographicNo);
        return query.getResultList();
    }
}
