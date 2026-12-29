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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.util.ConversionUtils;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.UploadData;


@PageController
public class UploadController extends PageSupport {
    private static Logger logger = MiscUtils.getLogger();

    @RequestMapping(path = "/mcedt/uploads", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/mcedt/uploads.jsp")
    @Outcome(name = "addNew", view = "/WEB-INF/jsp/mcedt/addUpload.jsp")
    @Outcome(name = "cancel", forward = "/mcedt/mcedt")
    @Outcome(name = "done", forward = "/mcedt/mcedt")
    public String execute(HttpServletRequest request, PageMessages messages) throws Exception {
        McedtSecurity.requireRead(request);
        String method = request.getParameter("method");
        if ("cancelUpload".equals(method) || "removeSelected".equals(method) || "uploadToMcedt".equals(method)) {
            McedtSecurity.requireWrite(request);
            McedtSecurity.requirePost(request);
        }
        if ("cancelUpload".equals(method)) {
            return cancelUpload(request, messages);
        } else if ("addNew".equals(method)) {
            return addNew();
        } else if ("removeSelected".equals(method)) {
            return removeSelected(request);
        } else if ("uploadToMcedt".equals(method)) {
            return uploadToMcedt(request, messages);
        }
        return SUCCESS;
    }

    public String cancelUpload(HttpServletRequest request, PageMessages messages) {
        clearSession(request);

        messages.addNote("global.cancel");

        return "cancel";
    }

    private void clearSession(HttpServletRequest request) {
        for (String attrName : new String[]{McedtConstants.SESSION_KEY_RESOURCE_LIST,
                McedtConstants.SESSION_KEY_MCEDT_UPLOADS}) {
            request.getSession().removeAttribute(attrName);
        }
    }

    public String addNew() {
        return "addNew";
    }

    public String removeSelected(HttpServletRequest request) {

        List<UploadData> uploads = ActionUtils.getUploadList(request.getSession());

        List<Integer> indices = getIndices(request);
        java.util.Collections.sort(indices, Collections.reverseOrder());
        for (Integer i : indices) {
            if (i < uploads.size()) {
                uploads.remove(i.intValue());
            }
        }
        return SUCCESS;
    }

    private List<Integer> getIndices(HttpServletRequest request) {
        List<Integer> result = new ArrayList<Integer>();
        for (String resource : request.getParameterValues("resourceId")) {
            Integer i = ConversionUtils.fromIntString(resource);
            if (i != null) {
                result.add(i);
            }
        }
        return result;
    }

    public String uploadToMcedt(HttpServletRequest request, PageMessages messages) {

        List<UploadData> uploads = ActionUtils.getUploadList(request.getSession());

        try {
            EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance();
            ResourceResult result = delegate.upload(uploads);

            clearSession(request);

            messages.addNote("resourceAction.submit.success", McedtMessageCreator.resourceResultToString(result));

            return "done";
        } catch (Exception e) {
            logger.error("Unable to upload to MCEDT", e);
            messages.addNote("resourceAction.submit.failure", McedtMessageCreator.exceptionToString(e));
        }

        return SUCCESS;
    }

}
