/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.commn.model;

import io.github.carlos_emr.carlos.commn.model.converter.EmailAttachmentDocumentTypeConverter;
import jakarta.persistence.*;

import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;

@Entity
@org.hibernate.annotations.DynamicUpdate // Keep legacy fallback values out of unrelated writes.
@Table(name = "emailAttachment")
public class EmailAttachment extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    private String fileName;

    private String filePath;

    @Convert(converter = EmailAttachmentDocumentTypeConverter.class)
    private DocumentType documentType;

    private int documentId;

    @Transient
    private long fileSize;

    @Transient
    private String previewToken;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "logId")
    private EmailLog emailLog;

    public EmailAttachment() {
    }

    public EmailAttachment(String fileName, String filePath, DocumentType documentType, int documentId) {
        this.fileName = fileName;
        this.filePath = filePath;
        this.documentType = documentType;
        this.documentId = documentId;
    }

    public EmailAttachment(String fileName, String filePath, DocumentType documentType, int documentId, long fileSize) {
        this.fileName = fileName;
        this.filePath = filePath;
        this.documentType = documentType;
        this.documentId = documentId;
        this.fileSize = fileSize;
    }

    public EmailAttachment(EmailLog emailLog, String fileName, String filePath, DocumentType documentType, Integer documentId) {
        this.emailLog = emailLog;
        this.fileName = fileName;
        this.filePath = filePath;
        this.documentType = documentType;
        this.documentId = documentId;
    }

    public Integer getId() {
        return id;
    }

    public EmailLog getEmailLog() {
        return emailLog;
    }

    public void setEmailLog(EmailLog emailLog) {
        this.emailLog = emailLog;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public DocumentType getDocumentType() {
        return documentType;
    }

    public void setDocumentType(DocumentType documentType) {
        this.documentType = documentType;
    }

    public int getDocumentId() {
        return documentId;
    }

    public void setDocumentId(int documentId) {
        this.documentId = documentId;
    }

    public long getFileSize() {
        return fileSize;
    }

    public void setFileSize(long fileSize) {
        this.fileSize = fileSize;
    }

    public String getPreviewToken() {
        return previewToken;
    }

    public void setPreviewToken(String previewToken) {
        this.previewToken = previewToken;
    }
}
