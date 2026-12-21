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
package io.github.carlos_emr.carlos.webserv.rest.to.model;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao.DocumentType;
import jakarta.xml.bind.annotation.XmlRootElement;
import java.io.Serializable;
import java.util.Date;

/**
 * Minimal Tier B ABI stub for {@code OtnEconsult} awaiting Track 2 Batch 11b.
 *
 * @since 2026-12-21
 */
@XmlRootElement
public class OtnEconsult implements Serializable {
    private static final long serialVersionUID = 1L;

    private String contentType;
    private Integer demographicNo;
    private String fileName;
    private byte[] contents;
    private Date importDate;
    private Integer consultId;
    private String docDescription;

    public OtnEconsult() {
    }

    public static DocumentType getDoctype() {
        throw new UnsupportedOperationException("Clean-Room v2 Track 2 pending batch-11b implementation");
    }

    public static char getDoctypecode() {
        throw new UnsupportedOperationException("Clean-Room v2 Track 2 pending batch-11b implementation");
    }

    public Integer getConsultId() {
        return consultId;
    }

    public byte[] getContents() {
        return contents;
    }

    public String getContentType() {
        return contentType;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public String getDocDescription() {
        return docDescription;
    }

    public String getFileName() {
        return fileName;
    }

    public Date getImportDate() {
        return importDate;
    }

    public void setConsultId(Integer consultId) {
        this.consultId = consultId;
    }

    public void setContents(byte[] contents) {
        this.contents = contents;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    public void setDocDescription(String docDescription) {
        this.docDescription = docDescription;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public void setImportDate(Date importDate) {
        this.importDate = importDate;
    }
}
