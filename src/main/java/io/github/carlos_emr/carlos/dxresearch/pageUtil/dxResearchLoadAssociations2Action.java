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

import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.commn.model.DxAssociation;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.dxresearch.service.DxAssociationRebuildService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.action.UploadedFilesAware;
import org.apache.struts2.dispatcher.multipart.UploadedFile;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class dxResearchLoadAssociations2Action extends ActionSupport implements UploadedFilesAware {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private DxDao dxDao = (DxDao) SpringUtils.getBean(DxDao.class);
    private final SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    private static final String PRIVILEGE_READ = "r";
    private static final String PRIVILEGE_UPDATE = "u";
    private static final String PRIVILEGE_WRITE = "w";

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws Exception {
        String method = request.getParameter("method");

        if (method == null || method.isBlank()) {
            checkPrivilege(PRIVILEGE_READ);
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
            case "getAllAssociations" -> getAllAssociations();
            case "clearAssociations" -> clearAssociations();
            case "addAssociation" -> addAssociation();
            case "export" -> export();
            case "uploadFile" -> uploadFile();
            case "autoPopulateAssociations" -> autoPopulateAssociations();
            default -> {
                checkPrivilege(PRIVILEGE_READ);
                yield SUCCESS;
            }
        };
     }

    public String getAllAssociations() throws IOException {
        checkPrivilege(PRIVILEGE_READ);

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

    public String clearAssociations() throws IOException {
        LoggedInInfo actor = checkPrivilege(PRIVILEGE_UPDATE);
        requireAdminWrite(actor);
        Integer recordsUpdated = transaction().execute(status -> {
            int removed = dxDao.removeAssociations();
            LogAction.addLogStrict(actor, LogConst.DELETE, "DxAssociation", null, null, "clear removed=" + removed);
            return removed;
        });

        Map<String, Integer> map = new HashMap<String, Integer>();
        map.put("recordsUpdated", recordsUpdated);
        JsonResponseWriter.write(response, map);
        return NONE;
    }

    public String addAssociation() throws IOException {
        checkPrivilege(PRIVILEGE_WRITE);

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

    public String export() throws IOException {
        checkPrivilege(PRIVILEGE_READ);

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

    public String uploadFile() throws IOException {
        LoggedInInfo actor = checkPrivilege(PRIVILEGE_WRITE);

        if (file == null) {
            addActionError("File not uploaded.");
            return ERROR;
        }

        // Replacement (also the default when the mode is omitted) clears every mapping.
        boolean replacing = isReplace();
        if (replacing) {
            requireAdminWrite(actor);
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

        if (replacing) {
            transaction().executeWithoutResult(status -> {
                int removed = dxDao.removeAssociations();
                int imported = importAssociations(data);
                LogAction.addLogStrict(actor, LogConst.UPDATE, "DxAssociation", null, null,
                        "replace removed=" + removed + " imported=" + imported);
            });
        } else {
            importAssociations(data);
        }

        // The multipart form is a normal page submission, not an AJAX request.
        return SUCCESS;
    }

    private int importAssociations(String[][] data) {
        int imported = 0;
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
            imported++;
        }
        return imported;
    }

    public String autoPopulateAssociations() throws IOException {
        LoggedInInfo actor = checkPrivilege(PRIVILEGE_WRITE);
        requireAdminWrite(actor);
        // Delete and rebuild in one transaction: a failure part way leaves the earlier entries in place.
        int recordsAdded = SpringUtils.getBean(DxAssociationRebuildService.class)
                .rebuildAssociatedDiagnoses(actor);

        Map<String, Integer> map = new HashMap<String, Integer>();
        map.put("recordsAdded", recordsAdded);
        JsonResponseWriter.write(response, map);

        return NONE;
    }

    private TransactionTemplate transaction() {
        return new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
    }

    private void requireAdminWrite(LoggedInInfo actor) {
        if (!hasAdminWrite(actor)) {
            throw new SecurityException("missing required sec object (_admin w)");
        }
    }

    private boolean hasAdminWrite(LoggedInInfo actor) {
        return securityInfoManager.hasPrivilege(actor, "_admin", PRIVILEGE_WRITE, null);
    }

    public boolean isClearAllowed() {
        return canAdminister(PRIVILEGE_UPDATE);
    }

    public boolean isBulkWriteAllowed() {
        return canAdminister(PRIVILEGE_WRITE);
    }

    private boolean canAdminister(String privilege) {
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        return hasAdminWrite(actor) && securityInfoManager.hasPrivilege(actor, "_dxresearch", privilege, null);
    }

    private LoggedInInfo checkPrivilege(String privilege) {
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(actor, "_dxresearch", privilege, null)) {
            throw new SecurityException("missing required sec object (_dxresearch " + privilege + ")");
        }
        return actor;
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

    @StrutsParameter
    public void setReplace(boolean replace) {
        this.replace = replace;
    }
}
