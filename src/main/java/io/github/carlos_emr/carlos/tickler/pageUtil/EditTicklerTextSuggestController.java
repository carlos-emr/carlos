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
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.List;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.tickler.service.TicklerTextSuggestService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Saves the window with the ready texts for ticklers. */
@Controller
public class EditTicklerTextSuggestController {

    private final TicklerTextSuggestService ticklerTextSuggestService;

    public EditTicklerTextSuggestController(TicklerTextSuggestService ticklerTextSuggestService) {
        this.ticklerTextSuggestService = ticklerTextSuggestService;
    }

    /**
     * The two lists of the window.
     *
     * @param suggestionValueFormat {@code prefixed} if new texts are marked, see {@link TicklerTextSuggestService#save}
     */
    public record SuggestedTextsForm(List<String> activeText, List<String> inactiveText, String suggestionValueFormat) {
    }

    @PostMapping("/tickler/EditTicklerTextSuggest")
    @RequiresPrivilege(value = "_tickler", level = SecurityInfoManager.UPDATE)
    public String saveSuggestedTexts(@ModelAttribute SuggestedTextsForm form, LoggedInInfo user, HttpServletResponse response,
            PageMessages messages) {
        // An empty list is sent as an empty text. Without a list the request is not from the window.
        if (form.activeText() == null || form.inactiveText() == null) {
            messages.addError("tickler.ticklerEdit.arg.error");
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "error/failure";
        }
        ticklerTextSuggestService.save(user, form.activeText(), form.inactiveText(),
                "prefixed".equals(form.suggestionValueFormat()));
        return "common/closenreload";
    }
}
