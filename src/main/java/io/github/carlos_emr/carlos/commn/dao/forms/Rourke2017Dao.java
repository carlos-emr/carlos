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
import org.hibernate.Session;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.model.FormBooleanValue;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;

import io.github.carlos_emr.carlos.form.model.FormRourke2017Constants;
import io.github.carlos_emr.carlos.form.LegacyRourkeRevision;
import jakarta.persistence.Query;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;


@Repository
public class Rourke2017Dao extends AbstractDaoImpl<FormRourke2017> {

    public Rourke2017Dao() {
        super(FormRourke2017.class);
    }

    /** Select only the most recent revision for this chart, including records without a creation date. */
    public Integer latestRevision(int patient) {
        return entityManager.createQuery(
                        "select max(r.id) from FormRourke2017 r where r.demographicNo = :patient", Integer.class)
                .setParameter("patient", patient)
                .getSingleResult();
    }

    @SuppressWarnings("unchecked")
    public List<FormRourke2017> findAllDistinctForms(Integer demographicNo) {
        String sql = "select frm from FormRourke2017 frm where frm.demographicNo = ?1 and frm.id = (select max(frm2.id) from FormRourke2017 frm2 where frm2.formCreated = frm.formCreated and frm2.demographicNo = frm.demographicNo)";
        Query query = entityManager.createQuery(sql);
        query = query.setParameter(1, demographicNo);
        return query.getResultList();
    }

    /** The chart uses the primitive overload. Both lookups must load the transient answers. */
    @Override
    public FormRourke2017 find(int id) {
        return find((Object) id);
    }

    @Override
    public FormRourke2017 find(Object id) {
        FormRourke2017 form = super.find(id);
        if (form == null) {
            return null;
        }

        // set boolean fields from FormBooleanValues
        FormBooleanValueDao formBooleanValueDao = SpringUtils.getBean(FormBooleanValueDao.class);
        form.setBooleanValueMap(formBooleanValueDao.findRourkeChoices(form));

        return form;
    }


    /** Load only this chart's exact visit, including when the current editor is unavailable. */
    @Transactional(readOnly = true)
    public Map<String, String> supplementalNotes(int patient, int id) {
        return entityManager.unwrap(Session.class).doReturningWork(connection ->
                LegacyRourkeRevision.read2017Notes(connection, patient, id));
    }

    /** Lock, merge and append in a single Spring transaction, including every batch of child rows. */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public int appendRevision(FormRourke2017 draft, Properties posted) {
        Session session = entityManager.unwrap(Session.class);
        var locked = session.doReturningWork(connection -> LegacyRourkeRevision.lock2017(connection, draft, posted));
        SpringUtils.getBean(OriginalFormTable.class).requireWritable(FormRourke2017.FORM_TABLE);
        FormRourke2017 source = locked.source() == 0 ? null : find(locked.source());
        draft.preserveBooleanValues(posted, id -> id == locked.source() ? source : null,
                FormRourke2017Constants.BOOLEAN_FIELD_NAMES, FormRourke2017Constants.BOOLEAN_FIELD_SUFFIXES);
        if (source != null) LegacyRourkeRevision.retain2017Fields(source, draft);
        FormRourke2017 saved = saveEntity(draft);
        session.doWork(connection -> locked.appendNotes(connection, saved));
        return saved.getId();
    }

    public FormRourke2017 saveEntity(FormRourke2017 form) {
        // save FormRourke2017 object
        super.saveEntity(form);

        // get boolean fields and persist them:
        for (FormBooleanValue value : form.getBooleanValueMap().values()) {
            value.getId().setFormId(form.getId());
            value.getId().setFormName(FormRourke2017.FORM_TABLE);
        }
        FormBooleanValueDao formBooleanValueDao = SpringUtils.getBean(FormBooleanValueDao.class);
        formBooleanValueDao.batchPersistAtomically(new ArrayList(form.getBooleanValueMap().values()));
        return form;
    }
}
