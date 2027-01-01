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


package io.github.carlos_emr.carlos.integration.hl7.handlers.upload;

import io.github.carlos_emr.carlos.utility.LogSafe;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.CarlosProperties;

import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.LabFileText;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class PhsStarHandler implements MessageHandler {

    Logger logger = MiscUtils.getLogger();

    private boolean notApplied;

    @Override
    public boolean isNotApplied() {
        return notApplied;
    }

    @Override
    public String getRejectionReason() {
        return notApplied ? "The patient of this message is not on file, so nothing was changed. The file can be sent again." : null;
    }

    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr) {
        throw new IllegalStateException("MessageUploader and PhsStarHandlerFactory must be supplied");
    }

    @Override
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr,
                        MessageUploader messageUploader, RepeatedLabReport repeatedLabReport,
                        PhsStarHandlerFactory phsStarHandlerFactory) {
        logger.info("received PHS/STAR message");

        io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandler handler = phsStarHandlerFactory.create();
        BufferedReader in = null;
        try {
            File root = PathValidationUtils.resolveConfiguredDirectory(
                    CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "HL7 document directory");
            File file = PathValidationUtils.validateExistingPath(new File(fileName), root);
            if (!file.isFile()) throw new IOException("Missing HL7 document");

            // Use the validated file object, never the raw path
            in = new BufferedReader(new StringReader(LabFileText.read(file)));
            String line = null;
            StringBuilder sb = new StringBuilder();
            while ((line = in.readLine()) != null) {
                sb.append(line);
                sb.append("\n");
            }
            handler.init(sb.toString(), loggedInInfo, ipAddr);

            return ("success");
        } catch (io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandler.PatientNotOnFileException e) {
            notApplied = true;
            return null;
        } catch (SecurityException e) {
            logger.error("PHS/STAR document access refused");
            cleanUpload(messageUploader, fileId);
            throw e;
        } catch (Exception e) {
            logger.error("PHS/STAR import failed ({})", e.getClass().getSimpleName());
            cleanUpload(messageUploader, fileId);
            throw new IllegalStateException("PHS/STAR import failed");
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException e) {
                    logger.warn("Failed to close BufferedReader: {}", LogSafe.exceptionTrace(e));
                }
            }
        }

    }


    protected void cleanUpload(MessageUploader messageUploader, int fileId) {
        messageUploader.clean(fileId);
    }
}
