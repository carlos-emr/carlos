/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import jakarta.servlet.http.HttpSession;
import java.io.File;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.dto.OnMohFileEntryDto;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnEdtFolder;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFileTransferService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFilesViewModel;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.WebUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * View-model assembler for {@code /WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp}.
 *
 * @since 2026-12-18
 */
@Service
public class OnMohFilesViewModelAssembler {

    private static final Logger logger = MiscUtils.getLogger();
    private static final DateTimeFormatter FILE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final OnMohFileTransferService transferService;

    @Autowired
    public OnMohFilesViewModelAssembler(OnMohFileTransferService transferService) {
        this.transferService = transferService;
    }

    /**
     * Assembles the view model for {@code folder}, optionally performing a POST-authorized ZIP
     * extraction before listing the directory.
     *
     * @param folder OnEdtFolder resolved folder (defaults to {@link OnEdtFolder#INBOX} if null)
     * @param unzipFile String filename to extract when {@code allowUnzip} is true
     * @param allowUnzip boolean true only when POST unzip was validated by the action
     * @param locale Locale for operator status messages
     * @param session HttpSession session for recording unzip info messages (may be null)
     * @return OnMohFilesViewModel immutable view model for the MOH files JSP
     */
    public OnMohFilesViewModel assemble(
            OnEdtFolder folder,
            String unzipFile,
            boolean allowUnzip,
            Locale locale,
            HttpSession session) {
        OnEdtFolder effectiveFolder = folder != null ? folder : OnEdtFolder.INBOX;
        String projectHome = StringUtils.defaultString(CarlosProperties.getInstance().getProperty("project_home"));
        String folderPath = effectiveFolder.resolveConfiguredPath();

        if (folderPath == null || folderPath.isBlank()) {
            logger.error("MOH folder property {} is not configured", effectiveFolder.propertyKey());
            return buildViewModel(effectiveFolder, List.of(), projectHome, "");
        }

        String unzipMessage = "";
        if (allowUnzip && unzipFile != null && !unzipFile.isBlank()) {
            OnMohFileTransferService.UnzipResult unzipResult =
                    transferService.unzipArchive(folderPath, unzipFile, locale);
            if (unzipResult.infoMessage() != null && session != null) {
                WebUtils.addInfoMessage(session, unzipResult.infoMessage());
            }
            if (unzipResult.statusMessage() != null) {
                unzipMessage = unzipResult.statusMessage();
            }
        }

        List<File> rawFiles = transferService.listFolderFiles(folderPath);
        DateTimeFormatter formatter = FILE_DATE_FORMAT.withZone(ZoneId.systemDefault());
        List<OnMohFileEntryDto> entries = new ArrayList<>(rawFiles.size());
        for (File file : rawFiles) {
            String name = file.getName();
            String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8);
            String date = formatter.format(Instant.ofEpochMilli(file.lastModified()));
            String entryUnzipMsg = (!unzipMessage.isEmpty() && name.equals(unzipFile)) ? unzipMessage : "";
            entries.add(new OnMohFileEntryDto(name, encoded, date, entryUnzipMsg));
        }

        return buildViewModel(effectiveFolder, entries, projectHome, unzipMessage);
    }

    private static OnMohFilesViewModel buildViewModel(
            OnEdtFolder folder,
            List<OnMohFileEntryDto> entries,
            String projectHome,
            String unzipMessage) {
        return new OnMohFilesViewModel(
                folder.name(),
                folder == OnEdtFolder.INBOX,
                folder == OnEdtFolder.ARCHIVE,
                folder == OnEdtFolder.OUTBOX,
                folder == OnEdtFolder.SENT,
                folder.providesAccessToFiles(),
                entries,
                projectHome,
                unzipMessage);
    }
}
