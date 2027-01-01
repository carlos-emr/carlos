/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.provider.web;

import java.io.IOException;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneFormErrors;
import io.github.carlos_emr.carlos.provider.service.AppointmentQuickLinkService;
import io.github.carlos_emr.carlos.provider.service.ProviderPreferenceService;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleViewRoute;
import io.github.carlos_emr.carlos.utility.AppointmentQuickLinks;
import io.github.carlos_emr.carlos.utility.AppointmentQuickLinks.Validation;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.utility.SessionConstants;

/**
 * The preferences page of the provider who is signed in.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
public class ProviderPreferencesController {

    private static final String PREFERENCES = "redirect:/provider/ViewProviderPreference";
    private static final String ANSWER = "provider/providerupdatepreference";
    private static final String DX_CODE_TOO_LONG = "provider.providerupdatepreference.error.dxCodeTooLong";

    private final AppointmentQuickLinkService quickLinks;
    private final ProviderPreferenceService preferences;
    private final ProviderPreferenceViewModelAssembler assembler;
    private final SiteDao sites;
    private final SecurityInfoManager rights;

    public ProviderPreferencesController(AppointmentQuickLinkService quickLinks, ProviderPreferenceService preferences,
            ProviderPreferenceViewModelAssembler assembler, SiteDao sites, SecurityInfoManager rights) {
        this.quickLinks = quickLinks;
        this.preferences = preferences;
        this.assembler = assembler;
        this.sites = sites;
        this.rights = rights;
    }

    @GetOrPostMapping("/provider/ViewProviderPreference")
    @RequiresPrivilege("_pref")
    public String show(@ModelAttribute ScheduleShownForm shown, LoggedInInfo user, Model model) {
        model.addAttribute("page", assembler.assemble(user.getLoggedInProviderNo(), shown));
        return "provider/providerpreference";
    }

    /** Saves the Preferences page. The schedule sends a choice of a group, clinic or provider here as well. */
    @PostMapping("/provider/ViewProviderUpdatePreference")
    public String save(@Valid @ModelAttribute ProviderPreferencesForm form, BindingResult problems, PageMessages messages,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model) {
        String providerNo = user.getLoggedInProviderNo();
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            return refuse(model);
        }
        if (!preferences.knowsTicklerProvider(form)) {
            MiscUtils.getLogger().warn("Preferences not saved: the provider for the tickler warning does not exist");
            messages.addError("provider.providerupdatepreference.error.ticklerProvider", RequestNumber.current());
            return refuse(model);
        }
        HttpSession session = request.getSession();
        // Both choices are checked before anything is stored, and remembered when all of it is.
        Runnable chooseProgram = new EctProgram(session).preparePreference(providerNo,
                form.programs() == null ? null : form.programs().toArray(String[]::new));
        String site = form.site() == null ? null : offeredSite(form.site(), user);
        ProviderPreferenceService.Outcome outcome = preferences.save(providerNo, form,
                ProviderPreferencesForm.chartSettings(request));
        if (outcome.stored() == null) {
            PhoneFormErrors.refuse(request, response, outcome.phones(), outcome.phoneLabels());
            return "common/phoneFormError";
        }
        remember(session, outcome.stored());
        if (form.site() != null) {
            session.setAttribute("site_selected", site); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- only a site this login is offered (SiteChoice.offeredOrNull), or null
        }
        if (form.changesWorkspace()) {
            // A new choice also ends an "Open legacy schedule" of this session.
            session.removeAttribute(ScheduleViewRoute.LEGACY_CHOICE);
        }
        chooseProgram.run();
        model.addAttribute("page", new PreferencesSavedViewModel(true, Objects.toString(form.navigationMode(), "")));
        return ANSWER;
    }

    private static String refuse(Model model) {
        model.addAttribute("page", new PreferencesSavedViewModel(false, ""));
        return ANSWER;
    }

    /** Only a clinic that the list of this login has may be remembered. Any other value means all clinics. */
    private String offeredSite(String chosen, LoggedInInfo user) {
        if (!IsPropertiesOn.isMultisitesEnable()) {
            return null;
        }
        boolean accessPrivacy = SiteChoice.hasAccessPrivacy(rights, user);
        return SiteChoice.offeredOrNull(chosen, SiteChoice.offeredSites(sites, user.getLoggedInProviderNo(), accessPrivacy));
    }

    private static void remember(HttpSession session, ProviderPreference stored) {
        session.setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, stored);
        session.setAttribute("default_servicetype", stored.getDefaultServiceType());
    }

    /** The page saves the level of the warnings about interactions of drugs as soon as another one is chosen. */
    @PostMapping("/provider/rxInteractionWarningLevel")
    public void saveInteractionWarningLevel(@RequestParam("value") String level, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        if (!level.matches("[0-4]")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        preferences.saveInteractionWarningLevel(user.getLoggedInProviderNo(), level);
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().println("ok");
    }

    /** The window that has only the default diagnostic code. */
    @GetMapping("/provider/ViewProviderDefaultDxCode")
    @RequiresPrivilege("_appointment")
    public String showDefaultDxCode(
            @RequestParam(name = "new_tickler_warning_window", required = false) String ticklerWindow,
            LoggedInInfo user, Model model) {
        model.addAttribute("page", assembler.assembleDefaultDxCode(user.getLoggedInProviderNo(), ticklerWindow));
        return "provider/providerDefaultDxCode";
    }

    /** Saves that window. */
    @PostMapping("/provider/ViewPreferenceAction")
    public String saveDefaultDxCode(@RequestParam("provider_no") String providerNo, @RequestParam(required = false) String dxCode,
            @RequestParam(name = "new_tickler_warning_window", required = false) String ticklerWindow, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (providerNo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (!ProviderPreference.defaultDxCodeFits(StringUtils.trimToNull(dxCode))) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST, DX_CODE_TOO_LONG,
                    "The default diagnostic code can have at most 4 characters");
            return null;
        }
        preferences.saveDefaultDxCode(user.getLoggedInProviderNo(), dxCode, ticklerWindow);
        return "redirect:" + LocalAddress.of("/provider/ViewProviderDefaultDxCode").with("provider_no", providerNo);
    }

    @PostMapping("/provider/ProviderPreferenceQuickLinkAdd")
    public String addQuickLink(@RequestParam String name, @RequestParam String url, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        Validation address = AppointmentQuickLinks.validate(url);
        if (address == Validation.INVALID) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (address == Validation.HTTPS_REQUIRED) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "provider.providerpreference.js.quickLinkHttpsRequired",
                    "External quick links with a health number or version code require HTTPS");
            return null;
        }
        if (!AppointmentQuickLinks.fits(name, url)) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "provider.providerpreference.js.quickLinkTooLong", "Quick link name or address too long");
            return null;
        }
        quickLinks.add(user.getLoggedInProviderNo(), name, url);
        return PREFERENCES;
    }

    @PostMapping("/provider/ProviderPreferenceQuickLinkRemove")
    public String removeQuickLink(@RequestParam String name, LoggedInInfo user) {
        quickLinks.remove(user.getLoggedInProviderNo(), name);
        return PREFERENCES;
    }
}
