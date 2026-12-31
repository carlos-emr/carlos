/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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


package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.validation.Valid;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCodeStyleService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** The styles in which the billing page shows a service code, for example red. */
@Controller
@RequiresPrivilege("_admin")
public class BillingCodeStyleController {

    private static final String PAGE = "admin/manageCSSStyles";

    private final BillingCodeStyleService styles;

    public BillingCodeStyleController(BillingCodeStyleService styles) {
        this.styles = styles;
    }

    @GetMapping(path = "/admin/manageCSSStyles", params = "!method")
    public String show(Model model) {
        return page(BillingCodeStyleForm.EMPTY, model);
    }

    /** Keeps what was typed if it is refused; the editor is empty after a save. */
    @PostMapping("/admin/manageCSSStylesSave")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String save(@Valid @ModelAttribute BillingCodeStyleForm form, BindingResult problems, Model model,
                       PageMessages messages) {
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            return page(form, model);
        }
        if (form.isNew()) {
            styles.add(form.styleName(), form.styleText());
        } else if (!styles.change(form.styleId(), form.styleName(), form.styleText())) {
            return notFound(form, model, messages);
        }
        model.addAttribute("success", "true");
        return page(BillingCodeStyleForm.EMPTY, model);
    }

    /** What stands in the editor may be wrong here, and stays there. */
    @PostMapping("/admin/manageCSSStylesDelete")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam(required = false) String selectedStyle,
                         @RequestParam(required = false) String styleName,
                         @RequestParam(required = false) String styleText, Model model, PageMessages messages) {
        BillingCodeStyleForm editor = new BillingCodeStyleForm(selectedStyle, styleName, styleText);
        if (!styles.delete(editor.styleId())) {
            return notFound(editor, model, messages);
        }
        model.addAttribute("success", "true");
        return page(editor, model);
    }

    private String notFound(BillingCodeStyleForm form, Model model, PageMessages messages) {
        messages.addErrorText("CSS style not found.");
        return page(form, model);
    }

    private String page(BillingCodeStyleForm form, Model model) {
        model.addAttribute("styles", styles.all());
        model.addAttribute("selectedStyle", form.selectedStyle());
        model.addAttribute("styleName", form.styleName());
        model.addAttribute("styleText", form.styleText());
        return PAGE;
    }
}
