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
import java.io.UncheckedIOException;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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

    public String execute() {

        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(actor, "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        String[] files = request.getParameterValues("docNo");
        String ContentDisposition = request.getParameter("ContentDisposition");
        if (files == null || files.length == 0) return SUCCESS;
        for (String id : files) {
            if (!IncomingDocumentCapacityResponse.positiveId(id)) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        }
        File tempPdf = null;
        try {
            tempPdf = PathValidationUtils.createSecureTempFile("combinedPDF" + System.currentTimeMillis(), ".pdf");
            File output = tempPdf;
            var transaction = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
            transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
            // Hold the same document locks as refile until all bytes are in the private snapshot.
            // Release them before a potentially slow response to the browser.
            int skipped = transaction.execute(tx -> mergeLocked(actor, files, output));
            if (skipped < 0) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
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
            if (skipped > 0) {
                // Some documents could not be included: refuse to serve a truncated PDF.
                MiscUtils.getLogger().error("Combine PDF: {} of {} document(s) could not be included",
                        skipped, files.length);
                if (!response.isCommitted()) {
                    response.reset();
                    response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                            skipped + " of " + files.length + " document(s) could not be included; combined PDF not produced");
                }
            } else {
                response.setContentLengthLong(Files.size(tempPdf.toPath()));
                Files.copy(tempPdf.toPath(), response.getOutputStream());
            }
        } catch (SecurityException denied) {
            throw denied;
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

    private int mergeLocked(LoggedInInfo actor, String[] files, File output) {
        DocumentDao documents = SpringUtils.getBean(DocumentDao.class);
        for (int id : java.util.Arrays.stream(files).mapToInt(Integer::parseInt).distinct().sorted().toArray()) {
            if (documents.findForPageMutation(id) == null) return -1;
            IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(securityInfoManager, actor, id);
        }
        EDocUtil docData = new EDocUtil();
        File directory = PathValidationUtils.resolveConfiguredDirectory(
                CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
        ArrayList<Object> paths = new ArrayList<>();
        for (String id : files) {
            String filename = docData.getDocumentName(id);
            if (filename == null || filename.isBlank()) return -1;
            File file = PathValidationUtils.validateExistingPath(new File(directory, filename), directory);
            if (!file.isFile()) return -1;
            paths.add(file.getAbsolutePath());
        }
        try (FileOutputStream stream = new FileOutputStream(output)) {
            return ConcatPDF.concat(paths, stream);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
