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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ClientAbort;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * The picture with which a provider signs. The preferences and the editor of eForms show the one of the provider who is signed
 * in. Prescriptions, consultations and eForms name the provider whose picture they need.
 *
 * <p>An {@code <img>} shows the answer, so a refusal has no content. A provider without a picture is no fault: 204.</p>
 *
 * @since 2026-03-13
 */
@Controller
public class ProviderSignatureImageController {

    private static final String READ = SecurityInfoManager.READ;
    private static final String WRITE = SecurityInfoManager.WRITE;

    private final SecurityInfoManager rights;

    public ProviderSignatureImageController(SecurityInfoManager rights) {
        this.rights = rights;
    }

    @GetMapping("/provider/providerSignatureImage")
    @RequiresSignIn("which right it needs depends on the request: _rx, _con, _eform, _pref or _admin.eform")
    public void show(@RequestParam(name = "providerNo", required = false) String asked, LoggedInInfo user,
            HttpServletResponse response) {
        String own = user.getLoggedInProviderNo();
        boolean named = StringUtils.isNotBlank(asked);
        String providerNo = named ? asked.trim() : own;
        if (!isNumber(own) || !isNumber(providerNo)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        if (!mayRead(user, providerNo.equals(own), named)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        // A provider without a picture may add one in this session, so that answer must not be kept either.
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        response.setDateHeader("Expires", 0);
        send(UserProperty.CONSULT_SIGNATURE_PREFIX + providerNo + ".png", response);
    }

    private static boolean isNumber(String providerNo) {
        return providerNo != null && providerNo.matches("[0-9]+");
    }

    /** The number of the provider is needed for a clinical page; without it only the preferences and the editor ask. */
    private boolean mayRead(LoggedInInfo user, boolean ownPicture, boolean named) {
        if (named && (may(user, "_rx", READ) || may(user, "_con", READ) || may(user, "_con", WRITE)
                || may(user, "_eform", READ))) {
            return true;
        }
        if (ownPicture && !may(user, "_pref", READ) && !may(user, "_admin.eform", READ) && !may(user, "_admin.eform", WRITE)) {
            throw new SecurityException("missing required sec object (_pref, _rx, _con, or _eform)");
        }
        return ownPicture;
    }

    private boolean may(LoggedInInfo user, String object, String level) {
        return rights.hasPrivilege(user, object, level, null);
    }

    private static void send(String name, HttpServletResponse response) {
        File directory;
        try {
            directory = PathValidationUtils.resolveConfiguredDirectory(
                    CarlosProperties.getInstance().getEformImageDirectory(), "EFORM_IMAGES_DIR");
        } catch (SecurityException refused) {
            MiscUtils.getLogger().warn("The directory for the pictures of eForms cannot be used: {}", LogSafe.exceptionTrace(refused));
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        byte[] picture;
        try {
            picture = Files.readAllBytes(PathValidationUtils.validatePath(name, directory).toPath());
        } catch (NoSuchFileException none) {
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        } catch (IOException failure) {
            fail(failure, response);
            return;
        }
        response.setContentType("image/png");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Content-Disposition", "inline; filename=\"" + name + "\"");
        try {
            response.getOutputStream().write(picture);
        } catch (IOException failure) {
            // A clinical page may close before the picture has arrived.
            if (!ClientAbort.isClientAbort(failure)) {
                fail(failure, response);
            }
        }
    }

    private static void fail(IOException failure, HttpServletResponse response) {
        MiscUtils.getLogger().error("The picture of a signature was not sent: {}", LogSafe.exceptionTrace(failure));
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
    }
}
