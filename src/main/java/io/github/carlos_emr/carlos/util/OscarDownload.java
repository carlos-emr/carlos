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
package io.github.carlos_emr.carlos.util;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import io.github.carlos_emr.CarlosProperties;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.logging.log4j.Logger;
import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnFileAccessService;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ObecData;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.BoundedSessionAttributes;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class OscarDownload extends GenericDownload {

    private static final String FILE_NOT_FOUND = "Download file not found.";
    private static final long serialVersionUID = 1L;
    private static final Logger log = MiscUtils.getLogger();
    private static final String DOWNLOAD_DENIED = "You have no right to download the file(s).";

    private static final Set<String> BC_BILLING_REGIONS = Set.of("BC", "Bc", "bC", "bc");

    private static final Set<String> ALLOWED_HOMEPATH_KEYS = Set.of(
            "homepath", "obecdownload"
    );

    private static final Pattern OBEC_FILENAME_PATTERN = Pattern.compile("^OBECE\\d+\\.TXT$");

    /**
     * Serves a validated basename from an authenticated user's authorized storage root.
     * OBEC downloads require {@code _report r}, a matching session-generated OBEC token, and
     * containment in the dedicated {@code DOCUMENT_DIR/obec} subdirectory regardless of province.
     * Teleplan downloads require containment in {@code HOME_DIR} and the BC billing authorization
     * ({@code BillActivity} and provider/site scoping). Every authorized download emits a {@link LogAction} audit record.
     *
     * @throws IOException if response or file IO fails
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public void doGet(HttpServletRequest req, HttpServletResponse res) throws IOException {
        try {
            String rawFilename = req.getParameter("filename");
            String filename = rawFilename == null ? null : PathValidationUtils.validateStrictFileName(rawFilename);
            String homepath = req.getParameter("homepath");

            if (filename == null || filename.isBlank()) {
                res.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing required filename parameter.");
                return;
            }
            if (homepath == null || !ALLOWED_HOMEPATH_KEYS.contains(homepath)) {
                log.warn("OscarDownload rejected invalid homepath key from {}", LogSafe.sanitize(req.getRemoteAddr()));
                res.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid download path key.");
                return;
            }
            HttpSession session = req.getSession(false);
            if (session == null) {
                res.sendError(HttpServletResponse.SC_FORBIDDEN,
                        DOWNLOAD_DENIED);
                return;
            }

            String backupfilepath = (String) session.getAttribute(homepath); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): homepath is user-supplied but allowlist-validated against ALLOWED_HOMEPATH_KEYS before use as session lookup key; session value is server-side data
            if (backupfilepath != null
                    && !backupfilepath.isEmpty()
                    && ((String) session.getAttribute("user")) != null) {

                File downloadDir;
                try {
                    downloadDir = new File(backupfilepath).getCanonicalFile(); // nosemgrep: semgrep.carlos.httpservlet-path-traversal -- Directory comes from an authenticated server-side session under one of three allowlisted keys; constrained to expected storage roots below and client filenames are strictly validated.
                } catch (IOException unavailable) {
                    res.sendError(HttpServletResponse.SC_NOT_FOUND, FILE_NOT_FOUND);
                    return;
                }
                if (!downloadDir.isDirectory()) {
                    if (!downloadDir.exists()) {
                        DownloadStorageWarnings.reportIfUnavailable(downloadDir);
                        res.sendError(HttpServletResponse.SC_NOT_FOUND, FILE_NOT_FOUND);
                        return;
                    }
                    log.warn("OscarDownload rejected non-directory path from {}", LogSafe.sanitize(req.getRemoteAddr()));
                    res.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid download directory.");
                    return;
                }
                CarlosProperties properties = CarlosProperties.getInstance();
                String billingHome = properties.getProperty("HOME_DIR");
                boolean billingDirectory;
                try {
                    billingDirectory = billingHome != null && !billingHome.isBlank()
                            && downloadDir.equals(new File(billingHome).getCanonicalFile());
                } catch (IOException unavailable) {
                    res.sendError(HttpServletResponse.SC_NOT_FOUND, FILE_NOT_FOUND);
                    return;
                }
                LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(session);

                // Unconditional OBEC authorization: always runs outside billingDirectory and BC checks
                // so a _report r user can never exfiltrate arbitrary files from DOCUMENT_DIR in ON or BC.
                if ("obecdownload".equals(homepath)) {
                    serveObecDownload(req, res, session, properties, login, downloadDir, billingDirectory, filename, rawFilename);
                    return;
                }

                // Only Teleplan files are sent from here; the claim files for OHIP have an address of their own.
                String region = StringUtils.trimToEmpty(properties.getProperty("billregion", ""));
                if (billingDirectory && BC_BILLING_REGIONS.contains(region)) {
                    serveBcTeleplanDownload(req, res, login, downloadDir, filename, rawFilename);
                    return;
                }
            }
            // All authorized paths serve the file and return above.
            res.sendError(HttpServletResponse.SC_FORBIDDEN, DOWNLOAD_DENIED);
        } catch (FileValidationException e) {
            log.warn("OscarDownload rejected invalid filename from {}", LogSafe.sanitize(req.getRemoteAddr()));
            sendErrorForCaughtException(res, HttpServletResponse.SC_BAD_REQUEST, "Invalid filename parameter.");
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            log.error("Unexpected error in OscarDownload", e);
            if (!res.isCommitted()) {
                res.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "An internal error occurred. Please try again or contact your system administrator.");
            }
        }
    }

    private void serveObecDownload(HttpServletRequest req, HttpServletResponse res, HttpSession session,
                                   CarlosProperties properties, LoggedInInfo login, File downloadDir,
                                   boolean billingDirectory, String filename, String rawFilename) throws IOException {
        File expectedObecDir;
        try {
            expectedObecDir = ObecData.resolveObecDirectory(properties).getCanonicalFile();
        } catch (IOException | IllegalArgumentException | SecurityException unavailable) {
            res.sendError(HttpServletResponse.SC_FORBIDDEN, DOWNLOAD_DENIED);
            return;
        }
        if (!downloadDir.equals(expectedObecDir)) {
            res.sendError(HttpServletResponse.SC_FORBIDDEN, DOWNLOAD_DENIED);
            return;
        }
        boolean generatedObec = filename.equals(rawFilename)
                && OBEC_FILENAME_PATTERN.matcher(filename).matches()
                && BoundedSessionAttributes.containsKey(session, ObecData.DOWNLOAD_CATEGORY,
                        ObecData.DOWNLOAD_PREFIX + filename);
        SecurityInfoManager security = SpringUtils.getBean(SecurityInfoManager.class);
        if (!generatedObec || login == null || security == null
                || !security.hasPrivilege(login, "_report", SecurityInfoManager.READ, null)) {
            res.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        if (billingDirectory) {
            BillingOnFileAccessService access = SpringUtils.getBean(BillingOnFileAccessService.class);
            if (access != null && access.filePermissions(List.of(filename), Set.of()).containsKey(filename)) {
                res.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
        }
        serveRegularFile(req, res, login, LogConst.CON_DOCUMENT, downloadDir, filename);
    }

    private void serveBcTeleplanDownload(HttpServletRequest req, HttpServletResponse res, LoggedInInfo login,
                                         File downloadDir, String filename, String rawFilename) throws IOException {
        SecurityInfoManager security = SpringUtils.getBean(SecurityInfoManager.class);
        if (login == null || !filename.equals(rawFilename)
                || !BcTeleplanAccessValidator.hasBillingReadPrivilege(security, login)) {
            res.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        Optional<BcTeleplanAccessValidator.ReportType> reportType = BcTeleplanAccessValidator
                .parseReportType(req.getParameter("type"));
        if (reportType.isEmpty()) {
            res.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        BillActivityDao billActivityDao = SpringUtils.getBean(BillActivityDao.class);
        ProviderDataDao providerDataDao = SpringUtils.getBean(ProviderDataDao.class);
        if (billActivityDao == null) {
            res.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        List<BillActivity> batches = billActivityDao.findCurrentByFilename(filename);
        BcTeleplanAccessValidator.Scope scope = BcTeleplanAccessValidator.resolveReadScope(security, login, providerDataDao);
        if (!BcTeleplanAccessValidator.permitsDownload(filename, batches, reportType.get(), scope)) {
            res.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        serveRegularFile(req, res, login, LogConst.CON_BILLING, downloadDir, filename);
    }

    private void serveRegularFile(HttpServletRequest req, HttpServletResponse res, LoggedInInfo login,
                                  String auditContent, File directory, String filename) throws IOException {
        Path path;
        try {
            path = PathValidationUtils.validatePath(filename, directory).toPath();
        } catch (SecurityException rejected) {
            res.sendError(HttpServletResponse.SC_NOT_FOUND, FILE_NOT_FOUND);
            return;
        }
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            DownloadStorageWarnings.reportIfUnavailable(directory);
            res.sendError(HttpServletResponse.SC_NOT_FOUND, FILE_NOT_FOUND);
            return;
        }
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
             InputStream input = Channels.newInputStream(channel)) {
            auditDownload(req, login, auditContent, filename);
            sendOpenedFile(res, filename, input, channel.size());
        } catch (FileNotFoundException | java.nio.file.NoSuchFileException unavailable) {
            DownloadStorageWarnings.reportIfUnavailable(directory);
            res.sendError(HttpServletResponse.SC_NOT_FOUND, FILE_NOT_FOUND);
        }
    }

    private void auditDownload(HttpServletRequest req, LoggedInInfo login, String content, String filename) {
        String providerNo = login != null ? login.getLoggedInProviderNo() : null;
        if (providerNo == null || providerNo.isBlank()) {
            HttpSession session = req.getSession(false);
            if (session != null && session.getAttribute("user") instanceof String user) {
                providerNo = user;
            }
        }
        LogAction.addLog(providerNo, LogConst.READ, content, filename, req.getRemoteAddr());
    }

    private static void sendOpenedFile(HttpServletResponse res, String filename, InputStream input, long size) throws IOException {
        res.setContentType("application/octet-stream");
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("Content-Disposition", ContentDispositionHeader.attachment(filename, "download"));
        res.setContentLengthLong(size);
        input.transferTo(res.getOutputStream()); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- validated binary response
    }

    private void sendErrorForCaughtException(HttpServletResponse res, int statusCode, String message) {
        if (res.isCommitted()) {
            return;
        }
        try {
            res.sendError(statusCode, message);
        } catch (IOException e) {
            log.warn("Unable to send OscarDownload error response (status: {}, message: {})", statusCode, message, e);
        }
    }
}
