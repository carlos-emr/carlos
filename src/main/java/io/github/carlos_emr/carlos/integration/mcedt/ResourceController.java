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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DownloadData;
import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.Faultexception;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.ResponseResult;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.getDetails;
import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.getResourceIds;
import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.getTypeList;
import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.removeDetails;
import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.setDetails;
import static io.github.carlos_emr.carlos.integration.mcedt.McedtConstants.SESSION_KEY_TYPE_LIST;

/** The older MCEDT interface: the list of the files that the Ministry has, and what can be done with the ticked ones. */
@Controller
@RequiresPrivilege("_admin.billing")
public class ResourceController {

    private final DelegateFactory delegateFactory;

    /**
     * Creates the controller with the MCEDT delegate factory.
     *
     * @param delegateFactory DelegateFactory factory supplying EDT delegates
     */
    public ResourceController(DelegateFactory delegateFactory) {
        this.delegateFactory = delegateFactory;
    }

    /** Shows the list of this session. The Ministry is asked only if there is none. */
    @GetOrPostMapping(value = "/mcedt/mcedt", params = "!method")
    public String show(HttpServletRequest request, @ModelAttribute ResourceFilterForm filter, Model model,
            PageMessages messages) {
        ResourcePage list = getDetails(request);
        TypeListResult types = (TypeListResult) request.getSession().getAttribute(SESSION_KEY_TYPE_LIST);
        try {
            EDTDelegate service = delegateFactory.getEDTDelegateInstance();
            types = getTypeList(request, service, messages);
            if (list == null) {
                Detail answer = service.list(filter.resourceType(), filter.status(), BigInteger.valueOf(filter.pageNo()));
                list = answer == null ? null : ResourcePage.of(answer);
                setDetails(request, list);
            }
        } catch (Exception e) {
            McedtMessageCreator.addFailure(messages, "resourceAction.getResourceList.fault", e);
        }
        model.addAttribute("page", McedtIndexViewModel.of(list, types, ResourceStatus.values(), filter));
        return "mcedt/index";
    }

    @PostMapping("/mcedt/mcedtChangeDisplay")
    public String reload(HttpServletRequest request, @ModelAttribute ResourceFilterForm filter, Model model,
            PageMessages messages) {
        removeDetails(request);
        return show(request, filter, model, messages);
    }

    @PostMapping("/mcedt/mcedtDelete")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String delete(HttpServletRequest request, @ModelAttribute ResourceFilterForm filter, Model model,
            PageMessages messages) {
        List<BigInteger> ids = getResourceIds(request);
        try {
            for (ResponseResult answer : delegateFactory.getEDTDelegateInstance().delete(ids).getResponse()) {
                messages.addNote("resourceAction.delete.success", McedtMessageCreator.responseResultToString(answer));
            }
        } catch (Exception e) {
            McedtMessageCreator.addFailure(messages, "resourceAction.delete.fault", e);
        }
        return reload(request, filter, model, messages);
    }

    @PostMapping("/mcedt/mcedtSubmit")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String submit(HttpServletRequest request, @ModelAttribute ResourceFilterForm filter, Model model,
            PageMessages messages) {
        List<BigInteger> ids = getResourceIds(request);
        try {
            ResourceResult result = delegateFactory.getEDTDelegateInstance().submit(ids);
            messages.addNote("resourceAction.submit.success", McedtMessageCreator.resourceResultToString(result));
        } catch (Exception e) {
            McedtMessageCreator.addFailure(messages, "resourceAction.submit.failure", e);
        }
        return reload(request, filter, model, messages);
    }

    /** Sends the ticked files as one archive, or shows the list with the reason when the Ministry does not give one of them. */
    @PostMapping("/mcedt/mcedtDownload")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String download(HttpServletRequest request, HttpServletResponse response,
            @ModelAttribute ResourceFilterForm filter, Model model, PageMessages messages) throws IOException {
        List<BigInteger> ids = getResourceIds(request);
        byte[] archive;
        try {
            archive = archive(delegateFactory.getEDTDelegateInstance().download(ids));
        } catch (Exception e) {
            McedtMessageCreator.addFailure(messages, "resourceAction.download.fault", e);
            return show(request, filter, model, messages);
        }
        response.setContentType("application/zip");
        response.setHeader("Content-Transfer-Encoding", "binary");
        response.setHeader("Content-Disposition",
                "attachment; filename=\"mcedt_download_" + System.currentTimeMillis() + ".zip\"");
        response.getOutputStream().write(archive); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/zip binary stream
        return null;
    }

    private static byte[] archive(DownloadResult result) throws IOException {
        if (result.getData().stream().anyMatch(file -> file.getContent() == null)) {
            throw new McedtNoticeException(McedtMessageCreator.downloadResultToString(result));
        }
        var archive = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(archive)) {
            for (DownloadData file : result.getData()) {
                var entry = new ZipEntry(file.getResourceID().toString());
                entry.setComment(file.getDescription());
                zip.putNextEntry(entry);
                zip.write(file.getContent());
            }
        }
        return archive.toByteArray();
    }

    @GetMapping("/mcedt/info")
    public String showDetails(HttpServletRequest request, Model model) throws Faultexception {
        List<BigInteger> ids = getResourceIds(request);
        if (ids.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        model.addAttribute("page", McedtInfoViewModel.of(delegateFactory.getEDTDelegateInstance().info(ids)));
        return "mcedt/info";
    }
}
