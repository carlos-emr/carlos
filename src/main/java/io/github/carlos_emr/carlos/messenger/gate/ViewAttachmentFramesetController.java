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
package io.github.carlos_emr.carlos.messenger.gate;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

import org.springframework.web.bind.annotation.GetMapping;

/**
 * View gate for {@code messenger/attachmentFrameset.jsp} — the PDF-attachment
 * preview frameset opened as a popup from {@code CreateMessage.jsp}. The
 * frameset embeds {@code messenger/PreviewPDF} which has its own
 * {@code _msg r} gate via {@link io.github.carlos_emr.carlos.messenger.pageUtil.MsgPreviewPDFController};
 * this gate enforces the same privilege at the frameset-host layer so
 * unauthenticated direct access to the host page is also blocked. GET/HEAD
 * only.
 */
@PageController
public final class ViewAttachmentFramesetController extends PageSupport {

    @GetMapping("/messenger/attachmentFrameset")
    @RequiresPrivilege("_msg")
    @Outcome(view = "/WEB-INF/jsp/messenger/attachmentFrameset.jsp")
    public String execute() throws Exception {
        return SUCCESS;
    }
}
