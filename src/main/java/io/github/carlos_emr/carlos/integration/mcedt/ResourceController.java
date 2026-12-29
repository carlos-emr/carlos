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

import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.getResourceIds;

import java.math.BigInteger;
import java.util.ArrayList;

import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import ca.ontario.health.edt.*;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageAttribute;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class ResourceController extends PageSupport {
    private static Logger logger = MiscUtils.getLogger();

    @RequestMapping(path = "/mcedt/mcedt", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/mcedt/index.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws Exception {
        McedtSecurity.requireRead(request);
        String method = request.getParameter("method");
        if ("delete".equals(method) || "submit".equals(method) || "download".equals(method)) {
            McedtSecurity.requireWrite(request);
            McedtSecurity.requirePost(request);
        }
        if ("changeDisplay".equals(method)) {
            return changeDisplay(request, messages);
        } else if ("reset".equals(method)) {
            return reset(request, messages);
        } else if ("delete".equals(method)) {
            return delete(request, messages);
        } else if ("submit".equals(method)) {
            return submit(request, messages);
        } else if ("download".equals(method)) {
            return download(request, response, messages);
        }
        return showList(request, messages);
    }

    private String showList(HttpServletRequest request, PageMessages messages) throws Exception {
        EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance();
        this.setTypeListResult(getTypeList(request, messages, delegate));
        this.setDetail(getResourceList(request, messages, delegate));

        return SUCCESS;
    }

    public String changeDisplay(HttpServletRequest request, PageMessages messages) throws Exception {
        return reset(request, messages);
    }

    private String reset(HttpServletRequest request, PageMessages messages) throws Exception {
        ActionUtils.removeDetails(request);
        return showList(request, messages);
    }

    private Detail getResourceList(HttpServletRequest request, PageMessages messages, EDTDelegate delegate) {
        Detail result = ActionUtils.getDetails(request);
        if (result == null) {
            try {
                String resourceType = this.getResourceType();
                if (resourceType != null && resourceType.trim().isEmpty()) {
                    resourceType = null;
                }
                result = delegate.list(resourceType, this.getStatusAsResourceStatus(), this.getPageNoAsBigInt());
                ActionUtils.setDetails(request, result);
            } catch (Exception e) {
                logger.error("Unable to load resource list ", e);
                messages.addError("resourceAction.getResourceList.fault", McedtMessageCreator.exceptionToString(e));
            }
        }
        return result;
    }

    private TypeListResult getTypeList(HttpServletRequest request, PageMessages messages, EDTDelegate delegate) {
        TypeListResult result = ActionUtils.getTypeList(request);
        if (result == null) {
            try {
                result = delegate.getTypeList();
                ActionUtils.setTypeList(request, result);
            } catch (Exception e) {
                logger.error("Unable to load type list", e);
                messages.addError("resourceAction.getTypeList.fault", McedtMessageCreator.exceptionToString(e));
            }
        }
        return result;
    }

    public String delete(HttpServletRequest request, PageMessages messages) throws Exception {
        List<BigInteger> ids = getResourceIds(request);

        ResourceResult result = null;
        try {
            EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance();
            result = delegate.delete(ids);
        } catch (Exception e) {
            logger.error("Unable to delete", e);
            messages.addError("resourceAction.delete.fault", McedtMessageCreator.exceptionToString(e));

        }
        reset(request, messages);

        if (result != null) {
            for (ResponseResult r : result.getResponse()) {
                messages.addNote("resourceAction.delete.success", McedtMessageCreator.responseResultToString(r));
            }
        }
        return SUCCESS;
    }

    public String submit(HttpServletRequest request, PageMessages messages) {
        List<BigInteger> ids = getResourceIds(request);

        try {
            EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance();
            ResourceResult result = delegate.submit(ids);

            reset(request, messages);
            messages.addNote("resourceAction.submit.success", McedtMessageCreator.resourceResultToString(result));
        } catch (Exception e) {
            logger.error("Unable to submit", e);
            messages.addError("resourceAction.submit.failure", McedtMessageCreator.exceptionToString(e));
        }

        return SUCCESS;
    }

    public String download(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws Exception {
        List<BigInteger> ids = getResourceIds(request);
        DownloadResult downloadResult = null;
        try {
            EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance();
            downloadResult = delegate.download(ids);
        } catch (Exception e) {
            messages.addError("resourceAction.download.fault", McedtMessageCreator.exceptionToString(e));
            return SUCCESS;
        }

        response.setContentType("application/zip");
        response.setHeader("Content-Transfer-Encoding", "binary");
        response.setHeader("Content-Disposition", "attachment; filename=\"mcedt_download_" + System.currentTimeMillis() + ".zip\"");

        ZipOutputStream zos = new ZipOutputStream(response.getOutputStream());
        for (DownloadData d : downloadResult.getData()) {
            byte[] inputBytes = d.getContent();

            String name = d.getResourceID().toString();
            ZipEntry ze = new ZipEntry(name);
            ze.setComment(d.getDescription());
            ze.setSize(inputBytes.length);

            zos.putNextEntry(ze); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/zip binary stream, ZipEntry header only
            zos.write(inputBytes); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/zip binary stream
            zos.closeEntry();
            zos.flush();
        }
        zos.close();

        // This branch streams a ZIP directly; returning NONE prevents Struts result dispatch
        // from appending page content after the archive bytes.
        return NONE;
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

    @PageAttribute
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

    @PageAttribute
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
