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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupCreationService;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupLoader;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupPersister;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.apache.commons.collections4.ListUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

/**
 * The groups of measurements that the menu of every chart offers: Administration, Customize Measurements.
 *
 * <p>A new group is made in two steps. The first one checks the name and stores nothing; the second one stores the group
 * together with its first types, so a window that is closed in between leaves no empty group in the charts (#3335).</p>
 */
@Controller
public class MeasurementGroupController {

    private static final String SHOW_GROUP = "/encounter/oscarMeasurements/SetupEditMeasurementGroup";
    private static final String NEW_GROUP = "encounter/oscarMeasurements/DefineNewMeasurementGroup";
    private static final String FIRST_TYPES = "encounter/oscarMeasurements/AddMeasurementGroup";
    private static final String DECISION_SUPPORT_CHANGED = "encounter/oscarMeasurements/MeasurementGroupDScomplete";

    private final MeasurementGroupLoader groups;
    private final MeasurementGroupCreationService creation;
    private final MeasurementGroupPersister persister;
    private final MeasurementManager measurements;

    public MeasurementGroupController(MeasurementGroupLoader groups, MeasurementGroupCreationService creation,
            MeasurementGroupPersister persister, MeasurementManager measurements) {
        this.groups = groups;
        this.creation = creation;
        this.persister = persister;
        this.measurements = measurements;
    }

    /** Shows the groups to choose from. A change of the style sheet of a group, a POST, is passed on to this page. */
    @GetOrPostMapping("/encounter/oscarMeasurements/SetupGroupList")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String list(Model model) {
        model.addAttribute("groups", groups.names());
        return "encounter/oscarMeasurements/SelectMeasurementGroup";
    }

    @GetMapping("/encounter/oscarMeasurements/SetupStyleSheetList")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String showNewGroup(Model model) {
        model.addAttribute("allStyleSheets", groups.styleSheets());
        return NEW_GROUP;
    }

    /** Checks the name of a new group, also against the existing ones, and goes on to its types. Stores nothing. */
    @PostMapping("/encounter/oscarMeasurements/DefineNewMeasurementGroup")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String define(@RequestParam(required = false) String groupName,
            @RequestParam(required = false) String styleSheet, Model model, PageMessages messages) {
        if (!MeasurementGroupCreationService.isValidGroupName(groupName)) {
            messages.addError("errors.invalid", Objects.toString(groupName, ""));
            return showNewGroup(model);
        }
        if (creation.groupExists(groupName)) {
            messages.addError("error.encounter.addNewMeasurementGroup.duplicateGroupName", groupName);
            return showNewGroup(model);
        }
        return "redirect:" + LocalAddress.of("/encounter/oscarMeasurements/SetupAddMeasurementGroup")
                .with("groupName", groupName).with("styleSheet", MeasurementGroupCreationService.parseCssId(styleSheet));
    }

    /** Shows the types that a new group can get. The group does not exist yet. */
    @GetMapping("/encounter/oscarMeasurements/SetupAddMeasurementGroup")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String showTypes(@RequestParam(required = false) String groupName,
            @RequestParam(required = false) String styleSheet, Model model) {
        refuseUnless(MeasurementGroupCreationService.isValidGroupName(groupName));
        model.addAttribute("groupName", groupName);
        model.addAttribute("styleSheet", MeasurementGroupCreationService.parseCssId(styleSheet));
        model.addAttribute("allTypeDisplayNames", groups.typeNames());
        return FIRST_TYPES;
    }

    /** Stores the new group with its first types, or shows the types again with the reason. */
    @PostMapping("/encounter/oscarMeasurements/AddMeasurementGroup")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String create(@RequestParam(required = false) String groupName,
            @RequestParam(required = false) String styleSheet,
            @RequestParam(required = false) List<String> selectedAddTypes, Model model, PageMessages messages) {
        // The first step lets no other name pass.
        refuseUnless(MeasurementGroupCreationService.isValidGroupName(groupName));
        MeasurementGroupCreationService.Outcome outcome = creation.create(groupName,
                MeasurementGroupCreationService.parseCssId(styleSheet), ListUtils.emptyIfNull(selectedAddTypes));
        if (outcome == MeasurementGroupCreationService.Outcome.CREATED) {
            return showGroup(groupName);
        }
        messages.addError(outcome == MeasurementGroupCreationService.Outcome.DUPLICATE_NAME
                ? "error.encounter.addNewMeasurementGroup.duplicateGroupName"
                : "error.encounter.addNewMeasurementGroup.noTypesSelected", groupName);
        return showTypes(groupName, styleSheet, model);
    }

    @GetMapping(SHOW_GROUP)
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String showEditForm(@RequestParam(required = false) String groupName, Model model) {
        refuseUnless(isNameOfAGroup(groupName));
        model.addAttribute("groupName", groupName);
        model.addAttribute("existingTypeDisplayNames", groups.typeNamesOf(groupName));
        model.addAttribute("allTypeDisplayNames", groups.typeNamesOutside(groupName));
        return "encounter/oscarMeasurements/EditMeasurementGroup";
    }

    @PostMapping("/encounter/oscarMeasurements/EditMeasurementGroupAddTypes")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String addTypes(@RequestParam(required = false) String groupName,
            @RequestParam(required = false) List<String> selectedAddTypes) {
        refuseUnless(isNameOfAGroup(groupName));
        persister.addTypes(groupName, ListUtils.emptyIfNull(selectedAddTypes));
        return showGroup(groupName);
    }

    /** Takes types out of a group. The types themselves stay. */
    @PostMapping("/encounter/oscarMeasurements/EditMeasurementGroupRemoveTypes")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String removeTypes(@RequestParam(required = false) String groupName,
            @RequestParam(required = false) List<String> selectedDeleteTypes) {
        refuseUnless(isNameOfAGroup(groupName));
        persister.removeTypes(groupName, ListUtils.emptyIfNull(selectedDeleteTypes));
        return showGroup(groupName);
    }

    @PostMapping("/encounter/oscarMeasurements/SelectMeasurementGroupTypes")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String chooseForTypes(@RequestParam(required = false) String selectedGroupName) {
        refuseUnless(isNameOfAGroup(selectedGroupName));
        return showGroup(selectedGroupName);
    }

    @PostMapping("/encounter/oscarMeasurements/SelectMeasurementGroupStyle")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String chooseForStyle(@RequestParam(required = false) String selectedGroupName, Model model) {
        refuseUnless(isNameOfAGroup(selectedGroupName));
        model.addAttribute("groupName", selectedGroupName);
        model.addAttribute("css", groups.styleSheetOf(selectedGroupName));
        model.addAttribute("allStyleSheets", groups.styleSheets());
        return "encounter/oscarMeasurements/EditMeasurementGroupStyle";
    }

    /** Shows the page that adds a decision support to the group, or the one that removes it from the group. */
    @PostMapping("/encounter/oscarMeasurements/SelectMeasurementGroupDecisionSupport")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String chooseForDecisionSupport(@RequestParam(required = false) String selectedGroupName, Model model) {
        refuseUnless(isNameOfAGroup(selectedGroupName));
        model.addAttribute("groupName", selectedGroupName);
        String present = groups.decisionSupportOf(measurements.findGroupId(selectedGroupName));
        if (present != null) {
            model.addAttribute("decisionSupport", present);
            return "encounter/oscarMeasurements/MeasurementGroupDSremove";
        }
        model.addAttribute("decisionSupports", groups.decisionSupports());
        return "encounter/oscarMeasurements/MeasurementGroupDSadd";
    }

    @PostMapping("/encounter/oscarMeasurements/DeleteMeasurementGroup")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam(required = false) String selectedGroupName) {
        refuseUnless(isNameOfAGroup(selectedGroupName));
        persister.delete(selectedGroupName);
        return "redirect:/encounter/oscarMeasurements/SetupGroupList";
    }

    /** @param htmlName one of the files that the page offers; its first entry, which is only a heading, is none */
    @PostMapping("/encounter/oscarMeasurements/MeasurementGroupDecisionSupportAdd")
    @RequiresPrivilege(value = "_admin.measurements", level = SecurityInfoManager.WRITE)
    public String addDecisionSupport(@RequestParam(required = false) String groupName,
            @RequestParam(required = false) String htmlName, Model model) {
        idOf(groupName);
        refuseUnless(htmlName != null && groups.decisionSupports().contains(htmlName));
        measurements.addMeasurementGroupDS(groupName, htmlName);
        model.addAttribute("dsState", "added");
        return DECISION_SUPPORT_CHANGED;
    }

    @PostMapping("/encounter/oscarMeasurements/MeasurementGroupDecisionSupportRemove")
    @RequiresPrivilege(value = "_admin.measurements", level = SecurityInfoManager.WRITE)
    public String removeDecisionSupport(@RequestParam(required = false) String groupName, Model model) {
        measurements.removeMeasurementGroupDS(MeasurementGroupLoader.decisionSupportKey(idOf(groupName)));
        model.addAttribute("dsState", "removed");
        return DECISION_SUPPORT_CHANGED;
    }

    private static String showGroup(String groupName) {
        return "redirect:" + LocalAddress.of(SHOW_GROUP).with("groupName", groupName);
    }

    /** The id of the group. Without one, the setting of a group that is gone would be stored under the name "null". */
    private String idOf(String groupName) {
        String id = StringUtils.isBlank(groupName) ? null : measurements.findGroupId(groupName);
        refuseUnless(id != null);
        return id;
    }

    /** Older groups may have names that a new group cannot get, so this asks for less than the first step does. */
    private static boolean isNameOfAGroup(String groupName) {
        return StringUtils.isNotBlank(groupName)
                && groupName.length() <= MeasurementGroupCreationService.MAX_GROUP_NAME_LENGTH
                && groupName.matches("[^\\p{Cntrl}]+");
    }

    private static void refuseUnless(boolean acceptable) {
        if (!acceptable) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }
}
