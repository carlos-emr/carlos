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

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.service.ProviderDocumentQueueService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.util.RxProfileViews;
import io.github.carlos_emr.carlos.provider.service.ProviderSettingsPersister;
import io.github.carlos_emr.carlos.provider.service.SelectableProviderLoader;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Preferences that have a small window of their own: the drug lists of the prescription page, the OntarioMD account, the
 * document queue, the tickler assignee, the colour in the schedule and the printers. Each window shows and saves the
 * setting of the provider who is signed in.
 *
 * @since 2026-12-29
 */
@Controller
@RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
public class PreferenceWindowsController {

    /** The two forms of a hexadecimal colour, or no colour at all. Other pages print what is stored. */
    private static final Pattern COLOUR = Pattern.compile("(?:#[0-9A-Fa-f]{3}|#[0-9A-Fa-f]{6})?");

    private final UserPropertyDAO properties;
    private final ProviderSettingsPersister settings;
    private final QueueDao queues;
    private final ProviderDocumentQueueService documentQueues;
    private final SelectableProviderLoader colleagues;

    public PreferenceWindowsController(UserPropertyDAO properties, ProviderSettingsPersister settings,
            QueueDao queues, ProviderDocumentQueueService documentQueues, SelectableProviderLoader colleagues) {
        this.properties = properties;
        this.settings = settings;
        this.queues = queues;
        this.documentQueues = documentQueues;
        this.colleagues = colleagues;
    }

    @GetMapping("/viewRxProfileView")
    @RequiresPrivilege("_pref")
    public String showRxProfileView(LoggedInInfo user, Model model) {
        model.addAttribute("shownViews", RxProfileViews.shown(stored(user, UserProperty.RX_PROFILE_VIEW)));
        return "provider/rxProfileView";
    }

    @PostMapping("/saveRxProfileView")
    public String saveRxProfileView(
            @RequestParam(name = "rxProfileViewProperty.valueArray", defaultValue = "") List<String> views,
            LoggedInInfo user, Model model) {
        settings.save(user.getLoggedInProviderNo(), UserProperty.RX_PROFILE_VIEW, String.join(" ", views));
        model.addAttribute("saved", true);
        return "provider/rxProfileView";
    }

    @GetMapping("/viewOntarioMDId")
    @RequiresPrivilege("_pref")
    public String showOntarioMdAccount(LoggedInInfo user, Model model) {
        model.addAttribute("userName", stored(user, UserProperty.ONTARIO_MD_USERNAME));
        return "provider/ontarioMdAccount";
    }

    /** The stored password never goes to the browser, so its box opens empty, and an empty box keeps the password. */
    @PostMapping("/saveOntarioMDId")
    public String saveOntarioMdAccount(@RequestParam(name = "dateProperty.value", defaultValue = "") String userName,
            @RequestParam(name = "dateProperty2.value", defaultValue = "") String password, LoggedInInfo user,
            Model model) {
        settings.save(user.getLoggedInProviderNo(), password.isEmpty()
                ? Map.of(UserProperty.ONTARIO_MD_USERNAME, userName)
                : Map.of(UserProperty.ONTARIO_MD_USERNAME, userName, UserProperty.ONTARIO_MD_PASSWORD, password));
        model.addAttribute("saved", true);
        return "provider/ontarioMdAccount";
    }

    @GetMapping("/viewDefaultDocumentQueue")
    @RequiresPrivilege("_pref")
    public String showDefaultDocumentQueue(LoggedInInfo user, Model model) {
        model.addAttribute("queues", queues.getQueues());
        model.addAttribute("storedQueue", stored(user, UserProperty.DOC_DEFAULT_QUEUE));
        return "provider/setDocDefaultQueue";
    }

    @PostMapping("/saveDefaultDocumentQueue")
    public String saveDefaultDocumentQueue(
            @RequestParam(name = "existingDefaultDocQueueProperty.value", defaultValue = "") String queue,
            LoggedInInfo user, PageMessages messages, Model model) {
        return saveQueue(() -> documentQueues.selectDefaultQueue(user.getLoggedInProviderNo(), queue), user, messages,
                model);
    }

    @PostMapping("/createDefaultDocumentQueue")
    public String createDefaultDocumentQueue(
            @RequestParam(name = "newDefaultDocQueueProperty.value", defaultValue = "") String name, LoggedInInfo user,
            PageMessages messages, Model model) {
        model.addAttribute("typedQueue", name);
        return saveQueue(() -> documentQueues.createDefaultQueue(user.getLoggedInProviderNo(), name), user, messages,
                model);
    }

    private String saveQueue(Runnable save, LoggedInInfo user, PageMessages messages, Model model) {
        try {
            save.run();
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("Could not save a default document queue: {}", LogSafe.exceptionTrace(failure));
            messages.addError("provider.setDefaultDocumentQueue.msgNotSaved");
            return showDefaultDocumentQueue(user, model);
        }
        model.addAttribute("saved", true);
        return "provider/setDocDefaultQueue";
    }

    @GetMapping("/viewTicklerTaskAssignee")
    @RequiresPrivilege("_pref")
    public String showTicklerAssignee(LoggedInInfo user, Model model) {
        model.addAttribute("assignee",
                StringUtils.defaultIfBlank(stored(user, UserProperty.TICKLER_TASK_ASSIGNEE), "default"));
        model.addAttribute("colleagues", colleagues.load(user));
        return "provider/setTicklerPreferences";
    }

    /**
     * @param choice    {@code default} for no preference, {@code mrp} for the most responsible physician of the patient,
     *                  or {@code provider} for one colleague
     * @param colleague the provider number that belongs to the choice {@code provider}
     */
    @PostMapping("/saveTicklerTaskAssignee")
    public String saveTicklerAssignee(@RequestParam(name = "taskAssigneeMRP.value", defaultValue = "") String choice,
            @RequestParam(name = "taskAssigneeSelection.value", defaultValue = "") String colleague, LoggedInInfo user,
            HttpServletResponse response, Model model) {
        boolean offered = switch (choice) {
            case "default", "mrp" -> true;
            case "provider" -> colleagues.isSelectable(user, colleague);
            default -> false;
        };
        if (!offered) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            model.addAttribute("ticklerPreferenceError", true);
            return showTicklerAssignee(user, model);
        }
        String assignee = "provider".equals(choice) ? colleague : choice;
        settings.saveTicklerAssignee(user.getLoggedInProviderNo(), "default".equals(assignee) ? null : assignee);
        model.addAttribute("saved", true);
        return "provider/setTicklerPreferences";
    }

    @GetMapping("/setProviderColour")
    public String showColour(LoggedInInfo user, Model model) {
        model.addAttribute("colour", stored(user, UserPropertyDAO.COLOR_PROPERTY));
        return "provider/providerColourPicker";
    }

    @PostMapping("/setProviderColour")
    public String saveColour(@RequestParam(required = false) String colour, LoggedInInfo user, Model model) {
        if (colour == null || !COLOUR.matcher(colour).matches()) {
            return "provider/providerColourErr";
        }
        settings.save(user.getLoggedInProviderNo(), UserPropertyDAO.COLOR_PROPERTY, colour);
        model.addAttribute("saved", true);
        return "provider/providerColourPicker";
    }

    @GetMapping("/EditPrinter")
    public String showPrinters(LoggedInInfo user, Model model) {
        model.addAttribute("printers", PrintersForm.of(setting -> stored(user, setting)));
        model.addAttribute("labelPrintingEnabled",
                Boolean.parseBoolean(CarlosProperties.getInstance().getProperty("new_label_print")));
        return "provider/providerPrinter";
    }

    @PostMapping("/EditPrinter")
    public String savePrinters(@ModelAttribute PrintersForm form, LoggedInInfo user, Model model) {
        settings.save(user.getLoggedInProviderNo(), form.settings());
        model.addAttribute("saved", true);
        return "provider/providerPrinter";
    }

    private String stored(LoggedInInfo user, String setting) {
        UserProperty property = properties.getProp(user.getLoggedInProviderNo(), setting);
        return property == null ? null : property.getValue();
    }
}
