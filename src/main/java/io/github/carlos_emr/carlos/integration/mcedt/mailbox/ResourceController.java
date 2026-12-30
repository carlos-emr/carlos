/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtMessageCreator;

import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListResult;



@PageController
@RequiresPrivilege("_admin.billing")
public class ResourceController extends PageSupport {
    private static Logger logger = MiscUtils.getLogger();

    @GetOrPostMapping("/mcedt/kaimcedt")
    @Outcome(view = "/WEB-INF/jsp/mcedt/mailbox/index.jsp")
    @Outcome(name = "successUserDownload", view = "/WEB-INF/jsp/mcedt/mailbox/index.jsp?tab=download")
    @Outcome(name = "successUserSent", view = "/WEB-INF/jsp/mcedt/mailbox/index.jsp?tab=sent")
    public String kaimcedt(HttpServletRequest request, @ModelAttribute MailboxFilterForm form,
            Model model, PageMessages messages) throws Exception {
        String outcome = execute(request, form, messages);
        showFilter(form, model);
        return outcome;
    }

    /** What the lists of the page are filtered by. */
    private void showFilter(MailboxFilterForm form, Model model) {
        model.addAttribute("pageNo", form.getPageNo());
        model.addAttribute("resourceStatusValues", getResourceStatusValues());
        model.addAttribute("resourceType", form.getResourceType());
        model.addAttribute("serviceIdSent", form.getServiceIdSent());
        model.addAttribute("status", form.getStatus());
    }

    @GetOrPostMapping("/mcedt/openAutoUpload")
    @Outcome(view = "/WEB-INF/jsp/mcedt/mailbox/autoUpload.jsp")
    public String openAutoUpload(HttpServletRequest request, @ModelAttribute MailboxFilterForm form,
            PageMessages messages) throws Exception {
        if (request.getParameter("method") != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return SUCCESS;
    }

    public String execute(HttpServletRequest request, MailboxFilterForm form, PageMessages messages) throws Exception {
        String method = request.getParameter("method");
        if ("loadDownloadList".equals(method)) {
            return loadDownloadList(request, form, messages);
        } else if ("loadSentList".equals(method)) {
            return loadSentList(request, form, messages);
        } else if ("changeDisplay".equals(method)) {
            return changeDisplay(request);
        }
        return SUCCESS;
    }

    //----------------------------------
    public String loadDownloadList(HttpServletRequest request, MailboxFilterForm form,
            PageMessages messages) throws Exception {

        List<DetailDataCustom> resourceList;
        try {
            resourceList = loadList(request, form, messages, ResourceStatus.DOWNLOADABLE);
            request.getSession().setAttribute("resourceListDL", resourceList); // nosemgrep: tainted-session-from-http-request -- MCEDT resource list from EDT service response
        } catch (Exception e) {
            logger.error("Unable to load resource list ", e);

            String errorMessage = McedtMessageCreator.exceptionToString(e);
            messages.addError("resourceAction.getResourceList.fault", errorMessage);
            return SUCCESS;
        }

        return "successUserDownload";
    }

    public String loadSentList(HttpServletRequest request, MailboxFilterForm form,
            PageMessages messages) throws Exception {
        List<DetailDataCustom> resourceList;
        List<DetailDataCustom> resourceListFiltered = new ArrayList<DetailDataCustom>();

        try {
            if (request.getSession().getAttribute("resourceTypeList") == null) {
                EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance();
                this.setTypeListResult(getTypeList(request, messages, delegate));
            }
            form.setStatus("UPLOADED");
            resourceList = loadList(request, form, messages, ResourceStatus.UPLOADED);
            request.getSession().setAttribute("resourceListSent", resourceList); // nosemgrep: tainted-session-from-http-request -- MCEDT resource list from EDT service response
            request.getSession().setAttribute("resourceStatus", "UPLOADED"); // nosemgrep: tainted-session-from-http-request -- hardcoded literal
        } catch (Exception e) {
            return "successUserSent";
        }
        return "successUserSent";
    }

    public List<DetailDataCustom> loadList(HttpServletRequest request, MailboxFilterForm form, PageMessages messages,
            ResourceStatus resourceStatus) throws Exception {
        try {
            EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance();

            if (request.getSession().getAttribute("resourceTypeList") == null) {
                this.setTypeListResult(getTypeList(request, messages, delegate));
                request.getSession().setAttribute("resourceTypeList", this.getTypeListResult()); // nosemgrep: tainted-session-from-http-request -- MCEDT type list from EDT service response
            } else {
                this.setTypeListResult((TypeListResult) request.getSession().getAttribute("resourceTypeList"));
            }

            return getResourceList(request, form, messages, delegate, resourceStatus);
        } catch (Exception e) {
            logger.error("Unable to load resource list ", e);
            //saveErrors(request, ActionUtils.addMessage("resourceAction.getResourceList.fault", McedtMessageCreator.exceptionToString(e)));
            String errorMessage = McedtMessageCreator.exceptionToString(e);
            messages.addError("resourceAction.getResourceList.fault", errorMessage);
            return null;
        }

    }

    private List<DetailDataCustom> getResourceList(HttpServletRequest request,
            MailboxFilterForm form, PageMessages messages, EDTDelegate delegate, ResourceStatus resourceStatus) {
        Detail result = ActionUtils.getDetails(request);
        List<DetailDataCustom> resourceList = new ArrayList<DetailDataCustom>();


        if (result == null) {
            try {
                if (form.getResourceType() != null && form.getResourceType().trim().isEmpty()) {
                    form.setResourceType(null);
                }

                result = delegate.list(form.getResourceType(), resourceStatus, form.getPageNoAsBigInt());

                BigInteger resultSize = null;
                if (result != null)
                    resultSize = result.getResultSize();
                request.getSession().setAttribute("resultSize", resultSize); // nosemgrep: tainted-session-from-http-request -- computed list size, not from user input

                if (result != null && result.getData() != null) {

                    DetailDataCustom detailDataK;
                    for (DetailData detailData : result.getData()) {

                        detailDataK = new DetailDataCustom();
                        detailDataK = Action2Utils.mapDetailData(detailDataK, detailData, this.getTypeListResult().getData(), form.getServiceIdSent());
                        resourceList.add(detailDataK);
                    }

                }


            } catch (Exception e) {
                logger.error("Unable to load resource list ", e);
                String errorMessage = McedtMessageCreator.exceptionToString(e);
                messages.addError("resourceAction.getResourceList.fault", errorMessage);
            }
        }
        return resourceList;
    }


    public String changeDisplay(HttpServletRequest request) throws Exception {
        ActionUtils.removeDetails(request);
        return SUCCESS;
    }


    private TypeListResult getTypeList(HttpServletRequest request, PageMessages messages, EDTDelegate delegate) {
        TypeListResult result = ActionUtils.getTypeList(request);
        if (result == null) {
            try {
                result = delegate.getTypeList();
                ActionUtils.setTypeList(request, result);
            } catch (Exception e) {
                logger.error("Unable to load type list", e);
                String errorMessage = McedtMessageCreator.exceptionToString(e);
                messages.addError("resourceAction.getTypeList.fault", errorMessage);
            }
        }
        return result;
    }

    private TypeListResult typeListResult;
    private Detail detail;

    public TypeListResult getTypeListResult() {
        return typeListResult;
    }

    public void setTypeListResult(TypeListResult typeListResult) {
        this.typeListResult = typeListResult;
    }

    public Detail getDetail() {
        return detail;
    }

    public void setDetail(Detail detail) {
        this.detail = detail;
    }

    public List<String> getResourceStatusValues() {
        List<String> result = new ArrayList<String>();
        for (ResourceStatus r : ResourceStatus.values()) {
            char[] name = r.name().toCharArray();
            name[0] = Character.toUpperCase(name[0]);
            result.add(new String(name));
        }
        return result;
    }
}
