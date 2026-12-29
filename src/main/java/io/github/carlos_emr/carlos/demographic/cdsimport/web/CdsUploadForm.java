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
 * The fields of a request to {@link CdsUploadController}.
 *
 * @since 2026-12-29
 */
public class CdsUploadForm {

    private String operation;
    private String uploadId;
    private String fileName;
    private String sha256;
    private Long expectedBytes = 0L;
    private Long offset = 0L;
    private Integer bytes = 0;

    public void setOperation(String value) {
        operation = value;
    }

    public void setUploadId(String value) {
        uploadId = value;
    }

    public void setFileName(String value) {
        fileName = value;
    }

    public void setExpectedBytes(Long value) {
        if (value != null) {
            expectedBytes = value;
        }
    }

    public void setOffset(Long value) {
        if (value != null) {
            offset = value;
        }
    }

    public void setBytes(Integer value) {
        if (value != null) {
            bytes = value;
        }
    }

    public void setSha256(String value) {
        sha256 = value;
    }

    public Integer getBytes() {
        return bytes;
    }

    public Long getExpectedBytes() {
        return expectedBytes;
    }

    public String getFileName() {
        return fileName;
    }

    public Long getOffset() {
        return offset;
    }

    public String getOperation() {
        return operation;
    }

    public String getSha256() {
        return sha256;
    }

    public String getUploadId() {
        return uploadId;
    }
}
