/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 */

package io.github.carlos_emr.carlos.eform;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.common.base.Ascii;
import org.apache.commons.lang3.StringUtils;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.data.EFormSelectMarkup;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Creates, reads, revises and retires saved eForm instances ({@code eform_data} rows) for callers
 * that are not the browser save form, such as the REST API.
 *
 * <p><b>Saved instances are never rewritten.</b> The web UI never updates a saved row's content:
 * re-saving an opened eForm stores a new row. This service keeps that rule. A revision stores a
 * new row built from the template and the submitted values, and retires the row it replaces
 * ({@code status = 0}). Both happen in one transaction, so a revision either fully replaces the
 * old row or changes nothing. A delete also only retires the row, the same way
 * {@code RemEForm2Action} does. The prior content stays in the chart history and can be restored
 * from the deleted-eForms list.</p>
 *
 * <p><b>Content comes from values, not markup.</b> Callers send field values. The HTML is built
 * the same way {@code AddEForm2Action} builds it ({@link EForm#setValues}, {@link EForm#setAction()},
 * {@link EForm#setNowDateTime()}). Values are written through jsoup attribute and text setters, so
 * caller text is escaped and cannot add markup to the stored record. Only values the renderer
 * actually writes are accepted: each name must be one of the {@link #SETTABLE_INPUT_TYPES}, a
 * textarea or a select on the template, a number, slider, date or time must have the format its
 * input shows ({@link EFormInputValue}), a radio or select value must match one of its choices,
 * and a checkbox value must be the box's own {@code value} ({@code "on"} when it has none), as a
 * browser submits it. Anything else (an unknown name, a button, a password box) is refused rather
 * than stored as a value the form never shows. The one exception is a revision: a value the
 * template has no settable control or choice for, but which is exactly what the revised row stored
 * (a browser save keeps such values too), is carried forward as a value row, sent back or omitted,
 * unless the form would show a different choice. A blank value clears the template default in the
 * rendered form (a checkbox included; a slider cannot be cleared) but gets no {@code eform_values}
 * row. That is the same nonblank-only contract the browser save keeps for downstream readers; a
 * read reports such a clear as {@code ""} so it survives a round trip.</p>
 *
 * <p><b>What a save does, as the browser save does it.</b> A new instance gets the template's
 * {@code oscarDB=} prefill (patient and provider fields) for every field the caller does not send,
 * as the new-form page shows it before the clinician submits. Every save then runs the template's
 * chart writes ({@link EFormUtil#writeEformTemplate}: encounter and CPP notes, documents,
 * preventions, messages, ticklers, consultation requests), exactly once, in the same transaction.
 * A revision also takes over the instance's place in the chart: its attachments are copied to the
 * new row, and the consultation packets and eForms that attached the old row now attach the
 * revision. Fax, e-mail, PDF and eDoc handoffs are not part of this API.</p>
 *
 * <p><b>Authorization.</b> Each operation first needs the {@code _eform} right with no patient
 * attached, so a caller with no eForm rights cannot probe which fdids exist. It then checks the
 * same right for the patient the row belongs to, and the patient-record restrictions
 * ({@link SecurityInfoManager#isAllowedAccessToPatientRecord}). A template with a {@code roleType}
 * also needs {@code _eform.<roleType>}, the rule the patient eForm list uses to hide such forms.
 * Creating and revising need {@code w}, as the browser save does. A refusal for an existing
 * instance is an {@link InstanceAccessDeniedException}, which the REST layer answers exactly as it
 * answers a missing one; a refusal for the patient named in a create is answered exactly as a
 * patient that does not exist.</p>
 *
 * @since 2026-11-17
 */
@Service
public class EFormInstanceService {

    /** Audit content type the browser save writes for eForm data rows. */
    static final String AUDIT_CONTENT = "eform";

    /** Width of {@code eform_values.var_name}; a longer name fails on a strict server and is cut on others. */
    static final int FIELD_NAME_MAX_LENGTH = 255;

    /** Width of {@code eform_data.subject}. */
    static final int SUBJECT_MAX_LENGTH = 255;

    private static final String CONTROL_TEXTAREA = "textarea";
    private static final String CONTROL_SELECT = "select";
    private static final String CONTROL_CHECKBOX = "checkbox";
    private static final String CONTROL_RADIO = "radio";
    private static final String CHECKED = "checked";
    private static final String VALUE_ATTRIBUTE = "value";
    // Blank answers have no eform_values row. Keep their history with the saved
    // selections when the template no longer has the original blank option.
    private static final String CARRIED_BLANK = "data-carlos-carried-blank";

    private final SecurityInfoManager securityInfoManager;
    private final EformDataManager eformDataManager;
    private final EFormDao eFormDao;
    private final EFormDataDao eFormDataDao;
    private final EFormValueDao eFormValueDao;
    private final DemographicDao demographicDao;
    private final EFormDocsDao eFormDocsDao;
    private final ConsultDocsDao consultDocsDao;
    private final ConsultResponseDocDao consultResponseDocDao;
    private final EctProgramManager ectProgramManager;

    /** Retain the release constructor for callers that construct this service directly. */
    public EFormInstanceService(SecurityInfoManager securityInfoManager, EformDataManager eformDataManager,
                                EFormDao eFormDao, EFormDataDao eFormDataDao, EFormValueDao eFormValueDao,
                                DemographicDao demographicDao, EFormDocsDao eFormDocsDao,
                                ConsultDocsDao consultDocsDao, EctProgramManager ectProgramManager) {
        this(securityInfoManager, eformDataManager, eFormDao, eFormDataDao, eFormValueDao, demographicDao,
                eFormDocsDao, consultDocsDao,
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(ConsultResponseDocDao.class), ectProgramManager);
    }

    @Autowired
    public EFormInstanceService(SecurityInfoManager securityInfoManager, EformDataManager eformDataManager,
                                EFormDao eFormDao, EFormDataDao eFormDataDao, EFormValueDao eFormValueDao,
                                DemographicDao demographicDao, EFormDocsDao eFormDocsDao,
                                ConsultDocsDao consultDocsDao, ConsultResponseDocDao consultResponseDocDao,
                                EctProgramManager ectProgramManager) {
        this.securityInfoManager = securityInfoManager;
        this.eformDataManager = eformDataManager;
        this.eFormDao = eFormDao;
        this.eFormDataDao = eFormDataDao;
        this.eFormValueDao = eFormValueDao;
        this.demographicDao = demographicDao;
        this.eFormDocsDao = eFormDocsDao;
        this.consultDocsDao = consultDocsDao;
        this.consultResponseDocDao = consultResponseDocDao;
        this.ectProgramManager = ectProgramManager;
    }

    /**
     * A saved instance together with its field values.
     *
     * @param data the {@code eform_data} row
     * @param values the instance's {@code eform_values}, keyed by field name, in storage order,
     *               followed by {@code ""} for each field the instance cleared from a nonblank
     *               template default (those have no {@code eform_values} row)
     */
    public record Instance(EFormData data, Map<String, String> values) {
    }

    /**
     * Reads one saved instance, including retired ones, so a caller can inspect the history.
     *
     * @param loggedInInfo the caller
     * @param fdid the instance id
     * @return the instance and its stored values
     * @throws SecurityException when the caller lacks {@code _eform} read access; an
     *         {@link InstanceAccessDeniedException} when the refusal is for this instance's patient or role
     * @throws EFormInstanceException {@link EFormInstanceException.Reason#NOT_FOUND} when no row exists
     */
    // Commit the read and its mandatory audit together, independently of any caller.
    // A second transaction inside this method could exhaust the shared connection pool.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Instance get(LoggedInInfo loggedInInfo, int fdid) {
        requireEFormPrivilege(loggedInInfo, SecurityInfoManager.READ, null);
        EFormData data = eFormDataDao.find(fdid);
        if (data == null) {
            throw new EFormInstanceException(EFormInstanceException.Reason.NOT_FOUND);
        }
        requireInstanceAccess(loggedInInfo, SecurityInfoManager.READ, data);

        Map<String, String> values = storedValues(fdid);
        // A revision is rebuilt from the template as it is now, so a clear only round-trips if the
        // caller sends it back; report the clears against that same template.
        io.github.carlos_emr.carlos.commn.model.EForm template = eFormDao.findById(data.getFormId());
        if (template != null) {
            addClearedDefaults(template.getFormHtml(), data.getFormData(), values);
        }
        LogAction.addLogStrict(loggedInInfo, LogConst.READ, AUDIT_CONTENT, String.valueOf(fdid),
                auditDemographicNo(data), null);
        return new Instance(data, values);
    }

    /**
     * Saves a new instance of an active template for a patient.
     *
     * <p>Fields the caller leaves out get the template's {@code oscarDB=} prefill, as the new-form
     * page shows them, or else the template default. The template's chart writes then run.</p>
     *
     * @param loggedInInfo the caller, recorded as the instance's provider
     * @param fid the template id; the template must exist and be active
     * @param demographicNo the patient; the patient must exist
     * @param subject the instance subject; {@code null} uses the template's subject
     * @param values field values keyed by field name; {@code null} saves the prefill and template defaults
     * @param applicationUrl the application base URL, for the links the chart writes put in notes
     * @return the new {@code eform_data} row
     * @throws SecurityException when the caller lacks {@code _eform} write access or the template's role
     * @throws EFormInstanceException when the template cannot be used, the patient does not exist or
     *         may not be written to by this caller (one answer for both), the subject or a field name
     *         is too long, or a field name is blank or names no control the template can show it in
     */
    @Transactional
    public EFormData create(LoggedInInfo loggedInInfo, int fid, int demographicNo, String subject,
                            Map<String, String> values, String applicationUrl) {
        return create(loggedInInfo, fid, demographicNo, subject, values, applicationUrl, (Set<String>) null);
    }

    /** Apply the delegated consultation decision if this template would create a referral. */
    @Transactional
    public EFormData create(LoggedInInfo loggedInInfo, int fid, int demographicNo, String subject,
                            Map<String, String> values, String applicationUrl, boolean consultationWriteGranted) {
        return create(loggedInInfo, fid, demographicNo, subject, values, applicationUrl,
                consultationWriteGranted ? null : Set.of());
    }

    /**
     * Saves a new instance of an active template for a patient, enforcing delegated OAuth
     * chart-write scopes when {@code grantedChartWriteScopes} is non-null.
     *
     * @param loggedInInfo LoggedInInfo the caller, recorded as the instance's provider
     * @param fid int the template id; the template must exist and be active
     * @param demographicNo int the patient; the patient must exist
     * @param subject String the instance subject; {@code null} uses the template's subject
     * @param values Map&lt;String, String&gt; field values keyed by field name; {@code null} saves prefill and defaults
     * @param applicationUrl String the origin-relative application context path used in chart links
     * @param grantedChartWriteScopes Set&lt;String&gt; granted OAuth chart-write scopes for scoped requests,
     *                                or {@code null} for session and legacy requests
     * @return EFormData the new {@code eform_data} row
     */
    @Transactional
    public EFormData create(LoggedInInfo loggedInInfo, int fid, int demographicNo, String subject,
                            Map<String, String> values, String applicationUrl, Set<String> grantedChartWriteScopes) {
        requireEFormPrivilege(loggedInInfo, SecurityInfoManager.WRITE, null);
        requireValidFieldNames(values);
        requireValidSubject(subject);

        io.github.carlos_emr.carlos.commn.model.EForm template = eFormDao.findById(fid);
        // A retired template cannot start new instances; the web form list hides it for the same reason.
        if (template == null || !template.isCurrent()) {
            throw new EFormInstanceException(EFormInstanceException.Reason.TEMPLATE_UNAVAILABLE);
        }
        // The patient checks come first and are refused exactly as a missing patient is, so a caller
        // cannot learn which demographic numbers exist or which charts are closed to it. Neither
        // check needs the row to exist.
        try {
            requireEFormPrivilege(loggedInInfo, SecurityInfoManager.WRITE, String.valueOf(demographicNo));
            requirePatientRecordAccess(loggedInInfo, demographicNo);
        } catch (SecurityException _) {
            throw new EFormInstanceException(EFormInstanceException.Reason.PATIENT_NOT_FOUND);
        }
        if (demographicDao.getDemographicById(demographicNo) == null) {
            throw new EFormInstanceException(EFormInstanceException.Reason.PATIENT_NOT_FOUND);
        }
        requireRoleTypeAccess(loggedInInfo, template.getRoleType());

        String effectiveSubject = subject != null ? subject : template.getSubject();
        return saveFromTemplate(loggedInInfo, template, demographicNo, effectiveSubject,
                new SaveInputs(values, Map.of(), null, true, applicationUrl, grantedChartWriteScopes));
    }

    /**
     * Replaces an instance with a new revision and retires the old row, in one transaction.
     *
     * <p>Like a browser re-save, the revision is built from the instance's template as it is now,
     * not from the old row's HTML. The values therefore fully replace the old ones (PUT
     * semantics): a field left out gets the template default. {@code values} itself is required,
     * so a body that names no fields cannot silently reset the form. A stored value of a field the
     * template cannot show is carried forward unchanged, whether sent back or left out; it cannot
     * be changed through the API. A {@code <select multiple>} keeps every choice it had while its
     * value is sent back unchanged. The old row is locked first, so of two concurrent revisions of
     * the same fdid, the second finds it retired and is refused rather than forking the history.</p>
     *
     * <p>The revision takes over the old row's place: its attachments are copied to the revision,
     * and consultation packets and other current eForms that attached the old row attach the
     * revision instead. The template's chart writes run, as they do on every browser save.</p>
     *
     * <p>Refuse revisions of superseded latest-only copies and revisions that would hide
     * a more recent copy. The chart uses the flags stored when the copies were saved.</p>
     *
     * @param loggedInInfo LoggedInInfo the caller, recorded as the revision's provider
     * @param fdid int the instance to replace; it must still be current
     * @param subject String the revision's subject; {@code null} keeps the old row's subject
     * @param values Map&lt;String, String&gt; the complete field values of the revision; required
     * @param applicationUrl the application base URL, for the links the chart writes put in notes
     * @return EFormData the new {@code eform_data} row; its id is the instance's new fdid
     * @throws SecurityException when the caller lacks {@code _eform} write access, or the role the
     *         instance's template now requires
     * @throws InstanceAccessDeniedException when the caller may not revise this instance
     * @throws EFormInstanceException when the values are missing, the instance is missing, already
     *         retired or superseded by a newer form, its template is gone, an existing lab attachment
     *         can no longer be carried to the revision, the subject or a field name is too long, or
     *         a field name is blank or names no control the template can show it in
     */
    // Role lookups precede the patient lock. Read the browser saves committed while that lock was awaited.
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public EFormData revise(LoggedInInfo loggedInInfo, int fdid, String subject, Map<String, String> values,
                            String applicationUrl) {
        return revise(loggedInInfo, fdid, subject, values, applicationUrl, (Set<String>) null);
    }

    /** Scoped clients need delegated consultation write access only when the revision moves a link. */
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public EFormData revise(LoggedInInfo loggedInInfo, int fdid, String subject, Map<String, String> values,
                            String applicationUrl, boolean consultationWriteGranted) {
        return revise(loggedInInfo, fdid, subject, values, applicationUrl,
                consultationWriteGranted ? null : Set.of());
    }

    /**
     * Replaces an instance with a new revision and retires the old row, enforcing delegated OAuth
     * chart-write scopes when {@code grantedChartWriteScopes} is non-null.
     *
     * @param loggedInInfo LoggedInInfo the caller, recorded as the revision's provider
     * @param fdid int the instance to replace; it must still be current
     * @param subject String the revision's subject; {@code null} keeps the old row's subject
     * @param values Map&lt;String, String&gt; the complete field values of the revision; required
     * @param applicationUrl String the origin-relative application context path used in chart links
     * @param grantedChartWriteScopes Set&lt;String&gt; granted OAuth chart-write scopes for scoped requests,
     *                                or {@code null} for session and legacy requests
     * @return EFormData the new {@code eform_data} row; its id is the instance's new fdid
     */
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public EFormData revise(LoggedInInfo loggedInInfo, int fdid, String subject, Map<String, String> values,
                            String applicationUrl, Set<String> grantedChartWriteScopes) {
        // WRITE, as the browser re-save (AddEForm2Action) needs; an UPDATE-only role cannot re-save
        // an eForm in the browser either.
        requireEFormPrivilege(loggedInInfo, SecurityInfoManager.WRITE, null);
        if (values == null) {
            throw new EFormInstanceException(EFormInstanceException.Reason.VALUES_REQUIRED);
        }
        requireValidFieldNames(values);
        requireValidSubject(subject);

        eFormDataDao.lockPatientForRevision(fdid);
        EFormData previous = eFormDataDao.lockForAttachmentSync(fdid);
        if (previous == null) {
            throw new EFormInstanceException(EFormInstanceException.Reason.NOT_FOUND);
        }
        requireInstanceAccess(loggedInInfo, SecurityInfoManager.WRITE, previous);
        if (previous.getDemographicId() == null || previous.getDemographicId() <= 0) {
            throw new EFormInstanceException(EFormInstanceException.Reason.CHART_REVISION_REQUIRED);
        }
        if (!previous.isCurrent()) {
            throw new EFormInstanceException(EFormInstanceException.Reason.RETIRED);
        }

        // A retired template may still revise existing instances: the browser re-save of an opened
        // form loads the template by fid without checking its status either.
        io.github.carlos_emr.carlos.commn.model.EForm template = eFormDao.findById(previous.getFormId());
        if (template == null) {
            throw new EFormInstanceException(EFormInstanceException.Reason.TEMPLATE_UNAVAILABLE);
        }
        // The template's role as it is now, which an administrator may have added since this row was
        // saved. The row itself already passed requireInstanceAccess, so its existence is no secret
        // to this caller: refuse plainly ("Access Denied") rather than answer "not found" to a caller
        // who can GET and DELETE the same fdid.
        requireRoleTypeAccess(loggedInInfo, template.getRoleType());
        if (wouldDisplaceForm(previous)) {
            throw new EFormInstanceException(EFormInstanceException.Reason.SUPERSEDED);
        }

        String effectiveSubject = subject != null ? subject : previous.getSubject();
        Map<String, String> previousValues = storedValues(fdid);
        // A signature attests to the original contents. A replacement must be reviewed and
        // signed in the chart, even if the caller happens to echo the old signature bytes.
        if (previousValues.entrySet().stream().anyMatch(entry ->
                org.apache.commons.lang3.Strings.CI.startsWith(entry.getValue(), "data:image/")
                        || EFormDataUriCarrier.PARAMETER.equals(entry.getKey())
                        || ("Letter".equals(entry.getKey()) && StringUtils.isNotBlank(entry.getValue())
                            && values.get(entry.getKey()) == null))) {
            throw new EFormInstanceException(EFormInstanceException.Reason.CHART_REVISION_REQUIRED);
        }
        ConsultationLinks links = lockConsultationLinks(loggedInInfo, previous.getDemographicId(), fdid,
                grantedChartWriteScopes);
        EFormData revision = saveFromTemplate(loggedInInfo, template, previous.getDemographicId(), effectiveSubject,
                new SaveInputs(values, previousValues, previous, false, applicationUrl, grantedChartWriteScopes));

        previous.retireForRevision(revision.getId());
        eFormDataDao.merge(previous);
        moveAttachments(links, previous.getDemographicId(), fdid, revision.getId());

        LogAction.addLogStrict(loggedInInfo, LogConst.UPDATE, AUDIT_CONTENT, String.valueOf(revision.getId()),
                auditDemographicNo(previous), "Revision of eform data " + fdid);
        return revision;
    }

    /** Follow the chart's saved flags even after a template setting changes. */
    private boolean wouldDisplaceForm(EFormData previous) {
        Integer latest = eFormDataDao.latestCurrentIdForUpdate(previous.getDemographicId(), previous.getFormId());
        if (previous.getId().equals(latest)) return false;
        if (latest == null || previous.isShowLatestFormOnly()) return true;
        EFormData newest = eFormDataDao.lockForAttachmentSync(latest);
        return newest == null || newest.isShowLatestFormOnly();
    }

    private record ConsultationLinks(List<ConsultDocs> requests, List<ConsultResponseDoc> responses) { }

    /** A scoped request would write chart content outside its delegated OAuth grant. */
    public static class ChartWriteScopeRequiredException extends SecurityException {
        private static final long serialVersionUID = 1L;
    }

    /** A scoped request would update consultation content outside its delegated grant. */
    public static final class ConsultationScopeRequiredException extends ChartWriteScopeRequiredException {
        private static final long serialVersionUID = 1L;
    }

    private ConsultationLinks lockConsultationLinks(LoggedInInfo caller, int patient, int oldFdid,
                                                     Set<String> grantedChartWriteScopes) {
        var requests = consultDocsDao.findActiveEFormLinksForUpdate(oldFdid, patient);
        var responses = consultResponseDocDao.findActiveEFormLinksForUpdate(oldFdid, patient);
        if (!requests.isEmpty() || !responses.isEmpty()) {
            requireConsultationWriteScope(grantedChartWriteScopes);
            if (!securityInfoManager.hasPrivilege(caller, "_con", SecurityInfoManager.WRITE, String.valueOf(patient))) {
                throw new SecurityException("Updating consultation attachments requires consultation write access");
            }
        }
        return new ConsultationLinks(requests, responses);
    }

    /**
     * Gives the revision the old row's place in the chart: the old row's attachments are copied to
     * the revision (the old row keeps its own, so its history still shows what it carried), and
     * the consultation packets and other eForms that attached the old row attach the revision. A
     * retired eForm is otherwise listed as unavailable in a consultation packet and left out of it.
     *
     * <p>{@link EFormDocsDao#persist} validates lab attachments against {@code PatientLabRouting}
     * for the owning patient; if a previously attached lab was re-matched to another patient or has
     * an unresolved source, the revision is refused cleanly with
     * {@link EFormInstanceException.Reason#ATTACHMENT_UNAVAILABLE} and rolled back.</p>
     */
    private void moveAttachments(ConsultationLinks links, int patient, int oldFdid, int newFdid) {
        for (EFormDocs attached : eFormDocsDao.findByFdidForUpdate(oldFdid)) {
            EFormDocs copy = new EFormDocs(newFdid, attached.getDocumentNo(), attached.getDocType(),
                    attached.getProviderNo());
            copy.setLabType(attached.getLabType());
            copy.setAttachDate(attached.getAttachDate());
            try {
                eFormDocsDao.persist(copy);
            } catch (IllegalArgumentException e) {
                if (EFormDocs.DOCTYPE_LAB.equals(attached.getDocType())) {
                    throw new EFormInstanceException(EFormInstanceException.Reason.ATTACHMENT_UNAVAILABLE);
                }
                throw e;
            }
        }
        for (ConsultDocs packet : links.requests()) {
            packet.setDocumentNo(newFdid);
            consultDocsDao.merge(packet);
        }
        for (ConsultResponseDoc response : links.responses()) {
            response.setDocumentNo(newFdid);
            consultResponseDocDao.merge(response);
        }
        for (EFormDocs attaching : eFormDocsDao.findActiveEFormLinksForUpdate(oldFdid, patient)) {
            attaching.setDocumentNo(newFdid);
            eFormDocsDao.merge(attaching);
        }
    }

    /**
     * Retires an instance, the way the eForm list's delete button does. The row and its values are
     * kept and can be restored from the deleted-eForms list.
     *
     * @param loggedInInfo the caller
     * @param fdid the instance to retire; it must still be current
     * @throws SecurityException when the caller lacks {@code _eform} write access; an
     *         {@link InstanceAccessDeniedException} when the refusal is for this instance's patient or role
     * @throws EFormInstanceException when the instance is missing or already retired
     */
    @Transactional
    public void delete(LoggedInInfo loggedInInfo, int fdid) {
        // WRITE, not DELETE: retiring is reversible, and the eForm list's delete button
        // (RemEForm2Action) needs only _eform w. The seeded doctor role holds w and not d, and a REST
        // delete must not be stricter than the same action in the browser.
        requireEFormPrivilege(loggedInInfo, SecurityInfoManager.WRITE, null);

        EFormData data = eFormDataDao.lockForAttachmentSync(fdid);
        if (data == null) {
            throw new EFormInstanceException(EFormInstanceException.Reason.NOT_FOUND);
        }
        requireInstanceAccess(loggedInInfo, SecurityInfoManager.WRITE, data);
        if (!data.isCurrent() || data.getReplacedByFdid() != null) {
            throw new EFormInstanceException(EFormInstanceException.Reason.RETIRED);
        }

        data.setCurrent(false);
        eFormDataDao.merge(data);
        LogAction.addLogStrict(loggedInInfo, LogConst.DELETE, AUDIT_CONTENT, String.valueOf(fdid),
                auditDemographicNo(data), null);
    }

    /**
     * Restores a soft-deleted instance, locking the patient and row before authorizing the caller
     * and reconciling its attachment links.
     *
     * @param loggedInInfo LoggedInInfo the caller
     * @param fdid int the instance to restore
     * @throws SecurityException when the caller lacks {@code _eform} write access; an
     *         {@link InstanceAccessDeniedException} when the refusal is for this instance's patient or role
     * @throws EFormInstanceException when the instance is missing, was replaced by a revision,
     *         or cannot have its attachment chain reconciled
     */
    @Transactional
    public void restore(LoggedInInfo loggedInInfo, int fdid) {
        requireEFormPrivilege(loggedInInfo, SecurityInfoManager.WRITE, null);

        eFormDataDao.lockPatientForRevision(fdid);
        EFormData data = eFormDataDao.lockForAttachmentSync(fdid);
        if (data == null) {
            throw new EFormInstanceException(EFormInstanceException.Reason.NOT_FOUND);
        }
        requireInstanceAccess(loggedInInfo, SecurityInfoManager.WRITE, data);
        boolean wasCurrent = data.isCurrent();
        if (!eFormDataDao.restoreDeleted(fdid)) {
            throw new EFormInstanceException(EFormInstanceException.Reason.RETIRED);
        }
        if (!wasCurrent) {
            LogAction.addLogStrict(loggedInInfo, LogConst.UPDATE, AUDIT_CONTENT, String.valueOf(fdid),
                    auditDemographicNo(data), "Restored eform data " + fdid);
        }
    }

    private static String auditDemographicNo(EFormData data) {
        return data.getDemographicId() != null && data.getDemographicId() > 0
                ? String.valueOf(data.getDemographicId()) : null;
    }

    /**
     * What one save is built from.
     *
     * @param values the caller's values, or {@code null}
     * @param previousValues the stored values of the row a revision replaces; empty on create
     * @param previous the saved row a revision replaces; {@code null} on create
     * @param prefill whether fields the caller leaves out get the template's {@code oscarDB=} values,
     *                as on the new-form page (create only: a browser re-save does not refresh them)
     * @param applicationUrl the application base URL or origin-relative context path, for chart-write links
     * @param grantedChartWriteScopes granted OAuth chart-write scopes for scoped requests, or {@code null} when unscoped
     */
    private record SaveInputs(Map<String, String> values, Map<String, String> previousValues,
                              EFormData previous, boolean prefill, String applicationUrl,
                              Set<String> grantedChartWriteScopes) {
    }

    /**
     * Fills the template with the values and stores the result as a new current row plus its
     * nonblank {@code eform_values}, then runs the template's chart writes, mirroring
     * {@code AddEForm2Action.executeSubmission}.
     */
    private EFormData saveFromTemplate(LoggedInInfo loggedInInfo, io.github.carlos_emr.carlos.commn.model.EForm template,
                                       int demographicNo, String subject, SaveInputs inputs) {
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        EForm form = buildEForm(template, demographicNo, providerNo, subject);

        String applicationUrl = StringUtils.defaultString(inputs.applicationUrl());
        String contextPath = java.net.URI.create(applicationUrl).getRawPath();
        form.setContextPath(contextPath);
        if (template.getFormHtml() != null) {
            form.setImagePath(contextPath);
        }
        ValuePlan plan = planValues(template.getFormHtml(), inputs.values(), inputs.previousValues(),
                inputs.previous() == null ? null : inputs.previous().getFormData());
        ArrayList<String> names = new ArrayList<>();
        ArrayList<String> fieldValues = new ArrayList<>();
        collectSubmittedValues(inputs.values(), plan, names, fieldValues);

        // The new-form page fills oscarDB= fields before the clinician submits, so the browser save
        // stores them like any other submitted value. setValues then overwrites the ones the caller sent.
        Map<String, String> prefilled = inputs.prefill() ? applyDatabasePrefill(form, inputs.values()) : Map.of();

        // Rendering sees explicit clears; value rows keep the browser save's nonblank-only contract.
        form.setInstanceValues(names, fieldValues, plan.submittedSelections());
        form.applyCheckboxSelections(plan.checkboxClears(), plan.checkboxSelections(), plan.checkboxIndexSelections());
        removeBlankValues(names, fieldValues);
        appendUnrenderedCarriedAndPrefilled(plan, prefilled, names, fieldValues);
        int signerIndex = names.indexOf(EFormStampSigner.FIELD);
        if (signerIndex >= 0) {
            form.setStampSigner(EFormStampSigner.verify(fieldValues.get(signerIndex), providerNo, inputs.previous(),
                    inputs.previousValues().get(EFormStampSigner.FIELD)));
        }
        form.setAction();
        form.setNowDateTime();

        // Resolve browser defaults before saving. A removed option can otherwise silently file
        // the first enabled route in the chart while the value row still contains the old route.
        Map<String, String> chartWriteValues = collectChartWriteValues(form, plan, inputs.previousValues());

        // Authorize the authored directives before filing the form or any of its chart entries.
        requireChartAccess(loggedInInfo, form.getTemplate(), String.valueOf(demographicNo),
                inputs.grantedChartWriteScopes());

        // The manager re-checks _eform and writes the same ADD audit row the browser save writes.
        Integer savedId = eformDataManager.saveEformData(loggedInInfo, form);
        persistValues(template.getId(), savedId, demographicNo, names, fieldValues);

        // The template's chart writes, with the effective nonblank form values (including untouched
        // template defaults while keeping explicit clears excluded), as a browser save submits them.
        // Runs in this transaction, so a failure stores neither the form nor half of its chart entries.
        EFormUtil.writeInstanceTemplate(loggedInInfo, new ArrayList<>(chartWriteValues.keySet()),
                new ArrayList<>(chartWriteValues.values()), form, String.valueOf(savedId),
                EctProgram.programFor(ectProgramManager, providerNo),
                applicationUrl);

        EFormData saved = eFormDataDao.find(savedId.intValue());
        if (saved == null) {
            throw new IllegalStateException("Saved eForm data row could not be read back");
        }
        return saved;
    }

    /**
     * Authorizes all chart entries declared by the browser eForm before filing.
     *
     * @param caller LoggedInInfo authenticated user saving the form
     * @param template String clinic template that declares the filing directives
     * @param patient String target demographic number
     * @throws SecurityException if a required chart write privilege is missing
     */
    public void requireBrowserChartAccess(LoggedInInfo caller, String template, String patient) {
        requireChartAccess(caller, template, patient, null);
    }

    private void requireChartAccess(LoggedInInfo caller, String template, String patient,
                                    Set<String> grantedChartWriteScopes) {
        if (StringUtils.isBlank(template)) return;
        if (EFormUtil.declaresAction(template, "document")) {
            requireChartWriteScope(grantedChartWriteScopes, "document.write");
            requireWrite(caller, "_edoc", null);
            requireWrite(caller, "_edoc", patient);
        }
        if (EFormUtil.declaresAction(template, "consultRequest")) {
            requireConsultationWriteScope(grantedChartWriteScopes);
            requireWrite(caller, "_con", patient);
        }
        if (EFormUtil.declaresAction(template, "tickler")) {
            requireChartWriteScope(grantedChartWriteScopes, "tickler.write");
            requireWrite(caller, "_tickler", null);
            requireWrite(caller, "_tickler", patient);
        }
        if (EFormUtil.declaresAction(template, "prevention")) {
            requireChartWriteScope(grantedChartWriteScopes, "prevention.write");
            requireWrite(caller, "_prevention", null);
            requireWrite(caller, "_prevention", patient);
        }
        if (EFormUtil.declaresAction(template, "message")) {
            requireChartWriteScope(grantedChartWriteScopes, "messaging.write");
            requireWrite(caller, "_msg", null);
        }
        boolean cpp = EFormUtil.NOTE_TAGS.stream().skip(1).anyMatch(tag -> EFormUtil.declaresAction(template, tag));
        if (cpp || EFormUtil.declaresAction(template, "EncounterNote")) {
            requireChartWriteScope(grantedChartWriteScopes, "note.write");
            requireWrite(caller, "_eChart", patient);
            requireWrite(caller, "_casemgmt.notes", patient);
        }
        if (cpp) requireWrite(caller, "_casemgmt.issues", patient);
    }

    private static void requireConsultationWriteScope(Set<String> grantedChartWriteScopes) {
        if (grantedChartWriteScopes != null && !grantedChartWriteScopes.contains("consultation.write")) {
            throw new ConsultationScopeRequiredException();
        }
    }

    private static void requireChartWriteScope(Set<String> grantedChartWriteScopes, String requiredScope) {
        if (grantedChartWriteScopes != null && !grantedChartWriteScopes.contains(requiredScope)) {
            throw new ChartWriteScopeRequiredException();
        }
    }

    private void requireWrite(LoggedInInfo caller, String object, String patient) {
        if (!securityInfoManager.hasPrivilege(caller, object, SecurityInfoManager.WRITE, patient)) {
            throw new SecurityException("Chart write access denied");
        }
    }

    /**
     * Built from the entity already loaded instead of {@code EForm(fid, demographicNo, providerNo)},
     * which reloads the template through static SpringUtils lookups.
     */
    private static EForm buildEForm(io.github.carlos_emr.carlos.commn.model.EForm template,
                                    int demographicNo, String providerNo, String subject) {
        EForm form = new EForm();
        form.setFid(String.valueOf(template.getId()));
        form.setFormName(template.getFormName());
        form.setFormFileName(template.getFileName());
        form.setFormCreator(template.getCreator());
        form.setFormHtml(template.getFormHtml());
        form.setShowLatestFormOnly(template.isShowLatestFormOnly());
        form.setPatientIndependent(template.isPatientIndependent());
        form.setRoleType(template.getRoleType());
        form.setDemographicNo(String.valueOf(demographicNo));
        form.setProviderNo(providerNo);
        form.setFormSubject(subject == null ? "" : subject);
        return form;
    }

    private static void collectSubmittedValues(Map<String, String> values, ValuePlan plan,
                                               List<String> names, List<String> fieldValues) {
        if (values != null) {
            for (Map.Entry<String, String> entry : values.entrySet()) {
                String name = entry.getKey();
                String value = entry.getValue();
                // JSON null keeps the template default; checkbox clears and carried values apply via ValuePlan.
                if (value != null && !plan.checkboxClears().contains(name) && !plan.carried().containsKey(name)) {
                    names.add(name);
                    fieldValues.add(value);
                }
            }
        }
        // Carried values that still have a control, sent back or left out, are rendered like any value.
        for (String name : plan.rendered()) {
            String value = plan.carried().get(name);
            names.add(name);
            fieldValues.add(value);
        }
    }

    /**
     * Collects the effective nonblank values for chart writes from the persisted values plus any
     * untouched nonblank template defaults still shown in the rendered HTML. Controls explicitly
     * cleared by the caller are empty in the rendered HTML and remain absent.
     */
    private static Map<String, String> collectChartWriteValues(EForm form, ValuePlan plan,
                                                               Map<String, String> stored) {
        Map<String, String> effective = new LinkedHashMap<>();
        Document rendered = parse(form.getFormHtml());
        if (rendered == null) {
            return effective;
        }
        boolean markedBlank = false;
        for (Element control : EFormSelectMarkup.submittedControls(rendered)) {
            String name = control.attr("name");
            if (StringUtils.isBlank(name) || effective.containsKey(name)) {
                continue;
            }
            String value = effectiveControlValue(control);
            // A cleared multiple select submits nothing (null). A selected blank option
            // submits "" and can displace a nonblank first answer after a template edit.
            if (value == null) continue;
            boolean restored = plan.submittedSelections().containsKey(name);
            boolean carried = plan.carried().containsKey(name);
            boolean checkAnswer = restored || (carried && StringUtils.isNotBlank(value));
            if (checkAnswer && !value.equals(stored.getOrDefault(name, ""))) {
                // Never show or file an unrenderable field's default alongside a different saved answer.
                if (!CONTROL_SELECT.equals(control.normalName())) {
                    throw new EFormInstanceException(EFormInstanceException.Reason.VALUE_CONFLICT);
                }
                // A multiple select may retain a missing first choice as history without chart actions.
                if (!control.hasAttr("multiple") || !carried || StringUtils.isNotBlank(form.getTemplate())) {
                    throw new EFormInstanceException(EFormInstanceException.Reason.SELECT_CONFLICT);
                }
                if (plan.carried().get(name).isEmpty()) {
                    control.attr(CARRIED_BLANK, "");
                    markedBlank = true;
                }
                continue;
            }
            if (StringUtils.isNotBlank(value)) {
                effective.put(name, value);
            }
        }
        if (markedBlank) form.setFormHtml(rendered.outerHtml());
        return effective;
    }

    /** Browsers strip CR and LF from a text input's displayed and submitted value. */
    private static String singleLine(String value) {
        if (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
            throw new EFormInstanceException(EFormInstanceException.Reason.UNSUPPORTED_FIELD);
        }
        return value;
    }

    private static String effectiveControlValue(Element control) {
        return switch (control.normalName()) {
            case CONTROL_TEXTAREA -> control.wholeText();
            case CONTROL_SELECT -> EFormSelectMarkup.effectiveValue(control);
            case "input" -> {
                String type = EForm.submittedFieldType(control);
                yield switch (type) {
                    case "button", "submit", "reset", "image", "file", "onclick" -> "";
                    case CONTROL_CHECKBOX, CONTROL_RADIO -> control.hasAttr(CHECKED) ? checkboxValue(control) : "";
                    case "text", "search", "tel", "email", "url" -> singleLine(control.attr(VALUE_ATTRIBUTE));
                    // A default or prefill the input cannot show is not on the form, so it is no answer.
                    default -> {
                        String value = control.attr(VALUE_ATTRIBUTE);
                        yield EFormInputValue.isShown(control, type, value) ? value : "";
                    }
                };
            }
            default -> "";
        };
    }

    private static void removeBlankValues(List<String> names, List<String> fieldValues) {
        for (int i = fieldValues.size() - 1; i >= 0; i--) {
            if (fieldValues.get(i).trim().isEmpty()) {
                names.remove(i);
                fieldValues.remove(i);
            }
        }
    }

    private static void appendUnrenderedCarriedAndPrefilled(ValuePlan plan, Map<String, String> prefilled,
                                                            List<String> names, List<String> fieldValues) {
        for (Map.Entry<String, String> carried : plan.carried().entrySet()) {
            if (!plan.rendered().contains(carried.getKey()) && !carried.getValue().trim().isEmpty()) {
                names.add(carried.getKey());
                fieldValues.add(carried.getValue());
            }
        }
        for (Map.Entry<String, String> filled : prefilled.entrySet()) {
            names.add(filled.getKey());
            fieldValues.add(filled.getValue());
        }
    }

    private void persistValues(Integer formId, Integer savedId, int demographicNo,
                               List<String> names, List<String> fieldValues) {
        for (int i = 0; i < names.size(); i++) {
            EFormValue value = new EFormValue();
            value.setFormId(formId);
            value.setFormDataId(savedId);
            value.setDemographicId(demographicNo);
            value.setVarName(names.get(i));
            value.setVarValue(fieldValues.get(i));
            eFormValueDao.persist(value);
        }
    }

    /**
     * Fills the form's {@code oscarDB=} fields the way the new-form page does, and returns the
     * values it filled into fields the caller did not send, for their value rows. A name longer than
     * a value row can hold is rendered but gets no row, as it could not be read back by name.
     */
    private static Map<String, String> applyDatabasePrefill(EForm form, Map<String, String> values) {
        String before = form.getFormHtml();
        form.setDatabaseAPs();
        Document filled = parse(form.getFormHtml());
        Map<String, String> prefilled = new LinkedHashMap<>();
        if (filled == null || before == null || before.equals(form.getFormHtml())) {
            return prefilled;
        }
        String marker = Ascii.toLowerCase(StringUtils.removeEnd(EFormLoader.getMarker(), "="));
        for (Element control : EFormSelectMarkup.submittedControls(filled)) {
            if (!control.hasAttr(marker)) continue;
            String name = control.attr("name");
            boolean sent = values != null && values.get(name) != null;
            if (sent || StringUtils.isBlank(name) || name.length() > FIELD_NAME_MAX_LENGTH || prefilled.containsKey(name)) {
                continue;
            }
            String value = effectiveControlValue(control);
            if (StringUtils.isNotBlank(value)) {
                prefilled.put(name, value);
            }
        }
        return prefilled;
    }

    /**
     * Restore all successful choices when the caller echoes a multiple select's first value.
     * A template edit may leave only one surviving choice, or turn the control into a single
     * select. In the latter case the renderer must use the scalar value alone.
     */
    private static void restoreMultipleSelections(ControlIndex previous, ControlIndex template,
                                                   Map<String, String> values, Map<String, String> stored, ValuePlan plan) {
        // The scalar value table omits blanks. An echo of a blank first option must
        // still round-trip the other selected options recorded in the saved HTML.
        for (String name : previous.groups().keySet()) {
            Element before = previous.multipleSelect(name);
            Element after = template.multipleSelect(name);
            if (before == null || after == null) continue;
            String submitted = values == null ? null : values.get(name);
            String value = plan.carried().getOrDefault(name, submitted);
            if (value == null || !value.equals(stored.getOrDefault(name, ""))) continue;
            List<String> chosen = selectedOptions(before);
            if (StringUtils.isBlank(value) && !hasBlankFirstSelection(before, chosen)) continue;
            // A repeated value does not identify which label was chosen. Never silently take
            // the first occurrence, even if an edit removed one of the original options.
            Set<String> selected = new LinkedHashSet<>(chosen);
            unambiguousChoices(before, selected);
            Set<String> surviving = unambiguousChoices(after, selected);
            // An empty submission normally clears a multiple select. Here it echoes
            // a real first choice. Treat its removal like a missing nonblank choice.
            if (value.isEmpty() && !surviving.contains(value)) {
                carry(template, previous, name, value, CONTROL_SELECT, plan);
                chosen = List.copyOf(surviving);
            }
            // An explicit empty list preserves a prior revision with no surviving selections.
            plan.submittedSelections().put(name, chosen);
        }
    }

    private static List<String> selectedOptions(Element select) {
        return EFormSelectMarkup.ownedOptions(select).stream()
                .filter(option -> option.hasAttr("selected") && !EFormSelectMarkup.isDisabled(option, select))
                .map(EFormInstanceService::optionValue).toList();
    }

    private static boolean hasBlankFirstSelection(Element select, List<String> selected) {
        return select.hasAttr(CARRIED_BLANK) || (selected.size() > 1 && selected.getFirst().isEmpty());
    }

    /** Return the selected values still enabled, in the order the browser will submit them. */
    private static Set<String> unambiguousChoices(Element select, Set<String> selected) {
        Set<String> seen = new LinkedHashSet<>();
        for (Element option : EFormSelectMarkup.ownedOptions(select)) {
            String value = optionValue(option);
            if (selected.contains(value) && !EFormSelectMarkup.isDisabled(option, select) && !seen.add(value)) {
                throw new EFormInstanceException(EFormInstanceException.Reason.SELECT_CONFLICT);
            }
        }
        return seen;
    }

    private void requireEFormPrivilege(LoggedInInfo loggedInInfo, String privilege, String demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", privilege, demographicNo)) {
            throw new SecurityException("missing required sec object (_eform)");
        }
    }

    /**
     * The checks for one existing row. Their refusal is an {@link InstanceAccessDeniedException}
     * so the REST layer can answer it as it answers a missing row: a caller who passes the global
     * gate must not learn that an fdid exists for a patient or role it cannot see.
     */
    private void requireInstanceAccess(LoggedInInfo loggedInInfo, String privilege, EFormData data) {
        try {
            boolean hasPatient = data.getDemographicId() != null && data.getDemographicId() > 0;
            if (!data.isPatientIndependent() || hasPatient) {
                requireEFormPrivilege(loggedInInfo, privilege, String.valueOf(data.getDemographicId()));
                requirePatientRecordAccess(loggedInInfo, data.getDemographicId());
            }
            requireRoleTypeAccess(loggedInInfo, data.getRoleType());
        } catch (SecurityException denied) {
            throw new InstanceAccessDeniedException(denied.getMessage());
        }
    }

    private void requirePatientRecordAccess(LoggedInInfo loggedInInfo, Integer demographicNo) {
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("Access to this patient record is restricted");
        }
    }

    private void requireRoleTypeAccess(LoggedInInfo loggedInInfo, String roleType) {
        String role = StringUtils.trimToNull(roleType);
        if (role == null || "null".equals(role)) {
            return;
        }
        String objectName = "_eform." + role;
        if (!securityInfoManager.hasPrivilege(loggedInInfo, objectName, SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (" + objectName + ")");
        }
    }

    /** The input types a caller may set. {@link EForm#setValues} writes a value into each of them. */
    private static final Set<String> SETTABLE_INPUT_TYPES =
            Set.of("text", "search", "tel", "email", "url", "hidden", "number", "range", "date", "time",
                    "datetime-local", "week", "month", CONTROL_CHECKBOX, CONTROL_RADIO);

    /** The settable input types from which a browser strips line breaks. */
    private static final Set<String> SINGLE_LINE_TYPES = Set.of("text", "search", "tel", "email", "url");

    /**
     * How the submitted values are saved.
     *
     * @param checkboxClears checkboxes a blank value explicitly unchecks
     * @param submittedSelections restored choices or explicit empty lists for multiple selects
     * @param carried values the template cannot show as sent, kept because they are exactly what
     *                the revised row stored
     * @param rendered the carried names, other than checkboxes, that still have a settable control.
     *                 They are passed to {@link EForm#setValues} like any value, so a radio value that
     *                 is no longer one of its choices unchecks every choice instead of leaving the
     *                 template default checked, as a browser re-save does.
     * @param checkboxSelections carried checkbox values with a unique (or absent) matching box on the
     *                           template: the box whose own value matches is checked and the other
     *                           boxes of the name unchecked ({@link EForm#setValues} would check only
     *                           a group's first box).
     * @param checkboxIndexSelections carried checkbox values where multiple template boxes share the
     *                                same submitted value, disambiguated to exact indices from the
     *                                revised row's HTML.
     */
    private record ValuePlan(Set<String> checkboxClears, Map<String, List<String>> submittedSelections,
                             Map<String, String> carried, Set<String> rendered,
                             Map<String, String> checkboxSelections,
                             Map<String, Set<Integer>> checkboxIndexSelections) {
    }

    /**
     * Refuses any submitted value the renderer would not show: a name with no control on the
     * template, a control type that is not settable (such as a button or a password box), controls
     * of mixed types under one name, a value outside the format its input shows, a radio or select
     * value that matches none of its choices, and a checkbox value other than the box's own. Null
     * values are not submitted and pass. A refused value that equals the revised row's stored value
     * is carried instead, and so is such a stored value when it is not sent back, so a revision
     * never loses what a browser save stored. A stored value left out of the request is carried the
     * same way when the template cannot show it: it has no control, or its value is no longer one
     * of the control's choices. A stored value outside the format of its control (text that became
     * a number input) cannot be carried either: the revision is refused. A left-out value the
     * template can show gets the template default, as documented. A carried value whose control is
     * still on the template is rendered.
     */
    private static ValuePlan planValues(String templateHtml, Map<String, String> values,
                                        Map<String, String> previousValues, String previousHtml) {
        ValuePlan plan = new ValuePlan(new LinkedHashSet<>(), new LinkedHashMap<>(),
                new LinkedHashMap<>(), new LinkedHashSet<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        boolean submitted = values != null && values.values().stream().anyMatch(java.util.Objects::nonNull);
        if (!submitted && previousValues.isEmpty()) {
            return plan;
        }
        ControlIndex template = ControlIndex.parseControls(templateHtml);
        ControlIndex previousDoc = ControlIndex.parseControls(previousHtml);
        planSubmittedValues(template, previousDoc, values, previousValues, plan);
        planOmittedStoredValues(template, previousDoc, values, previousValues, plan);
        restoreMultipleSelections(previousDoc, template, values, previousValues, plan);
        return plan;
    }

    private static void planSubmittedValues(ControlIndex template, ControlIndex previousDoc, Map<String, String> values,
                                            Map<String, String> previousValues, ValuePlan plan) {
        if (values == null) {
            return;
        }
        for (Map.Entry<String, String> entry : values.entrySet()) {
            String value = entry.getValue();
            if (value == null) {
                continue;
            }
            String name = entry.getKey();
            String type = settableType(template, name);
            if (type != null && SINGLE_LINE_TYPES.contains(type)) {
                // Check before rendering, including a GET echo after a textarea became an input.
                singleLine(value);
            }
            boolean echo = value.equals(previousValues.get(name));
            // Even a now-unique checkbox may have shared its value on the saved form.
            boolean restoreCheckbox = echo && CONTROL_CHECKBOX.equals(type) && !value.trim().isEmpty();
            if (!restoreCheckbox && type != null
                    && applies(template, name, type, value, plan.checkboxClears(), plan.submittedSelections())) {
                continue;
            }
            if (!echo) throw new EFormInstanceException(EFormInstanceException.Reason.UNSUPPORTED_FIELD);
            carry(template, previousDoc, name, value, type, plan);
        }
    }

    private static void planOmittedStoredValues(ControlIndex template, ControlIndex previousDoc, Map<String, String> values,
                                                Map<String, String> previousValues, ValuePlan plan) {
        for (Map.Entry<String, String> stored : previousValues.entrySet()) {
            String name = stored.getKey();
            boolean omitted = values == null || values.get(name) == null;
            if (!omitted) {
                continue;
            }
            String type = settableType(template, name);
            if (type == null || !isRepresentedOnTemplate(template, name, type, stored.getValue())) {
                carry(template, previousDoc, name, stored.getValue(), type, plan);
            }
        }
    }

    /**
     * Whether the current template can represent this stored value: either directly settable via
     * {@link #applies}, or a checkbox group that still has a box with this value (omitting such a
     * group restores the template default rather than carrying the previous choice, while echoing
     * the previous choice explicitly still carries it).
     */
    private static boolean isRepresentedOnTemplate(ControlIndex template, String name, String type, String value) {
        if (applies(template, name, type, value, null, null)) {
            return true;
        }
        return CONTROL_CHECKBOX.equals(type) && template.named(name).stream()
                .anyMatch(box -> value.equals(checkboxValue(box)));
    }

    /** Records a carried value and how the revision shows it: see {@link ValuePlan}. */
    private static void carry(ControlIndex template, ControlIndex previousDoc, String name, String value,
                              String type, ValuePlan plan) {
        if (type != null && !EFormInputValue.isShown(template.named(name).getFirst(), type, value)) {
            throw new EFormInstanceException(EFormInstanceException.Reason.UNSUPPORTED_FIELD);
        }
        plan.carried().put(name, value);
        if (CONTROL_CHECKBOX.equals(type)) {
            var templateBoxes = template.named(name);
            long matchCount = templateBoxes.stream().filter(box -> value.equals(checkboxValue(box))).count();
            List<Element> previousBoxes = previousDoc.named(name).stream()
                    .filter(box -> CONTROL_CHECKBOX.equals(EForm.submittedFieldType(box))).toList();
            boolean sharedValue = previousBoxes.stream()
                    .filter(box -> value.equals(checkboxValue(box))).limit(2).count() == 2;
            List<Element> checked = previousBoxes.stream().filter(box -> box.hasAttr(CHECKED)).limit(2).toList();
            if (checked.isEmpty()) {
                // A historical value can outlive its checkbox. Echoing it must not select a
                // newly restored option, even if the template now checks it by default.
                plan.checkboxIndexSelections().put(name, Set.of());
            } else if (checked.size() == 1 && !value.equals(checkboxValue(checked.getFirst()))) {
                // Neither the scalar nor the markup can safely override a contradictory selection.
                throw new EFormInstanceException(EFormInstanceException.Reason.AMBIGUOUS_CHECKBOXES);
            } else if (matchCount > 1 || sharedValue || checked.size() > 1 || !checked.getFirst().id().isEmpty()) {
                Set<Integer> previousChecked = resolveCheckedCheckboxIndices(previousBoxes, templateBoxes);
                // The first checked box in the new document supplies the chart value.
                // Mapping IDs can preserve the set while changing that first answer.
                int first = java.util.Collections.min(previousChecked);
                if (!value.equals(checkboxValue(templateBoxes.get(first)))) {
                    throw new EFormInstanceException(EFormInstanceException.Reason.AMBIGUOUS_CHECKBOXES);
                }
                plan.checkboxIndexSelections().put(name, previousChecked);
            } else {
                plan.checkboxSelections().put(name, value);
            }
        } else if (type != null) {
            plan.rendered().add(name);
        }
    }

    /**
     * Maps a stored checkbox group back to the template. Unique authored IDs survive reordering.
     * Unidentified boxes require the same group in the same order. Refuse an ambiguous echo
     * before retiring the source row.
     */
    private static Set<Integer> resolveCheckedCheckboxIndices(List<Element> previous, List<Element> templateBoxes) {
        Set<Integer> checked = new LinkedHashSet<>();
        Map<String, Integer> indices = uniqueCheckboxIndices(templateBoxes);
        Map<String, Integer> previousIndices = uniqueCheckboxIndices(previous);
        boolean anonymousOrderUnchanged = previous.size() == templateBoxes.size();
        for (int i = 0; anonymousOrderUnchanged && i < previous.size(); i++) {
            anonymousOrderUnchanged = sameCheckboxAtPosition(previous.get(i), templateBoxes.get(i));
        }
        for (int i = 0; i < previous.size(); i++) {
            Element box = previous.get(i);
            if (!box.hasAttr(CHECKED)) continue;
            String id = box.id();
            int index = id.isEmpty() ? i : indices.getOrDefault(id, -1);
            if ((id.isEmpty() && !anonymousOrderUnchanged)
                    || (!id.isEmpty() && previousIndices.get(id) != i)
                    || index < 0 || !checkboxValue(box).equals(checkboxValue(templateBoxes.get(index)))) {
                throw new EFormInstanceException(EFormInstanceException.Reason.AMBIGUOUS_CHECKBOXES);
            }
            checked.add(index);
        }
        if (checked.isEmpty()) {
            throw new EFormInstanceException(EFormInstanceException.Reason.AMBIGUOUS_CHECKBOXES);
        }
        return checked;
    }

    private static Map<String, Integer> uniqueCheckboxIndices(List<Element> boxes) {
        Map<String, Integer> indices = new LinkedHashMap<>();
        for (int i = 0; i < boxes.size(); i++) {
            String id = boxes.get(i).id();
            if (!id.isEmpty()) indices.merge(id, i, (first, duplicate) -> -1);
        }
        return indices;
    }

    private static boolean sameCheckboxAtPosition(Element previous, Element current) {
        return previous.id().equals(current.id()) && checkboxValue(previous).equals(checkboxValue(current))
                && checkboxLabel(previous).equals(checkboxLabel(current));
    }

    private static String checkboxLabel(Element box) {
        Element label = box.closest("label");
        if (label != null) return label.text();
        if (box.hasAttr("aria-label")) return box.attr("aria-label");
        return box.nextSibling() instanceof org.jsoup.nodes.TextNode text ? text.text().strip() : "";
    }

    /** Whether {@link EForm#setValues} shows this value in the named control of this type. */
    private static boolean applies(ControlIndex template, String name, String type, String value,
                                   Set<String> checkboxClears, Map<String, List<String>> submittedSelections) {
        boolean blank = value.trim().isEmpty();
        return switch (type) {
            case CONTROL_CHECKBOX -> {
                if (blank) {
                    if (checkboxClears != null) {
                        checkboxClears.add(name);
                    }
                    yield true;
                }
                // The renderer checks only the first box of a name, so a value for a group of
                // boxes cannot say which one it means.
                var boxes = template.named(name);
                yield boxes.size() == 1 && value.equals(checkboxValue(boxes.getFirst()));
            }
            case CONTROL_RADIO -> value.isEmpty() || template.named(name).stream()
                    .anyMatch(radio -> value.equals(checkboxValue(radio)));
            case CONTROL_SELECT -> selectAcceptsValue(template.named(name).getFirst(), name, value, blank,
                    submittedSelections);
            default -> EFormInputValue.isShown(template.named(name).getFirst(), type, value);
        };
    }

    /**
     * A single {@code <select>} in HTML always displays an option, so {@code ""} is accepted only
     * when the select has an empty-valued option; a {@code <select multiple>} can legitimately have
     * zero selections and therefore accepts a blank value to clear all choices.
     */
    private static boolean selectAcceptsValue(Element select, String name, String value, boolean blank,
                                              Map<String, List<String>> submittedSelections) {
        if (select.hasAttr("multiple") && blank) {
            if (submittedSelections != null) {
                submittedSelections.put(name, List.of());
            }
            return true;
        }
        return EFormSelectMarkup.ownedOptions(select).stream()
                .anyMatch(option -> value.equals(optionValue(option)) && (blank || !EFormSelectMarkup.isDisabled(option, select)));
    }

    /** The value a browser submits for a checked box: its {@code value}, or {@code "on"} without one. */
    private static String checkboxValue(Element box) {
        return box.hasAttr(VALUE_ATTRIBUTE) ? box.attr(VALUE_ATTRIBUTE) : "on";
    }

    private Map<String, String> storedValues(int fdid) {
        Map<String, String> values = new LinkedHashMap<>();
        for (EFormValue value : eFormValueDao.findByFormDataId(fdid)) {
            if (value.getVarValue() != null && StringUtils.isNotBlank(value.getVarName())) {
                values.put(value.getVarName(), value.getVarValue());
            }
        }
        return values;
    }

    /**
     * Adds {@code ""} for each field whose template default is nonblank but whose control in the
     * saved form is empty, and that has no stored value: the instance cleared it. A control missing
     * from the saved form (the template has changed since), or whose current template no longer
     * accepts {@code ""} (for example, a single select whose empty option was removed), is not
     * reported as a clear so GET output always round-trips cleanly through PUT.
     */
    private static void addClearedDefaults(String templateHtml, String instanceHtml, Map<String, String> values) {
        ControlIndex template = ControlIndex.parseControls(templateHtml);
        ControlIndex instance = ControlIndex.parseControls(instanceHtml);
        for (String name : template.groups().keySet()) {
            if (StringUtils.isBlank(name) || name.length() > FIELD_NAME_MAX_LENGTH || values.containsKey(name)) {
                continue;
            }
            String type = settableType(template, name);
            if (type == null || !type.equals(settableType(instance, name))) continue;
            Element saved = instance.multipleSelect(name);
            if (saved != null && template.multipleSelect(name) != null && hasBlankFirstSelection(saved, selectedOptions(saved))) {
                values.put(name, "");
            } else if (hasValue(template, name, type) && !hasValue(instance, name, type)
                    && applies(template, name, type, "", null, null)) {
                values.put(name, "");
            }
        }
    }

    /** Whether the named control shows a value, read the way {@link EForm#setValues} writes it. */
    private static boolean hasValue(ControlIndex document, String name, String type) {
        var controls = document.named(name);
        return switch (type) {
            case CONTROL_CHECKBOX -> controls.stream().anyMatch(control -> control.hasAttr(CHECKED));
            // A checked choice whose value is blank shows no value, like a select's placeholder: it is
            // reported as "" so a revision checks that choice again instead of the template default.
            case CONTROL_RADIO -> controls.stream()
                    .anyMatch(control -> control.hasAttr(CHECKED) && StringUtils.isNotBlank(checkboxValue(control)));
            case CONTROL_SELECT -> StringUtils.isNotBlank(EFormSelectMarkup.effectiveValue(controls.getFirst()));
            case CONTROL_TEXTAREA -> StringUtils.isNotBlank(controls.getFirst().wholeText());
            default -> StringUtils.isNotBlank(controls.getFirst().attr(VALUE_ATTRIBUTE));
        };
    }

    /** The one settable control type every element with this name has, or null if there is none. */
    private static String settableType(ControlIndex document, String name) {
        String found = null;
        for (Element control : document.named(name)) {
            String type = switch (control.normalName()) {
                case CONTROL_TEXTAREA, CONTROL_SELECT, "input" -> EForm.submittedFieldType(control);
                default -> null;
            };
            if (type == null || !(type.equals(CONTROL_TEXTAREA) || type.equals(CONTROL_SELECT)
                    || SETTABLE_INPUT_TYPES.contains(type))
                    || (found != null && (!found.equals(type) || !(CONTROL_RADIO.equals(type) || CONTROL_CHECKBOX.equals(type))))) {
                return null;
            }
            found = type;
        }
        return found;
    }

    /** One exact-name index per parsed form, preserving browser order within each group. */
    private record ControlIndex(Map<String, List<Element>> groups) {
        static ControlIndex parseControls(String html) {
            Document document = parse(html);
            if (document == null) return new ControlIndex(Map.of());
            Map<String, List<Element>> groups = new LinkedHashMap<>();
            for (Element control : EFormSelectMarkup.submittedControls(document)) {
                groups.computeIfAbsent(control.attr("name"), unused -> new ArrayList<>()).add(control);
            }
            return new ControlIndex(groups);
        }

        List<Element> named(String name) {
            return groups.getOrDefault(name, List.of());
        }

        Element multipleSelect(String name) {
            List<Element> controls = named(name);
            return controls.size() == 1 && controls.getFirst().is("select[multiple]") ? controls.getFirst() : null;
        }
    }

    /** The value a browser submits for an option, as {@link EForm} matches it. */
    private static String optionValue(Element option) {
        return EFormSelectMarkup.submittedValue(option);
    }

    private static Document parse(String html) {
        return StringUtils.isBlank(html) ? null : ConvertToEdoc.parseDocument(html);
    }

    /**
     * Field names must fit {@code eform_values.var_name}: a longer one fails the save on a strict
     * server, and is cut on others, so its value could not be read back by name or sent back.
     */
    private static void requireValidFieldNames(Map<String, String> values) {
        if (values == null) {
            return;
        }
        for (String name : values.keySet()) {
            if (StringUtils.isBlank(name) || name.length() > FIELD_NAME_MAX_LENGTH) {
                throw new EFormInstanceException(EFormInstanceException.Reason.INVALID_FIELD_NAME);
            }
        }
    }

    /** The subject must fit {@code eform_data.subject}, for the same reason. */
    private static void requireValidSubject(String subject) {
        if (subject != null && subject.length() > SUBJECT_MAX_LENGTH) {
            throw new EFormInstanceException(EFormInstanceException.Reason.INVALID_SUBJECT);
        }
    }

    /**
     * A refusal for one existing instance (its patient, patient record or role), as opposed to the
     * caller lacking the {@code _eform} right altogether. Callers answer it as they answer
     * {@link EFormInstanceException.Reason#NOT_FOUND}, so an fdid the caller cannot see is
     * indistinguishable from one that does not exist.
     */
    public static class InstanceAccessDeniedException extends SecurityException {

        private static final long serialVersionUID = 1L;

        public InstanceAccessDeniedException(String message) {
            super(message);
        }
    }

    /**
     * A request that names no usable instance, template or patient. The reason is safe to show to
     * an authorized caller: it never carries patient data.
     */
    public static class EFormInstanceException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        /** Why the operation was refused. */
        public enum Reason {
            /** No {@code eform_data} row has this fdid. */
            NOT_FOUND("EForm instance not found"),
            /** The instance was already deleted or replaced by a newer revision. */
            RETIRED("EForm instance is no longer current"),
            /**
             * The instance is current, but its template shows only the latest form and the patient
             * has a newer one, such as a clinician's re-save in the browser. Revising this row would
             * hide that newer form from the chart.
             */
            SUPERSEDED("A newer form of this template exists for the patient; read and revise that one"),
            /** The old checkbox selection cannot be identified on the current template. */
            AMBIGUOUS_CHECKBOXES("The previous checkbox selection cannot be identified on the current template; revise in the chart"),
            /** The browser would substitute a different nonblank option for a carried value. */
            SELECT_CONFLICT("The previous selection cannot be preserved on the current template; revise in the chart"),
            /** An unrendered historical answer disagrees with the current template's value. */
            VALUE_CONFLICT("The current template would display a different saved answer. Revise the form in the chart."),
            /** A signature or rich-text letter requires a clinician to revise the form in the chart. */
            CHART_REVISION_REQUIRED("Revise this signed form or rich-text letter in the chart"),
            /** A template chart write could not be completed. */
            CHART_WRITE_FAILED("A chart entry declared by the eForm template could not be filed"),
            /** The template does not exist, or is retired and cannot start new instances. */
            TEMPLATE_UNAVAILABLE("EForm template not found or not active"),
            /** The patient does not exist, or the caller may not write to the patient's chart. */
            PATIENT_NOT_FOUND("Patient not found"),
            /** A field name in the values was blank or longer than 255 characters. */
            INVALID_FIELD_NAME("EForm field names must not be blank or longer than 255 characters"),
            /** The subject was longer than 255 characters. */
            INVALID_SUBJECT("EForm subject must not be longer than 255 characters"),
            /** A revision named no values; it replaces every field, so they are required. */
            VALUES_REQUIRED("values is required: a revision replaces every field of the form"),
            /**
             * A value names no control on the template, a control the API cannot fill (such as a
             * button), a radio or select choice that does not exist, or does not fit its input.
             */
            UNSUPPORTED_FIELD("EForm field is not on the template or cannot be set through the API"),
            /**
             * An existing lab attachment on the revised row no longer belongs to the patient or has
             * an unresolved/ambiguous lab source, so {@link EFormDocsDao#persist} refuses to copy it.
             */
            ATTACHMENT_UNAVAILABLE("An existing lab attachment can no longer be carried to the revision; revise this form in the chart");

            private final String message;

            Reason(String message) {
                this.message = message;
            }

            public String message() {
                return message;
            }
        }

        private final Reason reason;

        public EFormInstanceException(Reason reason) {
            super(reason.message());
            this.reason = reason;
        }

        public Reason getReason() {
            return reason;
        }
    }
}
