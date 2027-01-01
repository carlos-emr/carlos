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
 */
package io.github.carlos_emr.carlos.login;

import java.util.Optional;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

/** Administration > Upload Agreement: the text that users accept when they sign in, and for how long. */
@Controller
@RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
public class UploadLoginTextController {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String PAGE = "admin/uploadEntryText";

    private final LoginAgreementService agreements;

    public UploadLoginTextController(LoginAgreementService agreements) {
        this.agreements = agreements;
    }

    @GetMapping("/admin/uploadEntryText")
    public String show(Model model) {
        model.addAttribute("page", agreements.currentView(null));
        return PAGE;
    }

    /** @param importFile the new text; without a file only the time changes */
    @PostMapping("/admin/uploadEntryText")
    public String save(@ModelAttribute LoginAgreementForm form, @RequestParam(required = false) MultipartFile importFile,
            Model model, PageMessages messages) {
        Optional<Property> validity = form.validity();
        if (validity.isEmpty()) {
            messages.addErrorText("Choose a valid agreement duration or a date in yyyy-MM-dd HH:mm:ss format.");
        }
        boolean hasError = validity.isEmpty() || !isPublished(validity.get(), importFile);
        model.addAttribute("error", hasError);
        model.addAttribute("page", agreements.currentView(hasError));
        return PAGE;
    }

    private boolean isPublished(Property validity, MultipartFile text) {
        try {
            agreements.publish(validity, text);
            return true;
        } catch (RuntimeException failure) {
            LOGGER.error("The agreement could not be published: {}", LogSafe.exceptionTrace(failure));
            return false;
        }
    }

    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages, Model model) {
        messages.addErrors(refused);
        model.addAttribute("page", agreements.currentView(null));
        return PAGE;
    }
}
