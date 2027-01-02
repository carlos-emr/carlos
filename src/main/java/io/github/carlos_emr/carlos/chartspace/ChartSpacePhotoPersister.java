/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Optional;

/**
 * Files a photo taken or chosen in ChartSpace's photo widget (#4349) in the patient's chart, as a
 * document of the "photo" type: it then shows in the Documents box and the document manager, and
 * travels with the chart's documents.
 *
 * <p>Only a JPEG, PNG or WebP image is accepted, recognised by its first bytes rather than by the
 * name or type the browser gave, and at most {@link #MAX_BYTES}. The stored name and description
 * are made here, never from the request. The document is not routed to an inbox: the provider who
 * took it has seen it. {@link DocumentManager#createDocument} writes the file through
 * {@code PathValidationUtils}, checks {@code _edoc w}, and logs the action.</p>
 *
 * <p>The photo is filed without its metadata ({@link PhotoMetadata}: no location, device or time),
 * and only for a patient who exists ({@link #patientExists}). When the metadata cannot be removed
 * because the file's structure cannot be read, the photo is refused
 * ({@link MetadataNotRemovedException}) and nothing is stored: it is never filed with the bytes it
 * came with.</p>
 *
 * @since 2026-12-07
 */
@Service
public class ChartSpacePhotoPersister {

    /** The largest photo accepted: a phone or webcam photo is far smaller. */
    public static final int MAX_BYTES = 10 * 1024 * 1024;

    /** Only these fields of the filed document cross the HTTP boundary. */
    public record SavedPhotoDto(Integer id, String description) { }

    /**
     * The photo's metadata could not be removed because its structure could not be read as
     * expected, so it was not filed. The message names only the image kind, never file content.
     */
    public static final class MetadataNotRemovedException extends Exception {
        private static final long serialVersionUID = 1L;

        MetadataNotRemovedException(ImageKind kind, Throwable cause) {
            super("The metadata of a " + kind + " photo could not be removed", cause);
        }
    }

    /** The document type photos are filed under (ctl_doctype, module demographic). */
    static final String DOCTYPE = "photo";

    /** The document's source, so the document manager says where it came from. */
    static final String SOURCE = "ChartSpace";

    /** An accepted image: its file extension and content type. */
    enum ImageKind {
        JPEG("jpg", "image/jpeg"), PNG("png", "image/png"), WEBP("webp", "image/webp");

        final String extension;
        final String contentType;

        ImageKind(String extension, String contentType) {
            this.extension = extension;
            this.contentType = contentType;
        }
    }

    private final DocumentManager documentManager;
    private final DemographicManager demographicManager;

    @Autowired
    public ChartSpacePhotoPersister(DocumentManager documentManager, DemographicManager demographicManager) {
        this.documentManager = documentManager;
        this.demographicManager = demographicManager;
    }

    /**
     * @param loggedInInfo  the provider
     * @param demographicNo the patient
     * @return whether the patient exists, so a photo is never filed against no chart
     */
    public boolean patientExists(LoggedInInfo loggedInInfo, int demographicNo) {
        return demographicManager.getDemographic(loggedInInfo, demographicNo) != null;
    }

    /**
     * @param bytes a file's contents
     * @return the image kind its first bytes show, or empty for anything else
     */
    static Optional<ImageKind> kindOf(byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            return Optional.empty();
        }
        if ((bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8 && (bytes[2] & 0xff) == 0xff) {
            return Optional.of(ImageKind.JPEG);
        }
        if ((bytes[0] & 0xff) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                && bytes[4] == 0x0d && bytes[5] == 0x0a && bytes[6] == 0x1a && bytes[7] == 0x0a) {
            return Optional.of(ImageKind.PNG);
        }
        if (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return Optional.of(ImageKind.WEBP);
        }
        return Optional.empty();
    }

    /**
     * Files the photo in the patient's chart.
     *
     * @param loggedInInfo  the provider filing it; the caller has checked their access to the patient
     * @param demographicNo the patient
     * @param bytes         the image
     * @return the stored document ID and description, or empty when the bytes are not an accepted image or too large
     * @throws IOException if the file cannot be written
     * @throws MetadataNotRemovedException if the image's metadata cannot be removed; nothing is stored
     */
    @Transactional(rollbackFor = Exception.class)
    public Optional<SavedPhotoDto> save(LoggedInInfo loggedInInfo, int demographicNo, byte[] bytes)
            throws IOException, MetadataNotRemovedException {
        Optional<ImageKind> kind = kindOf(bytes);
        if (kind.isEmpty() || bytes.length > MAX_BYTES) {
            return Optional.empty();
        }
        // Only the picture goes in the chart: no location, device or time from the camera. Throws,
        // before anything is written, when that cannot be done (fail closed).
        byte[] stored = PhotoMetadata.strip(kind.get(), bytes);
        Date now = new Date();
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        Document document = new Document();
        // DocumentManager makes the stored name unique; this is only its readable part.
        document.setDocfilename("photo-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(now) + "." + kind.get().extension);
        document.setDocdesc("Photo " + new SimpleDateFormat("yyyy-MM-dd HH:mm").format(now));
        document.setDoctype(DOCTYPE);
        document.setDoccreator(providerNo);
        document.setResponsible(providerNo);
        document.setSource(SOURCE);
        document.setStatus(Document.STATUS_ACTIVE);
        document.setContenttype(kind.get().contentType);
        document.setContentdatetime(now);
        document.setObservationdate(now);
        document.setPublic1(0);
        // No provider routing: the photo is not sent to anyone's inbox.
        Document saved = documentManager.createDocument(loggedInInfo, document, demographicNo, null, stored);
        return Optional.of(new SavedPhotoDto(saved.getId(), saved.getDocdesc()));
    }
}
