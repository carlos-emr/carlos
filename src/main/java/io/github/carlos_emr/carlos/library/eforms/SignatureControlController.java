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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.library.eforms;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * The script that puts a signature pad into an eForm.
 *
 * @since 2026-04-14
 */
@Controller
public class SignatureControlController {

    /** Installed eForms contain the address that ends in {@code .jsp}. */
    @GetMapping({"/library/eforms/signatureControl", "/library/eforms/signatureControl.jsp"})
    @RequiresPrivilege(value = "_eform", level = SecurityInfoManager.WRITE)
    public String show(HttpServletRequest request, Model model) {
        model.addAttribute("page", new SignatureControlViewModel(
                CarlosProperties.getInstance().isEFormSignatureEnabled(), LocaleUtils.resolveBundleLocale(request)));
        return "library/eforms/signatureControl";
    }
}
