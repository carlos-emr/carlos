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


package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dto.ClinicFormDto;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences.CLINIC_SETTINGS_KEYS;
import io.github.carlos_emr.carlos.log.LogAction;

import java.util.EnumMap;
import java.util.Map;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class ClinicManageController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private final ClinicDAO clinicDAO;
    private final SystemPreferencesDao systemPreferencesDao;

    public ClinicManageController(SecurityInfoManager securityInfoManager, ClinicDAO clinicDAO,
            SystemPreferencesDao systemPreferencesDao) {
        this.securityInfoManager = securityInfoManager;
        this.clinicDAO = clinicDAO;
        this.systemPreferencesDao = systemPreferencesDao;
    }

    @RequestMapping(path = "/admin/ManageClinic", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "phoneError", view = "/WEB-INF/jsp/common/phoneFormError.jsp")
    @Outcome(view = "/WEB-INF/jsp/admin/clinicAdmin.jsp")
    @Outcome(name = "input", status = 400)
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if ("update".equals(request.getParameter("method"))) {
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)) {
                throw new SecurityException("missing required sec object (_admin)");
            }
            if (!"POST".equalsIgnoreCase(request.getMethod())) {
                response.setHeader("Allow", "POST");
                response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }
            return update(request, response);
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        return view(request, response);
    }

    public String view(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        Clinic clinic = clinicDAO.getClinic();
        String expected = request.getParameter("expectedClinicId");
        if (expected != null && !matchesManagedClinic(clinic, expected)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        ClinicFormDto dto = ClinicFormDto.from(clinic);
        populateClinicSettings(dto);
        this.setClinic(dto);
        request.setAttribute("clinicForm", clinic);
        request.setAttribute("clinicSettings", dto);
        return SUCCESS;
    }

    public String update(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        ClinicFormDto dto = this.getClinic();
        if (dto == null) {
            dto = new ClinicFormDto();
        }
        Clinic previous = clinicDAO.getClinic();
        String expected = request.getParameter("clinic.id");
        if (previous != null && (previous.getId() == null || previous.getId() <= 0)
                || expected != null && !(expected.isEmpty() && previous == null) && !matchesManagedClinic(previous, expected)) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        Clinic entity = previous == null ? new Clinic() : previous;
        var phones = new PhoneColumnForm(request, "clinic", null);
        String phone = "appointment.addappointment.msgPhone";
        String fax = "admin.provider.formFax";
        phones.add("clinic_phone", "clinic.clinicPhone", phone, entity.getClinicPhone(), entity::setClinicPhone,
                () -> entity.clinicPhoneAsNumber().stored());
        phones.add("clinic_fax", "clinic.clinicFax", fax, entity.getClinicFax(), entity::setClinicFax,
                () -> entity.clinicFaxAsNumber().stored());
        phones.addList("clinic_delim_phone", "clinic.clinicDelimPhone", phone, entity.storedClinicDelimPhone(),
                entity::setClinicDelimPhone, entity::storedClinicDelimPhone);
        phones.addList("clinic_delim_fax", "clinic.clinicDelimFax", fax, entity.storedClinicDelimFax(),
                entity::setClinicDelimFax, entity::storedClinicDelimFax);
        var checked = phones.check();
        if (checked.refused()) return phones.refuse(checked, response);
        entity.setClinicName(dto.getClinicName());
        entity.setClinicAddress(dto.getClinicAddress());
        entity.setClinicCity(dto.getClinicCity());
        entity.setClinicPostal(dto.getClinicPostal());
        entity.setClinicLocationCode(dto.getClinicLocationCode());
        entity.setClinicProvince(dto.getClinicProvince());
        if ("A".equals(dto.getStatus()) || "I".equals(dto.getStatus())) {
            entity.setStatus(dto.getStatus());
        }
        phones.save(checked, () -> clinicDAO.save(entity), entity::getId);

        ClinicFormDto refreshed = ClinicFormDto.from(entity);
        if (clinicSettingsSubmitted) {
            int rxLevel = dto.getRxInteractionWarningLevel();
            if (rxLevel < 0 || rxLevel > 4) {
                rxLevel = 0;
            }
            Map<CLINIC_SETTINGS_KEYS, String> prefUpdates = new EnumMap<>(CLINIC_SETTINGS_KEYS.class);
            prefUpdates.put(CLINIC_SETTINGS_KEYS.enable_digital_signatures, String.valueOf(dto.isEnableDigitalSignatures()));
            prefUpdates.put(CLINIC_SETTINGS_KEYS.rx_interaction_warning_level, String.valueOf(rxLevel));
            prefUpdates.put(CLINIC_SETTINGS_KEYS.enable_group_notes, String.valueOf(dto.isEnableGroupNotes()));
            prefUpdates.put(CLINIC_SETTINGS_KEYS.enable_encounter_time, String.valueOf(dto.isEnableEncounterTime()));
            systemPreferencesDao.upsertPreferences(prefUpdates);

            LogAction.addLogSynchronous(loggedInInfo, "ClinicManage.update",
                    "enable_digital_signatures=" + dto.isEnableDigitalSignatures()
                            + ",rx_interaction_warning_level=" + rxLevel
                            + ",enable_group_notes=" + dto.isEnableGroupNotes()
                            + ",enable_encounter_time=" + dto.isEnableEncounterTime());

            refreshed.setEnableDigitalSignatures(dto.isEnableDigitalSignatures());
            refreshed.setRxInteractionWarningLevel(rxLevel);
            refreshed.setEnableGroupNotes(dto.isEnableGroupNotes());
            refreshed.setEnableEncounterTime(dto.isEnableEncounterTime());
        } else {
            populateClinicSettings(refreshed);
        }
        this.setClinic(refreshed);
        request.setAttribute("clinicForm", entity);
        request.setAttribute("clinicSettings", refreshed);
        request.setAttribute("saved", Boolean.TRUE);

        return SUCCESS;
    }

    private void populateClinicSettings(ClinicFormDto dto) {
        dto.setEnableDigitalSignatures(systemPreferencesDao.isReadBooleanPreference(CLINIC_SETTINGS_KEYS.enable_digital_signatures));
        dto.setRxInteractionWarningLevel(systemPreferencesDao.getReadIntPreference(CLINIC_SETTINGS_KEYS.rx_interaction_warning_level, 0, 0, 4));
        dto.setEnableGroupNotes(systemPreferencesDao.isReadBooleanPreference(CLINIC_SETTINGS_KEYS.enable_group_notes));
        dto.setEnableEncounterTime(systemPreferencesDao.isReadBooleanPreference(CLINIC_SETTINGS_KEYS.enable_encounter_time));
    }

    @FormField
    private ClinicFormDto clinic = new ClinicFormDto();
    @FormField
    private boolean clinicSettingsSubmitted;

    private static boolean matchesManagedClinic(Clinic clinic, String expected) {
        return clinic != null && clinic.getId() != null && clinic.getId() > 0
                && clinic.getId().toString().equals(expected);
    }

    public ClinicFormDto getClinic() {
        return clinic;
    }

    public void setClinic(ClinicFormDto clinic) {
        this.clinic = clinic;
    }

    public void setClinicSettingsSubmitted(boolean clinicSettingsSubmitted) {
        this.clinicSettingsSubmitted = clinicSettingsSubmitted;
    }
}
