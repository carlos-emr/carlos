/*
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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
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
 */
package io.github.carlos_emr.carlos.admin.web;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Path;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.admin.service.BackupFileLoader;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.StoredFileDownload;
import io.github.carlos_emr.carlos.utility.StoredFileDownload.OpenFile;

/**
 * Administration &gt; Database/Document Download: the backups in the directory {@code backup_path}.
 *
 * @since 2026-04-13
 */
@Controller
@RequiresPrivilege({"_admin", "_admin.backup"})
public class BackupDownloadController {

    private final BackupFileLoader backups;

    public BackupDownloadController(BackupFileLoader backups) {
        this.backups = backups;
    }

    @GetMapping("/admin/ViewAdminBackupDownload")
    public String show(Model model) {
        model.addAttribute("backups", backups.list());
        return "admin/adminbackupdownload";
    }

    /** Sends one of the files that the page lists. The audit log names whoever asks, also for a file that is gone. */
    @GetMapping("/servlet/BackupDownload")
    public void send(@RequestParam String filename, LoggedInInfo user, HttpServletRequest request,
                     HttpServletResponse response) throws IOException {
        if (!backups.isConfigured()) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Backup storage is not configured.");
            return;
        }
        Path file;
        try {
            file = backups.locate(filename);
        } catch (FileValidationException _) {
            // A name that no backup can have is a mistake in the request, not a refused right.
            MiscUtils.getLogger().warn("Refused the name of a backup, asked for from {}",
                    LogSafe.sanitize(request.getRemoteAddr()));
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid filename parameter.");
            return;
        }
        LogAction.addLogSynchronous(user, "BackupDownload", "Authorized download requested: " + filename);
        try (OpenFile backup = backups.open(file)) {
            response.setHeader("Cache-Control", "no-store");
            StoredFileDownload.send(response, backup);
        }
    }

    @ExceptionHandler
    public void reportMissing(FileNotFoundException missing, HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND, "Download file not found.");
    }
}
