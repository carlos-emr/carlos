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
package io.github.carlos_emr.carlos.www;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageAttribute;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dto.ClinicMessageFormDto;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.managers.ClinicMessageManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Struts 7 action for administering site-aware Clinic Messages (replacing legacy CAISI
 * {@code SystemMessage2Action} and {@code OrganizationMessage2Action}).
 *
 * @since 2026-12-13
 */
@PageController
public class ClinicMessageController extends PageSupport {

    private static final String RESULT_LIST = "list";
    private static final String RESULT_EDIT = "edit";

    private final ClinicMessageManager clinicMessageManager;
    private final SecurityInfoManager securityInfoManager;
    private final SiteDao siteDao;

    @FormField
    private ClinicMessageFormDto clinicMessage = new ClinicMessageFormDto();

    public ClinicMessageController(ClinicMessageManager clinicMessageManager, SecurityInfoManager securityInfoManager,
            SiteDao siteDao) {
        this.clinicMessageManager = clinicMessageManager;
        this.securityInfoManager = securityInfoManager;
        this.siteDao = siteDao;
    }

    @GetOrPostMapping("/ClinicMessage")
    @RequiresPrivilege({"_admin", "_admin.systemMessage"})
    @Outcome(name = "list", view = "/WEB-INF/jsp/admin/messages/clinicMessageList.jsp")
    @Outcome(name = "edit", view = "/WEB-INF/jsp/admin/messages/clinicMessageForm.jsp")
    @Outcome(name = "input", status = 400)
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        String method = StringUtils.trimToEmpty(request.getParameter("method"));
        return switch (method) {
            case "edit" -> edit(request, messages);
            case "save" -> save(request, response, messages);
            case "expire" -> expire(request, response, messages);
            case "delete" -> delete(request, response, messages);
            default -> list(request);
        };
    }

    /**
     * Lists clinic messages visible to the calling administrator.
     *
     * @return String Struts result name ({@code "list"})
     */
    public String list(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        requirePrivilege(loggedInInfo, "r");

        List<SystemMessage> messages = clinicMessageManager.getMessagesForAdmin(loggedInInfo);
        request.setAttribute("clinicMessages", messages);
        boolean multisiteEnabled = IsPropertiesOn.isMultisitesEnable();
        request.setAttribute("multisiteEnabled", multisiteEnabled);
        if (multisiteEnabled) {
            Map<Integer, String> siteNames = new HashMap<>();
            List<Site> allSites = siteDao.getAllSites();
            if (allSites != null) {
                for (Site site : allSites) {
                    if (site.getSiteId() != null) {
                        siteNames.put(site.getSiteId(), site.getName());
                    }
                }
            }
            request.setAttribute("siteNames", siteNames);
        }
        return RESULT_LIST;
    }

    /**
     * Opens the create/edit form for a clinic message.
     *
     * @return String Struts result name ({@code "edit"} or {@code "list"})
     */
    public String edit(HttpServletRequest request, PageMessages messages) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        requirePrivilege(loggedInInfo, "w");

        String rawId = StringUtils.trimToNull(request.getParameter("id"));
        if (rawId != null) {
            Integer id = parsePositiveInt(rawId);
            if (id == null) {
                messages.addErrorText("Invalid clinic message ID.");
                return list(request);
            }
            SystemMessage existing = clinicMessageManager.getMessageForEdit(loggedInInfo, id);
            if (existing == null) {
                messages.addErrorText("Clinic message was not found.");
                return list(request);
            }
            this.clinicMessage = ClinicMessageFormDto.from(existing);
        } else {
            this.clinicMessage = ClinicMessageFormDto.withDefaults();
        }

        populateFormContext(request, loggedInInfo, true);
        return RESULT_EDIT;
    }

    /**
     * Creates or updates a clinic message via POST.
     *
     * @return String Struts result name
     */
    public String save(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        requirePrivilege(loggedInInfo, "w");
        if (!requirePost(request, response)) {
            return NONE;
        }

        ClinicMessageFormDto dto = this.clinicMessage != null ? this.clinicMessage : new ClinicMessageFormDto();
        Date expiryDate;
        try {
            expiryDate = parseExpiry(dto.getExpiryDate(), dto.getExpiryTime());
        } catch (IllegalArgumentException e) {
            messages.addErrorText(e.getMessage());
            populateFormContext(request, loggedInInfo, false);
            return RESULT_EDIT;
        }

        try {
            clinicMessageManager.saveMessage(loggedInInfo, dto.getId(), dto.getMessage(), dto.getSiteId(), expiryDate);
            messages.addNoteText("Clinic message saved.");
            return list(request);
        } catch (IllegalArgumentException e) {
            messages.addErrorText(e.getMessage());
            populateFormContext(request, loggedInInfo, false);
            return RESULT_EDIT;
        }
    }

    /**
     * Immediately expires a clinic message via POST.
     *
     * @return String Struts result name
     */
    public String expire(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        requirePrivilege(loggedInInfo, "w");
        if (!requirePost(request, response)) {
            return NONE;
        }

        Integer id = parsePositiveInt(request.getParameter("id"));
        if (id == null || !clinicMessageManager.expireMessage(loggedInInfo, id)) {
            messages.addErrorText("Clinic message was not found.");
        } else {
            messages.addNoteText("Clinic message expired.");
        }
        return list(request);
    }

    /**
     * Deletes a clinic message via POST.
     *
     * @return String Struts result name
     */
    public String delete(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        requirePrivilege(loggedInInfo, "w");
        if (!requirePost(request, response)) {
            return NONE;
        }

        Integer id = parsePositiveInt(request.getParameter("id"));
        if (id == null || !clinicMessageManager.deleteMessage(loggedInInfo, id)) {
            messages.addErrorText("Clinic message was not found.");
        } else {
            messages.addNoteText("Clinic message deleted.");
        }
        return list(request);
    }

    @PageAttribute
    public ClinicMessageFormDto getClinicMessage() {
        return clinicMessage;
    }

    private void populateFormContext(HttpServletRequest request,
            LoggedInInfo loggedInInfo, boolean allowInactiveSiteLookup) {
        boolean multisiteEnabled = IsPropertiesOn.isMultisitesEnable();
        boolean siteRestricted = clinicMessageManager.isSiteRestricted(loggedInInfo);
        request.setAttribute("multisiteEnabled", multisiteEnabled);
        request.setAttribute("siteRestricted", siteRestricted);
        if (multisiteEnabled) {
            List<Site> availableSites = clinicMessageManager.getSelectableSites(loggedInInfo);
            request.setAttribute("availableSites", availableSites);
            Integer selectedSiteId = this.clinicMessage != null ? this.clinicMessage.getSiteId() : null;
            if (selectedSiteId != null && (allowInactiveSiteLookup || !siteRestricted)) {
                boolean present = false;
                if (availableSites != null) {
                    for (Site s : availableSites) {
                        if (s != null && selectedSiteId.equals(s.getSiteId())) {
                            present = true;
                            break;
                        }
                    }
                }
                if (!present) {
                    Site existingSite = siteDao.getById(selectedSiteId);
                    if (existingSite != null) {
                        request.setAttribute("inactiveSelectedSite", existingSite);
                    }
                }
            }
        }
    }

    private void requirePrivilege(LoggedInInfo loggedInInfo, String right) {
        if (loggedInInfo == null
                || (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", right, null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.systemMessage", right, null))) {
            throw new SecurityException("missing required sec object (_admin or _admin.systemMessage)");
        }
    }

    private boolean requirePost(HttpServletRequest request, HttpServletResponse response) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return false;
        }
        return true;
    }

    private static Integer parsePositiveInt(String raw) {
        String trimmed = StringUtils.trimToNull(raw);
        if (trimmed == null) {
            return null;
        }
        try {
            int val = Integer.parseInt(trimmed);
            return val > 0 ? val : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Date parseExpiry(String datePart, String timePart) {
        String d = StringUtils.trimToNull(datePart);
        String t = StringUtils.trimToNull(timePart);
        if (d == null || t == null) {
            throw new IllegalArgumentException("Expiry date and time are required.");
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        fmt.setLenient(false);
        try {
            return fmt.parse(d + " " + t);
        } catch (ParseException e) {
            throw new IllegalArgumentException("Expiry date/time must use YYYY-MM-DD and HH:mm (24-hour) format.");
        }
    }
}
