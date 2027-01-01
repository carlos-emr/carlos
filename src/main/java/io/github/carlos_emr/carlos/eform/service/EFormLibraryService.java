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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.service;

import java.util.Date;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.model.EForm;

/**
 * The forms of the eForm library. Patients' saved forms have a copy of their own, which nothing here changes.
 *
 * @since 2026-12-31
 */
@Service
@Transactional
public class EFormLibraryService {

    private final EFormDao forms;

    public EFormLibraryService(EFormDao forms) {
        this.forms = forms;
    }

    /**
     * What an administrator decides about a form of the library.
     *
     * @param showLatestFormOnly whether the chart shows only the newest saved form of a patient
     * @param patientIndependent whether the form is filled in without a patient
     * @param roleType           the role that a user needs besides the right to eForms; empty if none
     */
    public record Template(String name, String subject, String fileName, String html, boolean showLatestFormOnly,
            boolean patientIndependent, String roleType) {

        private void putInto(EForm form) {
            form.setFormName(name);
            form.setSubject(subject);
            if (StringUtils.isNotEmpty(fileName) || form.getId() == null) {
                form.setFileName(fileName);
            }
            form.setFormHtml(html);
            form.setShowLatestFormOnly(showLatestFormOnly);
            form.setPatientIndependent(patientIndependent);
            form.setRoleType(roleType);
        }
    }

    @Transactional(readOnly = true)
    public Optional<EForm> find(int id) {
        return Optional.ofNullable(forms.find(id));
    }

    @Transactional(readOnly = true)
    public boolean isNameUsedByAnother(String name, int id) {
        return forms.countFormsOtherThanSpecified(name, id) > 0;
    }

    public EForm add(Template template) {
        EForm form = new EForm();
        template.putInto(form);
        form.setCurrent(true);
        forms.persist(form);
        return form;
    }

    /** @return false if the library has a form of this name; then nothing is stored */
    public boolean addUnderNewName(Template template) {
        if (forms.findMaxIdForActiveForm(template.name()) != null) {
            return false;
        }
        add(template);
        return true;
    }

    /** @return the form as it is stored, or nothing if the library does not have it */
    public Optional<EForm> update(int id, Template template) {
        EForm form = forms.findForUpdate(id);
        if (form != null) {
            template.putInto(form);
            Date changed = new Date();
            form.setFormDate(changed);
            form.setFormTime(changed);
        }
        return Optional.ofNullable(form);
    }

    /** Takes a form out of the library or puts it back. It stays stored, because saved forms refer to it. */
    public void setCurrent(int id, boolean current) {
        EForm form = forms.findForUpdate(id);
        if (form != null) {
            form.setCurrent(current);
        }
    }

    /** Notes that a script of the form has failed. A form that is uploaded anew starts without the note. */
    public void markUnstable(int id) {
        EForm form = forms.findForUpdate(id);
        if (form != null) {
            form.setStable(false);
        }
    }
}
