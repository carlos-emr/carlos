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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutitionDepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.Department;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.Institution;
import io.github.carlos_emr.carlos.commn.model.InstitutionDepartment;
import io.github.carlos_emr.carlos.commn.model.InstitutionDepartmentPK;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialists;
import io.github.carlos_emr.carlos.consultation.dto.SpecialistListRow;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.AddDepartmentPage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.AddInstitutionPage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.AddServicePage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.AddSpecialistPage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.CpsoSettings;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.DeleteServicesPage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.DepartmentOption;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.DepartmentRow;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.DisplayInstitutionPage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.DisplayServicePage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.EditDepartmentsPage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.EditInstitutionsPage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.EditSpecialistsPage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.EformOption;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.EnableRequestResponsePage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.InstitutionRow;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.NavItem;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.ServiceRow;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.ShowAllInstitutionsPage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.ShowAllServicesPage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.SpecialistRow;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.SpecialistScriptSettings;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.SpecialtyOption;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * Assembles immutable view models for all consultation request configuration pages.
 *
 * @since 2027-01-01
 */
@Component
public class CarlosConsultationConfigViewModelAssembler {

    private static final String CONFIG_PREFIX = "/encounter/oscarConsultationRequest/config/";
    private static final String CPSO_LABEL_PREFIX = "encounter.oscarConsultationRequest.config.AddSpecialist.cpsoSearch.";

    private record NavSpec(String viewName, String labelKey) {
    }

    private static final List<NavSpec> NAV_SPECS = List.of(
            new NavSpec("ViewEnableRequestResponse", "encounter.oscarConsultationRequest.config.btnEnableRequestResponse"),
            new NavSpec("ViewAddSpecialist", "encounter.oscarConsultationRequest.config.btnAddSpecialist"),
            new NavSpec("ViewAddService", "encounter.oscarConsultationRequest.config.btnAddService"),
            new NavSpec("ViewEditSpecialists", "encounter.oscarConsultationRequest.config.btnEditSpecialists"),
            new NavSpec("ViewShowAllServices", "encounter.oscarConsultationRequest.config.btnShowAllServices"),
            new NavSpec("ViewDeleteServices", "encounter.oscarConsultationRequest.config.btnDeleteServices"),
            new NavSpec("ViewAddInstitution", "encounter.oscarConsultationRequest.config.btnAddInstitution"),
            new NavSpec("ViewEditInstitutions", "encounter.oscarConsultationRequest.config.btnEditInstitutions"),
            new NavSpec("ViewAddDepartment", "encounter.oscarConsultationRequest.config.btnAddDepartment"),
            new NavSpec("ViewEditDepartments", "encounter.oscarConsultationRequest.config.btnEditDepartments"),
            new NavSpec("ViewShowAllInstitutions", "encounter.oscarConsultationRequest.config.btnShowAllInstitutions"));

    private final InstitutionDao institutionDao;
    private final DepartmentDao departmentDao;
    private final InstitutitionDepartmentDao institutionDepartmentDao;
    private final ConsultationServiceDao consultationServiceDao;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final ServiceSpecialistsDao serviceSpecialistsDao;
    private final EFormDao eFormDao;
    private final PropertyDao propertyDao;

    public CarlosConsultationConfigViewModelAssembler(InstitutionDao institutionDao, DepartmentDao departmentDao,
            InstitutitionDepartmentDao institutionDepartmentDao, ConsultationServiceDao consultationServiceDao,
            ProfessionalSpecialistDao professionalSpecialistDao, ServiceSpecialistsDao serviceSpecialistsDao,
            EFormDao eFormDao, PropertyDao propertyDao) {
        this.institutionDao = institutionDao;
        this.departmentDao = departmentDao;
        this.institutionDepartmentDao = institutionDepartmentDao;
        this.consultationServiceDao = consultationServiceDao;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.serviceSpecialistsDao = serviceSpecialistsDao;
        this.eFormDao = eFormDao;
        this.propertyDao = propertyDao;
    }

    /** Assembles the model for adding or editing a department. */
    public AddDepartmentPage assembleAddDepartment(HttpServletRequest request, Integer id, String name,
            String annotation, String added) {
        String token = id == null ? issueToken(request, FormSubmissionGuard.Scope.CONSULTATION_DEPARTMENT_ADD) : null;
        return new AddDepartmentPage(buildNav(request), id, name, annotation, added,
                FormSubmissionGuard.PARAMETER, token);
    }

    /** Assembles the model for adding or editing an institution. */
    public AddInstitutionPage assembleAddInstitution(HttpServletRequest request, Integer id,
            ConsultationInstitutionForm institution, String added) {
        String token = id == null ? issueToken(request, FormSubmissionGuard.Scope.CONSULTATION_INSTITUTION_ADD) : null;
        return new AddInstitutionPage(buildNav(request), id, institution, added,
                FormSubmissionGuard.PARAMETER, token);
    }

    /** Assembles the model for adding a consultation service. */
    public AddServicePage assembleAddService(HttpServletRequest request, String service, String added) {
        String token = issueToken(request, FormSubmissionGuard.Scope.CONSULTATION_SERVICE_ADD);
        return new AddServicePage(buildNav(request), service, added, FormSubmissionGuard.PARAMETER, token);
    }

    /** Assembles the model for adding or editing a specialist. */
    public AddSpecialistPage assembleAddSpecialist(HttpServletRequest request, Locale locale, Integer specId,
            ConsultationSpecialistForm specialist, String added, boolean referralNoInUse, boolean referralNoInvalid) {
        CarlosProperties properties = CarlosProperties.getInstance();
        String referralNoMsg = properties.getProperty("referral_no.msg", "Use letters and digits only");
        String consultationComments = properties.getProperty("consultation_comments", "");
        boolean cpsoSearchEnabled = isCpsoSearchEnabled(properties);

        List<EformOption> eformOptions = new ArrayList<>();
        for (EForm eform : eFormDao.findAll(true)) {
            boolean selected = specialist != null && Objects.equals(specialist.eformId(), eform.getId());
            eformOptions.add(new EformOption(eform.getId(), eform.getFormName(), selected));
        }

        String selectedSpecType = specialist == null ? null : specialist.specType();
        List<SpecialtyOption> specialtyOptions = new ArrayList<>();
        boolean anySpecialtySelected = false;
        for (ConsultationServices service : consultationServiceDao.findActive()) {
            boolean selected = String.valueOf(service.getServiceId()).equals(selectedSpecType);
            if (selected) {
                anySpecialtySelected = true;
            }
            specialtyOptions.add(new SpecialtyOption(service.getServiceId(), service.getServiceDesc(), selected));
        }

        String contextPath = request.getContextPath();
        List<Institution> allInstitutions = institutionDao.findAll();
        List<InstitutionRow> institutionRows = new ArrayList<>(allInstitutions.size());
        Map<String, List<DepartmentOption>> departmentsByInstitution = new LinkedHashMap<>();
        for (Institution institution : allInstitutions) {
            institutionRows.add(toInstitutionRow(contextPath, institution));
            List<DepartmentOption> options = new ArrayList<>();
            for (InstitutionDepartment link : institutionDepartmentDao.findByInstitutionId(institution.getId())) {
                int deptId = link.getId().getDepartmentId();
                Department department = departmentDao.find(deptId);
                if (department != null) {
                    options.add(new DepartmentOption(String.valueOf(deptId), department.getName()));
                }
            }
            departmentsByInstitution.put(String.valueOf(institution.getId()), options);
        }

        String selectedInstitution = specialist == null || specialist.institution() == null
                ? null : specialist.institution().toString();
        String selectedDepartment = specialist == null || specialist.department() == null
                ? null : specialist.department().toString();
        String selectedDepartmentName = null;
        if (specialist != null && specialist.department() != null) {
            Department department = departmentDao.find(specialist.department().intValue());
            if (department != null) {
                selectedDepartmentName = department.getName();
            }
        }

        Locale resolvedLocale = locale == null ? Locale.getDefault() : locale;
        CpsoSettings cpsoSettings = new CpsoSettings(
                cpsoSearchEnabled,
                contextPath + "/encounter/CpsoSearch",
                LocaleUtils.getMessage(resolvedLocale, CPSO_LABEL_PREFIX + "unavailable"),
                LocaleUtils.getMessage(resolvedLocale, CPSO_LABEL_PREFIX + "noResults"),
                LocaleUtils.getMessage(resolvedLocale, CPSO_LABEL_PREFIX + "tooManyResults"),
                LocaleUtils.getMessage(resolvedLocale, CPSO_LABEL_PREFIX + "phoneLabel"),
                LocaleUtils.getMessage(resolvedLocale, CPSO_LABEL_PREFIX + "faxLabel"),
                LocaleUtils.getMessage(resolvedLocale, CPSO_LABEL_PREFIX + "cpsoLabel"));

        SpecialistScriptSettings scriptSettings = new SpecialistScriptSettings(
                departmentsByInstitution, selectedInstitution, selectedDepartment, selectedDepartmentName, cpsoSettings);

        String token = specId == null ? issueToken(request, FormSubmissionGuard.Scope.CONSULTATION_SPECIALIST_ADD) : null;
        return new AddSpecialistPage(buildNav(request), specId, specialist, added,
                FormSubmissionGuard.PARAMETER, token, referralNoInUse, referralNoInvalid,
                referralNoMsg, consultationComments, cpsoSearchEnabled,
                eformOptions, specialtyOptions, anySpecialtySelected, institutionRows, scriptSettings);
    }

    /** Assembles the model for deleting consultation services. */
    public DeleteServicesPage assembleDeleteServices(HttpServletRequest request) {
        return new DeleteServicesPage(buildNav(request), buildServiceRows(request.getContextPath()));
    }

    /** Assembles the model for showing departments linked to an institution. */
    public DisplayInstitutionPage assembleDisplayInstitution(HttpServletRequest request, int id, String name) {
        String contextPath = request.getContextPath();
        List<DepartmentRow> rows = new ArrayList<>();
        for (Department department : departmentDao.findAll()) {
            boolean assigned = institutionDepartmentDao.find(new InstitutionDepartmentPK(id, department.getId())) != null;
            rows.add(new DepartmentRow(department.getId(), department.getName(),
                    buildDepartmentEditUrl(contextPath, department.getId()), assigned));
        }
        return new DisplayInstitutionPage(buildNav(request), id, name, rows);
    }

    /** Assembles the model for assigning specialists to a consultation service. */
    public DisplayServicePage assembleDisplayService(HttpServletRequest request, String serviceId, String serviceDesc) {
        Set<String> assignedIds = new HashSet<>();
        for (ServiceSpecialists link : serviceSpecialistsDao.findByServiceId(ConversionUtils.fromIntString(serviceId))) {
            assignedIds.add(String.valueOf(link.getId().getSpecId()));
        }
        String contextPath = request.getContextPath();
        List<SpecialistRow> rows = new ArrayList<>();
        for (SpecialistListRow specialist : professionalSpecialistDao.findListRows()) {
            String specId = specialist.id().toString();
            rows.add(toSpecialistRow(contextPath, specialist, assignedIds.contains(specId)));
        }
        return new DisplayServicePage(buildNav(request), serviceId, StringUtils.defaultString(serviceDesc), rows);
    }

    /** Assembles the model for editing or deleting departments. */
    public EditDepartmentsPage assembleEditDepartments(HttpServletRequest request) {
        String contextPath = request.getContextPath();
        List<DepartmentRow> rows = new ArrayList<>();
        for (Department department : departmentDao.findAll()) {
            rows.add(new DepartmentRow(department.getId(), department.getName(),
                    buildDepartmentEditUrl(contextPath, department.getId()), false));
        }
        return new EditDepartmentsPage(buildNav(request), rows);
    }

    /** Assembles the model for editing or deleting institutions. */
    public EditInstitutionsPage assembleEditInstitutions(HttpServletRequest request) {
        return new EditInstitutionsPage(buildNav(request), buildInstitutionRows(request.getContextPath()));
    }

    /** Assembles the model for editing or deleting specialists. */
    public EditSpecialistsPage assembleEditSpecialists(HttpServletRequest request, String added) {
        String contextPath = request.getContextPath();
        List<SpecialistRow> rows = new ArrayList<>();
        for (SpecialistListRow specialist : professionalSpecialistDao.findListRows()) {
            rows.add(toSpecialistRow(contextPath, specialist, false));
        }
        return new EditSpecialistsPage(buildNav(request), added, rows);
    }

    /** Assembles the model for enabling or disabling consultation requests and responses. */
    public EnableRequestResponsePage assembleEnableRequestResponse(HttpServletRequest request, boolean updated) {
        boolean requestEnabled = isPropertyEnabled(ConsultationManager.CON_REQUEST_ENABLED);
        boolean responseEnabled = isPropertyEnabled(ConsultationManager.CON_RESPONSE_ENABLED);
        if (!requestEnabled && !responseEnabled) {
            requestEnabled = true;
        }
        return new EnableRequestResponsePage(buildNav(request), requestEnabled, responseEnabled, updated);
    }

    /** Assembles the model for listing all institutions. */
    public ShowAllInstitutionsPage assembleShowAllInstitutions(HttpServletRequest request) {
        return new ShowAllInstitutionsPage(buildNav(request), buildInstitutionRows(request.getContextPath()));
    }

    /** Assembles the model for listing all active consultation services. */
    public ShowAllServicesPage assembleShowAllServices(HttpServletRequest request) {
        return new ShowAllServicesPage(buildNav(request), buildServiceRows(request.getContextPath()));
    }

    private List<NavItem> buildNav(HttpServletRequest request) {
        String contextPath = request.getContextPath();
        String uri = StringUtils.defaultString(request.getRequestURI());
        int lastSlash = uri.lastIndexOf('/');
        String filename = lastSlash >= 0 ? uri.substring(lastSlash + 1) : uri;
        boolean notUpdating = request.getAttribute("upd") == null;

        List<NavItem> items = new ArrayList<>(NAV_SPECS.size());
        for (NavSpec spec : NAV_SPECS) {
            boolean active = notUpdating && spec.viewName().equals(filename);
            String href = LocalAddress.of(contextPath + CONFIG_PREFIX + spec.viewName()).toString();
            items.add(new NavItem(href, spec.labelKey(), active));
        }
        return items;
    }

    private List<InstitutionRow> buildInstitutionRows(String contextPath) {
        List<InstitutionRow> rows = new ArrayList<>();
        for (Institution institution : institutionDao.findAll()) {
            rows.add(toInstitutionRow(contextPath, institution));
        }
        return rows;
    }

    private static InstitutionRow toInstitutionRow(String contextPath, Institution institution) {
        String editUrl = LocalAddress.of(contextPath + "/encounter/EditInstitutions")
                .with("id", institution.getId()).toString();
        String displayUrl = LocalAddress.of(contextPath + "/encounter/ShowAllInstitutions")
                .with("id", institution.getId()).toString();
        return new InstitutionRow(institution.getId(), institution.getName(), institution.getPhone(),
                institution.getFax(), editUrl, displayUrl);
    }

    private static String buildDepartmentEditUrl(String contextPath, int departmentId) {
        return LocalAddress.of(contextPath + "/encounter/EditDepartments").with("id", departmentId).toString();
    }

    private List<ServiceRow> buildServiceRows(String contextPath) {
        List<ServiceRow> rows = new ArrayList<>();
        for (ConsultationServices service : consultationServiceDao.findActive()) {
            String displayUrl = LocalAddress.of(contextPath + "/encounter/ShowAllServices")
                    .with("serviceId", service.getServiceId()).toString();
            rows.add(new ServiceRow(service.getServiceId(), service.getServiceDesc(), displayUrl));
        }
        return rows;
    }

    private static SpecialistRow toSpecialistRow(String contextPath, SpecialistListRow specialist, boolean assigned) {
        String specId = specialist.id().toString();
        String proLetters = specialist.professionalLetters();
        String displayName = StringUtils.defaultString(specialist.lastName()) + " "
                + StringUtils.defaultString(specialist.firstName())
                + (proLetters == null ? "" : " " + proLetters);
        // Preserve ProfessionalSpecialist.getStreetAddress() trimming for raw projected values.
        String address = StringUtils.trimToEmpty(specialist.streetAddress());
        String editUrl = LocalAddress.of(contextPath + "/encounter/EditSpecialists").with("specId", specId).toString();
        return new SpecialistRow(specId, displayName, address, specialist.phoneNumber(), specialist.faxNumber(),
                editUrl, assigned);
    }

    private boolean isPropertyEnabled(String propertyName) {
        List<Property> results = propertyDao.findByName(propertyName);
        return !results.isEmpty() && ConsultationManager.ENABLED_YES.equals(results.get(0).getValue());
    }

    private static boolean isCpsoSearchEnabled(CarlosProperties properties) {
        String raw = properties.getProperty("CPSO_SEARCH", "true").trim();
        return !"false".equalsIgnoreCase(raw)
                && !"no".equalsIgnoreCase(raw)
                && !"off".equalsIgnoreCase(raw)
                && !"0".equals(raw);
    }

    private static String issueToken(HttpServletRequest request, FormSubmissionGuard.Scope scope) {
        HttpSession session = request.getSession(false);
        return session == null ? null : FormSubmissionGuard.issue(session, scope, null);
    }
}
