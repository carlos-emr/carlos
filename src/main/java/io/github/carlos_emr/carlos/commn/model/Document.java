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


/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.commn.model;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.File;
import java.io.IOException;
import java.io.Serializable;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.regex.Pattern;
import jakarta.persistence.Basic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.NamedQueries;
import jakarta.persistence.NamedQuery;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.Transient;

import io.github.carlos_emr.CarlosProperties;
import org.apache.commons.io.FileUtils;

/**
 * @author jackson
 */
@Entity
@Table(name = "document")
@NamedQueries({
        @NamedQuery(name = "Document.findAll", query = "SELECT d FROM Document d"),
        @NamedQuery(name = "Document.findByDocumentNo", query = "SELECT d FROM Document d WHERE d.documentNo = :documentNo"),
        @NamedQuery(name = "Document.findByDoctype", query = "SELECT d FROM Document d WHERE d.doctype = :doctype"),
        @NamedQuery(name = "Document.findByDocdesc", query = "SELECT d FROM Document d WHERE d.docdesc = :docdesc"),
        @NamedQuery(name = "Document.findByDocfilename", query = "SELECT d FROM Document d WHERE d.docfilename = :docfilename"),
        @NamedQuery(name = "Document.findByDoccreator", query = "SELECT d FROM Document d WHERE d.doccreator = :doccreator"),
        @NamedQuery(name = "Document.findByContentdatetime", query = "SELECT d FROM Document d WHERE d.contentdatetime = :contentdatetime"),
        @NamedQuery(name = "Document.findByResponsible", query = "SELECT d FROM Document d WHERE d.responsible = :responsible"),
        @NamedQuery(name = "Document.findBySource", query = "SELECT d FROM Document d WHERE d.source = :source"),
        @NamedQuery(name = "Document.findByProgramId", query = "SELECT d FROM Document d WHERE d.programId = :programId"),
        @NamedQuery(name = "Document.findByUpdatedatetime", query = "SELECT d FROM Document d WHERE d.updatedatetime = :updatedatetime"),
        @NamedQuery(name = "Document.findByStatus", query = "SELECT d FROM Document d WHERE d.status = :status"),
        @NamedQuery(name = "Document.findByContenttype", query = "SELECT d FROM Document d WHERE d.contenttype = :contenttype"),
        @NamedQuery(name = "Document.findByPublic1", query = "SELECT d FROM Document d WHERE d.public1 = :public1"),
        @NamedQuery(name = "Document.findByObservationdate", query = "SELECT d FROM Document d WHERE d.observationdate = :observationdate"),
        @NamedQuery(name = "Document.findByReviewer", query = "SELECT d FROM Document d WHERE d.reviewer = :reviewer"),
        @NamedQuery(name = "Document.findByReviewdatetime", query = "SELECT d FROM Document d WHERE d.reviewdatetime = :reviewdatetime"),
        @NamedQuery(name = "Document.findByNumberOfPages", query = "SELECT d FROM Document d WHERE d.numberofpages = :numberofpages"),
        @NamedQuery(name = "Document.findPhotosByAppointmentNo", query = "SELECT d FROM Document d WHERE d.appointmentNo = :appointmentNo and d.doctype='photo'")})
public class Document extends AbstractModel<Integer> implements Serializable {
    private static final long serialVersionUID = 1L;

    public static final char STATUS_ACTIVE = 'A';
    public static final char STATUS_DELETED = 'D';

    /**
     * The most characters the {@code docdesc} column holds: it is a utf8mb4 {@code VARCHAR(255)}, which counts
     * Unicode code points (an emoji is one character, two Java chars). MariaDB cuts a longer description off without
     * a word when {@code sql_mode} is not strict, which it is not on a packaged install, so the actions that store a
     * typed description refuse a longer one first. Change it only with the column.
     */
    public static final int DESCRIPTION_MAX_LENGTH = 255;

    /**
     * Whether a description, as it is stored, fits the {@code docdesc} column.
     *
     * @param description the description as stored ({@code EDoc} trims it), or {@code null}
     * @return {@code true} for {@code null} or a description of at most {@link #DESCRIPTION_MAX_LENGTH} code points
     */
    public static boolean descriptionFits(String description) {
        return description == null || description.codePointCount(0, description.length()) <= DESCRIPTION_MAX_LENGTH;
    }

    private static final Pattern ECONSULT_IMPORT_MARKER =
            Pattern.compile("<otn-import sha256=\"[0-9a-f]{64}\"/>");

    /**
     * Whether {@code docxml} holds the digest by which a repeated eConsult import is recognised
     * ({@code OtnEconsultConverter}). The content of such a document is its stored file; for every other
     * document a {@code docxml} that is not blank is the content.
     *
     * @param docxml the stored value, or {@code null}
     * @return {@code true} for the digest alone, {@code false} for any other text
     */
    public static boolean isEconsultImportMarker(String docxml) {
        return docxml != null && ECONSULT_IMPORT_MARKER.matcher(docxml).matches();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Basic(optional = false)
    @Column(name = "document_no")
    private Integer documentNo;

    // private Integer id;
    @Column(name = "doctype")
    private String doctype;

    private String docClass;

    private String docSubClass;

    @Basic(optional = false)
    @Column(name = "docdesc")
    private String docdesc;
    @Lob
    @Column(name = "docxml")
    private String docxml;
    @Basic(optional = false)
    @Column(name = "docfilename")
    private String docfilename;
    @Basic(optional = false)
    @Column(name = "doccreator")
    private String doccreator;
    @Basic(optional = false)
    @Column(name = "responsible")
    private String responsible;
    @Column(name = "source")
    private String source;
    private String sourceFacility;
    @Column(name = "program_id")
    private Integer programId;
    @Column(name = "updatedatetime")
    @Temporal(TemporalType.TIMESTAMP)
    private Date updatedatetime;
    @Basic(optional = false)
    @Column(name = "status")
    private char status;
    @Basic(optional = false)
    @Column(name = "contenttype")
    private String contenttype;
    @Column(name = "contentdatetime")
    @Temporal(TemporalType.TIMESTAMP)
    private Date contentdatetime;
    /** Immutable imported-source precision; NULL retains ordinary native document behavior. */
    @Column(name = "cds_content_precision", length = 16, updatable = false)
    private String cdsContentPrecision;
    @Transient
    private String loadedCdsContentPrecision;
    @Transient
    private boolean cdsPrecisionLoaded;
    @Column(name = "report_media")
    private Integer reportMedia;
    @Column(name = "sent_date_time")
    @Temporal(TemporalType.TIMESTAMP)
    private Date sentDateTime;
    @Basic(optional = false)
    @Column(name = "public1")
    private int public1;
    @Column(name = "observationdate")
    @Temporal(TemporalType.DATE)
    private Date observationdate;
    @Column(name = "reviewer")
    private String reviewer;
    @Column(name = "reviewdatetime")
    @Temporal(TemporalType.TIMESTAMP)
    private Date reviewdatetime;
    @Column(name = "number_of_pages")
    private Integer numberofpages;
    @Column(name = "appointment_no")
    private Integer appointmentNo;
    @Column(name = "abnormal", columnDefinition = "integer default 0")
    private boolean abnormal;
    @OneToMany(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_no", insertable = false, updatable = false)
    private List<DocumentReview> reviews = new ArrayList<DocumentReview>();

    private Boolean restrictToProgram = false;
    @Temporal(TemporalType.DATE)
    private Date receivedDate;

    @Transient
    private byte[] base64Binary;

    public Document() {
    }

    public Document(Integer documentNo) {
        this.documentNo = documentNo;
        // this.id=this.documentNo;
    }

    public Document(Integer documentNo, String docdesc, String docfilename, String doccreator, String responsible, char status, String contenttype, int public1, int numberOfPages) {
        this.documentNo = documentNo;
        this.docdesc = docdesc;
        this.docfilename = docfilename;
        this.doccreator = doccreator;
        this.responsible = responsible;
        this.status = status;
        this.contenttype = contenttype;
        this.public1 = public1;
        this.numberofpages = numberOfPages;
//        this.id=this.documentNo;
    }

    public Integer getId() {
        return documentNo;
    }

    public Integer getDocumentNo() {
        return documentNo;
    }

    public void setDocumentNo(Integer documentNo) {
        this.documentNo = documentNo;
    }

    public String getDoctype() {
        return doctype;
    }

    public void setDoctype(String doctype) {
        this.doctype = doctype;
    }

    public String getDocdesc() {
        return docdesc;
    }

    public void setDocdesc(String docdesc) {
        this.docdesc = docdesc;
    }

    public String getDocxml() {
        return docxml;
    }

    public void setDocxml(String docxml) {
        this.docxml = docxml;
    }

    public String getDocfilename() {
        return docfilename;
    }

    public void setDocfilename(String docfilename) {
        this.docfilename = docfilename;
    }

    public String getDoccreator() {
        return doccreator;
    }

    public void setDoccreator(String doccreator) {
        this.doccreator = doccreator;
    }

    public Date getContentdatetime() {
        return contentdatetime;
    }

    public void setContentdatetime(Date contentdatetime) {
        this.contentdatetime = contentdatetime;
    }

    /** Describes the imported source, independently of later explicit native observation-date edits. */
    public String getCdsContentPrecision() { return cdsPrecisionLoaded?loadedCdsContentPrecision:cdsContentPrecision; }

    public void setCdsContentPrecision(String value) {
        if (value != null && !java.util.Set.of("UNKNOWN", "YEAR", "MONTH", "FULL_DATE",
                "LOCAL_DATE_TIME", "OFFSET_DATE_TIME").contains(value)) {
            throw new IllegalArgumentException("CDS_CONTENT_PRECISION_INVALID");
        }
        if (cdsContentPrecision != null && !cdsContentPrecision.equals(value)
                || cdsPrecisionLoaded && !java.util.Objects.equals(loadedCdsContentPrecision, value)) {
            throw new IllegalArgumentException("CDS_CONTENT_PRECISION_IMMUTABLE");
        }
        cdsContentPrecision=value;
    }

    /** Legacy metadata editors have no source-time reconciliation contract; keep that read-only value. */
    public void preserveImportedContentFrom(Document stored) {
        if (stored != null && stored.getCdsContentPrecision() != null) {
            cdsContentPrecision=stored.getCdsContentPrecision();
            contentdatetime=stored.contentdatetime==null?null:new Date(stored.contentdatetime.getTime());
        }
    }

    @PostLoad
    @PostPersist
    protected void rememberCdsContentPrecision() {
        loadedCdsContentPrecision=cdsContentPrecision;
        cdsPrecisionLoaded=true;
    }

    public Integer getReportMedia() {
        return reportMedia;
    }

    public void setReportMedia(Integer reportMedia) {
        this.reportMedia = reportMedia;
    }

    public Date getSentDateTime() {
        return sentDateTime;
    }

    public void setSentDateTime(Date sentDateTime) {
        this.sentDateTime = sentDateTime;
    }

    public String getResponsible() {
        return responsible;
    }

    public void setResponsible(String responsible) {
        this.responsible = responsible;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public Integer getProgramId() {
        return programId;
    }

    public void setProgramId(Integer programId) {
        this.programId = programId;
    }

    public Date getUpdatedatetime() {
        return updatedatetime;
    }

    public void setUpdatedatetime(Date updatedatetime) {
        this.updatedatetime = updatedatetime;
    }

    public char getStatus() {
        return status;
    }

    public void setStatus(char status) {
        this.status = status;
    }

    public String getContenttype() {
        return contenttype;
    }

    public void setContenttype(String contenttype) {
        this.contenttype = contenttype;
    }

    public int getPublic1() {
        return public1;
    }

    public void setPublic1(int public1) {
        this.public1 = public1;
    }

    public Date getObservationdate() {
        return observationdate;
    }

    public void setObservationdate(Date observationdate) {
        this.observationdate = observationdate;
    }

    /**
     * @deprecated replacedBy <code>DocumentReview.getProviderNo()</code>.
     */
    @Deprecated
    public String getReviewer() {
        return reviewer;
    }

    /**
     * @deprecated replaced by replaced by <code>DocumentReview.setProviderNo(String providerNo)</code>.
     */
    @Deprecated
    public void setReviewer(String reviewer) {
        this.reviewer = reviewer;
    }

    /**
     * @deprecated replaced by <code>DocumentReview.getDateTimeReviewed()</code>.
     */
    @Deprecated
    public Date getReviewdatetime() {
        return reviewdatetime;
    }

    /**
     * @deprecated replaced by <code>DocumentReview.setDateTimeReviewed(Date dateTimeReviewed)</code>.
     */
    @Deprecated
    public void setReviewdatetime(Date reviewdatetime) {
        this.reviewdatetime = reviewdatetime;
    }

    public Integer getNumberofpages() {
        return numberofpages;
    }

    public void setNumberofpages(int numberOfPages) {
        this.numberofpages = numberOfPages;
    }

    public Integer getAppointmentNo() {
        return appointmentNo;
    }

    public void setAppointmentNo(Integer appointmentNo) {
        this.appointmentNo = appointmentNo;
    }

    public boolean isAbnormal() {
        return abnormal;
    }

    public void setAbnormal(boolean abnormal) {
        this.abnormal = abnormal;
    }

    public String getDocClass() {
        return docClass;
    }

    public void setDocClass(String docClass) {
        this.docClass = docClass;
    }

    public String getDocSubClass() {
        return docSubClass;
    }

    public void setDocSubClass(String docSubClass) {
        this.docSubClass = docSubClass;
    }

    public String getSourceFacility() {
        return sourceFacility;
    }

    public void setSourceFacility(String sourceFacility) {
        this.sourceFacility = sourceFacility;
    }

    public List<DocumentReview> getReviews() {
        return reviews;
    }

    public void setReviews(List<DocumentReview> reviews) {
        this.reviews = reviews;
    }

    /**
     * @returns a string representing the path of the file on disk, i.e. document_dir+'/'+filename
     */
    public String getDocumentFileFullPath() {
        String docDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        return (docDir + '/' + docfilename);
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    public byte[] getDocumentFileContentsAsBytes() throws IOException {
        return (FileUtils.readFileToByteArray(PathValidationUtils.resolveTrustedPath(new File(getDocumentFileFullPath()))));
    }

    @PreUpdate
    protected void jpaUpdateDate() {
        // Hibernate merge uses field access. A source-less legacy detached DTO must not erase
        // this insert-only marker in the managed instance, even before the next reload.
        if (cdsPrecisionLoaded) cdsContentPrecision=loadedCdsContentPrecision;
        this.updatedatetime = new Date();
    }

    @PrePersist
    protected void jpaContentDate() {
        if (this.contentdatetime == null && this.cdsContentPrecision == null) {
            this.contentdatetime = new Date();
        }
        this.updatedatetime = new Date();
    }

    public Boolean isRestrictToProgram() {
        return restrictToProgram;
    }

    public void setRestrictToProgram(Boolean restrictToProgram) {
        this.restrictToProgram = restrictToProgram;
    }

    public Date getReceivedDate() {
        return receivedDate;
    }

    public void setReceivedDate(Date receivedDate) {
        this.receivedDate = receivedDate;
    }

    public byte[] getBase64Binary() {
        return base64Binary;
    }

    public void setBase64Binary(byte[] base64Binary) {
        this.base64Binary = base64Binary;
    }

}
