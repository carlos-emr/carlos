/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
@Table(name = "scratch_pad")
public class ScratchPad extends AbstractModel<Integer> {

    /**
     * UTF-8 byte ceiling for scratchpad entries: the 16,777,215-byte capacity of
     * {@code scratch_pad.scratch_text}, which is {@code MEDIUMTEXT} since
     * V1.0.59.27 preserved the OSCAR 19 text capacity (source #6805).
     *
     * <p>The ceiling once assumed a 65,535-byte {@code TEXT} column. A scratchpad imported from
     * OSCAR 19 or saved before the ceiling existed could then be opened but never saved again,
     * every edit and autosave refused until the user cut it down. The ceiling must never be
     * smaller than the column, so nothing the column holds is refused.</p>
     */
    public static final int MAX_TEXT_UTF8_BYTES = 16_777_215;

    /**
     * Checks whether the supplied scratchpad text exceeds {@link #MAX_TEXT_UTF8_BYTES}
     * when encoded as UTF-8.
     *
     * @param text String candidate scratchpad text (may be {@code null})
     * @return boolean true when UTF-8 encoded length exceeds {@link #MAX_TEXT_UTF8_BYTES} bytes
     */
    public static boolean exceedsMaxTextBytes(String text) {
        return text != null && text.getBytes(StandardCharsets.UTF_8).length > MAX_TEXT_UTF8_BYTES;
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "provider_no")
    private String providerNo;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "date_time")
    private Date dateTime;

    @Column(name = "scratch_text")
    private String text;

    @Column(name = "status")
    private boolean status = true;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public Date getDateTime() {
        return dateTime;
    }

    public void setDateTime(Date dateTime) {
        this.dateTime = dateTime;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public boolean isStatus() {
        return status;
    }

    public void setStatus(boolean status) {
        this.status = status;
    }

}
