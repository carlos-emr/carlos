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

import io.github.carlos_emr.carlos.fax.core.FaxAccount;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;

import java.util.Date;

import io.github.carlos_emr.carlos.commn.model.converter.FaxJobStatusConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.Transient;
import jakarta.xml.bind.annotation.XmlRootElement;

@XmlRootElement(name = "FaxJob")
@Entity
@org.hibernate.annotations.DynamicUpdate // Keep legacy fallback values out of unrelated writes.
@Table(name = "faxes")
public class FaxJob extends AbstractModel<Integer> implements Comparable<FaxJob> {

    public enum STATUS {RECEIVED, SENT, COMPLETE, ERROR, WAITING, CANCELLED, RESOLVED, UNKNOWN, RESENT}

    public static enum Direction {IN, OUT}

    public FaxJob() {
        // default
    }

    public FaxJob(FaxJob faxJob) {
        this.user = faxJob.getUser();
        this.password = faxJob.getPassword();
        this.file_name = faxJob.getFile_name();
        this.fax_line = faxJob.getFax_line();
        this.destination = faxJob.getDestination();
        this.recipient = faxJob.getRecipient();
        this.status = faxJob.getStatus();
        this.statusString = faxJob.getStatusString();
        this.numPages = faxJob.getNumPages();
        this.stamp = faxJob.getStamp();
        this.document = faxJob.getDocument();
        this.jobId = faxJob.getJobId();
        this.senderEmail = faxJob.getSenderEmail();
        this.direction = faxJob.getDirection();
        this.demographicNo = faxJob.getDemographicNo();
        this.oscarUser = faxJob.getOscarUser();
        this.faxAccount = faxJob.getFaxAccount();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    private String user;

    @Transient
    private String password;

    @Column(name = "filename")
    private String file_name;

    @Column(name = "faxline")
    private String fax_line;

    @Column(length = 32)
    private String destination;

    private String recipient;

    @Convert(converter = FaxJobStatusConverter.class)
    private STATUS status;

    private Integer numPages;

    @Temporal(TemporalType.TIMESTAMP)
    private Date stamp;

    private String document;

    // Transport-only spool. Never persist or serialize a local filesystem path, or copy it
    // into the metadata job: the download caller owns and must consume/delete this file.
    @Transient
    private transient java.nio.file.Path documentPath;

    @Column(name = "jobId")
    private Long jobId;

    private String oscarUser;

    private String statusString;

    private Integer demographicNo;

    @Transient
    private String senderEmail;

    // Persisted so the queue view can distinguish inbound from outbound faxes reliably instead
    // of guessing the transaction type from filename substrings (see manageFaxes.jsp / faxStatusResults.jspf).
    @Enumerated(EnumType.STRING)
    @Column(name = "direction", length = 3)
    private Direction direction;

    @Transient
    private FaxAccount faxAccount;

    /**
     * @return the id
     */
    public Integer getId() {
        return id;
    }

    /**
     * @param id the id to set
     */
    public void setId(Integer id) {
        this.id = id;
    }

    /**
     * @return the file_namne
     */
    public String getFile_name() {
        return file_name;
    }

    /**
     * @param file_namne the file_namne to set
     */
    public void setFile_name(String file_namne) {
        this.file_name = file_namne;
    }

    /**
     * @return the fax_line
     */
    public String getFax_line() {
        return fax_line;
    }

    /**
     * @param fax_line the fax_line to set
     */
    public void setFax_line(String fax_line) {
        this.fax_line = fax_line;
    }

    /**
     * @return the destination
     */
    public String getDestination() {
        return destination;
    }

    /**
     * @param destination the destination to set
     */
    public void setDestination(String destination) {
        this.destination = destination;
    }

    public String getRecipient() {
        return recipient;
    }

    public void setRecipient(String recipient) {
        this.recipient = recipient;
    }

    /**
     * @return the status
     */
    public STATUS getStatus() {
        return this.status;
    }

    /**
     * @param status the status to set
     */
    public void setStatus(STATUS status) {
        this.status = status;
    }

    /**
     * @return the document
     */
    public String getDocument() {
        return document;
    }

    /**
     * @param document the document to set
     */
    public void setDocument(String document) {
        this.document = document;
    }

    @com.fasterxml.jackson.annotation.JsonIgnore
    @jakarta.xml.bind.annotation.XmlTransient
    public java.nio.file.Path getDocumentPath() {
        return documentPath;
    }

    public void setDocumentPath(java.nio.file.Path documentPath) {
        this.documentPath = documentPath;
    }

    /**
     * @return the user
     */
    public String getUser() {
        return user;
    }

    /**
     * @param user the user to set
     */
    public void setUser(String user) {
        this.user = user;
    }

    /**
     * @return the password
     */
    public String getPassword() {
        return password;
    }

    /**
     * @param password the password to set
     */
    public void setPassword(String password) {
        this.password = password;
    }

    /**
     * @return the numPages
     */
    public Integer getNumPages() {
        return numPages;
    }

    /**
     * @param numPages the numPages to set
     */
    public void setNumPages(Integer numPages) {
        this.numPages = numPages;
    }

    /**
     * @return the stamp
     */
    public Date getStamp() {
        return stamp;
    }

    /**
     * @param stamp the stamp to set
     */
    public void setStamp(Date stamp) {
        this.stamp = stamp;
    }

    /**
     * @return the jobId
     */
    public Long getJobId() {
        return jobId;
    }

    /**
     * @param jobId the jobId to set
     */
    public void setJobId(Long jobId) {
        this.jobId = jobId;
    }

    @Override
    /**
     * Compares this FaxJob with the specified FaxJob for order based on their stamps.
     */
    public int compareTo(FaxJob arg0) {

        if (arg0 == null || arg0.getStamp() == null) {
            return 1;
        }
        if (stamp == null) {
            return -1;
        }

        return stamp.compareTo(arg0.getStamp());
    }

    /**
     * @return the oscarUser
     */
    public String getOscarUser() {
        return oscarUser;
    }

    /**
     * @param oscarUser the oscarUser to set
     */
    public void setOscarUser(String oscarUser) {
        this.oscarUser = oscarUser;
    }

    /**
     * @return the statusString
     */
    public String getStatusString() {
        return statusString;
    }

    /**
     * @param statusString the statusString to set
     */
    public void setStatusString(String statusString) {
        this.statusString = statusString;
    }

    /**
     * @return the demographic_no
     */
    public Integer getDemographicNo() {
        return demographicNo;
    }

    /**
     * @param demographic_no the demographic_no to set
     */
    public void setDemographicNo(Integer demographic_no) {
        this.demographicNo = demographic_no;
    }

    public String getSenderEmail() {
        return senderEmail;
    }

    public void setSenderEmail(String senderEmail) {
        this.senderEmail = senderEmail;
    }

    public Direction getDirection() {
        return direction;
    }

    public void setDirection(Direction direction) {
        this.direction = direction;
    }

    /** Presentation value exists only during construction of the cover PDF. */
    private transient FaxRecipient coverRecipient;

    public void rememberCoverRecipient(FaxRecipient recipient) {
        coverRecipient = recipient;
    }

    public FaxRecipient coverRecipient() {
        return coverRecipient == null ? getFaxRecipient() : coverRecipient;
    }

    @Transient
    public FaxRecipient getFaxRecipient() {
        return new FaxRecipient(this.getRecipient(), this.getDestination());
    }


    public FaxAccount getFaxAccount() {
        return this.faxAccount;
    }

    public void setFaxAccount(FaxAccount faxAccount) {
        this.faxAccount = faxAccount;
    }

}
