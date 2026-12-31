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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.WebUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * {@code POST encounter/chartspace/photo}: files a photo from ChartSpace's photo widget (#4349) in
 * the patient's chart, as a "photo" document ({@link ChartSpacePhotoPersister}). Multipart, with the
 * image in the {@code photo} part and {@code demographicNo}. The widget supplies a fresh
 * {@code X-ChartSpace-Upload} ID for each choice. A repeated or malformed ID returns 409,
 * leaving the first save's outcome unconfirmed until the user checks Documents.
 *
 * <p>Check order: ChartSpace's patient checks
 * ({@link ChartSpaceRequestValidator}: {@code _eChart r}, {@code _demographic r}, record access,
 * program domain), then {@code _edoc w} for the patient. A caller who fails any of these gets a
 * {@code SecurityException} whether or not the patient exists, so the answer never tells an
 * unauthorized caller which demographic numbers have a chart. Only then: a missing or unusable
 * upload is a 400, an upload over {@link ChartSpacePhotoPersister#MAX_BYTES} a 413, a patient number
 * no chart has a 404, a repeated upload ID a 409, bytes that are not a JPEG, PNG or WebP image a
 * 415, and an image whose metadata cannot be removed (its structure cannot be read) a 422. Nothing
 * is stored for any of these. The answer is {@code {"id": <document id>, "description": "..."}}.
 * A refusal has no text for the user: the widget shows its own for the status.</p>
 *
 * @since 2026-12-07
 */
@Controller
public class ChartSpacePhotoController {

    private static final Logger LOGGER = MiscUtils.getLogger();
    // The key names no class that has to exist: sessions that are open during an upgrade hold it.
    private static final String RECENT_UPLOADS =
            "io.github.carlos_emr.carlos.chartspace.ChartSpacePhoto2Action.recentUploads";
    private static final int MAX_RECENT_UPLOADS = 64;
    private static final Pattern UPLOAD_ID = Pattern.compile("[0-9a-f]{32}");

    private final ChartSpaceRequestValidator validator;
    private final SecurityInfoManager securityInfoManager;
    private final ChartSpacePhotoPersister persister;

    public ChartSpacePhotoController(ChartSpaceRequestValidator validator, SecurityInfoManager securityInfoManager,
            ChartSpacePhotoPersister persister) {
        this.validator = validator;
        this.securityInfoManager = securityInfoManager;
        this.persister = persister;
    }

    @PostMapping("/encounter/chartspace/photo")
    @RequiresSignIn("checks _eChart, _demographic and _edoc for the patient")
    public void save(@RequestParam(required = false) String demographicNo,
            @RequestParam(required = false) MultipartFile photo,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        int patient = validator.validate(user, demographicNo).demographicNo();
        PatientRecordAccess.require(securityInfoManager, user, String.valueOf(patient), "_edoc", "w");
        if (photo == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (photo.getSize() > ChartSpacePhotoPersister.MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE);
        }
        // A patient number no chart has: nothing is filed against it. This runs after the access
        // checks on purpose: an unauthorized caller is refused above whether or not the chart
        // exists, so the 404 cannot be used to probe for demographic numbers.
        if (!persister.patientExists(user, patient)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!claimUpload(request.getSession(), request.getHeader("X-ChartSpace-Upload"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        JsonResponseWriter.write(response, file(user, patient, photo.getBytes()));
    }

    private ChartSpacePhotoPersister.SavedPhotoDto file(LoggedInInfo user, int patient, byte[] photo) throws IOException {
        try {
            return persister.save(user, patient, photo)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE));
        } catch (ChartSpacePhotoPersister.MetadataNotRemovedException refused) {
            // Fail closed: a photo whose location, device or time could not be removed is not filed.
            LOGGER.warn("Refused a ChartSpace photo whose metadata could not be removed: {}",
                    LogSafe.exceptionTrace(refused));
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
    }

    /**
     * Claim a browser submission before writing. A lost connection can replay the same POST
     * even while its first save is running. Keep only opaque IDs in the session, including
     * when storage throws and the outcome is unknown. Never hold the lock during I/O.
     *
     * @param id opaque, and only compared for an exact repeat after the rights have been checked: a client that
     *           changes it can only get its own upload refused, or skip the guard as a chart without the header does
     */
    private static boolean claimUpload(HttpSession session, String id) {
        if (id == null) {
            return true; // A chart already open with the older widget sends no ID.
        }
        if (!UPLOAD_ID.matcher(id).matches()) {
            return false;
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            Object held = session.getAttribute(RECENT_UPLOADS);
            List<String> recent = held instanceof String[] ids ? new ArrayList<>(List.of(ids)) : new ArrayList<>();
            if (recent.contains(id)) {
                return false;
            }
            if (recent.size() >= MAX_RECENT_UPLOADS) {
                recent.removeFirst();
            }
            recent.add(id);
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): every id matched UPLOAD_ID ([0-9a-f]{32}) above; only compared for an exact repeat
            session.setAttribute(RECENT_UPLOADS, recent.toArray(String[]::new));
            return true;
        }
    }
}
