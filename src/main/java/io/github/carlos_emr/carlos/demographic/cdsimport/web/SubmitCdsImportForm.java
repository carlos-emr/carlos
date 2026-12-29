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

/**
 * The fields of a request to {@link SubmitCdsImportController}.
 *
 * @since 2026-12-29
 */
public class SubmitCdsImportForm {

    private String uploadId;
    private String providerNo;
    private String sourceNamespace;
    private String sourceProfile;
    private Integer programId;
    private Integer facilityId;
    private Integer courseId;
    private boolean mergeExisting;
    private boolean dryRun;
    private boolean synthetic;
    private boolean matchProviderNames = true;
    private Integer timeshiftInDays = 0;

    public void setUploadId(String value) {
        uploadId = value;
    }

    public void setProviderNo(String value) {
        providerNo = value;
    }

    public void setProgramId(Integer value) {
        programId = value;
    }

    public void setFacilityId(Integer value) {
        facilityId = value;
    }

    public void setSourceNamespace(String value) {
        sourceNamespace = value;
    }

    public void setSourceProfile(String value) {
        sourceProfile = value;
    }

    public void setMergeExisting(boolean value) {
        mergeExisting = value;
    }

    public void setDryRun(boolean value) {
        dryRun = value;
    }

    public void setMatchProviderNames(boolean value) {
        matchProviderNames = value;
    }

    public void setTimeshiftInDays(Integer value) {
        if (value != null) {
            timeshiftInDays = value;
        }
    }

    public void setCourseId(Integer value) {
        courseId = value;
    }

    public void setSynthetic(boolean value) {
        synthetic = value;
    }

    public Integer getCourseId() {
        return courseId;
    }

    public boolean isDryRun() {
        return dryRun;
    }

    public Integer getFacilityId() {
        return facilityId;
    }

    public boolean isMatchProviderNames() {
        return matchProviderNames;
    }

    public boolean isMergeExisting() {
        return mergeExisting;
    }

    public Integer getProgramId() {
        return programId;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public String getSourceNamespace() {
        return sourceNamespace;
    }

    public String getSourceProfile() {
        return sourceProfile;
    }

    public boolean isSynthetic() {
        return synthetic;
    }

    public Integer getTimeshiftInDays() {
        return timeshiftInDays;
    }

    public String getUploadId() {
        return uploadId;
    }
}
