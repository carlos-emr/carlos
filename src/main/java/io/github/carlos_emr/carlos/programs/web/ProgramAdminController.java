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
package io.github.carlos_emr.carlos.programs.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageAttribute;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramStaff;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.programs.dto.ClinicalProgramFormDto;
import io.github.carlos_emr.carlos.programs.service.ClinicalProgramManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Struts 7 administration action for managing clinic-run {@link ClinicalProgram} definitions
 * and their assigned staff.
 *
 * @since 2026-12-13
 */
@PageController
public class ProgramAdminController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final SecurityInfoManager securityInfoManager;
    private final ClinicalProgramManager clinicalProgramManager;
    private final ProviderDao providerDao;
    private final SiteDao siteDao;

    @FormField
    private String method;
    @FormField
    private Integer id;
    @FormField
    private String staffProviderNo;
    @FormField
    private boolean staffIsLead;
    @FormField
    private ClinicalProgramFormDto programForm = new ClinicalProgramFormDto();

    public ProgramAdminController(SecurityInfoManager securityInfoManager,
            ClinicalProgramManager clinicalProgramManager, ProviderDao providerDao, SiteDao siteDao) {
        this.securityInfoManager = securityInfoManager;
        this.clinicalProgramManager = clinicalProgramManager;
        this.providerDao = providerDao;
        this.siteDao = siteDao;
    }

    @RequestMapping(path = "/programs/ProgramAdmin", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "list", view = "/WEB-INF/jsp/programs/programAdminList.jsp")
    @Outcome(name = "edit", view = "/WEB-INF/jsp/programs/programAdminForm.jsp")
    @Outcome(name = "input", status = 400)
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String rawMethod = method != null ? method : request.getParameter("method");
        String action = StringUtils.trimToEmpty(rawMethod).toLowerCase(Locale.ROOT);
        switch (action) {
            case "edit":
                requireAdminPrivilege(loggedInInfo, "w");
                return edit(loggedInInfo, request, messages);
            case "save":
                requireAdminPrivilege(loggedInInfo, "w");
                if (!requirePost(request, response)) {
                    return NONE;
                }
                return save(loggedInInfo, request, messages);
            case "activate":
                requireAdminPrivilege(loggedInInfo, "w");
                if (!requirePost(request, response)) {
                    return NONE;
                }
                return toggleActive(loggedInInfo, request, messages, true);
            case "deactivate":
                requireAdminPrivilege(loggedInInfo, "w");
                if (!requirePost(request, response)) {
                    return NONE;
                }
                return toggleActive(loggedInInfo, request, messages, false);
            case "addstaff":
                requireAdminPrivilege(loggedInInfo, "w");
                if (!requirePost(request, response)) {
                    return NONE;
                }
                return addStaff(loggedInInfo, request, messages);
            case "removestaff":
                requireAdminPrivilege(loggedInInfo, "w");
                if (!requirePost(request, response)) {
                    return NONE;
                }
                return removeStaff(loggedInInfo, request, messages);
            case "":
            case "list":
            default:
                requireAdminPrivilege(loggedInInfo, "r");
                return list(loggedInInfo, request);
        }
    }

    private void requireAdminPrivilege(LoggedInInfo loggedInInfo, String right) {
        if (loggedInInfo == null
                || (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", right, null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.programs", right, null))) {
            throw new SecurityException("missing required sec object (_admin or _admin.programs)");
        }
    }

    private String list(LoggedInInfo loggedInInfo, HttpServletRequest request) {
        List<ClinicalProgram> programs = clinicalProgramManager.getProgramsForAdmin(loggedInInfo);
        List<Integer> ids = new ArrayList<>(programs.size());
        for (ClinicalProgram p : programs) {
            ids.add(p.getId());
        }
        Map<Integer, Long> rawCounts = clinicalProgramManager.getEnrolledCounts(loggedInInfo, ids);
        java.util.Set<Integer> staffProgramIds = clinicalProgramManager.getActiveStaffProgramIds(loggedInInfo);
        Map<Integer, String> enrolledDisplay = new HashMap<>();
        for (ClinicalProgram p : programs) {
            if (p.isConfidential() && !staffProgramIds.contains(p.getId())) {
                enrolledDisplay.put(p.getId(), "Restricted");
            } else {
                long count = rawCounts.getOrDefault(p.getId(), 0L);
                enrolledDisplay.put(p.getId(), Long.toString(count));
            }
        }
        request.setAttribute("programs", programs);
        request.setAttribute("enrolledDisplay", enrolledDisplay);
        boolean multisite = IsPropertiesOn.isMultisitesEnable();
        request.setAttribute("multisiteEnabled", multisite);
        if (multisite) {
            Map<Integer, String> siteNames = new HashMap<>();
            List<Site> sites = siteDao.getAllSites();
            if (sites != null) {
                for (Site site : sites) {
                    if (site != null && site.getSiteId() != null) {
                        siteNames.put(site.getSiteId(), site.getName());
                    }
                }
            }
            request.setAttribute("siteNames", siteNames);
        }
        return "list";
    }

    private String edit(LoggedInInfo loggedInInfo, HttpServletRequest request, PageMessages messages) {
        if (id != null && id > 0) {
            ClinicalProgram existing = clinicalProgramManager.getProgramForEdit(loggedInInfo, id);
            if (existing == null) {
                messages.addErrorText("Clinical program was not found.");
                return list(loggedInInfo, request);
            }
            populateFormFromEntity(existing);
        } else {
            // Verify write privilege for new-program screen as well.
            clinicalProgramManager.getProgramForEdit(loggedInInfo, null);
            programForm = new ClinicalProgramFormDto();
            programForm.setActive(true);
            programForm.setWaitlistEnabled(true);
        }
        populateEditViewAttributes(loggedInInfo, request, programForm.getId(), true);
        return "edit";
    }

    private String save(LoggedInInfo loggedInInfo, HttpServletRequest request, PageMessages messages) {
        try {
            ClinicalProgram saved = clinicalProgramManager.saveProgram(loggedInInfo, programForm);
            populateFormFromEntity(saved);
            messages.addNoteText("Clinical program saved.");
            populateEditViewAttributes(loggedInInfo, request, saved.getId(), true);
            return "edit";
        } catch (IllegalArgumentException | IllegalStateException ex) {
            messages.addErrorText(ex.getMessage());
            populateEditViewAttributes(loggedInInfo, request, null, false);
            return "edit";
        }
    }

    private String toggleActive(LoggedInInfo loggedInInfo, HttpServletRequest request, PageMessages messages,
            boolean active) {
        boolean updated = clinicalProgramManager.setActive(loggedInInfo, id, active);
        if (updated) {
            messages.addNoteText(active ? "Clinical program activated." : "Clinical program deactivated.");
        } else {
            messages.addErrorText("Clinical program was not found.");
        }
        return list(loggedInInfo, request);
    }

    private String addStaff(LoggedInInfo loggedInInfo, HttpServletRequest request, PageMessages messages) {
        try {
            clinicalProgramManager.addStaff(loggedInInfo, id, staffProviderNo, staffIsLead);
            messages.addNoteText("Staff member assigned to program.");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            messages.addErrorText(ex.getMessage());
        }
        ClinicalProgram program = clinicalProgramManager.getProgramForEdit(loggedInInfo, id);
        if (program == null) {
            return list(loggedInInfo, request);
        }
        populateFormFromEntity(program);
        populateEditViewAttributes(loggedInInfo, request, program.getId(), true);
        return "edit";
    }

    private String removeStaff(LoggedInInfo loggedInInfo, HttpServletRequest request, PageMessages messages) {
        boolean removed = clinicalProgramManager.removeStaff(loggedInInfo, id, staffProviderNo);
        if (removed) {
            messages.addNoteText("Staff member removed from program (historical referral assignments preserved).");
        } else {
            messages.addErrorText("Unable to remove staff member.");
        }
        ClinicalProgram program = clinicalProgramManager.getProgramForEdit(loggedInInfo, id);
        if (program == null) {
            return list(loggedInInfo, request);
        }
        populateFormFromEntity(program);
        populateEditViewAttributes(loggedInInfo, request, program.getId(), true);
        return "edit";
    }

    private void populateFormFromEntity(ClinicalProgram entity) {
        programForm = new ClinicalProgramFormDto();
        programForm.setId(entity.getId());
        programForm.setName(entity.getName());
        programForm.setDescription(entity.getDescription());
        programForm.setSiteId(entity.getSiteId());
        programForm.setCapacity(entity.getCapacity());
        programForm.setWaitlistEnabled(entity.isWaitlistEnabled());
        programForm.setConfidential(entity.isConfidential());
        programForm.setActive(entity.isActive());
        programForm.setDefaultLeadProviderNo(entity.getDefaultLeadProviderNo());
    }

    private void populateEditViewAttributes(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            Integer programId,
            boolean allowInactiveSiteLookup) {
        boolean multisite = IsPropertiesOn.isMultisitesEnable();
        boolean siteRestricted = clinicalProgramManager.isSiteRestricted(loggedInInfo);
        request.setAttribute("multisiteEnabled", multisite);
        request.setAttribute("siteRestricted", siteRestricted);
        if (multisite) {
            List<Site> availableSites = clinicalProgramManager.getSelectableSites(loggedInInfo);
            request.setAttribute("availableSites", availableSites);
            Integer selectedSiteId = programForm != null ? programForm.getSiteId() : null;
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
        List<Provider> activeProviders = clinicalProgramManager.getSelectableProviders(loggedInInfo);
        request.setAttribute("activeProviders", activeProviders);

        if (programId != null && programId > 0) {
            List<ClinicalProgramStaff> staff = clinicalProgramManager.getActiveStaff(loggedInInfo, programId);
            request.setAttribute("programStaff", staff);
            Map<String, String> providerNames = new HashMap<>();
            if (activeProviders != null) {
                for (Provider p : activeProviders) {
                    if (p != null && p.getProviderNo() != null) {
                        providerNames.put(p.getProviderNo(), p.getFormattedName());
                    }
                }
            }
            for (ClinicalProgramStaff member : staff) {
                if (member != null && member.getProviderNo() != null
                        && !providerNames.containsKey(member.getProviderNo())) {
                    Provider p = providerDao.getProvider(member.getProviderNo());
                    providerNames.put(member.getProviderNo(), p != null ? p.getFormattedName() : member.getProviderNo());
                }
            }
            request.setAttribute("providerNames", providerNames);
        }
    }

    private static boolean requirePost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return false;
        }
        return true;
    }

    public void setMethod(String method) {
        this.method = method;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public void setStaffProviderNo(String staffProviderNo) {
        this.staffProviderNo = staffProviderNo;
    }

    public void setStaffIsLead(boolean staffIsLead) {
        this.staffIsLead = staffIsLead;
    }

    @PageAttribute
    public ClinicalProgramFormDto getProgramForm() {
        return programForm;
    }
}
