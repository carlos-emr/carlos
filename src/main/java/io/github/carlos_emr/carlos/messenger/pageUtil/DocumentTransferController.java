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

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** Sends items of a chart with a message: the user ticks them on a page of their own, and a compose window opens with them. */
@Controller
public class DocumentTransferController {

    @GetOrPostMapping("/messenger/Transfer/SelectItems")
    @RequiresPrivilege("_msg")
    public String chooseItems() {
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
