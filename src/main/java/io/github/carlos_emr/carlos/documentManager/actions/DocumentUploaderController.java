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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploaderViewModelAssembler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The page that sends PDF files to the inboxes, or to a folder of the incoming documents. It posts them to
 * {@link DocumentIntakeUploadController}.
 *
 * @since 2026-12-19
 */
@Controller
public class DocumentUploaderController {
    private final DocumentUploaderViewModelAssembler assembler;

    public DocumentUploaderController(DocumentUploaderViewModelAssembler assembler) {
        this.assembler = assembler;
    }

    @GetOrPostMapping("/documentManager/ViewDocumentUploader")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public String show(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("uploaderViewModel", assembler.assemble(user, request.getSession(false)));
        return "documentManager/documentUploader";
    }
}
