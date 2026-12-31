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
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.web;

import io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsUploadImportCommand;

/**
 * The options of an import. Provider names are matched and no date is shifted unless the request says so.
 *
 * @param uploadId String the finished upload
 * @param providerNo String the provider who receives what names none
 * @param programId Integer the program of the patients
 * @param facilityId Integer the facility of the patients
 * @param sourceNamespace String the clinic the file comes from
 * @param sourceProfile String the format of the file
 * @param mergeExisting boolean whether patients who exist are completed
 * @param dryRun boolean whether the file is only checked
 * @param matchProviderNames Boolean whether providers are found by their names
 * @param timeshiftInDays Integer the days by which all dates move
 * @param courseId Integer the course a teaching import belongs to
 * @param synthetic boolean whether the patients are made up
 * @since 2026-12-31
 */
public record CdsImportSubmitForm(String uploadId, String providerNo, Integer programId, Integer facilityId,
        String sourceNamespace, String sourceProfile, boolean mergeExisting, boolean dryRun,
        Boolean matchProviderNames, Integer timeshiftInDays, Integer courseId, boolean synthetic) {
    public CdsImportSubmitForm {
        matchProviderNames = matchProviderNames == null || matchProviderNames;
        timeshiftInDays = timeshiftInDays == null ? 0 : timeshiftInDays;
    }

    CdsUploadImportCommand command() {
        return new CdsUploadImportCommand(uploadId, providerNo, programId, facilityId, sourceNamespace,
                sourceProfile, mergeExisting, dryRun, matchProviderNames, timeshiftInDays, courseId, synthetic);
    }

    @Override
    public String toString() {
        return "CdsImportSubmitForm[protected]";
    }
}
