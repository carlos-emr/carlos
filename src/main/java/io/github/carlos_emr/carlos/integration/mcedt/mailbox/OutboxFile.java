/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import java.io.File;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.Faultexception;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResponseResult;
import ca.ontario.health.edt.UploadData;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtNoticeException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.multipart.MultipartFile;

import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.isAccepted;

/**
 * A claim or OBEC file in the outbox (ONEDT_OUTBOX). The Ministry gets it in two steps: the upload gives the file an
 * id, and the submission of that id hands it in.
 *
 * @since 2026-12-29
 */
final class OutboxFile {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final File file;

    /** @throws io.github.carlos_emr.carlos.utility.FileValidationException if no file can have that name */
    OutboxFile(String name) {
        String validName = PathValidationUtils.validateStrictFileName(StringUtils.trim(name));
        file = PathValidationUtils.validatePath(validName, folder("ONEDT_OUTBOX"));
    }

    /** The files with these names, which are divided by commas. One wrong name refuses them all. */
    static List<OutboxFile> named(String names) {
        List<OutboxFile> files = new ArrayList<>();
        for (String name : StringUtils.defaultString(names).split(",")) {
            files.add(new OutboxFile(name));
        }
        return files;
    }

    /** Puts an uploaded file into the outbox, where it replaces a file of the same name. */
    static OutboxFile add(MultipartFile upload) throws IOException {
        OutboxFile added = new OutboxFile(upload.getOriginalFilename());
        if (!ActionUtils.isOHIPFile(added.name()) && !ActionUtils.isOBECFile(added.name())) {
            throw new McedtNoticeException(
                    added.name() + " is not a supported file Name. Please upload only claim/OBEC files");
        }
        upload.transferTo(added.file);
        return added;
    }

    String name() {
        return file.getName();
    }

    /**
     * The answer to the upload. If the Ministry accepts the file, the answer has the id to submit. Nothing is sent
     * without a folder for the sent files, because the file would stay in the outbox and could be sent again.
     */
    ResponseResult upload(String resourceType, DelegateFactory delegateFactory) throws IOException, Faultexception {
        sentFolder();
        if (!file.isFile()) {
            throw new McedtNoticeException(name() + " is not in the outbox any more");
        }
        UploadData upload = new UploadData();
        upload.setDescription(name());
        upload.setResourceType(resourceType);
        upload.setContent(Files.readAllBytes(file.toPath()));
        ResponseResult answer = onlyAnswer(service(delegateFactory).upload(List.of(upload)));
        if (isAccepted(answer) && answer.getResourceID() == null) {
            throw new McedtNoticeException("MCEDT returned an incomplete upload receipt");
        }
        return answer;
    }

    /** The answer to the submission of the uploaded file. */
    ResponseResult submit(BigInteger id, DelegateFactory delegateFactory) throws Faultexception {
        ResponseResult answer = onlyAnswer(service(delegateFactory).submit(List.of(id)));
        if (!id.equals(answer.getResourceID())) {
            throw new McedtNoticeException("MCEDT did not confirm the submitted resource ID");
        }
        return answer;
    }

    /**
     * Moves the file, which the Ministry has, to the folder of the sent files. Files get the same names every year: an
     * earlier one stays there under a name with its date. If the move fails, a message tells the user not to send the file
     * again.
     *
     * @return whether the file has left the outbox
     */
    boolean archive(PageMessages messages) {
        try {
            File sent = sentFolder();
            setEarlierFileAside(PathValidationUtils.validateGeneratedChildPath(name(), sent));
            FileUtils.moveFileToDirectory(file, sent, false);
            return true;
        } catch (IOException e) {
            LOGGER.error("A submitted MCEDT file could not be moved to ONEDT_SENT{}", LogSafe.exceptionTrace(e));
            messages.addError("uploadAction.archive.failure", name());
            return false;
        }
    }

    private static void setEarlierFileAside(File earlier) throws IOException {
        if (!earlier.exists()) {
            return;
        }
        String extension = FilenameUtils.getExtension(earlier.getName());
        String name = FilenameUtils.getBaseName(earlier.getName()) + "-"
                + LocalDate.ofInstant(Instant.ofEpochMilli(earlier.lastModified()), ZoneId.systemDefault());
        String ending = extension.isEmpty() ? "" : "." + extension;
        File aside = PathValidationUtils.validateGeneratedChildPath(name + ending, earlier.getParentFile());
        for (int copy = 2; aside.exists(); copy++) {
            aside = PathValidationUtils.validateGeneratedChildPath(name + "-" + copy + ending, earlier.getParentFile());
        }
        FileUtils.moveFile(earlier, aside);
    }

    /** Whether the file is gone. */
    boolean delete() {
        return file.delete() || !file.exists();
    }

    /** The folder of the sent files (ONEDT_SENT), which is created when it is missing. */
    private static File sentFolder() throws IOException {
        File sent = folder("ONEDT_SENT");
        Files.createDirectories(sent.toPath());
        return sent;
    }

    private static File folder(String setting) {
        String path = CarlosProperties.getInstance().getProperty(setting, "");
        if (path.isBlank()) {
            throw new McedtNoticeException(setting + " is not configured");
        }
        return PathValidationUtils.resolveConfiguredDirectory(path, setting);
    }

    /** The connection for the billing number in the name of the file. */
    private EDTDelegate service(DelegateFactory delegateFactory) {
        return delegateFactory.getEDTDelegateInstance(ActionUtils.getServiceId(name()));
    }

    /** Only a single answer says what has become of the file. The Ministry leaves out the name of a file it refuses. */
    private ResponseResult onlyAnswer(ResourceResult reply) {
        if (reply == null || reply.getResponse().size() != 1 || reply.getResponse().getFirst() == null
                || reply.getResponse().getFirst().getResult() == null) {
            throw new McedtNoticeException("MCEDT returned an incomplete receipt");
        }
        ResponseResult answer = reply.getResponse().getFirst();
        answer.setDescription(name());
        return answer;
    }
}
