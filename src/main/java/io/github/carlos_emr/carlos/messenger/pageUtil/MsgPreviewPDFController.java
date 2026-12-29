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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * View gate for the messenger PDF preview page (generatePreviewPDF.jsp).
 * <p>
 * The preview JSP was moved under {@code /WEB-INF/jsp/messenger/} and is no
 * longer publicly reachable. The public {@code attachmentFrameset.jsp}
 * frame-srcs this action so the preview page renders under a privilege-checked
 * URL.
 *
 * @since 2026-04-13
 */
@PageController
public final class MsgPreviewPDFController extends PageSupport {

    /**
     * Validates {@code _msg} read privilege before rendering the preview JSP.
     *
     * @return {@link #SUCCESS} when access is authorized
     * @throws Exception never thrown here; declared to satisfy the overridden signature
     * @since 2026-04-13
     */
    @GetOrPostMapping("/messenger/PreviewPDF")
    @RequiresPrivilege("_msg")
    @Outcome(view = "/WEB-INF/jsp/messenger/generatePreviewPDF.jsp")
    public String execute() throws Exception {
        return SUCCESS;
    }
}
