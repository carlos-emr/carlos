/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.hospitalReportManager.xsd.ReportsReceived;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.ReportsReceived.OBRContent;
import java.io.File;
import java.util.Calendar;
import java.util.HashMap;

/**
 * Minimal Tier B ABI stub for {@code ReadHRMFile} awaiting Track 2 Batch 9b clean-room implementation.
 *
 * @since 2026-12-20
 */
public class ReadHRMFile {
    private static UnsupportedOperationException pending() {
        return new UnsupportedOperationException("Clean-Room v2 Track 2 pending batch-9b implementation");
    }

    public ReadHRMFile(String hrmFile) {
        throw pending();
    }

    public ReadHRMFile(String hrmFile, File mediaSpoolDirectory) {
        throw pending();
    }

    public void discardMediaFiles() {
        throw pending();
    }

    public HashMap<String, String> getReportAuthorPhysician(int r) {
        throw pending();
    }

    public HashMap<String, Object> getReportContent(int r) {
        throw pending();
    }

    public HashMap<String, Calendar> getReportDates(int r) {
        throw pending();
    }

    public File getReportMediaFile(int r) {
        throw pending();
    }

    public OBRContent getReportOBRContent(int r, int o) {
        throw pending();
    }

    public int getReportOBRContentTotal(int r) {
        throw pending();
    }

    public Calendar getReportOBRObservationDateTime(int r, int o) {
        throw pending();
    }

    public HashMap<String, String> getReportOBRStrings(int r, int o) {
        throw pending();
    }

    public HashMap<String, String> getReportStrings(int r) {
        throw pending();
    }

    public ReportsReceived getReportsReceived(int r) {
        throw pending();
    }

    public int getReportsReceivedTotal() {
        throw pending();
    }

    public String getTransactionMessageUniqueID(int r) {
        throw pending();
    }

    public boolean isUnreadable() {
        throw pending();
    }
}
