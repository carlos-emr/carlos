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

import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;
import org.hibernate.dialect.H2Dialect;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.springframework.stereotype.Repository;

@Repository
public class CaseManagementTmpSaveDaoImpl extends AbstractDaoImpl<CaseManagementTmpSave> implements CaseManagementTmpSaveDao {

    private static final String NOTE_TAG_REGEXP = "^\\[[[:digit:]]{2}-[[:alpha:]]{3}-[[:digit:]]{4} \\.\\: [^]]*\\][[:space:]]+$";

    public CaseManagementTmpSaveDaoImpl() {
        super(CaseManagementTmpSave.class);
    }

    @Override
    public boolean supportsTransactionalNoteSave() {
        var factory = entityManager.getEntityManagerFactory().unwrap(SessionFactoryImplementor.class);
        if (factory.getJdbcServices().getDialect() instanceof H2Dialect) return true;

        // An adopted OSCAR database can retain MyISAM tables despite the InnoDB baseline.
        Number tables = (Number) entityManager.createNativeQuery("""
                SELECT COUNT(*) FROM information_schema.TABLES
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE' AND ENGINE = 'InnoDB'
                   AND TABLE_NAME IN ('casemgmt_tmpsave', 'casemgmt_note')
                """).getSingleResult();
        return tables.intValue() == 2;
    }

    @Override
    public int removeCaptured(Integer id) {
        if (id == null || id <= 0) return 0;
        // The request may still hold this row in its first-level cache after another
        // transaction replaced it. Detach only this identity before the bulk delete,
        // so a missing row is a normal zero count rather than a stale entity failure.
        CaseManagementTmpSave captured = entityManager.getReference(CaseManagementTmpSave.class, id);
        entityManager.detach(captured);
        return entityManager.createQuery("DELETE FROM CaseManagementTmpSave draft WHERE draft.id = :id")
                .setParameter("id", id).executeUpdate();
    }

    @Override
    public List<CaseManagementTmpSave> findInProgram(String providerNo, Integer demographicNo, Integer programId) {
        return entityManager.createQuery("""
                select draft from CaseManagementTmpSave draft where draft.providerNo = :provider
                and draft.demographicNo = :patient and draft.programId = :program order by draft.id
                """, CaseManagementTmpSave.class)
                .setParameter("provider", providerNo).setParameter("patient", demographicNo)
                .setParameter("program", programId).getResultList();
    }

    @Override
    public CaseManagementTmpSave find(String providerNo, Integer demographicNo, Integer programId) {
        Query query = entityManager.createQuery("SELECT x FROM CaseManagementTmpSave x WHERE x.providerNo = ?1 and x.demographicNo=?2 and x.programId = ?3 order by x.updateDate DESC");
        query.setParameter(1, providerNo);
        query.setParameter(2, demographicNo);
        query.setParameter(3, programId);

        return this.getSingleResultOrNull(query);
    }

    @Override
    public CaseManagementTmpSave find(String providerNo, Integer demographicNo, Integer programId, Date date) {
        Query query = entityManager.createQuery("SELECT x FROM CaseManagementTmpSave x WHERE x.providerNo = ?1 and x.demographicNo=?2 and x.programId = ?3 and x.updateDate >= ?4 order by x.updateDate DESC");
        query.setParameter(1, providerNo);
        query.setParameter(2, demographicNo);
        query.setParameter(3, programId);
        query.setParameter(4, date);

        return this.getSingleResultOrNull(query);
    }

    @Override
    public CaseManagementTmpSave findClinicDraft(String providerNo, Integer demographicNo, Date since) {
        Query query = since == null ? entityManager.createQuery("""
                select draft from CaseManagementTmpSave draft
                where draft.providerNo = :provider and draft.demographicNo = :patient
                order by case when draft.programId = 0 then 0 else 1 end, draft.updateDate desc, draft.id desc
                """) : entityManager.createQuery("""
                select draft from CaseManagementTmpSave draft
                where draft.providerNo = :provider and draft.demographicNo = :patient and draft.updateDate >= :since
                order by case when draft.programId = 0 then 0 else 1 end, draft.updateDate desc, draft.id desc
                """);
        query.setParameter("provider", providerNo);
        query.setParameter("patient", demographicNo);
        if (since != null) query.setParameter("since", since);
        return getSingleResultOrNull(query);
    }

    @Override
    public List<CaseManagementTmpSave> findClinicDrafts(String providerNo, Integer demographicNo) {
        return entityManager.createQuery("""
                select draft from CaseManagementTmpSave draft
                where draft.providerNo = :provider and draft.demographicNo = :patient
                order by case when draft.programId = 0 then 0 else 1 end, draft.updateDate desc, draft.id desc
                """, CaseManagementTmpSave.class)
                .setParameter("provider", providerNo).setParameter("patient", demographicNo).getResultList();
    }

    @Override
    public boolean noteHasContent(Integer id) {
        Query query = entityManager.createNativeQuery("SELECT * FROM casemgmt_tmpsave x WHERE x.id = ?1 and x.note  NOT REGEXP ?2 order by x.update_date DESC", CaseManagementTmpSave.class);

        query.setParameter(1, id);
        query.setParameter(2, NOTE_TAG_REGEXP);

        return (this.getSingleResultOrNull(query) != null);
    }

    @Override
    public int removeOwnedDraft(int id, String provider, int patient, Integer program) {
        Query query = program == null ? entityManager.createQuery("""
                delete from CaseManagementTmpSave draft where draft.id = :id
                and draft.providerNo = :provider and draft.demographicNo = :patient
                """) : entityManager.createQuery("""
                delete from CaseManagementTmpSave draft where draft.id = :id
                and draft.providerNo = :provider and draft.demographicNo = :patient and draft.programId = :program
                """).setParameter("program", program);
        return query.setParameter("id", id).setParameter("provider", provider).setParameter("patient", patient)
                .executeUpdate();
    }
}
