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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Objects;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.service.AcceptableUseAgreementManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * Publishes the agreement of the sign-in page: its text is a file, and for how long a user's consent counts is a row in the
 * database. Both change or neither, and until then every sign-in sees the former agreement.
 *
 * @since 2026-12-31
 */
@Service
public class LoginAgreementService {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final List<String> DURATIONS = List.of(
            "1", "2", "3", "4", "5", "6", "7", "8", "9",
            "10", "11", "12", "13", "14", "15", "16", "17", "18");

    private final PropertyDao properties;
    private final TransactionTemplate transaction;

    public LoginAgreementService(PropertyDao properties, PlatformTransactionManager transactions) {
        this.properties = properties;
        this.transaction = new TransactionTemplate(transactions);
    }

    /**
     * Reads the current acceptable-use agreement validity and sanitized preview HTML for the upload page.
     *
     * @param error Boolean upload error flag ({@code null} when no upload ran)
     * @return UploadEntryTextViewModel immutable view model for {@code admin/uploadEntryText.jsp}
     */
    public UploadEntryTextViewModel currentView(Boolean error) {
        boolean validForever = false;
        String fromDate = "";
        String period = "year";
        String duration = "1";
        try {
            Property latest = AcceptableUseAgreementManager.findLatestProperty(
                    properties.findByName("aua_valid_from"), properties.findByName("aua_valid_duration"));
            if (latest != null && "aua_valid_from".equals(latest.getName())) {
                validForever = true;
                fromDate = latest.getValue() == null ? "" : latest.getValue();
            } else if (latest != null && latest.getValue() != null) {
                String[] splitVal = latest.getValue().split(" ");
                if (splitVal.length == 2) {
                    duration = splitVal[0];
                    period = splitVal[1];
                }
            }
        } catch (RuntimeException failure) {
            LOGGER.warn("Could not read current agreement validity: {}", LogSafe.exceptionTrace(failure));
        }
        return new UploadEntryTextViewModel(DURATIONS, duration, period, validForever, fromDate, error,
                AcceptableUseAgreementManager.getAUAHtml());
    }

    /**
     * @param validity for how long a consent counts
     * @param text     the new text in UTF-8, or {@code null} to keep the present one
     * @throws UncheckedIOException if the text cannot be read or stored; the former agreement stays
     */
    public void publish(Property validity, MultipartFile text) {
        AcceptableUseAgreementManager.updateAgreement(() -> {
            try {
                if (text == null) {
                    store(validity);
                } else {
                    replace(AcceptableUseAgreementManager.getAgreementFile().toPath(), text, validity);
                }
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            } finally {
                AcceptableUseAgreementManager.invalidateCache();
            }
        });
    }

    /** The row is stored last: its transaction has ended when this returns, and a file can be put back while a row cannot. */
    private void replace(Path agreement, MultipartFile text, Property validity) throws IOException {
        Path folder = Files.createDirectories(agreement.getParent());
        Path upload = Files.createTempFile(folder, "agreement-upload-", ".tmp");
        Path former = null;
        try {
            copy(text, upload);
            if (Files.exists(agreement)) {
                former = Files.createTempFile(folder, "agreement-backup-", ".tmp");
                Files.copy(agreement, former, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            }
            move(upload, agreement);
        } catch (IOException | RuntimeException failure) {
            discard(upload);
            discard(former);
            throw failure;
        }
        try {
            store(validity);
        } catch (RuntimeException failure) {
            putBack(former, agreement, failure);
            throw failure;
        }
        discard(former);
    }

    private static void copy(MultipartFile text, Path upload) throws IOException {
        try (InputStream content = text.getInputStream()) {
            Files.copy(content, upload, StandardCopyOption.REPLACE_EXISTING);
        }
        // Fails if it is not UTF-8: the sign-in page could not read it.
        Files.readString(upload);
    }

    /** If this fails too, the copy of the former text stays in the folder for the administrator of the server. */
    private static void putBack(Path former, Path agreement, RuntimeException reason) {
        try {
            if (former == null) {
                Files.deleteIfExists(agreement);
            } else {
                move(former, agreement);
            }
        } catch (IOException failure) {
            reason.addSuppressed(failure);
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void discard(Path file) {
        try {
            if (file != null) {
                Files.deleteIfExists(file);
            }
        } catch (IOException failure) {
            LOGGER.warn("A temporary copy of the agreement could not be removed: {}", LogSafe.exceptionTrace(failure));
        }
    }

    private void store(Property validity) {
        transaction.executeWithoutResult(status -> {
            Property latest = AcceptableUseAgreementManager.findLatestProperty(
                    properties.findByName("aua_valid_from"), properties.findByName("aua_valid_duration"));
            if (latest == null || !Objects.equals(validity.getName(), latest.getName())
                    || !Objects.equals(validity.getValue(), latest.getValue())) {
                properties.persist(validity);
            }
        });
    }
}
