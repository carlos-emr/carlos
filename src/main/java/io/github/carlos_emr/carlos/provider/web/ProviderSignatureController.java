/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.provider.web;

import java.io.IOException;
import java.util.Base64;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.ContentType;
import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ProviderSignatureStampService;
import io.github.carlos_emr.carlos.provider.service.ProviderTextSignatureService;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * How the signed-in provider signs: with a text, and with a picture that is uploaded or drawn on the page of the
 * preferences.
 *
 * <p>The script of that page, {@code js/providerSignatureStamp.js}, reads the reason of a refused picture from an
 * answer with status 200.</p>
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
public class ProviderSignatureController {

    private static final Set<String> PICTURES = Set.of("image/png", "image/jpeg", "image/gif");
    /** A larger file is refused with status 400; up to this size the answer names the reason. */
    private static final int MAX_UPLOAD_BYTES = 2 * 1024 * 1024;

    private final ProviderTextSignatureService texts;
    private final ProviderSignatureStampService stamps;

    public ProviderSignatureController(ProviderTextSignatureService texts, ProviderSignatureStampService stamps) {
        this.texts = texts;
        this.stamps = stamps;
    }

    @GetMapping("/provider/ViewEditSignature")
    public String edit(LoggedInInfo user, Model model) {
        String stored = texts.find(user.getLoggedInProviderNo());
        return form(stored != null, stored, model);
    }

    /** A text that is too long comes back on the form, so that the provider can shorten it. */
    @PostMapping("/EnterSignature")
    public String save(@RequestParam(required = false) String signature, LoggedInInfo user, Model model,
            HttpServletResponse response) {
        String providerNo = user.getLoggedInProviderNo();
        if (!ProviderExt.signatureFits(signature)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            model.addAttribute("tooLong", true);
            return form(texts.find(providerNo) != null, signature, model);
        }
        texts.save(providerNo, signature);
        model.addAttribute("signature", signature);
        return "provider/providerSignature";
    }

    private static String form(boolean stored, String signature, Model model) {
        model.addAttribute("stored", stored);
        model.addAttribute("signature", signature);
        return "provider/editSignature";
    }

    @PostMapping("/provider/providerSignatureStampUpload")
    public void uploadStamp(@RequestParam(required = false) MultipartFile image, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (image == null) {
            refuse(response, "No file selected");
            return;
        }
        if (!ContentType.isOneOf(image.getContentType(), PICTURES) || image.getSize() > MAX_UPLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        try {
            PathValidationUtils.validateStrictFileName(image.getOriginalFilename());
        } catch (FileValidationException refused) {
            refuse(response, "Invalid filename");
            return;
        }
        if (image.getSize() > ProviderSignatureStampService.MAX_BYTES) {
            refuse(response, "File too large");
            return;
        }
        store(image.getBytes(), "Invalid image file", "Upload failed", user, request, response);
    }

    /** Stores what was drawn on the page. The script sends a data address or only its Base64 text. */
    @PostMapping("/provider/providerSignatureStampSaveDrawn")
    public void saveDrawnStamp(@RequestParam(defaultValue = "") String signatureData, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (signatureData.isEmpty()) {
            refuse(response, "No signature data");
            return;
        }
        byte[] content;
        try {
            content = Base64.getDecoder().decode(signatureData.substring(signatureData.indexOf(',') + 1));
        } catch (IllegalArgumentException refused) {
            refuse(response, "Invalid signature data");
            return;
        }
        if (content.length > ProviderSignatureStampService.MAX_BYTES) {
            refuse(response, "Signature data too large");
            return;
        }
        store(content, "Invalid image data", "Save failed", user, request, response);
    }

    @PostMapping("/provider/providerSignatureStampDelete")
    public void deleteStamp(LoggedInInfo user, HttpServletResponse response) throws IOException {
        String providerNo = stampOwner(user);
        try {
            stamps.delete(providerNo);
        } catch (IOException | DataAccessException failure) {
            log("deleted", failure);
            refuse(response, "Delete failed");
            return;
        }
        JsonResponseWriter.write(response, new Done(true));
    }

    private void store(byte[] content, String noPicture, String failed, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        String providerNo = stampOwner(user);
        try {
            if (!stamps.store(providerNo, content)) {
                refuse(response, noPicture);
                return;
            }
        } catch (DataAccessException failure) {
            log("stored", failure);
            refuse(response, "Could not save signature preference");
            return;
        } catch (IOException failure) {
            log("stored", failure);
            refuse(response, failed);
            return;
        }
        JsonResponseWriter.write(response, new Stored(true, request.getContextPath() + "/provider/providerSignatureImage"));
    }

    /** The number names the file of the picture. */
    private static String stampOwner(LoggedInInfo user) {
        String providerNo = user.getLoggedInProviderNo();
        if (!providerNo.matches("[0-9]+")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return providerNo;
    }

    private static void log(String action, Exception failure) {
        MiscUtils.getLogger().error("A signature picture was not {}: {}", action, LogSafe.exceptionTrace(failure));
    }

    private static void refuse(HttpServletResponse response, String reason) throws IOException {
        JsonResponseWriter.write(response, new Refused(false, reason));
    }

    private record Done(boolean success) {
    }

    private record Stored(boolean success, String imageUrl) {
    }

    private record Refused(boolean success, String error) {
    }
}
