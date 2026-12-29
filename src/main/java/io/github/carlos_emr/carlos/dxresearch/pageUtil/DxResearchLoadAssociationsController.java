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

import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.commn.model.DxAssociation;
import io.github.carlos_emr.carlos.dxresearch.service.DxAssociationRebuildService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class DxResearchLoadAssociationsController extends PageSupport implements UploadReceiver {
    private final DxDao dxDao;
    private final SecurityInfoManager securityInfoManager;

    private static final String PRIVILEGE_READ = "r";
    private static final String PRIVILEGE_UPDATE = "u";
    private static final String PRIVILEGE_WRITE = "w";
    private final DxAssociationRebuildService dxAssociationRebuildService;

    public DxResearchLoadAssociationsController(@Qualifier("dxDaoImpl") DxDao dxDao,
            SecurityInfoManager securityInfoManager, DxAssociationRebuildService dxAssociationRebuildService) {
        this.dxDao = dxDao;
        this.securityInfoManager = securityInfoManager;
        this.dxAssociationRebuildService = dxAssociationRebuildService;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/oscarResearch/oscarDxResearch/dxResearchLoadAssociations",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearchSelectAssociations.jsp")
    @Outcome(name = "error",
            view = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearchSelectAssociations.jsp", onFailure = true)
    @Outcome(name = "input", view = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearchSelectAssociations.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String method = request.getParameter("method");

        if (method == null || method.isBlank()) {
            checkPrivilege(request, PRIVILEGE_READ);
            return SUCCESS;
        }

        // Mutation methods require POST: any path that writes to
        // dx_associations (clear, add, uploadFile, autoPopulate) must not
        // be triggerable by a GET request.
        if ("clearAssociations".equals(method)
                || "addAssociation".equals(method)
                || "uploadFile".equals(method)
                || "autoPopulateAssociations".equals(method)) {
            if (!"POST".equalsIgnoreCase(request.getMethod())) {
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }
        }

        // JSON/CSV handlers own the response and must not dispatch a JSP afterwards.
        return switch (method) {
            case "getAllAssociations" -> getAllAssociations(request, response);
            case "clearAssociations" -> clearAssociations(request, response);
            case "addAssociation" -> addAssociation(request, response);
            case "export" -> export(request, response);
            case "uploadFile" -> uploadFile(request);
            case "autoPopulateAssociations" -> autoPopulateAssociations(request, response);
            default -> {
                checkPrivilege(request, PRIVILEGE_READ);
                yield SUCCESS;
            }
        };
     }

    public String getAllAssociations(HttpServletRequest request, HttpServletResponse response) throws IOException {
        checkPrivilege(request, PRIVILEGE_READ);

        //load associations
        List<DxAssociation> associations = dxDao.findAllAssociations();

        for (DxAssociation assoc : associations) {
            assoc.setDxDescription(getDescription(assoc.getDxCodeType(), assoc.getDxCode()));
            assoc.setDescription(getDescription(assoc.getCodeType(), assoc.getCode()));
        }

        JsonResponseWriter.write(response, associations);
        return NONE;
    }

    private String getDescription(String dxCodeType, String dxCode) {
        for (Object[] o : dxDao.findCodingSystemDescription(dxCodeType, dxCode)) {
            return String.valueOf(o[1]);
        }
        return null;
    }

    public String clearAssociations(HttpServletRequest request, HttpServletResponse response) throws IOException {
        checkPrivilege(request, PRIVILEGE_UPDATE);

        int recordsUpdated = dxDao.removeAssociations();

        Map<String, Integer> map = new HashMap<String, Integer>();
        map.put("recordsUpdated", recordsUpdated);
        JsonResponseWriter.write(response, map);
        return NONE;
    }

    public String addAssociation(HttpServletRequest request, HttpServletResponse response) throws IOException {
        checkPrivilege(request, PRIVILEGE_WRITE);

        DxAssociation dxa = new DxAssociation();
        dxa.setCodeType(request.getParameter("codeType"));
        dxa.setCode(request.getParameter("code"));
        dxa.setDxCodeType(request.getParameter("dxCodeType"));
        dxa.setDxCode(request.getParameter("dxCode"));

        dxDao.persist(dxa);

        Map<String, String> map = new HashMap<String, String>();
        map.put("result", "success");
        JsonResponseWriter.write(response, map);
        return NONE;
    }

    public String export(HttpServletRequest request, HttpServletResponse response) throws IOException {
        checkPrivilege(request, PRIVILEGE_READ);

        List<DxAssociation> associations = dxDao.findAllAssociations();

        response.setContentType("application/octet-stream");
        response.setHeader("Content-Disposition", "attachment; filename=\"dx_associations.csv\"");

        CSVPrinter printer = new CSVPrinter(response.getWriter(), CSVFormat.EXCEL);

        printer.printRecord("Issue List Code Type", "Issue List Code", "Disease Registry Code Type", "Disease Registry Code");
        for (DxAssociation dxa : associations) {
            printer.printRecord(dxa.getCodeType(), dxa.getCode(), dxa.getDxCodeType(), dxa.getDxCode());
        }

        printer.flush();
        printer.close();

        return NONE;
    }

    public String uploadFile(HttpServletRequest request) throws IOException {
        checkPrivilege(request, PRIVILEGE_WRITE);

        if (file == null) {
            addActionError("File not uploaded.");
            return ERROR;
        }

        // Validate that the file is a valid uploaded file and prevent path traversal
        if (!isValidUploadedFile(file)) {
            MiscUtils.getLogger().error("SECURITY WARNING: Invalid file path detected for file upload");
            addActionError("Invalid file upload.");
            return ERROR;
        }

        // Re-validate at point of use for static analysis visibility
        File validatedFile = PathValidationUtils.validateUpload(file);
        // Parse CSV using Apache Commons CSV with proper resource management
        String[][] data;
        try (FileReader reader = new FileReader(validatedFile);
             CSVParser parser = new CSVParser(reader, CSVFormat.EXCEL)) {
            List<CSVRecord> records = parser.getRecords();
            data = new String[records.size()][];
            for (int i = 0; i < records.size(); i++) {
                CSVRecord record = records.get(i);
                data[i] = new String[record.size()];
                for (int j = 0; j < record.size(); j++) {
                    data[i][j] = record.get(j);
                }
            }
        }

        if (this.isReplace()) {
            dxDao.removeAssociations();
        }

        for (int x = 1; x < data.length; x++) {
            if (data[x].length != 4) {
                continue;
            }
            DxAssociation assoc = new DxAssociation();
            assoc.setCodeType(data[x][0]);
            assoc.setCode(data[x][1]);
            assoc.setDxCodeType(data[x][2]);
            assoc.setDxCode(data[x][3]);

            dxDao.persist(assoc);
        }

        // The multipart form is a normal page submission, not an AJAX request.
        // Render the refreshed list without prefixing its HTML with JSON.
        return SUCCESS;
    }

    public String autoPopulateAssociations(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        checkPrivilege(request, PRIVILEGE_WRITE);

        // Delete and rebuild in one transaction: a failure part way leaves the earlier entries in place.
        int recordsAdded = dxAssociationRebuildService
                .rebuildAssociatedDiagnoses(LoggedInInfo.getLoggedInInfoFromSession(request));

        Map<String, Integer> map = new HashMap<String, Integer>();
        map.put("recordsAdded", recordsAdded);
        JsonResponseWriter.write(response, map);

        return NONE;
    }


    private void checkPrivilege(HttpServletRequest request, String privilege) {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_dxresearch", privilege, null)) {
            throw new SecurityException("missing required sec object (_dxresearch " + privilege + ")");
        }
    }

    /**
     * Validates that the uploaded file is within the expected temporary directory
     * and prevents path traversal attacks.
     *
     * @param uploadedFile the file to validate
     * @return true if the file is valid, false otherwise
     */
    private boolean isValidUploadedFile(File uploadedFile) {
        if (uploadedFile == null) {
            return false;
        }

        // Use PathValidationUtils for temp directory validation
        // This checks system temp dir and Tomcat work directories
        if (!PathValidationUtils.isInAllowedTempDirectory(uploadedFile)) {
            return false;
        }

        // Additionally verify the file exists and is a regular file
        return uploadedFile.exists() && uploadedFile.isFile();
    }

    private File file; // Uploaded file
    @FormField
    private boolean replace = true; // Flag for replacement

    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        file = null;
        if (uploadedFiles != null && uploadedFiles.size() == 1) {
            UploadedFile uploaded = uploadedFiles.get(0);
            if (uploaded != null && "file".equals(uploaded.getInputName())) {
                file = PathValidationUtils.validateUploadContent(uploaded.getContent());
            }
        }
    }

    public boolean isReplace() {
        return replace;
    }

    public void setReplace(boolean replace) {
        this.replace = replace;
    }
}
