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
import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * Clean-room JAXB/JSON REST transfer object for importing Ontario Telemedicine Network (OTN)
 * eConsult documents via {@code /consults/importEconsult}.
 *
 * <p>Preserves exact public ABI, default {@code docDescription}
 * ({@value #DEFAULT_DOC_DESCRIPTION}), and {@link Date} {@code importDate} shape for
 * {@code RestTransferObjectDateShapeContractUnitTest} and {@code jaxb-moxy-baseline.json}.
 * {@link #toString()} strictly omits binary contents and file names.</p>
 *
 * @since 2026-12-21
 */
@XmlRootElement
public class OtnEconsult implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Default document description matching JAXB baseline contract. */
    public static final String DEFAULT_DOC_DESCRIPTION = "OTN eConsult Consultation";

    private static final DocumentType DOC_TYPE = DocumentType.ECONSULT;
    private static final char DOC_TYPE_CODE = 'A';

    private String contentType;
    private Integer demographicNo;
    private String fileName;
    private byte[] contents;
    private Date importDate;
    private Integer consultId;
    private String docDescription = DEFAULT_DOC_DESCRIPTION;

    public OtnEconsult() {
        // Required by JAXB/Jackson
    }

    public static DocumentType getDoctype() {
        return DOC_TYPE;
    }

    public static char getDoctypecode() {
        return DOC_TYPE_CODE;
    }

    public Integer getConsultId() {
        return consultId;
    }

    public byte[] getContents() {
        return contents == null ? null : contents.clone();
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
        return importDate == null ? null : new Date(importDate.getTime());
    }

    public void setConsultId(Integer consultId) {
        this.consultId = consultId;
    }

    public void setContents(byte[] contents) {
        this.contents = contents == null ? null : contents.clone();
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
        this.importDate = importDate == null ? null : new Date(importDate.getTime());
    }

    @Override
    public String toString() {
        return "OtnEconsult{consultId=" + consultId
                + ", contentType='" + contentType + '\''
                + ", hasContents=" + (contents != null && contents.length > 0)
                + '}';
    }
}
