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
package io.github.carlos_emr.carlos.integration.mcedt;

import java.math.BigInteger;
import java.util.List;

import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.UploadData;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.getResourceIds;
import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.getUploadList;
import static io.github.carlos_emr.carlos.integration.mcedt.McedtConstants.SESSION_KEY_MCEDT_UPLOADS;
import static io.github.carlos_emr.carlos.integration.mcedt.McedtConstants.SESSION_KEY_RESOURCE_LIST;

/** The older MCEDT interface: the files that wait in the session to be uploaded together. */
@Controller
@RequiresPrivilege("_admin.billing")
public class UploadController {

    private static final String PAGE = "mcedt/uploads";
    private static final String RESOURCES = "forward:/mcedt/mcedt";

    private final DelegateFactory delegateFactory;

    /**
     * Creates the controller with the MCEDT delegate factory.
     *
     * @param delegateFactory DelegateFactory factory supplying EDT delegates
     */
    public UploadController(DelegateFactory delegateFactory) {
        this.delegateFactory = delegateFactory;
    }

    @GetMapping(value = "/mcedt/uploads", params = "!method")
    public String show(HttpServletRequest request, Model model) {
        model.addAttribute("page", McedtUploadsViewModel.of(getUploadList(request.getSession())));
        return PAGE;
    }

    /** Takes the ticked files off the list. The page names them by their positions in it. */
    @PostMapping("/mcedt/uploadsRemoveSelected")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String removeSelected(HttpServletRequest request, Model model) {
        List<BigInteger> ticked = getResourceIds(request);
        List<UploadData> uploads = getUploadList(request.getSession());
        for (int position = uploads.size() - 1; position >= 0; position--) {
            if (ticked.contains(BigInteger.valueOf(position))) {
                uploads.remove(position);
            }
        }
        model.addAttribute("page", McedtUploadsViewModel.of(uploads));
        return PAGE;
    }

    @PostMapping("/mcedt/uploadsSendToMcedt")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String send(HttpServletRequest request, PageMessages messages, Model model) {
        HttpSession session = request.getSession();
        List<UploadData> uploads = getUploadList(session);
        try {
            ResourceResult result = delegateFactory.getEDTDelegateInstance().upload(uploads);
            messages.addNote("resourceAction.submit.success", McedtMessageCreator.resourceResultToString(result));
        } catch (Exception e) {
            McedtMessageCreator.addFailure(messages, "resourceAction.submit.failure", e);
            model.addAttribute("page", McedtUploadsViewModel.of(uploads));
            return PAGE;
        }
        clear(session);
        return RESOURCES;
    }

    @PostMapping("/mcedt/uploadsCancel")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String cancel(HttpServletRequest request, PageMessages messages) {
        clear(request.getSession());
        messages.addNote("global.cancel");
        return RESOURCES;
    }

    /** Forgets the list of the files that the Ministry has as well, so that the next page asks for a new one. */
    private static void clear(HttpSession session) {
        session.removeAttribute(SESSION_KEY_MCEDT_UPLOADS);
        session.removeAttribute(SESSION_KEY_RESOURCE_LIST);
    }
}
