/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.commn.model;

import io.github.carlos_emr.carlos.utility.TimeOfDay;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;

@Entity
@Table(name = "messagetbl")
public class MessageTbl extends AbstractModel<Integer> {

    /**
     * The most bytes the {@code pdfattachment} column holds: it is a {@code MEDIUMBLOB}, 16,777,215 bytes, since
     * migration {@code V1.0.59.8} (it was a {@code BLOB} of 65,535 bytes, which held one chart PDF and cut a second off
     * in the middle). MariaDB cuts anything longer off without a word when {@code sql_mode} is not strict, which it is
     * not on a packaged install. The text of the chart PDFs of a message (the {@code <PDF>} records, which hold each
     * PDF as base64) is held to it where it is attached and where it is stored, so that a message never goes out with
     * a PDF cut in two. A PDF with its fonts embedded is some 40 KB, 55 KB as base64. Change it only with the column.
     */
    public static final int PDF_ATTACHMENT_MAX_BYTES = 16_777_215;

    /**
     * Whether the chart PDF records of a message fit the {@code pdfattachment} column, measured as they are stored
     * (UTF-8). The Messenger quotes records before it stores them, so records that are only staged are judged with
     * {@code MessageDeliveryService.pdfRecordsFit} instead.
     *
     * @param pdfRecords the records as stored, or {@code null} when the message carries none
     * @return {@code true} for no records, or records of at most {@link #PDF_ATTACHMENT_MAX_BYTES} bytes
     */
    public static boolean pdfAttachmentFits(String pdfRecords) {
        return pdfRecords == null || pdfRecords.getBytes(StandardCharsets.UTF_8).length <= PDF_ATTACHMENT_MAX_BYTES;
    }

    /**
     * The most characters the {@code thesubject} column holds: it is a utf8mb4 {@code VARCHAR(128)}, which counts
     * Unicode code points, so a character outside the Basic Multilingual Plane (an emoji) is one character here and
     * two Java chars. MariaDB cuts a longer subject off without a word when {@code sql_mode} is not strict, which it
     * is not on a packaged install, so a subject is held to this where it is written. Change it
     * only with the column.
     */
    public static final int SUBJECT_MAX_LENGTH = 128;

    /**
     * Whether a subject, as it is stored, fits the {@code thesubject} column.
     *
     * @param subject the subject as stored (the Messenger trims it first), or {@code null}
     * @return {@code true} for {@code null} or a subject of at most {@link #SUBJECT_MAX_LENGTH} code points
     */
    public static boolean subjectFits(String subject) {
        return subject == null || subject.codePointCount(0, subject.length()) <= SUBJECT_MAX_LENGTH;
    }

    /**
     * A subject CARLOS builds itself ("Re:" or "Fwd:" before a stored subject) cut to what the column holds, never
     * inside a surrogate pair. The cut subject is shown in the compose box, where the user sees and can change it;
     * text the user typed is refused instead, never cut.
     *
     * @param subject the built subject, or {@code null}
     * @return {@code subject} itself when it fits, otherwise its first {@link #SUBJECT_MAX_LENGTH} code points
     */
    public static String fitSubject(String subject) {
        if (subjectFits(subject)) {
            return subject;
        }
        return subject.substring(0, subject.offsetByCodePoints(0, SUBJECT_MAX_LENGTH));
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "messageid")
    private Integer id;

    @Temporal(TemporalType.DATE)
    @Column(name = "thedate")
    private Date date;

    @Temporal(TemporalType.TIME)
    @Column(name = "theime")
    private Date time;

    @Column(name = "themessage")
    private String message;

    @Column(name = "thesubject")
    private String subject;

    @Column(name = "sentby")
    private String sentBy;

    @Column(name = "sentto")
    private String sentTo;

    @Column(name = "sentbyNo")
    private String sentByNo;

    private int sentByLocation;

    private String attachment;


    @Column(name = "pdfattachment")
    private byte[] pdfAttachment;


    @Column(name = "actionstatus")
    private String actionStatus;

    @Column(name = "type")
    private Integer type;

    @Column(name = "type_link")
    private String type_link;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public Date getDate() {
        return date;
    }

    public void setDate(Date date) {
        this.date = date;
    }

    public Date getTime() {
        return time;
    }

    public void setTime(Date time) {
        this.time = TimeOfDay.of(time);
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getSentBy() {
        return sentBy;
    }

    public void setSentBy(String sentBy) {
        this.sentBy = sentBy;
    }

    public String getSentTo() {
        return sentTo;
    }

    public void setSentTo(String sentTo) {
        this.sentTo = sentTo;
    }

    public String getSentByNo() {
        return sentByNo;
    }

    public void setSentByNo(String sentByNo) {
        this.sentByNo = sentByNo;
    }

    public int getSentByLocation() {
        return sentByLocation;
    }

    public void setSentByLocation(int sentByLocation) {
        this.sentByLocation = sentByLocation;
    }

    public String getAttachment() {
        return attachment;
    }

    public void setAttachment(String attachment) {
        this.attachment = attachment;
    }


    public byte[] getPdfAttachment() {
        return pdfAttachment;
    }

    public void setPdfAttachment(byte[] pdfAttachment) {
        this.pdfAttachment = pdfAttachment;
    }


    public String getActionStatus() {
        return actionStatus;
    }

    public void setActionStatus(String actionStatus) {
        this.actionStatus = actionStatus;
    }

    /**
     * @return the type
     */
    public Integer getType() {
        return type;
    }

    /**
     * @param type the type to set
     */
    public void setType(Integer type) {
        this.type = type;
    }

    /**
     * @return the type_link
     */
    public String getType_link() {
        return type_link;
    }

    /**
     * @param type_link the type_link to set
     */
    public void setType_link(String type_link) {
        this.type_link = type_link;
    }


}
