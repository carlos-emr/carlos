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
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.eform.service;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.EFormMeasurement;
import io.github.carlos_emr.carlos.eform.EFormStampSigner;
import io.github.carlos_emr.carlos.eform.EFormSubmission;
import io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.CopySource;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerMeasurementPersister;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctValidation;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Stores a filled-in eForm and what it writes into the chart. */
@Service
public class EFormSubmissionService {

    /** The records that the user has attached, by their kind. */
    public record Attachments(List<String> documents, List<String> labs, List<String> forms, List<String> eForms,
            List<String> hospitalReports) {
    }

    /**
     * A form that is ready to be stored.
     *
     * @param formId its number in the library
     * @param readings the measurements that the user has entered in it
     * @param source the stored form that it was copied from, or {@code null}
     */
    public record FilledEForm(EForm form, EFormSubmission submission, int formId, int patient,
            List<EFormMeasurement> readings, Attachments attachments, CopySource source) {
    }

    private final EformDataManager storedForms;
    private final DocumentAttachmentManager attachments;
    private final EFormDataDao formRows;
    private final EFormValueDao values;
    private final MeasurementTypeDao measurementTypes;
    private final HealthTrackerMeasurementPersister measurements;

    public EFormSubmissionService(EformDataManager storedForms, DocumentAttachmentManager attachments,
            EFormDataDao formRows, EFormValueDao values, MeasurementTypeDao measurementTypes,
            HealthTrackerMeasurementPersister measurements) {
        this.storedForms = storedForms;
        this.attachments = attachments;
        this.formRows = formRows;
        this.values = values;
        this.measurementTypes = measurementTypes;
        this.measurements = measurements;
    }

    /**
     * Stores the form with its values, its measurements and its attachments, or nothing.
     *
     * @param begun is called once within the transaction, before the first write: from here on a failure can mean that the
     *              form is stored
     * @return the number of the stored form
     */
    @Transactional
    public int store(LoggedInInfo user, FilledEForm filled, Runnable begun) {
        begun.run();
        String provider = user.getLoggedInProviderNo();
        for (EFormMeasurement reading : filled.readings()) {
            store(reading, filled.patient(), provider);
        }
        String[] labs = filled.attachments().labs().toArray(String[]::new);
        var retained = attachments.prepareLabCopy(user, filled.source(), filled.patient(), filled.formId(), labs);
        int fdid = storedForms.saveEformData(user, filled.form());
        retained.forEach(marker -> marker.copyTo(fdid));
        EFormUtil.addEFormValues(filled.submission().names(), filled.submission().values(), fdid, filled.formId(),
                filled.patient());
        attach(user, DocumentType.DOC, filled.attachments().documents(), filled.patient(), fdid);
        attach(user, DocumentType.LAB, filled.attachments().labs(), filled.patient(), fdid);
        attach(user, DocumentType.FORM, filled.attachments().forms(), filled.patient(), fdid);
        attach(user, DocumentType.EFORM, filled.attachments().eForms(), filled.patient(), fdid);
        attach(user, DocumentType.HRM, filled.attachments().hospitalReports(), filled.patient(), fdid);
        return fdid;
    }

    private void attach(LoggedInInfo user, DocumentType kind, List<String> records, int patient, int fdid) {
        attachments.attachToEForm(user, kind, records.toArray(String[]::new), user.getLoggedInProviderNo(), fdid, patient);
    }

    /** Never guesses a unit and never takes a reading without the rule of its type. */
    private void store(EFormMeasurement reading, int patient, String provider) {
        String type = reading.type();
        List<MeasurementType> types = type.isBlank() || !reading.dateObserved().matches("\\d{4}-\\d{2}-\\d{2}") ? List.of()
                : measurementTypes.findByType(type);
        var rules = types.size() == 1 ? new EctValidation().rulesOf(types) : null;
        if (rules == null || rules.isEmpty()) {
            throw new EFormMeasurement.InvalidReading(type);
        }
        var entry = new HealthTrackerEntry(types.getFirst().getType(), type, type,
                Objects.toString(types.getFirst().getMeasuringInstruction(), ""), reading.value(), reading.comments(),
                reading.dateObserved(), false);
        if (!measurements.persist(entry, patient, provider, 0, rules).valid()) {
            throw new EFormMeasurement.InvalidReading(type);
        }
    }

    /**
     * Writes what the template of the form asks for: notes, documents, preventions, messages, ticklers and requests for
     * consultations. All of it or nothing, and only once for a stored form, because a second call writes everything again.
     *
     * @param program where the notes belong to
     */
    @Transactional
    public void writeIntoTheChart(LoggedInInfo user, FilledEForm filled, int fdid, String program, String contextPath) {
        EFormUtil.writeEformTemplate(user, filled.submission().names(), filled.submission().values(), filled.form(),
                String.valueOf(fdid), program, contextPath);
    }

    /**
     * Whose stamp the form may show: that of the user, or the one of the stored form that it was copied from.
     *
     * @param source comes from the session, never from the request
     */
    @Transactional(readOnly = true)
    public String verifiedSigner(String requested, String user, CopySource source, int formId, int patient) {
        if (source == null || requested == null || requested.isBlank() || requested.equals(user)) {
            return EFormStampSigner.verify(requested, user, null, null);
        }
        EFormData prior = formRows.find(source.fdid());
        if (prior == null || !Objects.equals(formId, prior.getFormId())
                || !Objects.equals(patient, prior.getDemographicId())) {
            throw new SecurityException("Invalid eForm signature source");
        }
        EFormValue stored = values.findByFormDataIdAndKey(source.fdid(), EFormStampSigner.FIELD);
        return EFormStampSigner.verify(requested, user, prior,
                stored != null && EFormStampSigner.FIELD.equals(stored.getVarName()) ? stored.getVarValue() : null);
    }
}
