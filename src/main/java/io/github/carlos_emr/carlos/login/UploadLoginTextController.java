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


package io.github.carlos_emr.carlos.login;

import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.service.AcceptableUseAgreementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;

@PageController
public class UploadLoginTextController extends PageSupport implements UploadReceiver {

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private static Logger _logger = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;
    private final PropertyDao propertyDao;

    public UploadLoginTextController(SecurityInfoManager securityInfoManager, PropertyDao propertyDao) {
        this.securityInfoManager = securityInfoManager;
        this.propertyDao = propertyDao;
    }

    @RequestMapping(path = "/admin/uploadEntryText", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", view = "/WEB-INF/jsp/admin/uploadEntryText.jsp")
    @Outcome(view = "/WEB-INF/jsp/admin/uploadEntryText.jsp")
    public String execute() {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        String validDurationNumber = request.getParameter("validDurationNumber");
        String validDurationPeriod = request.getParameter("validDurationPeriod");
        String validForever = request.getParameter("validForever");
        String foreverFrom = request.getParameter("foreverFrom");
        boolean mutation = importFile != null || validDurationNumber != null
                || validDurationPeriod != null || validForever != null || foreverFrom != null;
        if (!"POST".equals(request.getMethod())) {
            if ("GET".equals(request.getMethod()) && !mutation) {
                return SUCCESS;
            }
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        Property prop = new Property();
        try {
            if ("forever".equals(validForever)) {
                if (foreverFrom == null) throw new IllegalArgumentException("Missing agreement date");
                LocalDateTime.parse(foreverFrom, DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
                        .withResolverStyle(ResolverStyle.STRICT));
                prop.setName("aua_valid_from");
                prop.setValue(foreverFrom);
            } else {
                int duration = Integer.parseInt(validDurationNumber);
                if (validForever != null || duration < 1 || duration > 18
                        || validDurationPeriod == null
                        || !List.of("year", "month", "weeks", "days").contains(validDurationPeriod)) {
                    throw new IllegalArgumentException("Invalid agreement duration");
                }
                prop.setName("aua_valid_duration");
                prop.setValue(duration + " " + validDurationPeriod);
            }
        } catch (IllegalArgumentException | java.time.DateTimeException _) {
            addActionError("Choose a valid agreement duration or a date in yyyy-MM-dd HH:mm:ss format.");
            request.setAttribute("error", true);
            return SUCCESS;
        }

        AcceptableUseAgreementManager.updateAgreement(() -> publishLoginText(prop));
        return SUCCESS;
    }

    private void publishLoginText(Property prop) {
        boolean error = false;
        PublishedLoginText published = null;
        boolean restored = false;
        try {
            if (importFile == null) {
                _logger.warn("No file uploaded; skipping login text write");
            } else if (!importFile.getName().isEmpty()) {
                published = writeLoginTextFile();
            }
            Property latestProperty = AcceptableUseAgreementManager.findLatestProperty();
            if (latestProperty == null || !prop.getName().equals(latestProperty.getName())
                    || !prop.getValue().equals(latestProperty.getValue())) {
                propertyDao.persist(prop);
                AcceptableUseAgreementManager.invalidateCache();
            }
        } catch (Exception e) {
            restored = restoreAfterFailure(published, e);
            MiscUtils.getLogger().error("Error", e);
            error = true;
        } finally {
            // A failed update that could not be undone keeps its backup for manual recovery.
            if (!error || restored) {
                discardBackup(published);
            }
        }
        request.setAttribute("error", error);
    }

    private boolean restoreAfterFailure(PublishedLoginText published, Exception failure) {
        if (published == null) {
            return false;
        }
        try {
            restoreLoginTextFile(published);
            return true;
        } catch (IOException restoreError) {
            failure.addSuppressed(restoreError);
            return false;
        }
    }

    private void discardBackup(PublishedLoginText published) {
        if (published == null || published.backup() == null) {
            return;
        }
        try {
            Files.deleteIfExists(published.backup());
        } catch (IOException cleanupError) {
            _logger.warn("Could not remove agreement backup after update", cleanupError);
        }
    }

    private record PublishedLoginText(Path destination, Path backup) { }

    private PublishedLoginText writeLoginTextFile() throws IOException {
        File saveFile = AcceptableUseAgreementManager.getAgreementFile();
        Path directory = saveFile.getParentFile().toPath();
        Files.createDirectories(directory);
        Path tempFile = Files.createTempFile(directory, "agreement-upload-", ".tmp");
        Path backup = null;
        boolean published = false;
        try {
            try (InputStream fis = Files.newInputStream(importFile.toPath());
                 OutputStream fos = Files.newOutputStream(tempFile)) {
                byte[] buf = new byte[128 * 1024];
                int i;
                while ((i = fis.read(buf)) != -1) {
                    fos.write(buf, 0, i);
                }
            }
            validateUtf8(tempFile);
            if (Files.exists(saveFile.toPath())) {
                backup = Files.createTempFile(directory, "agreement-backup-", ".tmp");
                Files.copy(saveFile.toPath(), backup,
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            }
            moveLoginTextFile(tempFile, saveFile.toPath());
            published = true;
            AcceptableUseAgreementManager.invalidateCache();
            return new PublishedLoginText(saveFile.toPath(), backup);
        } finally {
            if (!published) {
                Files.deleteIfExists(tempFile);
                if (backup != null) Files.deleteIfExists(backup);
            }
        }
    }

    private void validateUtf8(Path file) throws IOException {
        try (Reader reader = new InputStreamReader(Files.newInputStream(file), StandardCharsets.UTF_8
                .newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT))) {
            char[] chars = new char[8192];
            while (reader.read(chars) != -1) {
                // Validate the entire staged file before publishing any of it.
            }
        }
    }

    private void restoreLoginTextFile(PublishedLoginText published) throws IOException {
        if (published.backup() == null) {
            Files.deleteIfExists(published.destination());
        } else {
            moveLoginTextFile(published.backup(), published.destination());
        }
        AcceptableUseAgreementManager.invalidateCache();
    }

    private void moveLoginTextFile(Path tempFile, Path saveFile) throws IOException {
        try {
            Files.move(tempFile, saveFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tempFile, saveFile, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private File importFile;

    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles != null && !uploadedFiles.isEmpty()) {
            UploadedFile uploaded = uploadedFiles.get(0);
            this.importFile = PathValidationUtils.validateUploadContent(uploaded.getContent());
        }
    }

    public File getImportFile() {
        return importFile;
    }

    public void setImportFile(File importFile) {
        if (importFile != null) {
            this.importFile = PathValidationUtils.validateUpload(importFile);
        }
        else {
            this.importFile = null;
        }
    }
}
