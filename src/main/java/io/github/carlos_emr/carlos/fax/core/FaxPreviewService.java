/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Split off from FaxController.java.
 */
package io.github.carlos_emr.carlos.fax.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Finds a queued fax for a user who wants to look at it, and shows its pages.
 *
 * @since 2026-12-31
 */
@Service
public class FaxPreviewService {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final SecurityInfoManager rights;
    private final FaxManager faxes;

    public FaxPreviewService(SecurityInfoManager rights, FaxManager faxes) {
        this.rights = rights;
        this.faxes = faxes;
    }

    /**
     * @return empty if there is no such fax
     * @throws SecurityException if the user has no right to faxes, or no access to the patient of this one
     */
    public Optional<FaxJob> find(LoggedInInfo user, int id) {
        if (!rights.hasPrivilege(user, "_fax", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_fax)");
        }
        FaxJob fax = faxes.getFaxJob(user, id);
        // The number 0 marks a fax of a document that no patient is linked to.
        if (fax != null && fax.getDemographicNo() != null && fax.getDemographicNo() > 0
                && !rights.isAllowedAccessToPatientRecord(user, fax.getDemographicNo())) {
            LOGGER.warn("The provider {} may not look at the fax {}", LogSafe.sanitize(user.getLoggedInProviderNo()), id);
            throw new SecurityException("no access to the patient of this fax");
        }
        return Optional.ofNullable(fax);
    }

    /**
     * One page of a fax as a PNG picture.
     *
     * @param file the file of a fax the user may look at
     * @return empty if there is no such file or page
     * @throws SecurityException if the user has no right to documents ({@code _edoc})
     */
    public Optional<Path> picture(LoggedInInfo user, String file, int page) {
        return StringUtils.isEmpty(file) ? Optional.empty() : Optional.ofNullable(faxes.getFaxPreviewImage(user, file, page));
    }

    /** Sends a file of a fax to be shown in the page, not saved. */
    public static void write(HttpServletResponse response, Path file, String type) throws IOException {
        try (InputStream content = Files.newInputStream(file)) {
            response.setHeader("Cache-Control", "no-store");
            response.setContentType(type);
            response.setHeader("Content-Disposition",
                    ContentDispositionHeader.inline(file.getFileName().toString(), "fax"));
            content.transferTo(response.getOutputStream());
        }
    }
}
