/**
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

import java.util.Date;
import java.util.List;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.stereotype.Repository;

import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;

/**
 * @author jay gallagher
 */
@Repository
public class ProviderInboxRoutingDaoImpl extends AbstractDaoImpl<ProviderInboxItem> implements ProviderInboxRoutingDao {

    public ProviderInboxRoutingDaoImpl() {
        super(ProviderInboxItem.class);
    }

    @Override
    public boolean removeLinkFromDocument(String docType, Integer docId, String providerNo) {
        return CommonLabResultData.updateReportStatus(docId, providerNo, 'X', null, "DOC");
    }

    @Override
    public List<ProviderInboxItem> getProvidersWithRoutingForDocument(String docType, Integer docId) {
        Query query = entityManager
                .createQuery("select p from ProviderInboxItem p where p.labType = ?1 and p.labNo = ?2");
        query.setParameter(1, docType);
        query.setParameter(2, docId);

        @SuppressWarnings("unchecked")
        List<ProviderInboxItem> results = query.getResultList();

        return results;
    }

    @Override
    public boolean hasProviderBeenLinkedWithDocument(String docType, Integer docId, String providerNo) {
        Query query = entityManager.createQuery(
                "select p from ProviderInboxItem p where p.labType = ?1 and p.labNo = ?2 and p.providerNo=?3");
        query.setParameter(1, docType);
        query.setParameter(2, docId);
        query.setParameter(3, providerNo);

        @SuppressWarnings("unchecked")
        List<ProviderInboxItem> results = query.getResultList();

        return (results.size() > 0);
    }

    @Override
    public int howManyDocumentsLinkedWithAProvider(String providerNo) {
        Query query = entityManager.createQuery("select p from ProviderInboxItem p where p.providerNo=?1");
        query.setParameter(1, providerNo);

        @SuppressWarnings("unchecked")
        List<ProviderInboxItem> results = query.getResultList();

        return results.size();
    }

    @Override
    public long countLabsReceivedByProvider(String providerNo, Date start, Date exclusiveEnd) {
        if (providerNo == null || providerNo.isBlank() || start == null || exclusiveEnd == null || !start.before(exclusiveEnd)) {
            return 0;
        }

        // Match the inbox's received/created dates. The route timestamp changes on acknowledgement.
        // Lab numbers are unique only within a source, and there can be duplicate routes.
        long count = countReceived("""
                select count(distinct p.labNo) from ProviderInboxItem p
                join Hl7TextInfo info on info.labNumber = p.labNo
                join Hl7TextMessage m on m.id = p.labNo
                where p.providerNo = :provider and p.labType = 'HL7'
                and m.created >= :start and m.created < :end
                """, providerNo, start, exclusiveEnd);
        count += countReceived("""
                select count(distinct p.labNo) from ProviderInboxItem p
                join LabPatientPhysicianInfo info on info.id = p.labNo
                where p.providerNo = :provider and p.labType = 'CML'
                and info.lastUpdateDate >= :start and info.lastUpdateDate < :end
                """, providerNo, start, exclusiveEnd);
        // MDS stores only the message date.
        count += countReceived("""
                select count(distinct p.labNo) from ProviderInboxItem p
                join MdsMSH m on m.id = p.labNo
                where p.providerNo = :provider and p.labType = 'MDS'
                and m.dateTime >= :start and m.dateTime < :end
                """, providerNo, start, exclusiveEnd);
        if (LegacyLabInboxDao.hasPathNetTables(entityManager)) {
            count += countReceived("""
                    select count(distinct p.labNo) from ProviderInboxItem p
                    join Hl7Msh msh on msh.messageId = p.labNo
                    join Hl7Message m on m.id = p.labNo
                    where p.providerNo = :provider and p.labType = 'BCP'
                    and m.dateTime >= :start and m.dateTime < :end
                    """, providerNo, start, exclusiveEnd);
        }
        return count;
    }

    private long countReceived(String hql, String providerNo, Date start, Date exclusiveEnd) {
        return entityManager.createQuery(hql, Long.class)
                .setParameter("provider", providerNo)
                .setParameter("start", start)
                .setParameter("end", exclusiveEnd)
                .getSingleResult();
    }

    @Override
    public List<ProviderInboxItem> findDocumentsLinkedWithProvider(String docType, Integer docId, String providerNo) {
        Query query = entityManager.createQuery(
                "select p from ProviderInboxItem p where p.labType = ?1 and p.labNo = ?2 and p.providerNo=?3");
        query.setParameter(1, docType);
        query.setParameter(2, docId);
        query.setParameter(3, providerNo);

        @SuppressWarnings("unchecked")
        List<ProviderInboxItem> results = query.getResultList();

        return results;
    }

    /**
     * Adds lab results to the providers inbox
     *
     * @param providerNo Provider to add lab results to
     * @param labNo      Document id to be added to the inbox
     * @param labType    Type of the document to be added. Available document types
     *                   are defined in {@link LabResultData}
     *                   class.
     */
    // TODO Replace labType parameter with an enum
    @Override
    public void addToProviderInbox(String providerNo, Integer labNo, String labType) {
        try {
            addToProviderInboxStrict(providerNo, labNo, labType);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Provider inbox routing failed", e);
        }
    }

    /**
     * Adds the item to the recipient's inbox and follows the recipient's forwarding rules.
     *
     * <p>Only rules that apply to {@code labType} are followed, both for forwarding and for the
     * "file" status ({@link IncomingLabRules#appliesToLabType(String)}): a rule scoped to HL7 or
     * HRM must not route a document. Active rules are those with {@code archive = '0'}, as in
     * {@link IncomingLabRulesDao#findCurrentByProviderNo(String)}, which HRM routing and the lab
     * file-status lookup use. Forwarding chains are followed transitively; cycles terminate on
     * the visited set.</p>
     *
     * <p>The surrounding transaction owns all recipients; no partial forwarding is reported as
     * success.</p>
     */
    @SuppressWarnings("unchecked")
    @Override
    public void addToProviderInboxStrict(String providerNo, Integer labNo, String labType) {
        if (providerNo == null || providerNo.isBlank()) throw new IllegalArgumentException("Missing inbox recipient");
        java.util.ArrayDeque<String> pending = new java.util.ArrayDeque<>();
        java.util.Set<String> visited = new java.util.HashSet<>();
        pending.add(providerNo);
        while (!pending.isEmpty()) {
            String currentProvider = pending.removeFirst();
            if (!visited.add(currentProvider)) continue;
            boolean fileForMainProvider = false;
            Query rulesQuery = entityManager
                    .createQuery("FROM IncomingLabRules r WHERE r.archive = '0' AND r.providerNo = ?1");
            rulesQuery.setParameter(1, currentProvider);

            for (IncomingLabRules rules : (List<IncomingLabRules>) rulesQuery.getResultList()) {
                if (!rules.appliesToLabType(labType)) continue;
                String status = rules.getStatus();
                String frwdProvider = rules.getFrwdProviderNo();

                if (frwdProvider == null || frwdProvider.isBlank()) throw new IllegalArgumentException("Missing forwarding recipient");
                // "0" marks a filing preference without a forwarding destination.
                if (!"0".equals(frwdProvider)) pending.add(frwdProvider);
                if (status != null && status.equals("F"))
                    fileForMainProvider = true;
            }

            ProviderInboxItem p = new ProviderInboxItem();
            p.setProviderNo(currentProvider);
            p.setLabNo(labNo);
            p.setLabType(labType);
            p.setStatus(fileForMainProvider ? ProviderInboxItem.FILE : ProviderInboxItem.NEW);

            List<ProviderInboxItem> documentsLinkedWithProvider = findDocumentsLinkedWithProvider(labType, labNo, currentProvider);
            if (documentsLinkedWithProvider.isEmpty()) {
                persist(p);
            } else {
                ProviderInboxItem existingProviderInboxItem = documentsLinkedWithProvider.get(0);
                existingProviderInboxItem.setStatus(p.getStatus());
                merge(existingProviderInboxItem);
            }

        }
    }

}
