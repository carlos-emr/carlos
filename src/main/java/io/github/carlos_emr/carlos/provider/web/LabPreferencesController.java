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
/*
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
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
package io.github.carlos_emr.carlos.provider.web;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ProviderSettingsPersister;
import io.github.carlos_emr.carlos.provider.service.SelectableProviderLoader;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The preferences of a provider for lab results: who recalls a patient, the macros that acknowledge a result, and
 * whether the provider and the colleagues file results for each other. They need the right to lab results as well.
 *
 * @since 2026-12-29
 */
@Controller
@RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
public class LabPreferencesController {

    private static final List<String> RECALL_SETTINGS = List.of(UserProperty.LAB_RECALL_DELEGATE,
            UserProperty.LAB_RECALL_MSG_SUBJECT, UserProperty.LAB_RECALL_MSG_SUBJECT_LEGACY,
            UserProperty.LAB_RECALL_TICKLER_ASSIGNEE, UserProperty.LAB_RECALL_TICKLER_PRIORITY);

    /** What the column holds. The database cuts a longer text without an error, and nothing can read cut macros. */
    private static final int MACROS_LENGTH = 4000;

    private static final ObjectMapper JSON = new ObjectMapper();

    private final UserPropertyDAO properties;
    private final ProviderSettingsPersister settings;
    private final ProviderManager2 providerManager;
    private final SelectableProviderLoader colleagues;
    private final SecurityInfoManager securityInfoManager;
    private final LabMacroPrefsViewModelAssembler labMacroPrefs;

    public LabPreferencesController(UserPropertyDAO properties, ProviderSettingsPersister settings,
            ProviderManager2 providerManager, SelectableProviderLoader colleagues,
            SecurityInfoManager securityInfoManager, LabMacroPrefsViewModelAssembler labMacroPrefs) {
        this.properties = properties;
        this.settings = settings;
        this.providerManager = providerManager;
        this.colleagues = colleagues;
        this.securityInfoManager = securityInfoManager;
        this.labMacroPrefs = labMacroPrefs;
    }

    @GetMapping("/viewLabRecallPreferences")
    @RequiresPrivilege("_pref")
    public String showRecall(LoggedInInfo user, Model model) {
        requireLabRight(user, SecurityInfoManager.READ);
        Map<String, String> stored =
                properties.getProviderPropertiesByNames(user.getLoggedInProviderNo(), RECALL_SETTINGS);
        model.addAttribute("delegate", stored.get(UserProperty.LAB_RECALL_DELEGATE));
        model.addAttribute("subject", stored.getOrDefault(UserProperty.LAB_RECALL_MSG_SUBJECT,
                stored.get(UserProperty.LAB_RECALL_MSG_SUBJECT_LEGACY)));
        model.addAttribute("ticklerToDelegate", "yes".equals(stored.get(UserProperty.LAB_RECALL_TICKLER_ASSIGNEE)));
        model.addAttribute("priority", stored.get(UserProperty.LAB_RECALL_TICKLER_PRIORITY));
        model.addAttribute("colleagues", colleagues.load(user));
        return "provider/setLabRecallPrefs";
    }

    @PostMapping("/saveLabRecallPreferences")
    public String saveRecall(@RequestParam(name = "labRecallDelegate.value", defaultValue = "") String delegate,
            @RequestParam(name = "labRecallMsgSubject.value", defaultValue = "") String subject,
            @RequestParam(name = "labRecallTicklerAssignee.checked", defaultValue = "false") boolean ticklerToDelegate,
            @RequestParam(name = "labRecallTicklerPriority.value", defaultValue = "") String priority,
            LoggedInInfo user, PageMessages messages, Model model) {
        requireLabRight(user, SecurityInfoManager.WRITE);
        if (!colleagues.isSelectable(user, delegate)) {
            messages.addError("provider.setLabRecall.msgInvalidDelegate");
            return showRecall(user, model);
        }
        settings.save(user.getLoggedInProviderNo(), Map.of(UserProperty.LAB_RECALL_DELEGATE, delegate,
                UserProperty.LAB_RECALL_MSG_SUBJECT, subject,
                UserProperty.LAB_RECALL_TICKLER_ASSIGNEE, ticklerToDelegate ? "yes" : "no",
                UserProperty.LAB_RECALL_TICKLER_PRIORITY, priority), List.of(UserProperty.LAB_RECALL_MSG_SUBJECT_LEGACY));
        messages.addNote("provider.setLabRecall.msgSuccess");
        return "provider/setLabRecallPrefs";
    }

    @PostMapping("/deleteLabRecallPreferences")
    public String deleteRecall(LoggedInInfo user, PageMessages messages) {
        requireLabRight(user, SecurityInfoManager.WRITE);
        settings.remove(user.getLoggedInProviderNo(), RECALL_SETTINGS);
        messages.addNote("provider.setLabRecall.msgDeleted");
        return "provider/setLabRecallPrefs";
    }

    @GetMapping("/viewLabMacroPreferences")
    @RequiresPrivilege("_pref")
    public String showMacros(LoggedInInfo user, Model model) {
        requireLabRight(user, SecurityInfoManager.READ);
        model.addAttribute("page", labMacroPrefs.assemble(user.getLoggedInProviderNo(), null, null, null, null));
        return "provider/setLabMacroPrefs";
    }

    /** Macros that cannot be saved go back to the page, so that the provider can correct them. */
    @PostMapping("/saveLabMacroPreferences")
    public String saveMacros(@RequestParam(name = "labMacroJSON.value", defaultValue = "") String macros,
            LoggedInInfo user, Model model) {
        requireLabRight(user, SecurityInfoManager.WRITE);
        int length = macros.codePointCount(0, macros.length());
        String status;
        String submittedJson = null;
        Integer labMacroLength = null;
        Integer labMacroMaxLength = null;
        if (!isJson(macros)) {
            status = "error";
            submittedJson = macros;
        } else if (length > MACROS_LENGTH) {
            status = "tooLong";
            submittedJson = macros;
            labMacroLength = length;
            labMacroMaxLength = MACROS_LENGTH;
        } else {
            settings.save(user.getLoggedInProviderNo(), UserProperty.LAB_MACRO_JSON, macros);
            LogAction.addLog(user, "LabMacroPreferences", UserProperty.LAB_MACRO_JSON, "", null, "updated");
            status = "success";
        }
        model.addAttribute("status", status);
        if (submittedJson != null) {
            model.addAttribute("submittedJSON", submittedJson);
        }
        if (labMacroLength != null) {
            model.addAttribute("labMacroLength", labMacroLength);
            model.addAttribute("labMacroMaxLength", labMacroMaxLength);
        }
        model.addAttribute("page", labMacroPrefs.assemble(user.getLoggedInProviderNo(), status, submittedJson,
                labMacroLength, labMacroMaxLength));
        return "provider/setLabMacroPrefs";
    }

    /** Whether the text can be read. No text at all is right too: the provider has no macros. */
    private static boolean isJson(String macros) {
        try {
            JSON.readTree(macros);
            return true;
        } catch (JsonProcessingException unreadable) {
            return false;
        }
    }

    @GetMapping("/viewHl7LabResultPreferences")
    @RequiresPrivilege("_pref")
    public String showFiling(LoggedInInfo user, Model model) {
        requireLabRight(user, SecurityInfoManager.WRITE);
        String providerNo = user.getLoggedInProviderNo();
        model.addAttribute("offerFileForOthers", providerManager.isHl7OfferFileForOthers(user, providerNo));
        model.addAttribute("allowOthersFileForYou", providerManager.isHl7AllowOthersFileForYou(user, providerNo));
        return "provider/setHl7LabResultPrefs";
    }

    @PostMapping("/saveOfferFileForOthers")
    public void saveOfferToFile(@RequestParam(name = "value", defaultValue = "") List<String> values, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        saveFiling(values, user, response, value ->
                providerManager.updateHl7OfferFileForOthers(user, user.getLoggedInProviderNo(), value));
    }

    @PostMapping("/saveAllowOthersFileForYou")
    public void saveAllowOthersToFile(@RequestParam(name = "value", defaultValue = "") List<String> values,
            LoggedInInfo user, HttpServletResponse response) throws IOException {
        saveFiling(values, user, response, value ->
                providerManager.updateHl7AllowOthersFileForYou(user, user.getLoggedInProviderNo(), value));
    }

    /** Answers with the stored setting. Whether somebody may file for a colleague is never guessed: 400 if it is unclear. */
    private void saveFiling(List<String> values, LoggedInInfo user, HttpServletResponse response,
            Function<String, Boolean> save) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        requireLabRight(user, SecurityInfoManager.WRITE);
        if (!values.equals(List.of("true")) && !values.equals(List.of("false"))) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        JsonResponseWriter.write(response, Map.of("status", save.apply(values.getFirst())));
    }

    private void requireLabRight(LoggedInInfo user, String level) {
        if (!securityInfoManager.hasPrivilege(user, "_lab", level, null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }
    }
}
