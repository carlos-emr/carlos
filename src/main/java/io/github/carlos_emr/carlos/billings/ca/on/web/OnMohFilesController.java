/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohFilesViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFileTransferService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFileTransferService.TransferOutcome;
import io.github.carlos_emr.carlos.billings.ca.on.support.OnEdtFolder;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.WebUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The files that are exchanged with the Ministry of Health: the list of one folder, the download of a file, moving
 * files to the archive and unpacking a ZIP file. A write answers with a redirect to the list; what it has to say waits
 * in the session, from which the list takes it.
 *
 * @since 2026-12-19
 */
@Controller
@RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
public class OnMohFilesController {

    /** Request attribute storing the immutable {@code OnMohFilesViewModel}. */
    public static final String VIEW_MODEL_ATTR = "mohFilesViewModel";

    /** Request attribute storing the resolved ISO language code for {@code <html lang>}. */
    public static final String PAGE_LANG_ATTR = "pageLang";

    private static final String LIST = "/billing/CA/ON/moveMOHFiles";

    private final OnMohFileTransferService files;
    private final OnMohFilesViewModelAssembler pages;

    public OnMohFilesController(OnMohFileTransferService files, OnMohFilesViewModelAssembler pages) {
        this.files = files;
        this.pages = pages;
    }

    /** @param folder the folder to show; without one the inbox */
    @GetMapping(value = LIST, params = {"!download", "!mohFile", "!unzipfile"})
    public String show(@RequestParam(required = false) String folder, Locale locale, HttpServletRequest request,
            Model model) {
        HttpSession session = request.getSession();
        OnEdtFolder shown = OnEdtFolder.INBOX;
        if (StringUtils.isNotBlank(folder)) {
            Optional<OnEdtFolder> named = OnEdtFolder.parse(folder);
            if (named.isEmpty()) {
                addError(session, locale, "billing.moveMohFiles.error.invalidFolder");
            }
            shown = named.orElse(OnEdtFolder.INBOX);
        }
        model.addAttribute(VIEW_MODEL_ATTR, pages.assemble(shown, locale, session));
        model.addAttribute(PAGE_LANG_ATTR, locale.getLanguage());
        return "billing/CA/ON/viewMOHFiles";
    }

    /** Sends one file of the inbox or the archive; without a folder it is one of the inbox. */
    @GetMapping("/billing/CA/ON/MOHFilesDownload")
    public void download(@RequestParam(required = false) String folder, @RequestParam(required = false) String download,
            LoggedInInfo user, HttpServletResponse response) throws IOException {
        OnEdtFolder source = StringUtils.isBlank(folder) ? OnEdtFolder.INBOX : OnEdtFolder.parse(folder).orElse(null);
        files.downloadFile(source, download, user, response);
    }

    @PostMapping("/billing/CA/ON/MOHFilesArchive")
    public String archive(@RequestParam(required = false) String folder,
            @RequestParam(required = false) List<String> mohFile, Locale locale, HttpServletRequest request) {
        HttpSession session = request.getSession();
        Optional<OnEdtFolder> source = folderToChange(folder, session, locale);
        if (source.isEmpty()) {
            return list(OnEdtFolder.INBOX);
        }
        List<String> names = mohFile == null ? List.of() : mohFile.stream().filter(StringUtils::isNotBlank).toList();
        if (names.isEmpty()) {
            addError(session, locale, "billing.moveMohFiles.error.fileRequired");
        } else {
            keepForTheList(files.archiveFiles(source.get(), names, locale), session);
        }
        return list(source.get());
    }

    @PostMapping("/billing/CA/ON/MOHFilesUnzip")
    public String unzip(@RequestParam(required = false) String folder,
            @RequestParam(required = false) String unzipfile, Locale locale, HttpServletRequest request) {
        HttpSession session = request.getSession();
        Optional<OnEdtFolder> source = folderToChange(folder, session, locale);
        if (source.isEmpty()) {
            return list(OnEdtFolder.INBOX);
        }
        if (StringUtils.isBlank(unzipfile)) {
            addError(session, locale, "billing.moveMohFiles.error.fileRequired");
        } else {
            keepForTheList(files.unzipFile(source.get(), unzipfile, locale), session);
        }
        return list(source.get());
    }

    /** The folder whose files are to be changed. Unlike the list, a write never takes the inbox for a missing one. */
    private static Optional<OnEdtFolder> folderToChange(String folder, HttpSession session, Locale locale) {
        Optional<OnEdtFolder> named = OnEdtFolder.parse(folder);
        if (named.isEmpty()) {
            addError(session, locale, StringUtils.isBlank(folder)
                    ? "billing.moveMohFiles.error.folderRequired" : "billing.moveMohFiles.error.invalidFolder");
        }
        return named;
    }

    private static void keepForTheList(TransferOutcome outcome, HttpSession session) {
        outcome.errorMessages().forEach(message -> WebUtils.addErrorMessage(session, message));
        outcome.infoMessages().forEach(message -> WebUtils.addInfoMessage(session, message));
    }

    private static void addError(HttpSession session, Locale locale, String key) {
        WebUtils.addErrorMessage(session, OnMohFileTransferService.formatLocalized(locale, key));
    }

    private static String list(OnEdtFolder folder) {
        return "redirect:" + LocalAddress.of(LIST).with("folder", folder.folderCode());
    }

}
