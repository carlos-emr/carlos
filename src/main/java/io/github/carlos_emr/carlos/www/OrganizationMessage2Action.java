/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.www;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.services.OrganizationMessageManager;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.dao.FacilityMessageDao;
import io.github.carlos_emr.carlos.commn.dto.FacilityMessageFormDto;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.FacilityMessage;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.struts2.interceptor.parameter.StrutsParameter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

public class OrganizationMessage2Action extends MessageBannerAction {
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);


    private OrganizationMessageManager mgr = SpringUtils.getBean(OrganizationMessageManager.class);
    private FacilityDao facilityDao = SpringUtils.getBean(FacilityDao.class);
    private FacilityMessageDao facilityMessageDao = SpringUtils.getBean(FacilityMessageDao.class);
    private ProgramManager programManager = SpringUtils.getBean(ProgramManager.class);
    private ProgramManager2 programManager2 = SpringUtils.getBean(ProgramManager2.class);

    @Override
    protected SecurityInfoManager securityInfoManager() {
        return securityInfoManager;
    }

    /** Facility id the legacy form and {@code FacilityMessageDao} use for an all-facilities message. */
    private static final int GLOBAL_FACILITY_ID = 0;

    /** A blank day is allowed (the save keeps or defaults the date); otherwise strict yyyy-MM-dd. */
    private static boolean isValidExpiryDay(String day) {
        if (StringUtils.isBlank(day)) {
            return true;
        }
        try {
            java.time.LocalDate.parse(day.trim());
            return true;
        } catch (java.time.format.DateTimeParseException e) {
            return false;
        }
    }

    /**
     * A blank value is allowed (the save defaults it); otherwise one or two plain digits no greater
     * than {@code max}. Digits alone cannot be negative, so zero is the implicit minimum.
     */
    private static boolean isDigitsAtMost(String value, int max) {
        if (StringUtils.isBlank(value)) {
            return true;
        }
        String trimmed = value.trim();
        if (trimmed.length() > 2 || !trimmed.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return false;
        }
        return Integer.parseInt(trimmed) <= max;
    }

    /** {@code null} and {@code 0} both mean "every facility" to the list query and the form. */
    private static boolean isGlobalFacility(Integer facilityId) {
        return facilityId == null || facilityId == GLOBAL_FACILITY_ID;
    }

    /**
     * A full administrator managing the current facility may edit its own messages and the
     * all-facilities messages listed alongside them, never another facility's.
     */
    private static boolean isGlobalOrCurrent(Integer messageFacilityId, Integer currentFacilityId) {
        return isGlobalFacility(messageFacilityId) || Objects.equals(messageFacilityId, currentFacilityId);
    }

    @Override
    public String list() {
        // Fails closed without a session; the facility is read from it, never a new one.
        LoggedInInfo.requireHttpSession(request);
        Facility facility = resolveCurrentFacility();
        Integer facilityId = facility != null ? facility.getId() : null;

        List<FacilityMessage> activeMessages = mgr.getMessagesByFacilityIdOrNull(facilityId);

        for (FacilityMessage msg : activeMessages) {
            if (msg.getProgramId() != null) {
                Program program = programManager2.getProgram(LoggedInInfo.getLoggedInInfoFromSession(request), msg.getProgramId());
                if (program != null) {
                    msg.setProgramName(program.getName());
                } else {
                    msg.setProgramName("N/A");
                }
            } else {
                msg.setProgramName("N/A");
            }
        }
        if (activeMessages != null && activeMessages.size() > 0)
            request.setAttribute("ActiveFacilityMessages", activeMessages);
        return "list";
    }

    @Override
    public String edit() {
        Facility currentFacility = requireCurrentFacility();
        String messageId = request.getParameter("id");

        List<Facility> facilities = new ArrayList<Facility>();
        facilities.add(currentFacility);

        // nosemgrep: tainted-session-from-http-request -- facilities list is sourced from existing session attribute (currentFacility), not raw user input
        request.getSession().setAttribute("facilities", facilities);

        List<Program> programs = programManager.getPrograms(currentFacility.getId());
        request.setAttribute("programs", programs);

        if (messageId != null && !messageId.isBlank()) {
            FacilityMessage msg = mgr.getMessage(messageId);

            if (msg == null) {
                addActionMessage(getText("system_message.missing"));
                return list();
            }
            if (!isGlobalOrCurrent(msg.getFacilityId(), currentFacility.getId())) {
                throw new SecurityException("Facility message is outside current facility scope");
            }
            this.setFacility_message(FacilityMessageFormDto.from(msg));
        }

        return "edit";
    }

    @Override
    public String save() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        Facility currentFacility = requireCurrentFacility();
        Integer currentFacilityId = currentFacility.getId();

        FacilityMessageFormDto dto = this.getFacility_message();
        if (dto == null) {
            dto = new FacilityMessageFormDto();
        }

        if (dto.getFacilityId() != null && dto.getFacilityId() != 0
                && !Objects.equals(dto.getFacilityId(), currentFacilityId)) {
            throw new SecurityException("Facility message is outside current facility scope");
        }

        Integer targetId = dto.getId();
        if (targetId == null) {
            String rawId = StringUtils.trimToNull(request.getParameter("id"));
            if (rawId != null) {
                try {
                    targetId = Integer.valueOf(rawId);
                } catch (NumberFormatException e) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
            }
        }

        // Validate the expiry fields before touching the entity: FacilityMessage's setters throw on a
        // malformed day, hour or minute, which reached the user as a 500 instead of a 400.
        String expiryHour = StringUtils.isNotBlank(dto.getExpiry_hour())
                ? dto.getExpiry_hour()
                : request.getParameter("expiry_hour");
        String expiryMinute = StringUtils.isNotBlank(dto.getExpiry_minute())
                ? dto.getExpiry_minute()
                : request.getParameter("expiry_minute");
        if (!isValidExpiryDay(dto.getExpiry_day())
                || !isDigitsAtMost(expiryHour, 23) || !isDigitsAtMost(expiryMinute, 59)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        FacilityMessage entity;
        if (targetId != null && targetId > 0) {
            entity = mgr.getMessage(String.valueOf(targetId));
            if (entity == null || !isGlobalOrCurrent(entity.getFacilityId(), currentFacilityId)) {
                throw new SecurityException("Facility message is outside current facility scope");
            }
        } else {
            entity = new FacilityMessage();
        }

        Integer programId = dto.getProgramId();
        if (programId != null && programId > 0) {
            List<Program> facilityPrograms = programManager.getPrograms(currentFacilityId);
            boolean belongsToFacility = facilityPrograms != null
                    && facilityPrograms.stream().anyMatch(p -> p != null && Objects.equals(p.getId(), programId));
            if (!belongsToFacility) {
                throw new SecurityException("Program is outside current facility scope");
            }
            entity.setProgramId(programId);
        } else {
            entity.setProgramId(null);
        }

        entity.setMessage(dto.getMessage());
        if (StringUtils.isNotBlank(dto.getExpiry_day())) {
            entity.setExpiry_day(dto.getExpiry_day().trim());
        } else if (request.getParameter("facility_message.expiry_day") != null) {
            entity.setExpiryDate(new Date());
        }
        if (StringUtils.isNotBlank(expiryHour)) {
            entity.setExpiry_hour(expiryHour.trim());
        } else if (request.getParameter("facility_message.expiry_hour") != null
                || request.getParameter("expiry_hour") != null) {
            entity.setExpiry_hour("0");
        }
        if (StringUtils.isNotBlank(expiryMinute)) {
            entity.setExpiry_minute(expiryMinute.trim());
        } else if (request.getParameter("facility_message.expiry_minute") != null
                || request.getParameter("expiry_minute") != null) {
            entity.setExpiry_minute("0");
        }

        entity.setCreationDate(new Date());
        // The form's blank facility option (0) is the all-facilities message the list shows in
        // every facility. A request without the field binds to the current facility (the narrower
        // scope); any other value was checked above to be the current facility.
        if (Objects.equals(dto.getFacilityId(), GLOBAL_FACILITY_ID)) {
            entity.setFacilityId(GLOBAL_FACILITY_ID);
            entity.setFacilityName("");
        } else {
            entity.setFacilityId(currentFacilityId);
            Facility managedFacility = facilityDao.find(currentFacilityId);
            String facilityName = managedFacility != null
                    ? StringUtils.defaultString(managedFacility.getName())
                    : StringUtils.defaultString(currentFacility.getName());
            entity.setFacilityName(facilityName);
        }

        mgr.saveFacilityMessage(entity);

        addActionMessage(getText("system_message.saved"));
        return list();
    }

    @Override
    public String view() {
        // Fails closed without a session; the facility is read from it, never a new one.
        LoggedInInfo.requireHttpSession(request);
        Facility facility = resolveCurrentFacility();
        Integer facilityId = facility != null ? facility.getId() : null;
        Integer programId = null;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("not logged in");
        }
        ProgramProvider pp = programManager2.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
        if (pp != null) {
            programId = pp.getProgramId().intValue();
        }
        List<FacilityMessage> messages = facilityMessageDao.getMessagesByFacilityIdOrNullAndProgramIdOrNull(facilityId, programId);
        if (messages != null && messages.size() > 0) {
            request.setAttribute("FacilityMessages", messages);
        }
        return "view";
    }

    private Facility resolveCurrentFacility() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo != null && loggedInInfo.getCurrentFacility() != null) {
            return loggedInInfo.getCurrentFacility();
        }
        // getSession(false): resolving the facility must never create a session.
        HttpSession session = request.getSession(false);
        return session != null ? (Facility) session.getAttribute("currentFacility") : null;
    }

    private Facility requireCurrentFacility() {
        Facility currentFacility = resolveCurrentFacility();
        if (currentFacility == null || currentFacility.getId() == null) {
            throw new SecurityException("missing current facility context");
        }
        return currentFacility;
    }

    private FacilityMessageFormDto facility_message = new FacilityMessageFormDto();

    @StrutsParameter(depth = 1)
    public FacilityMessageFormDto getFacility_message() {
        return facility_message;
    }

    @StrutsParameter
    public void setFacility_message(FacilityMessageFormDto facility_message) {
        this.facility_message = facility_message;
    }
}
