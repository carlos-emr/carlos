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
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingFilenameImportDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingFilenameImportDao.FileReview;
import io.github.carlos_emr.carlos.util.DownloadStorageWarnings;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.StoredFileDownload;
import io.github.carlos_emr.carlos.utility.StoredFileDownload.OpenFile;
import org.springframework.stereotype.Service;

import java.io.Closeable;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * Opens a claim file, or the list of its claims, for a user who wants to download it.
 *
 * <p>The files lie in {@code HOME_DIR} under the names the page of the claim files shows. A user whose role is limited to
 * a team or a site gets only a file in which all bills are of the providers of that team or site.</p>
 */
@Service
public class OhipFileDownloadService {

    /** Written out, because folding the case would also take look-alike letters for these. */
    private static final Set<String> TELEPLAN_REGIONS = Set.of("BC", "Bc", "bC", "bc");

    private final BillingOnFileAccessService access;
    private final BillingFilenameImportDao imports;

    public OhipFileDownloadService(BillingOnFileAccessService access, BillingFilenameImportDao imports) {
        this.access = access;
        this.imports = imports;
    }

    /**
     * @param requestedName the name as the page shows it, without a directory
     * @return the open file; the caller closes it
     * @throws io.github.carlos_emr.carlos.utility.FileValidationException if this is no name of a file
     * @throws FileNotFoundException     if there is no such file, or the directory of the claim files is not there
     * @throws BillingFileWriteException if the file came from an import and nobody has confirmed yet whose it is, or if
     *                                   claim files are being written at this moment
     * @throws SecurityException         if the file is not for this user
     */
    public OpenFile open(LoggedInInfo user, String requestedName) throws FileNotFoundException {
        String name = PathValidationUtils.validateStrictFileName(requestedName);
        if (isTeleplanClinic()) {
            // The same directory holds the Teleplan files there, and only their own download knows whose they are.
            throw new SecurityException("a clinic that bills through Teleplan has no OHIP claim files");
        }
        File directory = claimFileDirectory();
        return switch (access.downloadAccess(user, name, false)) {
            case DENIED -> throw new SecurityException("missing required sec object (_billing)");
            case GRANTED -> openAny(directory, name, requestedName);
            case VERIFY_OWNERS -> openOwn(user, directory, name, requestedName);
        };
    }

    private static boolean isTeleplanClinic() {
        return TELEPLAN_REGIONS.contains(CarlosProperties.getInstance().getProperty("billregion", "").trim());
    }

    private static File claimFileDirectory() throws FileNotFoundException {
        try {
            return PathValidationUtils.getRequiredHomeDirectory();
        } catch (IOException _) {
            String configured = CarlosProperties.getInstance().getProperty("HOME_DIR", "");
            DownloadStorageWarnings.reportIfUnavailable(new File(configured));
            throw new FileNotFoundException("The directory of the claim files is not there.");
        }
    }

    private OpenFile openAny(File directory, String name, String requestedName) throws FileNotFoundException {
        Path path = pathOf(name, directory);
        requireReviewUnderBothNames(directory, name, requestedName);
        List<FileReview> reviews = imports.findFileReviews(name);
        return reviews.isEmpty() ? StoredFileDownload.open(directory, path) : openReviewed(reviews, name, path);
    }

    private OpenFile openOwn(LoggedInInfo user, File directory, String name, String requestedName)
            throws FileNotFoundException {
        Path path = pathOf(name, directory);
        OwnFile own;
        try {
            // Whose bills are in the file is decided, and the file opened, while no claim file can be replaced.
            own = access.openScopedDownload(() -> {
                if (!access.canDownload(user, name, false)
                        || (!name.equals(requestedName) && !access.canDownload(user, requestedName, false))) {
                    throw new SecurityException("the claim file has bills of providers this user does not see");
                }
                List<FileReview> reviews = imports.findFileReviews(name);
                if (!reviews.isEmpty()) {
                    // Its recorded checksum says which content was confirmed, so it can be opened later.
                    return new OwnFile(null, reviews);
                }
                try {
                    return new OwnFile(StoredFileDownload.open(directory, path, LinkOption.NOFOLLOW_LINKS), List.of());
                } catch (FileNotFoundException missing) {
                    throw new UncheckedIOException(missing);
                }
            });
        } catch (UncheckedIOException missing) {
            throw new FileNotFoundException(missing.getCause().getMessage());
        }
        try {
            requireReviewUnderBothNames(directory, name, requestedName);
        } catch (RuntimeException refused) {
            closeAfter(refused, own);
            throw refused;
        }
        return own.file() != null ? own.file() : openReviewed(own.reviews(), name, path);
    }

    /** Either the open file or, for one that came from an import, what was recorded about it. */
    private record OwnFile(OpenFile file, List<FileReview> reviews) implements Closeable {
        @Override
        public void close() throws IOException {
            if (file != null) {
                file.close();
            }
        }
    }

    private static void closeAfter(RuntimeException refused, OwnFile own) {
        try {
            own.close();
        } catch (IOException unclosed) {
            refused.addSuppressed(unclosed);
        }
    }

    /** The name asked for can have been changed to one the server accepts; an import may have recorded it as it was. */
    private void requireReviewUnderBothNames(File directory, String name, String requestedName) {
        if (!name.equals(requestedName)) {
            BillingImportedFiles.requireResolved(imports.findFileReviews(requestedName), requestedName,
                    pathOf(requestedName, directory));
        }
    }

    private static OpenFile openReviewed(List<FileReview> reviews, String name, Path path) {
        BillingImportedFiles.ReviewedFile file = BillingImportedFiles.openReviewed(reviews, name, path);
        return new OpenFile(name, file.input(), file.size(), file::close);
    }

    private static Path pathOf(String name, File directory) {
        return PathValidationUtils.validatePath(name, directory).toPath();
    }
}
