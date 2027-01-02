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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable view models for the consultation request configuration pages.
 *
 * @since 2027-01-01
 */
public final class CarlosConsultationConfigViewModel {

    private CarlosConsultationConfigViewModel() {
    }

    /** A navigation entry in the consultation configuration sidebar. */
    public record NavItem(String href, String labelKey, boolean active) {
    }

    /** A department option belonging to an institution for client-side cascading dropdowns. */
    public record DepartmentOption(String id, String name) {
    }

    /** Display row for an institution in list or select controls. */
    public record InstitutionRow(int id, String name, String phone, String fax, String editUrl, String displayUrl) {
    }

    /** Display row for a department in list or assignment tables. */
    public record DepartmentRow(int id, String name, String editUrl, boolean assigned) {
    }

    /** Display row for a consultation service. */
    public record ServiceRow(int id, String desc, String displayUrl) {
    }

    /** Option row for specialist specialty selection. */
    public record SpecialtyOption(int id, String desc, boolean selected) {
    }

    /** Display row for a professional specialist in edit and service assignment tables. */
    public record SpecialistRow(String id, String displayName, String address, String phone, String fax, String editUrl,
            boolean assigned) {
    }

    /** Option row for referral eForm selection. */
    public record EformOption(int id, String formName, boolean selected) {
    }

    /** Client-side configuration and localized text for CPSO physician search. */
    public record CpsoSettings(boolean enabled, String searchUrl, String unavailable, String noResults,
            String tooManyResults, String phoneLabel, String faxLabel, String cpsoLabel) {
    }

    /** Serialized script settings for the add/edit specialist page. */
    public record SpecialistScriptSettings(Map<String, List<DepartmentOption>> departmentsByInstitution,
            String selectedInstitution, String selectedDepartment, String selectedDepartmentName, CpsoSettings cpso) {

        public SpecialistScriptSettings {
            Map<String, List<DepartmentOption>> copy = new LinkedHashMap<>();
            if (departmentsByInstitution != null) {
                departmentsByInstitution.forEach((key, value) -> copy.put(key, List.copyOf(value)));
            }
            departmentsByInstitution = Collections.unmodifiableMap(copy);
        }
    }

    /** Page model for {@code AddDepartment.jsp}. */
    public record AddDepartmentPage(List<NavItem> navItems, Integer id, String name, String annotation, String added,
            String submissionTokenParameter, String submissionToken) {

        public AddDepartmentPage {
            navItems = List.copyOf(navItems);
        }
    }

    /** Page model for {@code AddInstitution.jsp}. */
    public record AddInstitutionPage(List<NavItem> navItems, Integer id, ConsultationInstitutionForm institution,
            String added, String submissionTokenParameter, String submissionToken) {

        public AddInstitutionPage {
            navItems = List.copyOf(navItems);
        }
    }

    /** Page model for {@code AddService.jsp}. */
    public record AddServicePage(List<NavItem> navItems, String service, String added, String submissionTokenParameter,
            String submissionToken) {

        public AddServicePage {
            navItems = List.copyOf(navItems);
        }
    }

    /** Page model for {@code AddSpecialist.jsp}. */
    public record AddSpecialistPage(List<NavItem> navItems, Integer specId, ConsultationSpecialistForm specialist,
            String added, String submissionTokenParameter, String submissionToken, boolean referralNoInUse,
            boolean referralNoInvalid, String referralNoMsg, String consultationComments, boolean cpsoSearchEnabled,
            List<EformOption> eforms, List<SpecialtyOption> specialties, boolean anySpecialtySelected,
            List<InstitutionRow> institutions, SpecialistScriptSettings scriptSettings) {

        public AddSpecialistPage {
            navItems = List.copyOf(navItems);
            eforms = List.copyOf(eforms);
            specialties = List.copyOf(specialties);
            institutions = List.copyOf(institutions);
        }
    }

    /** Page model for {@code DeleteServices.jsp}. */
    public record DeleteServicesPage(List<NavItem> navItems, List<ServiceRow> services) {

        public DeleteServicesPage {
            navItems = List.copyOf(navItems);
            services = List.copyOf(services);
        }
    }

    /** Page model for {@code DisplayInstitution.jsp}. */
    public record DisplayInstitutionPage(List<NavItem> navItems, int id, String name, List<DepartmentRow> departments) {

        public DisplayInstitutionPage {
            navItems = List.copyOf(navItems);
            departments = List.copyOf(departments);
        }
    }

    /** Page model for {@code DisplayService.jsp}. */
    public record DisplayServicePage(List<NavItem> navItems, String serviceId, String serviceDesc,
            List<SpecialistRow> specialists) {

        public DisplayServicePage {
            navItems = List.copyOf(navItems);
            specialists = List.copyOf(specialists);
        }
    }

    /** Page model for {@code EditDepartments.jsp}. */
    public record EditDepartmentsPage(List<NavItem> navItems, List<DepartmentRow> departments) {

        public EditDepartmentsPage {
            navItems = List.copyOf(navItems);
            departments = List.copyOf(departments);
        }
    }

    /** Page model for {@code EditInstitutions.jsp}. */
    public record EditInstitutionsPage(List<NavItem> navItems, List<InstitutionRow> institutions) {

        public EditInstitutionsPage {
            navItems = List.copyOf(navItems);
            institutions = List.copyOf(institutions);
        }
    }

    /** Page model for {@code EditSpecialists.jsp}. */
    public record EditSpecialistsPage(List<NavItem> navItems, String added, List<SpecialistRow> specialists) {

        public EditSpecialistsPage {
            navItems = List.copyOf(navItems);
            specialists = List.copyOf(specialists);
        }
    }

    /** Page model for {@code EnableRequestResponse.jsp}. */
    public record EnableRequestResponsePage(List<NavItem> navItems, boolean consultRequestEnabled,
            boolean consultResponseEnabled, boolean updated) {

        public EnableRequestResponsePage {
            navItems = List.copyOf(navItems);
        }
    }

    /** Page model for {@code ShowAllInstitutions.jsp}. */
    public record ShowAllInstitutionsPage(List<NavItem> navItems, List<InstitutionRow> institutions) {

        public ShowAllInstitutionsPage {
            navItems = List.copyOf(navItems);
            institutions = List.copyOf(institutions);
        }
    }

    /** Page model for {@code ShowAllServices.jsp}. */
    public record ShowAllServicesPage(List<NavItem> navItems, List<ServiceRow> services) {

        public ShowAllServicesPage {
            navItems = List.copyOf(navItems);
            services = List.copyOf(services);
        }
    }
}
