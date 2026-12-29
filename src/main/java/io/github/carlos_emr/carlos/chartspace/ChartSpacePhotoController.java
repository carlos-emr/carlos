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

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.util.WebUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * {@code POST encounter/chartspace/photo}: files a photo from ChartSpace's photo widget (#4349) in
 * the patient's chart, as a "photo" document ({@link ChartSpacePhotoPersister}). Multipart, with the
 * image in the {@code photo} part and {@code demographicNo}. The widget supplies a fresh
 * {@code X-ChartSpace-Upload} ID for each choice. A repeated or malformed ID returns 409,
 * leaving the first save's outcome unconfirmed until the user checks Documents.
 *
 * <p>Check order: POST only (405, before anything else), ChartSpace's patient checks
 * ({@link ChartSpaceRequestValidator}: {@code _eChart r}, {@code _demographic r}, record access,
 * program domain), then {@code _edoc w} for the patient. A caller who fails any of these gets a
 * {@code SecurityException} whether or not the patient exists, so the answer never tells an
 * unauthorized caller which demographic numbers have a chart. Only then: a missing or unusable
 * upload is a 400, an upload over {@link ChartSpacePhotoPersister#MAX_BYTES} a 413, a patient number
 * no chart has a 404, a repeated upload ID a 409, bytes that are not a JPEG, PNG or WebP image a
 * 415, and an image whose metadata cannot be removed (its structure cannot be read) a 422. Nothing
 * is stored for any of these. The answer is {@code {"id": <document id>, "description": "..."}}.
 * The upload's temporary file is always deleted.</p>
 *
 * @since 2026-12-07
 */
@PageController
public class ChartSpacePhotoController extends PageSupport implements UploadReceiver {

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper JSON = new ObjectMapper();
    // Preserve the session key across the class rename so an upload cannot be filed twice.
    private static final String RECENT_UPLOADS =
            "io.github.carlos_emr.carlos.chartspace.ChartSpacePhoto2Action.recentUploads";
    private static final int MAX_RECENT_UPLOADS = 64;
    private static final Pattern UPLOAD_ID = Pattern.compile("[0-9a-f]{32}");
    /** 422: an image whose metadata could not be removed (RFC 9110 15.5.21). */
    static final int SC_UNPROCESSABLE_CONTENT = 422;

    private final transient ChartSpaceRequestValidator validator;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient ChartSpacePhotoPersister persister;

    private transient File photo;

    @Autowired
    public ChartSpacePhotoController(ChartSpaceRequestValidator validator, SecurityInfoManager securityInfoManager,
                                  ChartSpacePhotoPersister persister) {
        this.validator = validator;
        this.securityInfoManager = securityInfoManager;
        this.persister = persister;
    }

    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles == null) {
            return;
        }
        for (UploadedFile uploaded : uploadedFiles) {
            if ("photo".equals(uploaded.getInputName())) {
                try {
                    photo = PathValidationUtils.validateUploadContent(uploaded.getContent());
                } catch (SecurityException e) {
                    // Answered as a 400 by execute(); the file is not used.
                    logger.warn("Rejected an invalid ChartSpace photo upload");
                    photo = null;
                }
            }
        }
    }

    /** Test seam: the upload Struts would bind. */
    void setPhoto(File photo) {
        this.photo = photo;
    }

    @RequestMapping(path = "/encounter/chartspace/photo", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", status = 400)
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        try {
            return save(request, response);
        } finally {
            deleteUpload();
        }
    }

    private String save(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // A write: refuse every other method before any other work, GET and HEAD included.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        Optional<ChartSpaceRequestValidator.Validated> validated = validator.validatePostedRead(request, response);
        if (validated.isEmpty()) {
            return NONE;
        }
        int patient = validated.get().demographicNo();
        PatientRecordAccess.require(securityInfoManager, validated.get().loggedInInfo(), String.valueOf(patient),
                "_edoc", "w");
        if (photo == null || !photo.isFile()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (photo.length() > ChartSpacePhotoPersister.MAX_BYTES) {
            response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
            return NONE;
        }
        // A patient number no chart has: nothing is filed against it. This runs after the access
        // checks on purpose: an unauthorized caller is refused above whether or not the chart
        // exists, so the 404 cannot be used to probe for demographic numbers.
        if (!persister.patientExists(validated.get().loggedInInfo(), patient)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (!claimUpload(request)) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        Optional<ChartSpacePhotoPersister.SavedPhotoDto> saved;
        try {
            saved = persister.save(validated.get().loggedInInfo(), patient, Files.readAllBytes(photo.toPath()));
        } catch (ChartSpacePhotoPersister.MetadataNotRemovedException e) {
            // Fail closed: a photo whose location, device or time could not be removed is not filed.
            logger.warn("Refused a ChartSpace photo whose metadata could not be removed");
            response.sendError(SC_UNPROCESSABLE_CONTENT);
            return NONE;
        }
        if (saved.isEmpty()) {
            response.sendError(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
            return NONE;
        }
        // Serialize before touching the response so a failure still yields a clean error, not half a body.
        byte[] body = JSON.writeValueAsBytes(saved.get());
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getOutputStream().write(body);
        return NONE;
    }

    /**
     * Claim a browser submission before writing. A lost connection can replay the same POST
     * even while its first save is running. Keep only opaque IDs in the session, including
     * when storage throws and the outcome is unknown. Never hold the lock during I/O.
     */
    // FindSecBugs SERVLET_HEADER: the header is only an opaque replay key, used after the patient and _edoc w
    // checks. It must match [0-9a-f]{32} and is only compared for an exact repeat; a client that alters it can
    // only get its own upload refused (409) or skip the guard, which an older widget's request also does.
    @SuppressFBWarnings(value = "SERVLET_HEADER", justification = "opaque replay key checked against [0-9a-f]{32} after authorization; altering it only refuses or unguards the client's own upload")
    private static boolean claimUpload(HttpServletRequest request) {
        String id = request.getHeader("X-ChartSpace-Upload");
        if (id == null) {
            return true; // A chart already open with the older widget sends no ID.
        }
        HttpSession session = request.getSession(false);
        if (session == null || !UPLOAD_ID.matcher(id).matches()) {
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

    private void deleteUpload() {
        if (photo != null) {
            try {
                Files.deleteIfExists(photo.toPath());
            } catch (IOException e) {
                logger.warn("Could not delete a ChartSpace photo upload's temporary file");
            }
        }
    }
}
