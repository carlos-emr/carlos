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

import io.github.carlos_emr.carlos.commn.model.converter.AppointmentBookingSourceConverter;
import jakarta.persistence.*;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;
import java.io.Serializable;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;

@Entity
@Table(name = "appointment")
public class Appointment extends AbstractModel<Integer> implements Serializable, DemographicData {

    public enum BookingSource {
        OSCAR,
        /** Booked by the patient picking an offered time in the patient portal (#3850). */
        PORTAL
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "appointment_no")
    private Integer id;

    @Column(name = "provider_no")
    private String providerNo;

    @Temporal(TemporalType.DATE)
    @Column(name = "appointment_date")
    private Date appointmentDate;

    @Temporal(TemporalType.TIME)
    @Column(name = "start_time")
    private Date startTime;

    @Temporal(TemporalType.TIME)
    @Column(name = "end_time")
    private Date endTime;

    private String name;

    @Column(name = "demographic_no")
    private Integer demographicNo = 0;

    @Column(name = "program_id")
    private Integer programId = 0;

    private String notes;
    private String reason;
    private String location;
    private String resources;
    private String type;
    private String style;
    private String billing;
    private String status;

    @Column(name = "imported_status")
    private String importedStatus;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "createdatetime")
    private Date createDateTime = new Date();

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "updatedatetime")
    // Read back the value used by getEditVersion(). DATETIME drops the offset, so
    // the JDBC read can resolve a repeated local time to a different instant.
    @Generated(event = {EventType.INSERT, EventType.UPDATE}, writable = true)
    private Date updateDateTime = new Date();

    @Transient
    private Long persistedUpdateTime;

    /** Token clients must echo when submitting an edit, including legacy null timestamps. */
    public String getEditVersion() {
        return updateDateTime == null ? "unversioned" : Long.toString(updateDateTime.getTime());
    }

    @PostLoad
    @PostPersist
    @PostUpdate
    protected void rememberUpdateTime() {
        persistedUpdateTime = updateDateTime == null ? null : updateDateTime.getTime();
    }

    private String creator;

    @Column(name = "lastupdateuser")
    private String lastUpdateUser;

    private String remarks;
    private String urgency;
    private Integer creatorSecurityId;

    @Convert(converter = AppointmentBookingSourceConverter.class)
    private BookingSource bookingSource;

    private Integer reasonCode;

    private Integer locationCode;

    public Integer getReasonCode() {
        return reasonCode;
    }

    public void setReasonCode(Integer reasonCode) {
        this.reasonCode = reasonCode;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public Date getAppointmentDate() {
        return appointmentDate;
    }

    public void setAppointmentDate(Date appointmentDate) {
        this.appointmentDate = appointmentDate;
    }

    public Date getStartTime() {
        return startTime;
    }

    public void setStartTime(Date startTime) {
        this.startTime = startTime;
    }

    public Date getEndTime() {
        return endTime;
    }

    public void setEndTime(Date endTime) {
        this.endTime = endTime;
    }

    public String getDuration() {
        String ret = "";

        long diff = endTime.getTime() - startTime.getTime();
        long diffMinutes = diff / (60 * 1000) % 60;
        long diffHours = diff / (60 * 60 * 1000);

        if (diffHours > 0) ret += (int) diffHours + "H ";
        if (diffMinutes > 0) ret += (int) diffMinutes + "m ";

        return ret;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getDemographicNo() {
        return demographicNo == null ? 0 : demographicNo;
    }

    public void setDemographicNo(int demographicNo) {
        this.demographicNo = demographicNo;
    }

    public int getProgramId() {
        return programId == null ? 0 : programId;
    }

    public void setProgramId(int programId) {
        this.programId = programId;
    }

    public String getNotes() {
        return notes;
    }

    /**
     * Stores notes with CRLF and lone CR line endings converted to LF.
     *
     * @param notes the notes to store; may be null
     */
    public void setNotes(String notes) {
        this.notes = normalizeLineEndings(notes);
    }

    public String getReason() {
        return reason;
    }

    /**
     * Stores the reason with CRLF and lone CR line endings converted to LF.
     *
     * @param reason the reason to store; may be null
     */
    public void setReason(String reason) {
        this.reason = normalizeLineEndings(reason);
    }

    /**
     * Textareas count each line break as one UTF-16 unit, but HTML form submission
     * sends CRLF. Store LF so a full reason (80) or notes (255) fits its column
     * without losing the final character. Apply this to every appointment writer,
     * including recurring bookings, without trimming or truncating clinical text.
     * Also used when comparing legacy CRLF series with new LF occurrences.
     *
     * @param text the multiline text to normalize; may be null
     * @return the text with LF line endings, or null when the input is null
     */
    public static String normalizeLineEndings(String text) {
        return text == null ? null : text.replace("\r\n", "\n").replace('\r', '\n');
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    /**
     * Gets the Location List item chosen for this appointment. {@link #getLocation()} holds a
     * snapshot of that item's label at booking time, so renaming the item later does not rewrite
     * this appointment, and screens that only read the text keep working.
     *
     * @return Integer the LookupListItem id, or null when no item was chosen (free text, a site, a
     *         program, or no location)
     * @since 2026-11-04
     */
    public Integer getLocationCode() {
        return locationCode;
    }

    /**
     * Sets the Location List item chosen for this appointment. Writers go through
     * {@code AppointmentLocationResolver}, which keeps the code and the label snapshot together.
     *
     * @param locationCode Integer the LookupListItem id, or null for none
     * @since 2026-11-04
     */
    public void setLocationCode(Integer locationCode) {
        this.locationCode = locationCode;
    }

    public String getResources() {
        return resources;
    }

    public void setResources(String resources) {
        this.resources = resources;
    }

    public String getType() {
        if (type == null) {
            return "";
        }
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getStyle() {
        return style;
    }

    public void setStyle(String style) {
        this.style = style;
    }

    public String getBilling() {
        return billing;
    }

    public void setBilling(String billing) {
        this.billing = billing;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Date getCreateDateTime() {
        return createDateTime;
    }

    public void setCreateDateTime(Date createDateTime) {
        this.createDateTime = createDateTime;
    }

    public Date getUpdateDateTime() {
        return updateDateTime;
    }

    public void setUpdateDateTime(Date updateDateTime) {
        this.updateDateTime = updateDateTime;
    }

    public String getCreator() {
        return creator;
    }

    public void setCreator(String creator) {
        this.creator = creator;
    }

    public String getLastUpdateUser() {
        return lastUpdateUser;
    }

    public void setLastUpdateUser(String lastUpdateUser) {
        this.lastUpdateUser = lastUpdateUser;
    }

    public String getRemarks() {
        return remarks;
    }

    public void setRemarks(String remarks) {
        this.remarks = remarks;
    }

    public Appointment() {
    }

    public String getImportedStatus() {
        return (importedStatus);
    }

    public void setImportedStatus(String importedStatus) {
        this.importedStatus = importedStatus;
    }

    public String getUrgency() {
        return (urgency);
    }

    public void setUrgency(String urgency) {
        this.urgency = urgency;
    }

    public Integer getCreatorSecurityId() {
        return (creatorSecurityId);
    }

    public void setCreatorSecurityId(Integer creatorSecurityId) {
        this.creatorSecurityId = creatorSecurityId;
    }

    public BookingSource getBookingSource() {
        return (bookingSource);
    }

    public void setBookingSource(BookingSource bookingSource) {
        this.bookingSource = bookingSource;
    }

    @Override
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    @PrePersist
    protected void jpaInitializeLastUpdateTime() {
        this.updateDateTime = new Date(System.currentTimeMillis() / 1000 * 1000);
    }

    @PreUpdate
    protected void jpaUpdateLastUpdateTime() {
        // Production uses DATETIME without fractional seconds. Advance from the loaded
        // value, even for two writes in one second or a caller that replaces the audit date.
        long nextSecond = persistedUpdateTime == null ? 0 : (persistedUpdateTime / 1000 + 1) * 1000;
        this.updateDateTime = new Date(Math.max(System.currentTimeMillis() / 1000 * 1000, nextSecond));
    }

    public static final Comparator<Appointment> APPT_DATE_COMPARATOR = new Comparator<Appointment>() {
        public int compare(Appointment o1, Appointment o2) {
            if (o1 == null && o2 != null) return -1;
            if (o1 == null && o2 == null) return 0;
            if (o1 != null && o2 == null) return 1;

            Date d1 = o1.getAppointmentDate();
            Date d2 = o2.getAppointmentDate();
            int tmp = d1.compareTo(d2);
            if (tmp == 0) {
                Date t1 = o1.getStartTime();
                Date t2 = o2.getStartTime();
                return t1.compareTo(t2);
            } else {
                return tmp;
            }
        }
    };


    public Date getStartTimeAsFullDate() {
        try {
            Calendar cal = Calendar.getInstance();
            cal.setTime(getAppointmentDate());
            Calendar acal = Calendar.getInstance();
            acal.setTime(getStartTime());
            cal.set(Calendar.HOUR_OF_DAY, acal.get(Calendar.HOUR_OF_DAY));
            cal.set(Calendar.MINUTE, acal.get(Calendar.MINUTE));
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            return cal.getTime();
        } catch (Exception e) {
            return null;
        }
    }

    public Date getEndTimeAsFullDate() {
        try {
            Calendar cal = Calendar.getInstance();
            cal.setTime(getAppointmentDate());
            Calendar acal = Calendar.getInstance();
            acal.setTime(getEndTime());
            cal.set(Calendar.HOUR_OF_DAY, acal.get(Calendar.HOUR_OF_DAY));
            cal.set(Calendar.MINUTE, acal.get(Calendar.MINUTE));
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            return cal.getTime();
        } catch (Exception e) {
            return null;
        }
    }

}
