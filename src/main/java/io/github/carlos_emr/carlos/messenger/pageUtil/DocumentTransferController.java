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
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.io.IOException;
import java.sql.SQLException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** Sends items of a chart with a message: the user ticks them on a page of their own, and a compose window opens with them. */
@Controller
public class DocumentTransferController {

    private final DocumentTransferViewModelAssembler viewModelAssembler;

    /**
     * Creates a new document transfer controller.
     *
     * @param viewModelAssembler DocumentTransferViewModelAssembler used to authorize and build the selectable tree
     */
    public DocumentTransferController(DocumentTransferViewModelAssembler viewModelAssembler) {
        this.viewModelAssembler = viewModelAssembler;
    }

    @GetOrPostMapping("/messenger/Transfer/SelectItems")
    @RequiresPrivilege(value = "_msg", level = SecurityInfoManager.WRITE)
    public String chooseItems(
            @RequestParam(name = "val2", required = false) String demoNo,
            HttpServletRequest request,
            HttpServletResponse response,
            LoggedInInfo user,
            Model model) throws IOException {
        int selectedPatient = ConversionUtils.fromIntString(demoNo);
        if (selectedPatient <= 0) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        DocumentTransferSelectViewModel page;
        try {
            page = viewModelAssembler.assemble(user, selectedPatient, request.getContextPath());
        } catch (SQLException ex) {
            MiscUtils.getLogger().error("Error generating document XML: {}", LogSafe.exceptionTrace(ex));
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to prepare the document transfer.");
            return null;
        }
        if (page == null) {
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to prepare the document transfer.");
            return null;
        }
        model.addAttribute("page", page);
        return "messenger/Transfer/SelectItems";
    }

    /** The items stand under a new key that only the compose window behind this redirect gets. */
    @PostMapping("/messenger/Transfer/PostItems")
    @RequiresPrivilege(value = "_msg", level = SecurityInfoManager.WRITE)
    public String sendItems(HttpServletRequest request) {
        String composeWindow = MsgAttachmentStaging.newKey();
        MsgAttachmentStaging.stageItems(request.getSession(), composeWindow, ChartItemSelection.of(request).toXml());
        return "redirect:" + LocalAddress.of("/messenger/ViewCreateMessage")
                .with(MsgAttachmentStaging.KEY_PARAMETER, composeWindow);
    }
}
