/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.commn.model.DxAssociation;
import io.github.carlos_emr.carlos.dxresearch.service.DxAssociationRebuildService;
import io.github.carlos_emr.carlos.dxresearch.service.DxAssociationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

/**
 * The list that says which chart issue stands for which diagnosis of the disease registry. The whole clinic shares it:
 * taking it away and rebuilding the registry from it need the right to write {@code _admin} as well.
 */
@Controller
public class DxAssociationsController {

    private static final String PAGE = "oscarResearch/oscarDxResearch/dxResearchSelectAssociations";

    private final DxDao dxDao;
    private final DxAssociationService associationService;
    private final DxAssociationRebuildService rebuildService;
    private final SecurityInfoManager securityInfoManager;

    public DxAssociationsController(@Qualifier("dxDaoImpl") DxDao dxDao, DxAssociationService associationService,
            DxAssociationRebuildService rebuildService, SecurityInfoManager securityInfoManager) {
        this.dxDao = dxDao;
        this.associationService = associationService;
        this.rebuildService = rebuildService;
        this.securityInfoManager = securityInfoManager;
    }

    @GetMapping(path = "/oscarResearch/oscarDxResearch/dxResearchLoadAssociations", params = "!method")
    @RequiresPrivilege("_dxresearch")
    public String show(LoggedInInfo user, Model model) {
        return page(user, model);
    }

    /** The associations with the descriptions of their codes, for the table of the page. */
    @GetMapping("/oscarResearch/oscarDxResearch/dxResearchListAssociations")
    @RequiresPrivilege("_dxresearch")
    public void list(HttpServletResponse response) throws IOException {
        List<DxAssociation> associations = dxDao.findAllAssociations();
        for (DxAssociation association : associations) {
            association.setDescription(description(association.getCodeType(), association.getCode()));
            association.setDxDescription(description(association.getDxCodeType(), association.getDxCode()));
        }
        JsonResponseWriter.write(response, associations);
    }

    /** The associations as a file that {@link #upload} takes back. */
    @GetMapping("/oscarResearch/oscarDxResearch/dxResearchExportAssociations")
    @RequiresPrivilege("_dxresearch")
    public void export(HttpServletResponse response) throws IOException {
        List<DxAssociation> associations = dxDao.findAllAssociations();
        response.setContentType("application/octet-stream");
        response.setHeader("Content-Disposition", "attachment; filename=\"dx_associations.csv\"");
        try (CSVPrinter csv = new CSVPrinter(response.getWriter(), CSVFormat.EXCEL)) {
            csv.printRecord("Issue List Code Type", "Issue List Code", "Disease Registry Code Type", "Disease Registry Code");
            for (DxAssociation association : associations) {
                csv.printRecord(association.getCodeType(), association.getCode(), association.getDxCodeType(),
                        association.getDxCode());
            }
        }
    }

    /** @param replace whether the file takes the place of the stored associations; otherwise it is added to them */
    @PostMapping("/oscarResearch/oscarDxResearch/dxResearchUploadAssociations")
    @RequiresPrivilege(value = "_dxresearch", level = SecurityInfoManager.WRITE)
    public String upload(@RequestParam(name = "file", required = false) MultipartFile file,
            @RequestParam(required = false) Boolean replace, LoggedInInfo user, PageMessages messages, Model model)
            throws IOException {
        // A file takes the place of the stored list only when somebody has chosen that.
        if (file == null || replace == null) {
            messages.addError("oscarResearch.oscarDxResearch.dxCustomization.msgUploadIncomplete");
            return page(user, model);
        }
        if (replace) {
            requireAdministrator(user);
        }
        try (InputStream csv = file.getInputStream()) {
            if (associationService.importFrom(user, csv, replace) == 0) {
                messages.addError("oscarResearch.oscarDxResearch.dxCustomization.msgUploadWithoutAssociations");
            }
        }
        return page(user, model);
    }

    @ExceptionHandler
    public String uploadRefused(UploadRefusedException refused, LoggedInInfo user, PageMessages messages, Model model) {
        messages.addErrors(refused);
        return page(user, model);
    }

    @PostMapping("/oscarResearch/oscarDxResearch/dxResearchClearAssociations")
    @RequiresPrivilege(value = "_dxresearch", level = SecurityInfoManager.UPDATE)
    public void clear(LoggedInInfo user, HttpServletResponse response) throws IOException {
        requireAdministrator(user);
        JsonResponseWriter.write(response, Map.of("recordsUpdated", associationService.clear(user)));
    }

    /** Writes the entries again that the associations have put into the disease registry. */
    @PostMapping("/oscarResearch/oscarDxResearch/dxResearchRebuildAssociations")
    @RequiresPrivilege(value = "_dxresearch", level = SecurityInfoManager.WRITE)
    public void rebuildRegistryEntries(LoggedInInfo user, HttpServletResponse response) throws IOException {
        requireAdministrator(user);
        JsonResponseWriter.write(response, Map.of("recordsAdded", rebuildService.rebuildAssociatedDiagnoses(user)));
    }

    private String page(LoggedInInfo user, Model model) {
        boolean administrator = mayWrite(user, "_admin");
        model.addAttribute("clearAllowed", administrator
                && securityInfoManager.hasPrivilege(user, "_dxresearch", SecurityInfoManager.UPDATE, null));
        model.addAttribute("bulkWriteAllowed", administrator && mayWrite(user, "_dxresearch"));
        return PAGE;
    }

    private void requireAdministrator(LoggedInInfo user) {
        if (!mayWrite(user, "_admin")) {
            throw new SecurityException("missing required sec object (_admin)");
        }
    }

    private boolean mayWrite(LoggedInInfo user, String object) {
        return securityInfoManager.hasPrivilege(user, object, SecurityInfoManager.WRITE, null);
    }

    /** @return {@code null} if the code system does not know the code */
    private String description(String codeSystem, String code) {
        List<Object[]> codes = dxDao.findCodingSystemDescription(codeSystem, code);
        return codes.isEmpty() ? null : String.valueOf(codes.get(0)[1]);
    }
}
