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
package io.github.carlos_emr.carlos.fax.action;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.fax.core.FaxRecipientLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The choice of recipients below the field for a fax number. It is JSON in every case, a list that is empty when there is nothing to
 * offer; the status says why.
 */
@Controller
@RequiresSignIn("answers a missing _fax right with JSON, because a script reads the answer")
public class FaxRecipientSearchController {

    private final SecurityInfoManager rights;
    private final FaxRecipientLoader recipients;

    public FaxRecipientSearchController(SecurityInfoManager rights, FaxRecipientLoader recipients) {
        this.rights = rights;
        this.recipients = recipients;
    }

    @GetMapping("/fax/SearchFaxRecipient")
    public void search(@RequestParam(defaultValue = "") String term, LoggedInInfo user, HttpServletResponse response) throws IOException {
        if (!rights.hasPrivilege(user, "_fax", SecurityInfoManager.READ, null)) {
            JsonResponseWriter.write(response, HttpServletResponse.SC_FORBIDDEN, List.of());
            return;
        }
        String wanted = term.trim();
        try {
            JsonResponseWriter.write(response, wanted.length() < 2 ? List.of() : recipients.search(wanted));
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().warn("The directory of fax recipients could not be read: {}", LogSafe.exceptionTrace(failure));
            JsonResponseWriter.write(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, List.of());
        }
    }
}
