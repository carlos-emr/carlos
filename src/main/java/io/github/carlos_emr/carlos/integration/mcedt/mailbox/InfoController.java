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

import static io.github.carlos_emr.carlos.integration.mcedt.mailbox.ActionUtils.getDefaultServiceId;
import static io.github.carlos_emr.carlos.integration.mcedt.mailbox.ActionUtils.getResourceIds;
import static io.github.carlos_emr.carlos.integration.mcedt.mailbox.ActionUtils.getServiceId;

import java.math.BigInteger;
import java.util.ArrayList;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import ca.ontario.health.edt.*;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtMessageCreator;
import io.github.carlos_emr.carlos.integration.mcedt.McedtSecurity;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class InfoController extends PageSupport {
    private static Logger logger = MiscUtils.getLogger();

    @RequestMapping(path = "/mcedt/resourceInfo", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/mcedt/mailbox/index.jsp?tab=sent")
    public String execute(HttpServletRequest request, Model model, PageMessages messages) throws Exception {
        McedtSecurity.requireRead(request);
        String method = request.getParameter("method");
        if ("deleteFiles".equals(method)) {
            McedtSecurity.requireWrite(request);
            McedtSecurity.requirePost(request);
            return deleteFiles(request, model, messages);
        } else if ("changeDisplay".equals(method)) {
            return changeDisplay(request, model, messages);
        }

        List<BigInteger> resourceIds = getResourceIds(request);
        String serviceId = getServiceId(request);
        if (serviceId == null || serviceId.trim().equals("")) serviceId = getDefaultServiceId();

        try {

            //temorary code as mcedt is not working
			/*DetailData detailData = new DetailData();
			detailData.setResourceID(resourceIds.get(0));
			detailData.setDescription("description");
			detailData.setResourceType("resourceType");						
			request.setAttribute("detaildata", detailData);
			
			Detail detail = new Detail();
			detail.getData().add(detailData);
			request.setAttribute("detail", detail);
			
			request.getSession().setAttribute("info", "true");*/
            //----------

            EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(serviceId);
            Detail detail = delegate.info(resourceIds);
            request.setAttribute("detail", detail);
            request.getSession().setAttribute("info", "true"); // nosemgrep: tainted-session-from-http-request -- hardcoded literal

            showFilter(model);
            return SUCCESS;
        } catch (Exception e) {
            logger.error("Unable to load resource info ", e);
            String errorMessage = McedtMessageCreator.exceptionToString(e);
            messages.addError("updateAction.unspecified.errorLoading", errorMessage);
            request.getSession().setAttribute("info", "false"); // nosemgrep: tainted-session-from-http-request -- hardcoded literal
            showFilter(model);
            return SUCCESS;
        }
    }

    /** What the lists of the page are filtered by. */
    private void showFilter(Model model) {
        model.addAttribute("pageNo", pageNo);
        model.addAttribute("resourceStatusValues", getResourceStatusValues());
        model.addAttribute("resourceType", resourceType);
        model.addAttribute("serviceIdSent", serviceIdSent);
        model.addAttribute("status", status);
    }

    public String deleteFiles(HttpServletRequest request, Model model, PageMessages messages) throws Exception {
        List<BigInteger> ids = getResourceIds(request);
        String serviceId = getServiceId(request);
        if (serviceId == null || serviceId.trim().equals("")) serviceId = getDefaultServiceId();

        ResourceResult result = null;
        try {
            EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(serviceId);
            result = delegate.delete(ids);
        } catch (Exception e) {
            logger.error("Unable to delete", e);
            String errorMessage = McedtMessageCreator.exceptionToString(e);
            messages.addError("resourceAction.delete.fault", errorMessage);
        }


        if (result != null) {
            for (ResponseResult r : result.getResponse()) {
                messages.addNote("resourceAction.delete.success", McedtMessageCreator.responseResultToString(r));
            }
        }
        loadSentPage(request, model, messages, filter());
        return SUCCESS;
    }

    private static final String SENT_FILTER = "mcedtSentFilter";

    private record SentFilter(String service, String type, String status) implements java.io.Serializable { }

    private SentFilter filter() {
        ResourceStatus selected = getStatusAsResourceStatus();
        String service = getServiceIdSent();
        if (service == null || service.isBlank()) service = getDefaultServiceId();
        String type = getResourceType();
        return new SentFilter(service, type == null || type.isBlank() ? "" : type,
                selected == null ? "" : selected.name());
    }

    private void loadSentPage(HttpServletRequest request, Model model, PageMessages messages, SentFilter selected) {
        resultSize = BigInteger.ZERO;
        List<DetailDataCustom> rows = getResourceList(request, messages);
        // The JSP renders this request's page even when another tab completes concurrently.
        request.setAttribute("mcedtSentRows", rows);
        request.setAttribute("mcedtSentPages", resultSize);
        var session = request.getSession();
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            session.setAttribute(SENT_FILTER, selected);
            session.setAttribute("resourceStatus", selected.status());
            session.setAttribute("resultSize", resultSize);
            session.setAttribute("resourceListSent", rows);
        }
        showFilter(model);
    }

    private BigInteger resultSize;

    private List<DetailDataCustom> getResourceList(HttpServletRequest request, PageMessages messages) {
        // Sent-page requests must not reuse a result cached for another mailbox.
        List<DetailDataCustom> resourceList = new ArrayList<>();
        try {
            String resourceType = this.getResourceType();
            if (resourceType != null && resourceType.trim().isEmpty()) {
                resourceType = null;
            }

            EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(this.getServiceIdSent());
            Detail result = delegate.list(resourceType, this.getStatusAsResourceStatus(), this.getPageNoAsBigInt());

            if (result != null && result.getResultSize() != null) resultSize = result.getResultSize();

            if (request.getSession().getAttribute("resourceTypeList") == null) {
                this.setTypeListResult(ActionUtils.getTypeList(request, delegate));
                request.getSession().setAttribute("resourceTypeList", this.getTypeListResult()); // nosemgrep: tainted-session-from-http-request -- MCEDT type list from EDT service response
            } else {
                this.setTypeListResult((TypeListResult) request.getSession().getAttribute("resourceTypeList"));
            }

            if (result != null && result.getData() != null && result.getResultSize() != null) {

                for (DetailData detailData : result.getData()) {
                    resourceList.add(Action2Utils.mapDetailData(new DetailDataCustom(), detailData,
                            this.getTypeListResult().getData(), this.getServiceIdSent()));
                }
            } else if (result != null && result.getData() != null && !result.getData().isEmpty()
                    && result.getData().getFirst().getResult() != null) {
                String errorMessage = result.getData().getFirst().getResult().getMsg();
                messages.addError("resourceAction.getResourceList.fault", errorMessage);
            }
        } catch (Exception e) {
            logger.error("Unable to load resource list ", e);
            String errorMessage = McedtMessageCreator.exceptionToString(e);
            messages.addError("resourceAction.getResourceList.fault", errorMessage);

        }
        return resourceList;
    }

    public String changeDisplay(HttpServletRequest request, Model model, PageMessages messages) throws Exception {
        var session = request.getSession();
        SentFilter current = filter();
        SentFilter previous;
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            previous = (SentFilter) session.getAttribute(SENT_FILTER);
            if (previous == null && session.getAttribute("resourceStatus") instanceof String prior) {
                previous = new SentFilter(getDefaultServiceId(), "", prior);
            }
        }
        if (!current.equals(previous) || pageNo == null || pageNo < 1) setPageNo(1);
        setStatus(current.status());
        loadSentPage(request, model, messages, current);
        return SUCCESS;
    }

    @FormField
    private String resourceType;
    @FormField
    private String status;
    @FormField
    private Integer pageNo;

    private TypeListResult typeListResult;
    private Detail detail;
    @FormField
    private String serviceIdSent;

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

    public String getResourceType() {
        return resourceType;
    }

    public void setResourceType(String resourceType) {
        this.resourceType = resourceType;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getPageNo() {
        return pageNo;
    }

    public void setPageNo(Integer pageNo) {
        this.pageNo = pageNo;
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

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public ResourceStatus getStatusAsResourceStatus() {
        if (getStatus() == null) {
            return null;
        }

        for (ResourceStatus r : ResourceStatus.values()) {
            if (r.name().equalsIgnoreCase(getStatus())) {
                return r;
            }
        }

        return null;
    }

    public BigInteger getPageNoAsBigInt() {
        if (getPageNo() == null) {
            return null;
        }
        return BigInteger.valueOf(getPageNo().longValue());
    }

    public String getServiceIdSent() {
        return serviceIdSent;
    }

    public void setServiceIdSent(String serviceId) {
        this.serviceIdSent = serviceId;
    }
}