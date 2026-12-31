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
 * Modifications by CARLOS Contributors, 2026: from FrmSelectController and FrmSetupSelectController.
 */
package io.github.carlos_emr.carlos.form.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.service.EncounterFormMenuPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Administration, Select Forms: the forms that the menu of the chart offers, and their order.
 *
 * <p>Administration puts the answer to a button into its own page. So each operation answers with the panel as it is
 * after the change.</p>
 */
@Controller
public class SelectFormsController {

    private static final String PANEL = "form/formselect";

    private final EncounterFormDao forms;
    private final EncounterFormMenuPersister menu;

    public SelectFormsController(EncounterFormDao forms, EncounterFormMenuPersister menu) {
        this.forms = forms;
        this.menu = menu;
    }

    @GetMapping("/form/setupSelect")
    @RequiresPrivilege("_form")
    public String show(Model model) {
        List<EncounterForm> all = forms.findAll();
        model.addAttribute("formShownVector", ShownEncounterForms.inDisplayOrder(all));
        model.addAttribute("formHiddenVector", all.stream()
                .filter(form -> form.isHidden() && !EctFormData.isRemovedCaisiForm(form.getFormName())).toList());
        return PANEL;
    }

    @PostMapping("/form/ShowForms")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String showForms(@RequestParam(required = false) List<String> selectedAddTypes, Model model) {
        menu.show(chosen(selectedAddTypes));
        return show(model);
    }

    @PostMapping("/form/HideForms")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String hideForms(@RequestParam(required = false) List<String> selectedDeleteTypes, Model model) {
        menu.hide(chosen(selectedDeleteTypes));
        return show(model);
    }

    @PostMapping("/form/MoveFormsUp")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String moveUp(@RequestParam(required = false) List<String> selectedDeleteTypes, Model model) {
        menu.moveUp(chosen(selectedDeleteTypes));
        return show(model);
    }

    @PostMapping("/form/MoveFormsDown")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String moveDown(@RequestParam(required = false) List<String> selectedDeleteTypes, Model model) {
        menu.moveDown(chosen(selectedDeleteTypes));
        return show(model);
    }

    /** The browser sends nothing of a list in which nothing is selected. */
    private static List<String> chosen(List<String> names) {
        return names == null ? List.of() : names;
    }
}
