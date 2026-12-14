/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.model;

import java.text.SimpleDateFormat;
import java.util.Calendar;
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
@Table(name = "SystemMessage")
public class SystemMessage extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id = null;

    @Column(name = "message", nullable = false, columnDefinition = "TEXT")
    private String message = null;

    @Column(name = "creationDate", nullable = false)
    @Temporal(TemporalType.TIMESTAMP)
    private Date creationDate = new Date();

    @Column(name = "expiryDate", nullable = false)
    @Temporal(TemporalType.TIMESTAMP)
    private Date expiryDate = new Date();

    @Column(name = "site_id")
    private Integer siteId = null;

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Date getCreationDate() {
        return creationDate;
    }

    public void setCreationDate(Date creationDate) {
        this.creationDate = creationDate;
    }

    public Date getExpiryDate() {
        return expiryDate;
    }

    public void setExpiryDate(Date expiryDate) {
        this.expiryDate = expiryDate;
    }

    public Integer getSiteId() {
        return siteId;
    }

    public void setSiteId(Integer siteId) {
        this.siteId = siteId;
    }

    @Override
    public Integer getId() {
        return id;
    }

    /**
     * you should never set id's in an existing jpa object, this leads to known problems and is considered bad practice.
     */
    public void setId(Integer id) {
        this.id = id;
    }

    /**
     * @deprecated
     */
    @Deprecated
    public String getExpiry_day() {
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
        return formatter.format(getExpiryDate());
    }

    /**
     * @deprecated
     */
    @Deprecated
    public void setExpiry_day(String day) throws IllegalArgumentException {
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
        try {
            Date dt = formatter.parse(day);
            Calendar cal1 = Calendar.getInstance();
            cal1.setTime(dt);
            Calendar cal = Calendar.getInstance();
            cal.setTime(getExpiryDate());
            cal.set(Calendar.DAY_OF_MONTH, cal1.get(Calendar.DAY_OF_MONTH));
            cal.set(Calendar.MONTH, cal1.get(Calendar.MONTH));
            cal.set(Calendar.YEAR, cal1.get(Calendar.YEAR));
            setExpiryDate(cal.getTime());
        } catch (Exception e) {
            throw new IllegalArgumentException("date must be in yyyy-MM-dd format");
        }
    }

    /**
     * @deprecated
     */
    @Deprecated
    public String getExpiry_hour() {
        Calendar cal = Calendar.getInstance();
        cal.setTime(getExpiryDate());
        int hour = cal.get(Calendar.HOUR);
        if (cal.get(Calendar.AM_PM) == Calendar.PM) {
            hour += 12;
        }
        return String.valueOf(hour);
    }

    /**
     * @deprecated
     */
    @Deprecated
    public void setExpiry_hour(String hour) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(getExpiryDate());
        int hr = Integer.valueOf(hour).intValue();
        if (hr >= 12) {
            cal.set(Calendar.AM_PM, Calendar.PM);
            cal.set(Calendar.HOUR, hr - 12);
        } else {
            cal.set(Calendar.AM_PM, Calendar.AM);
            cal.set(Calendar.HOUR, hr);
        }
        setExpiryDate(cal.getTime());
    }

    /**
     * @deprecated
     */
    @Deprecated
    public String getExpiry_minute() {
        Calendar cal = Calendar.getInstance();
        cal.setTime(getExpiryDate());
        return String.valueOf(cal.get(Calendar.MINUTE));
    }

    /**
     * @deprecated
     */
    @Deprecated
    public void setExpiry_minute(String minute) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(getExpiryDate());
        cal.set(Calendar.MINUTE, Integer.valueOf(minute).intValue());
        setExpiryDate(cal.getTime());
    }

    /**
     * Formats creation date in 24-hour yyyy-MM-dd HH:mm format.
     *
     * @return String formatted creation date, or empty string if null
     */
    public String getFormattedCreationDate() {
        if (getCreationDate() == null) {
            return "";
        }
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        return formatter.format(getCreationDate());
    }

    /**
     * Formats expiry date in 24-hour yyyy-MM-dd HH:mm format.
     *
     * @return String formatted expiry date, or empty string if null
     */
    public String getFormattedExpiryDate() {
        if (getExpiryDate() == null) {
            return "";
        }
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        return formatter.format(getExpiryDate());
    }

    public boolean getActive() {
        Date now = new Date();
        return getExpiryDate() != null && now.before(getExpiryDate());
    }

    public boolean getExpired() {
        Date now = new Date();
        return getExpiryDate() == null || !now.before(getExpiryDate());
    }
}
