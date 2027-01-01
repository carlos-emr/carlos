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
package io.github.carlos_emr.carlos.managers;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao.EFormSortOrder;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfRenderService;
import jakarta.servlet.ServletContext;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.catalog.SiteForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ReportCommand;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.gate.FormShortcutRouteResolver;
import io.github.carlos_emr.carlos.form.util.FormTransportContainer;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.encounter.data.EctFormData.PatientForm;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * This class will change soon to incorporate dealing with forms
 */
@Service
public class FormsManagerImpl implements FormsManager {
    private static final String FORM_SECURITY_OBJECT = "_form";
    private static final String MISSING_REQUIRED_FORM_SECURITY_OBJECT = "missing required sec object (_form)";

    private final Logger logger = MiscUtils.getLogger();

    @Autowired
    private EFormDao eformDao;

    @Autowired
    private EFormGroupDao eFormGroupDao;

    @Autowired
    private EFormDataDao eFormDataDao;

    @Autowired
    private EncounterFormDao encounterFormDao;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    @Autowired
    private HtmlPdfRenderService htmlPdfRenderService;

    @Autowired(required = false)
    private ServletContext servletContext;

    private final FormHistory formHistory;
    private final FormCatalog formCatalog;
    private final FormLifecycle formLifecycle;
    private final NioFileManager nioFileManager;

    public FormsManagerImpl(FormHistory formHistory, FormCatalog formCatalog, FormLifecycle formLifecycle, NioFileManager nioFileManager) {
        this.formHistory = formHistory;
        this.formCatalog = formCatalog;
        this.formLifecycle = formLifecycle;
        this.nioFileManager = nioFileManager;
    }

    /**
     * Finds all eforms based on the status.
     *
     * @param status    Status to be used when looking up forms.
     * @param sortOrder Order how records should be sorted. Providing no sort order
     *                  delegates to the default sorting order of the persistence
     *                  providers
     * @return Returns the list of all forms with the specified status.
     */
    @Override
    public List<EForm> findByStatus(LoggedInInfo loggedInInfo, boolean status, EFormSortOrder sortOrder) {
        List<EForm> results = eformDao.findByStatus(status, sortOrder);

        if (results.size() > 0) {
            String resultIds = EForm.getIdsAsStringList(results);
            LogAction.addLogSynchronous(loggedInInfo, "FormsManager.findByStatus", "ids returned=" + resultIds);
        }

        return (results);
    }

    /**
     * get eform in group by group name
     *
     * @param groupName
     * @return list of EForms
     */
    @Override
    public List<EForm> getEfromInGroupByGroupName(LoggedInInfo loggedInInfo, String groupName) {
        List<EForm> results = eformDao.getEfromInGroupByGroupName(groupName);
        if (results.size() > 0) {
            String resultIds = EForm.getIdsAsStringList(results);
            LogAction.addLogSynchronous(loggedInInfo, "FormsManager.getEfromInGroupByGroupName",
                    "ids returned=" + resultIds);
        }

        return (results);
    }

    @Override
    public List<String> getGroupNames() {
        return eFormGroupDao.getGroupNames();
    }

    @Override
    public List<EFormData> findByDemographicId(LoggedInInfo loggedInInfo, Integer demographicId) {
        List<EFormData> results = eFormDataDao.findByDemographicId(demographicId);
        if (results.size() > 0) {
            String resultIds = EForm.getIdsAsStringList(results);
            LogAction.addLogSynchronous(loggedInInfo, "FormsManager.findByDemographicId", "ids returned=" + resultIds);
        }

        return (results);

    }

    @Override
    public List<EncounterForm> getAllEncounterForms() {
        List<EncounterForm> results = encounterFormDao.findAll();
        Collections.sort(results, EncounterForm.FORM_NAME_COMPARATOR);
        return (results);
    }

    @Override
    public List<EncounterForm> getSelectedEncounterForms() {
        List<EncounterForm> results = encounterFormDao.findAllNotHidden();
        Collections.sort(results, EncounterForm.FORM_NAME_COMPARATOR);
        return (results);
    }

    @Override
    public List<PatientForm> getEncounterFormsbyDemographicNumber(LoggedInInfo loggedInInfo, Integer demographicId,
                                                                  boolean getAllVersions, boolean getOnlyPDFReadyForms) {
        requireFormReadPrivilege(loggedInInfo, securityTarget(demographicId));

        return processEncounterForms(loggedInInfo, demographicId, getAllVersions, getOnlyPDFReadyForms);
    }

    private List<PatientForm> processEncounterForms(LoggedInInfo loggedInInfo, Integer demographicId,
                                                    boolean getAllVersions, boolean getOnlyPDFReadyForms) {
        // An attachment is stored as a number alone. It is only unique because one form can be attached, so this list
        // must not grow before attachments also store the source of the number.
        List<HistoryEntry> records = getOnlyPDFReadyForms
                ? getPDFReadyFormNames().stream().flatMap(name -> formHistory.records(loggedInInfo, demographicId, name).stream()
                        .filter(record -> isAttachable(record, name))).toList()
                : formHistory.chart(loggedInInfo, demographicId).records();
        Map<String, List<HistoryEntry>> byForm = new LinkedHashMap<>();
        for (HistoryEntry record : records) {
            if (!demographicId.equals(record.demographicNo())) continue;
            byForm.computeIfAbsent(record.form(), unused -> new ArrayList<>()).add(record);
        }
        List<List<HistoryEntry>> groups = new ArrayList<>(byForm.values());
        groups.sort(Comparator.comparing((List<HistoryEntry> group) -> group.getFirst().label(),
                Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(group -> group.getFirst().form()));
        List<PatientForm> result = new ArrayList<>();
        for (List<HistoryEntry> group : groups) {
            group.sort(Comparator.comparing(HistoryEntry::latest).reversed());
            if (getAllVersions) {
                group.forEach(entry -> result.add(new PatientForm(entry)));
            } else {
                result.add(new PatientForm(group.getFirst()));
            }
        }
        return result;
    }

    /** A record that cannot be opened stays in the list, so that an earlier attachment fails visibly instead of disappearing. */
    private boolean isAttachable(HistoryEntry record, String name) {
        if (record.formId() == null) return true;
        // The attachment is printed by this name and its number alone. Unless the name leads to the form, the number of a
        // record that the form keeps itself would be taken for a row of the original relation.
        if (record.ref().source().equals(record.formId())
                && installedForName(name, null).filter(plan -> plan.id().equals(record.formId())).isEmpty()) return false;
        return formCatalog.active(record.formId()).filter(plan -> plan.registration().attachableReport() != null).isPresent();
    }

    @Override
    public Set<String> getFormAttachmentIds(LoggedInInfo loggedInInfo, Integer demographicId) {
        requireFormReadPrivilege(loggedInInfo, securityTarget(demographicId));
        // Only the registered attachment sources can own a stored numeric link. Other chart
        // forms have independent id sequences and cannot establish ownership.
        return getPDFReadyFormNames().stream()
                .flatMap(name -> formHistory.records(loggedInInfo, demographicId, name).stream())
                .filter(record -> demographicId.equals(record.demographicNo()))
                .map(record -> Integer.toString(record.ref().id())).collect(Collectors.toSet());
    }

    private List<String> getPDFReadyFormNames() {
        List<String> pdfReadyFormList = new ArrayList<>();
        pdfReadyFormList.add("Annual");
        return pdfReadyFormList;
    }

    /**
     * Please refrain from using this method unless your form ID is sourced from PDF-ready forms, as the form ID alone is not guaranteed to be unique.
     * To generate a PDF of a specific form, provide both the form ID and name, as they collectively ensure accurate identification.
     */
    @Override
    public Path renderForm(HttpServletRequest request, HttpServletResponse response, Integer formId, Integer demographicNo) throws PDFGenerationException {
        EctFormData.PatientForm patientForm = null;
        List<EncounterForm> encounterFormList = getAllEncounterForms();
        List<String> pdfReadyFormList = getPDFReadyFormNames();

        for (EncounterForm encounterForm : encounterFormList) {
            String formName = encounterForm.getFormName();
            String table = encounterForm.getFormTable();
            if (!pdfReadyFormList.contains(formName)) {
                continue;
            }
            patientForm = new PatientForm(table, formName, formId, demographicNo);
        }

        if (patientForm == null) {
            throw new PDFGenerationException("Error Details: Form with id: " + formId + " is not a PDF-ready form");
        }

        return renderForm(request, response, patientForm);
    }

    @Override
    public Path renderForm(LoggedInInfo loggedInInfo, FormTransportContainer formTransportContainer) {
        requireFormReadPrivilege(loggedInInfo, securityTarget(formTransportContainer));

        LogAction.addLogSynchronous(loggedInInfo, "FormsManager.saveFormAsTempPdf", "");

        return ConvertToEdoc.saveAsTempPDF(formTransportContainer,
                new ConvertToEdoc.Services(nioFileManager, htmlPdfRenderService, servletContext));
    }

    /**
     * Renders the supplied patient form. When no patient form is supplied, the form metadata is read from the
     * request for the standalone preview flow.
     *
     * @param form    trusted patient form metadata, or null for a standalone preview
     * @param request the current request
     */
    @Override
    public Path renderForm(HttpServletRequest request, HttpServletResponse response, EctFormData.PatientForm form) throws PDFGenerationException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo != null && loggedInInfo.getLoggedInProvider() == null) {
            loggedInInfo = LoggedInInfo.getLoggedInInfoFromRequest(request);
        }
        requireFormReadPrivilege(loggedInInfo, securityTarget(form, request));
        if (form != null && form.problem != null) {
            // An attachment that cannot be printed must stop the packet, not leave it one form short.
            throw new PDFGenerationException("Error Details: Form [" + form.getFormName() + "] " + form.problem);
        }

        String name = form == null ? request.getParameter("formName") : form.getFormName();
        String table = form == null ? null : form.table;
        Optional<FormPlan> installed = installedForName(name, table);
        if (installed.isPresent()) {
            return renderInstalledForm(request, loggedInInfo, installed.get(), form == null ? request.getParameter("formId") : form.getFormId(),
                    form == null ? request.getParameter("demographicNo") : form.getDemoNo());
        }
        // The number may belong to the storage of a form that is installed but cannot be used now. The original print would
        // take it for a row of its own table.
        if (hasInstalledProblem(name, table)) {
            throw new PDFGenerationException("Error Details: Form [" + name + "] cannot be printed, because its installed form cannot be used at the moment");
        }

        FormTransportContainer formTransportContainer = getFormTransportContainer(request, response, form);
        Path path = null;
        try {
            path = ConvertToEdoc.saveAsTempPDF(formTransportContainer,
                    new ConvertToEdoc.Services(nioFileManager, htmlPdfRenderService, servletContext));
        } catch (Exception e) {
            throw new PDFGenerationException("Error Details: Form [" + formTransportContainer.getFormName() + "] could not be converted into a PDF", e);
        }
        if (path == null) {
            // ConvertToEdoc.saveAsTempPDF returns null (it does NOT throw) when the internal HTML->PDF
            // conversion fails (iText DocumentException / IO error is swallowed there). Without this
            // guard the null escapes to callers such as DocumentAttachmentManagerImpl.attachFormPDFs,
            // which dereferences it as path.toString() -> a context-free NPE / unmapped 500 on the
            // eForm-with-attachments fax/print path. Fail with a named exception instead, mirroring
            // FaxDocumentManagerImpl.getFormFaxDocument.
            throw new PDFGenerationException("Error Details: Form [" + formTransportContainer.getFormName() + "] could not be converted into a PDF");
        }
        return path;
    }

    /** The report that the form names for attachments. */
    private Path renderInstalledForm(HttpServletRequest request, LoggedInInfo loggedInInfo, FormPlan plan, String formId, String demographicNo)
            throws PDFGenerationException {
        String failure = "Error Details: Form [" + plan.title() + "] could not be converted into a PDF";
        try {
            int patient = Integer.parseInt(demographicNo);
            List<HistoryEntry> records = formHistory.records(loggedInInfo, patient, plan.id()).stream()
                    .filter(record -> record.demographicNo() == patient && String.valueOf(record.ref().id()).equals(formId)).toList();
            // The number alone may stand for a record of the original form and for one of the installed form. Never guess.
            if (records.size() != 1 || plan.registration().attachableReport() == null) throw new PDFGenerationException(failure);
            String source = records.getFirst().ref().source();
            byte[] report = formLifecycle.report(loggedInInfo, request.getSession(), new ReportCommand(plan.id(), patient, formId,
                    source.equals(plan.id()) ? null : source, null, null, plan.registration().attachableReport(), null));
            ByteArrayOutputStream content = new ByteArrayOutputStream(report.length);
            content.writeBytes(report);
            return nioFileManager.createTempFile(plan.id() + "_" + patient + "_" + formId + ".pdf", content);
        } catch (FormRefusal | HistoryUnavailable | IOException | NumberFormatException refused) {
            throw new PDFGenerationException(failure, refused);
        }
    }

    /**
     * Resolves an active native form package by registered name, explicit source/table, or the site's
     * {@code encounterForm} route/table mapping so renamed or table-claimed forms never silently fall back
     * to legacy {@link ConvertToEdoc} rendering.
     */
    private Optional<FormPlan> installedForName(String name, String table) {
        if (name != null) {
            Optional<FormPlan> byName = formCatalog.byName(name);
            if (byName.isPresent()) return byName;
            if (formCatalog.nameProblem(name).isPresent()) return Optional.empty();
        }
        if (table != null && !table.isBlank()) {
            Optional<FormPlan> byTable = formCatalog.reader(table);
            if (byTable.isPresent()) return byTable;
            if (formCatalog.sourceProblem(table).isPresent()) return Optional.empty();
        }
        if (name == null || encounterFormDao == null) return Optional.empty();
        List<EncounterForm> registered = encounterFormDao.findByFormName(name);
        if (registered == null || registered.isEmpty()) return Optional.empty();
        for (SiteForms.Row row : new SiteForms(registered).rows()) {
            Optional<FormPlan> byRoute = SiteForms.route(formCatalog, row.path(), row.parameters()).map(FormCatalog.Route::plan);
            if (byRoute.isPresent()) return byRoute;
            if (SiteForms.routeProblem(formCatalog, row.path()).isPresent()) return Optional.empty();
            if (row.table() != null) {
                Optional<FormPlan> byRowTable = formCatalog.reader(row.table());
                if (byRowTable.isPresent()) return byRowTable;
                if (formCatalog.sourceProblem(row.table()).isPresent()) return Optional.empty();
            }
        }
        return Optional.empty();
    }

    private boolean hasInstalledProblem(String name, String table) {
        if (name != null && formCatalog.nameProblem(name).isPresent()) return true;
        if (table != null && !table.isBlank() && formCatalog.sourceProblem(table).isPresent()) return true;
        if (name == null || encounterFormDao == null) return false;
        List<EncounterForm> registered = encounterFormDao.findByFormName(name);
        if (registered == null || registered.isEmpty()) return false;
        for (SiteForms.Row row : new SiteForms(registered).rows()) {
            if (SiteForms.routeProblem(formCatalog, row.path()).isPresent()) return true;
            if (row.table() != null && formCatalog.sourceProblem(row.table()).isPresent()) return true;
        }
        return false;
    }

    private FormTransportContainer getFormTransportContainer(HttpServletRequest request, HttpServletResponse response,
                                                             EctFormData.PatientForm form) throws PDFGenerationException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String formId = form == null ? request.getParameter("formId") : form.getFormId();
        String formName = form == null ? request.getParameter("formName") : form.getFormName();
        String demographicNo = form == null ? request.getParameter("demographicNo") : form.getDemoNo();
        String formPath;
        try {
            formPath = FormShortcutRouteResolver.resolve(demographicNo, formName, formId, null, null);
        } catch (SQLException | IllegalArgumentException e) {
            throw new PDFGenerationException("An error occurred while resolving the form render path.", e);
        }
        FormTransportContainer formTransportContainer = null;
        try {
            formTransportContainer = new FormTransportContainer(response, request, formPath);
            formTransportContainer.setDemographicNo(demographicNo);
            formTransportContainer.setProviderNo(loggedInInfo.getLoggedInProviderNo());
            formTransportContainer.setSubject(formName + " Form ID " + formId);
            formTransportContainer.setFormName(formName);
            formTransportContainer.setRealPath(request.getServletContext().getRealPath(File.separator));
        } catch (ServletException | IOException e) {
            throw new PDFGenerationException("An error occurred while processing the form. " + "Form name: " + formName,
                    e);
        }
        return formTransportContainer;
    }

    /**
     * Please refrain from using this method unless your form ID is sourced from PDF-ready forms, as the form ID alone is not guaranteed to be unique.
     * Fetch a specific form by providing both the form ID and name, as they collectively ensure accurate identification.
     */
    public PatientForm getFormById(LoggedInInfo loggedInInfo, Integer formId, Integer demographicNo) {
        requireFormReadPrivilege(loggedInInfo, securityTarget(demographicNo));

        PatientForm patientForm = null;
        List<EncounterForm> encounterFormList = getAllEncounterForms();
        List<String> pdfReadyFormList = getPDFReadyFormNames();

        for (EncounterForm encounterForm : encounterFormList) {
            String formName = encounterForm.getFormName();
            String table = encounterForm.getFormTable();
            if (!pdfReadyFormList.contains(formName)) {
                continue;
            }
            patientForm = new PatientForm(table, formName, formId, demographicNo);
            if (patientForm != null) {
                break;
            }
        }

        return patientForm;
    }

    private void requireFormReadPrivilege(LoggedInInfo loggedInInfo, String demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, FORM_SECURITY_OBJECT, SecurityInfoManager.READ,
                demographicNo)) {
            throw new SecurityException(MISSING_REQUIRED_FORM_SECURITY_OBJECT);
        }
    }

    private String securityTarget(Integer demographicNo) {
        return demographicNo == null ? null : String.valueOf(demographicNo);
    }

    private String securityTarget(String demographicNo) {
        return demographicNo == null || demographicNo.trim().isEmpty() ? null : demographicNo;
    }

    private String securityTarget(FormTransportContainer formTransportContainer) {
        return formTransportContainer == null ? null : securityTarget(formTransportContainer.getDemographicNo());
    }

    private String securityTarget(EctFormData.PatientForm form, HttpServletRequest request) {
        if (form != null) {
            return securityTarget(form.demographicId);
        }
        return request == null ? null : securityTarget(request.getParameter("demographicNo"));
    }

}
