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
 * The fields of a request to {@link CdsImportStatusController}.
 *
 * @since 2026-12-29
 */
public class CdsImportStatusForm {

    private String section = "job";
    private String runId;
    private String uploadId;
    private String afterKey = "";
    private Long afterId = 0L;
    private Integer limit = 50;

    public void setSection(String value) {
        section = value;
    }

    public void setRunId(String value) {
        runId = value;
    }

    public void setUploadId(String value) {
        uploadId = value;
    }

    public void setAfterKey(String value) {
        afterKey = value;
    }

    public void setAfterId(Long value) {
        if (value != null) {
            afterId = value;
        }
    }

    public void setLimit(Integer value) {
        if (value != null) {
            limit = value;
        }
    }

    public Long getAfterId() {
        return afterId;
    }

    public String getAfterKey() {
        return afterKey;
    }

    public Integer getLimit() {
        return limit;
    }

    public String getRunId() {
        return runId;
    }

    public String getSection() {
        return section;
    }

    public String getUploadId() {
        return uploadId;
    }
}
