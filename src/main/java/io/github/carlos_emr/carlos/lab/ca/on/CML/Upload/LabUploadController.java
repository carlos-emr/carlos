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
 * Modifications by CARLOS Contributors, 2026.
 */


package io.github.carlos_emr.carlos.lab.ca.on.CML.Upload;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.SQLException;

import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.all.util.LabFileText;
import io.github.carlos_emr.carlos.lab.ca.on.CML.ABCDParser;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.*;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Date;
import java.util.List;

@PageController
public class LabUploadController extends PageSupport implements UploadReceiver {
    private static final String REQUEST_ATTRIBUTE_OUTCOME = "outcome";
    private static final String OUTCOME_ACCESS_DENIED = "accessDenied";
    private static final String OUTCOME_UPLOADED_PREVIOUSLY = "uploadedPreviously";
    private static final String OUTCOME_DATABASE_NOT_STARTED = "databaseNotStarted";

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    Logger _logger = MiscUtils.getLogger();

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @RequestMapping(path = "/lab/CMLlabUpload", method = {RequestMethod.GET, RequestMethod.POST})
    // Not the page for a finished upload: a refused file was not processed.
    @Outcome(name = "input", view = "/WEB-INF/jsp/common/uploadRejected.jsp")
    @Outcome(view = "/WEB-INF/jsp/lab/CA/ON/uploadComplete.jsp")
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public String execute() {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        String filename = "";
        String proNo = (String) request.getSession().getAttribute("user");
        if (proNo == null) {
            proNo = "";
        }
        String key = request.getParameter("key");
        String keyToMatch = CarlosProperties.getInstance().getProperty("CML_UPLOAD_KEY");
        _logger.debug("Checking whether the CML upload key was supplied");
        String outcome = "";
        if (uploadValidationError != null) {
            addActionError(uploadValidationError);
            request.setAttribute(REQUEST_ATTRIBUTE_OUTCOME, OUTCOME_ACCESS_DENIED);
            return SUCCESS;
        }

        //Checks to verify key is matched and file should be saved locally.
        if (uploadKeyMatches(key, keyToMatch)) {

            try {
                // Validate the uploaded file using PathValidationUtils
                if (importFile == null) {
                    outcome = OUTCOME_ACCESS_DENIED;
                    request.setAttribute(REQUEST_ATTRIBUTE_OUTCOME, outcome);
                    return SUCCESS;
                }

                try {
                    // Validates source file is from an allowed temp location
                    importFile = PathValidationUtils.validateUpload(importFile);
                } catch (SecurityException e) {
                    _logger.error("Invalid upload source");
                    outcome = OUTCOME_ACCESS_DENIED;
                    request.setAttribute(REQUEST_ATTRIBUTE_OUTCOME, outcome);
                    return SUCCESS;
                }

                MiscUtils.getLogger().debug("Lab Upload content type = " + importFile.getName());
                File validatedImportFile = PathValidationUtils.validateUpload(importFile);
                InputStream is = Files.newInputStream(validatedImportFile.toPath());

                // Get sanitized filename from the validated source
                filename = uploadedFileName == null ? importFile.getName() : uploadedFileName;

                String localFileName = saveFile(is, filename);
                is.close();


                if (localFileName != null) {
                    File localFile;
                    File documentDir;
                    try {
                        localFile = PathValidationUtils.validateExistingDocumentPath(localFileName);
                        documentDir = PathValidationUtils.getRequiredDocumentDirectory();
                    } catch (IOException | SecurityException e) {
                        // localFileName is the generated saved-file path, whose basename embeds the
                        // caller-supplied lab filename; log the rejection, not the path.
                        _logger.error("Saved lab file path failed validation; upload not processed");
                        outcome = OUTCOME_ACCESS_DENIED;
                        request.setAttribute(REQUEST_ATTRIBUTE_OUTCOME, outcome);
                        return SUCCESS;
                    }

                    // storeIfNew records the checksum in the same transaction as the parsed lab, so
                    // a failure leaves neither and a retry stores the lab, while a real duplicate is
                    // refused. It holds the checksum lock throughout, so no concurrent upload is told
                    // uploadedPreviously for a lab that is still in flight. The archived copy is removed
                    // for a duplicate, a failed lookup or a rolled-back store, so it is not orphaned.
                    FileUploadCheck.StoreOutcome stored;
                    try {
                        stored = FileUploadCheck.storeSavedFileIfNew(localFile, documentDir, filename, proNo,
                                checksumId -> {
                                    storeLab(localFile);
                                    return true;
                                });
                    } catch (FileUploadCheck.LookupFailedException lookupEx) {
                        // Nothing is known about this content, so the client may retry.
                        _logger.error("Could not check a CML upload's checksum: {}",
                                LogSafe.exceptionTrace(lookupEx.getCause()));
                        request.setAttribute(REQUEST_ATTRIBUTE_OUTCOME, OUTCOME_DATABASE_NOT_STARTED);
                        return SUCCESS;
                    }
                    outcome = stored == FileUploadCheck.StoreOutcome.ALREADY_RECORDED
                            ? OUTCOME_UPLOADED_PREVIOUSLY
                            : "uploaded";
                } else {
                    outcome = OUTCOME_ACCESS_DENIED;  //file could not save
                    MiscUtils.getLogger().debug("Could not save file :" + filename + " to disk");
                }

            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
                outcome = "exception";
            }

        } else {
            outcome = OUTCOME_ACCESS_DENIED;
        }
        request.setAttribute(REQUEST_ATTRIBUTE_OUTCOME, outcome);
        MiscUtils.getLogger().debug("forwarding outcome " + outcome);
        return SUCCESS;
    }


    public LabUploadController() {
    }

    /**
     * Parses the archived lab and saves it. Runs inside {@link FileUploadCheck#storeIfNew}'s
     * transaction: the parser writes the report, patient, routing and result rows through separate
     * DAOs, which join it together with the checksum row, so a failure part-way rolls all of them back.
     *
     * @param localFile the archived upload
     * @throws Exception when parsing or saving fails
     */
    private static void storeLab(File localFile) throws Exception {
        ABCDParser abc = new ABCDParser();
        try (BufferedReader in = new BufferedReader(new StringReader(LabFileText.read(localFile)))) {
            abc.parse(in);
        }
        saveParsedLab(abc);
    }

    // All parser lookups and writes join the surrounding transaction through managed DAOs.
    private static void saveParsedLab(ABCDParser abc) {
        try {
            abc.save();
        } catch (SQLException e) {
            throw new IllegalStateException("CML lab save failed", e);
        }
    }

    /**
     * Save a Jakarta FormFile to a preconfigured place.
     *
     * @param stream
     * @param filename
     * @return String
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private static String saveFile(InputStream stream, String filename) {
        String retVal = null;

        File partialOutput = null;

        try (InputStream uploadStream = stream) {
            // Construct the target filename with timestamp
            String targetFileName = "LabUpload." + filename + "." + (new Date()).getTime();

            File targetFile;
            try {
                targetFile = PathValidationUtils.validatePath(targetFileName, PathValidationUtils.getRequiredDocumentDirectory());
            } catch (IOException | SecurityException e) {
                // The generated name embeds the caller-supplied lab filename; log the failure, not it.
                MiscUtils.getLogger().error("Invalid generated lab upload filename; upload not written");
                return null;
            }

            // CREATE_NEW: the generated name is only millisecond-unique and a truncating open
            // destroyed the colliding upload's lab. The output is also closed by try-with-resources
            // now, rather than only on the success path.
            try (OutputStream bos = Files.newOutputStream(targetFile.toPath(),
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                // Only a successful CREATE_NEW establishes ownership for rollback cleanup.
                partialOutput = targetFile;
                uploadStream.transferTo(bos);
            }

            // Assigned only after a complete write: a path to a partial lab is worse than none.
            retVal = targetFile.getCanonicalPath();
        } catch (FileAlreadyExistsException nameCollision) {

            MiscUtils.getLogger().error("Generated lab upload name is already in use; upload not written");
            return null;

        } catch (IOException | SecurityException ioe) {
            // Do not delete a destination when opening it failed before this invocation owned it.
            deletePartialOutput(partialOutput);
            // exceptionTrace rather than the throwable: a filesystem exception message here is the
            // generated path, whose basename embeds the uploaded lab filename.
            MiscUtils.getLogger().error("Error writing CML lab upload: {}", LogSafe.exceptionTrace(ioe));
            return null;
        }
        return retVal;
    }

    /**
     * Removes a partially written upload. Only ever called for a destination this invocation
     * created exclusively via {@code CREATE_NEW}, so it cannot discard another upload's output.
     *
     * @param outputFile the destination to remove, or {@code null} if none was created
     */
    private static void deletePartialOutput(File outputFile) {
        if (outputFile == null) {
            return;
        }
        try {
            Files.deleteIfExists(outputFile.toPath());
        } catch (IOException | SecurityException deleteException) {
            MiscUtils.getLogger().error("Error deleting partial lab upload output ({})",
                    deleteException.getClass().getSimpleName());
        }
    }

    private File importFile;
    private String uploadedFileName;
    private String uploadValidationError;

    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles != null && !uploadedFiles.isEmpty()) {
            UploadedFile uploaded = uploadedFiles.get(0);
            this.importFile = PathValidationUtils.validateUploadContent(uploaded.getContent());
            try {
                PathValidationUtils.validateStrictFileName(uploaded.getOriginalName());
                this.uploadedFileName = uploaded.getOriginalName();
            } catch (FileValidationException e) {
                this.uploadValidationError = PathValidationUtils.INVALID_FILENAME_MESSAGE;
            }
        }
    }

    public File getImportFile() {
        return importFile;
    }

    public void setImportFile(File importFile) {
        this.importFile = importFile;
    }


    /**
     * Whether the posted key equals the configured {@code CML_UPLOAD_KEY}. The comparison
     * takes the same time wherever the first difference is, so the key cannot be learned a byte at
     * a time from response timing; a blank configured key matches nothing, so leaving the
     * property empty disables the upload instead of accepting an empty key.
     */
    static boolean uploadKeyMatches(String key, String keyToMatch) {
        if (key == null || keyToMatch == null || keyToMatch.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                key.getBytes(StandardCharsets.UTF_8), keyToMatch.getBytes(StandardCharsets.UTF_8));
    }
}
