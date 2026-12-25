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


package io.github.carlos_emr.carlos.commn.dao.forms;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.hibernate.Session;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.model.FormBooleanValue;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;

import io.github.carlos_emr.carlos.form.model.FormRourke2020Constants;
import io.github.carlos_emr.carlos.form.LegacyRourkeRevision;
import jakarta.persistence.Query;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

@Repository
public class Rourke2020Dao extends AbstractDaoImpl<FormRourke2020> {

    public Rourke2020Dao() {
        super(FormRourke2020.class);
    }

    @SuppressWarnings("unchecked")
    public List<FormRourke2020> findAllDistinctForms(Integer demographicNo) {
        String sql = "select frm from FormRourke2020 frm where frm.demographicNo = ?1 and frm.id "
                + "= (select max(frm2.id) from FormRourke2020 frm2 where frm2.formCreated "
                + "= frm.formCreated and frm2.demographicNo = frm.demographicNo)";
        Query query = entityManager.createQuery(sql);
        query = query.setParameter(1, demographicNo);
        return query.getResultList();
    }

    /** The legacy entity omits archived. Archiving the newest row must not reactivate an older revision. */
    public boolean isLatestActiveRevision(int patient, int revision) {
        return !entityManager.createNativeQuery("""
                SELECT ID FROM formRourke2020
                 WHERE demographic_no = :patient AND ID = :revision AND archived = 0
                   AND ID = (SELECT MAX(ID) FROM formRourke2020 WHERE demographic_no = :patient)
                """)
                .setParameter("patient", patient)
                .setParameter("revision", revision)
                .getResultList().isEmpty();
    }

    /** A boxed ID must load the same recorded choices as a primitive ID. */
    @Override
    public FormRourke2020 find(int id) {
        return find(Integer.valueOf(id));
    }

    @Override
    public FormRourke2020 find(Object id) {
        // get form
        FormRourke2020 form = super.find(id);
        if (form == null) return null;

        // set boolean fields from FormBooleanValues
        FormBooleanValueDao formBooleanValueDao = SpringUtils.getBean(FormBooleanValueDao.class);
        form.setBooleanValueMap(formBooleanValueDao.findRourkeChoices(form));

        return form;
    }

    /** Lock, merge and append in a single Spring transaction, including every batch of child rows. */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public int appendRevision(FormRourke2020 draft, Properties posted) {
        int sourceId = entityManager.unwrap(Session.class).doReturningWork(connection ->
                LegacyRourkeRevision.lockSource(connection, draft, posted.getProperty("formId")));
        SpringUtils.getBean(OriginalFormTable.class).requireWritable(FormRourke2020.FORM_TABLE);
        FormRourke2020 source = sourceId == 0 ? null : find(sourceId);
        draft.preserveBooleanValues(posted, id -> id == sourceId ? source : null,
                FormRourke2020Constants.BOOLEAN_FIELD_NAMES, FormRourke2020Constants.BOOLEAN_FIELD_SUFFIXES);
        if (source != null) LegacyRourkeRevision.retain2020Fields(source, draft);
        return saveEntity(draft).getId();
    }

    @Override
    public FormRourke2020 saveEntity(FormRourke2020 form) {
        // save FormRourke2020 object
        form = super.saveEntity(form);

        // get boolean fields and persist them:
        for (FormBooleanValue value : form.getBooleanValueMap().values()) {
            value.getId().setFormId(form.getId());
            value.getId().setFormName(FormRourke2020.FORM_TABLE);
        }
        FormBooleanValueDao formBooleanValueDao = SpringUtils.getBean(FormBooleanValueDao.class);
        // A flush every 25 rows alone is not JDBC batching. Scope the batch size to
        // this save and restore it because the session is shared with other DAOs.
        Session session = entityManager.unwrap(Session.class);
        Integer previousBatchSize = session.getJdbcBatchSize();
        try {
            session.setJdbcBatchSize(50);
            formBooleanValueDao.batchPersistAtomically(new ArrayList<>(form.getBooleanValueMap().values()), 50);
        } finally {
            session.setJdbcBatchSize(previousBatchSize);
        }
        return form;
    }
}
