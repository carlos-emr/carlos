/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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


package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * @author jay
 */
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class CombinePDF2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public CombinePDF2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public CombinePDF2Action(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public String execute() {

        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(actor, "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        String[] files = request.getParameterValues("docNo");
        String ContentDisposition = request.getParameter("ContentDisposition");
        ArrayList<Object> alist = new ArrayList<Object>();
        if (files != null) {
            for (String id : files) {
                if (!IncomingDocumentCapacityResponse.positiveId(id)) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
                IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(securityInfoManager, actor, Integer.parseInt(id));
            }
            EDocUtil docData = new EDocUtil();
            File documentDir = PathValidationUtils.resolveConfiguredDirectory(CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
            Path filePath;
            for (int i = 0; i < files.length; i++) {
                String filename = docData.getDocumentName(files[i]);
                if (filename == null || filename.isBlank() || !new File(documentDir, filename).isFile()) {
                    response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                    return NONE;
                }
                filePath = PathValidationUtils.validateExistingPath(new File(documentDir, filename), documentDir).toPath();
                alist.add(filePath.toAbsolutePath().toString());
            }
            if (alist.size() > 0) {
                response.setHeader("Cache-Control", "private, no-store");
                response.setContentType("application/pdf");
                if (ContentDisposition != null && ContentDisposition.equals("inline")) {
                    // No manual Transfer-Encoding: Tomcat frames the body itself, and a second
                    // "Transfer-Encoding: chunked" header made nginx reject the inline preview
                    // (502, "duplicate header line"). The length is set below from the merged file.
                    response.setHeader("Content-Disposition", "inline; filename=\"combinedPDF-" + UtilDateUtilities.getToday("yyyy-MM-dd.hh.mm.ss") + ".pdf\"");
                } else {

                    response.setHeader("Content-Disposition", "attachment; filename=\"combinedPDF-" + UtilDateUtilities.getToday("yyyy-MM-dd.hh.mm.ss") + ".pdf\"");
                }
                File tempPdf = null;
                try {
                    // Merge to a secure temp file (not an in-memory buffer): the skipped count is known
                    // before streaming, so we can refuse to serve a silently-truncated PDF, without
                    // risking high memory / OOM on large or large-count combined documents.
                    tempPdf = PathValidationUtils.createSecureTempFile("combinedPDF" + System.currentTimeMillis(), ".pdf");
                    int skipped;
                    try (FileOutputStream tmpOut = new FileOutputStream(tempPdf)) {
                        skipped = ConcatPDF.concat(alist, tmpOut);
                    }
                    if (skipped > 0) {
                        // Some documents could not be included: refuse to serve a truncated PDF.
                        MiscUtils.getLogger().error("Combine PDF: {} of {} document(s) could not be included",
                                skipped, alist.size());
                        if (!response.isCommitted()) {
                            response.reset();
                            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                                    skipped + " of " + alist.size() + " document(s) could not be included; combined PDF not produced");
                        }
                    } else {
                        response.setContentLengthLong(Files.size(tempPdf.toPath()));
                        Files.copy(tempPdf.toPath(), response.getOutputStream());
                    }
                } catch (IOException | RuntimeException ex) {
                    // RuntimeException covers ConcatPDF's merge failure; own the error rather than letting
                    // Struts write an HTML error page into the application/pdf download.
                    MiscUtils.getLogger().error("Combine PDF failed", ex);
                    if (!response.isCommitted()) {
                        try {
                            response.reset();
                            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to generate the combined PDF");
                        } catch (IOException sendErr) {
                            MiscUtils.getLogger().error("Failed to send combine-PDF error response", sendErr);
                        }
                    }
                } finally {
                    if (tempPdf != null && !tempPdf.delete()) {
                        MiscUtils.getLogger().warn("Failed to delete temporary combined-PDF file; leaving for OS temp sweep");
                    }
                }
                // This branch streams the PDF directly; returning NONE prevents Struts from
                // resolving the success result and appending a JSP/error page to the PDF.
                return NONE;
            }
        }
        return SUCCESS;
    }

}
