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
public class ReSubmitController extends PageSupport {
    private static Logger logger = MiscUtils.getLogger();

    @RequestMapping(path = "/mcedt/reSubmit", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/mcedt/mailbox/index.jsp?tab=sent")
    public String execute(HttpServletRequest request, Model model, PageMessages messages) throws Exception {
        McedtSecurity.requireWrite(request);
        McedtSecurity.requirePost(request);
        List<BigInteger> resourceIds = getResourceIds(request);
        String serviceId = getServiceId(request);
        if (serviceId == null || serviceId.trim().equals("")) serviceId = getDefaultServiceId();

        try {

            ResourceResult result = null;
            EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(serviceId);
            if (resourceIds.size() > 0) result = delegate.submit(resourceIds);
            for (ResponseResult edtResponse : result.getResponse()) {
                if (edtResponse.getResult().getCode().equals("IEDTS0001")) {
                    messages.addNote("uploadAction.submit.success", McedtMessageCreator.resourceResultToString(result));
                } else {
                    messages.addError("uploadAction.submit.failure", edtResponse.getResult().getMsg());
                }
            }

            List<DetailDataCustom> resourceList = getResourceList(request, messages);

            request.getSession().setAttribute("resourceListSent", resourceList); // nosemgrep: tainted-session-from-http-request -- MCEDT resource list from EDT service response

            showFilter(model);
            return SUCCESS;
        } catch (Exception e) {
            logger.error("Unable to submit resource ", e);
            messages.addError("uploadAction.submit.failure", McedtMessageCreator.exceptionToString(e));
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

    private List<DetailDataCustom> getResourceList(HttpServletRequest request, PageMessages messages) {
        Detail result = ActionUtils.getDetails(request);
        List<DetailDataCustom> resourceList = new ArrayList<DetailDataCustom>();
        if (result == null) {
            try {
                String resourceType = this.getResourceType();
                if (resourceType != null && resourceType.trim().isEmpty()) {
                    resourceType = null;
                }

                EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance();
                result = delegate.list(resourceType, this.getStatusAsResourceStatus(), this.getPageNoAsBigInt());

                BigInteger resultSize = null;
                if (result != null)
                    resultSize = result.getResultSize();
                request.getSession().setAttribute("resultSize", resultSize); // nosemgrep: tainted-session-from-http-request -- computed list size, not from user input

                if (request.getSession().getAttribute("resourceTypeList") == null) {
                    this.setTypeListResult(ActionUtils.getTypeList(request, delegate));
                    request.getSession().setAttribute("resourceTypeList", this.getTypeListResult()); // nosemgrep: tainted-session-from-http-request -- MCEDT type list from EDT service response
                } else {
                    this.setTypeListResult((TypeListResult) request.getSession().getAttribute("resourceTypeList"));
                }

                if (result != null && result.getData() != null) {

                    DetailDataCustom detailDataK;
                    for (DetailData detailData : result.getData()) {

                        //add to list if only of certain status
                        //if(ActionUtils.filterResourceStatus(detailData)){
                        detailDataK = new DetailDataCustom();
                        detailDataK = Action2Utils.mapDetailData(detailDataK, detailData, this.getTypeListResult().getData(), this.getServiceIdSent());
                        resourceList.add(detailDataK);
                        //}
                    }
                }


            } catch (Exception e) {
                logger.error("Unable to load resource list ", e);
                messages.addError("resourceAction.getResourceList.fault", McedtMessageCreator.exceptionToString(e));
            }
        }
        return resourceList;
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