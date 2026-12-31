/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import java.io.File;
import java.io.IOException;

import ca.ontario.health.edt.DownloadData;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * The folder for the files that are fetched from the Ministry (ONEDT_INBOX).
 *
 * @since 2026-12-29
 */
final class Inbox {

    private Inbox() {
    }

    /**
     * Saves a ministry file in the inbox. Returns what the user has to know when the inbox already held
     * a different file of that name, otherwise {@code null}.
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    static String save(DownloadData file, PageMessages messages) throws IOException {
        File inboxDir = PathValidationUtils.validateConfiguredDirectory(
                CarlosProperties.getInstance().getProperty("ONEDT_INBOX"), "ONEDT_INBOX");
        // Keep the ministry filename as delivered (bare description). Ontario MOH consumers parse it
        // positionally — OnMohLReportController selects its stylesheet on substring(2,4)=="OU",
        // BillingDocumentErrorReportUploadController dispatches on startsWith("L") — so a <resourceID>_
        // prefix silently breaks both. validatePath re-confines the name to inboxDir and strips traversal.
        String name = PathValidationUtils.validatePath(file.getDescription(), inboxDir).getName();
        String saved = MohFileStore.storeDownload(file.getContent(), name, inboxDir);
        return saved.equals(name) ? null
                : messages.text("resourceAction.download.nameTaken", name, saved);
    }
}
