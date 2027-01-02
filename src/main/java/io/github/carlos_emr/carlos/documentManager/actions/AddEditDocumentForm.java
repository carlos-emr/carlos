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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.actions;

/**
 * Form object carrying the non-file fields of requests handled by {@link AddEditDocumentController}.
 *
 * <p>Uploaded files are bound separately as {@code @RequestParam MultipartFile} handler arguments
 * so no request parameter can populate a server-side {@code java.io.File} field.</p>
 *
 * @since 2026-12-31
 */
public class AddEditDocumentForm {

    private String documentNo = "";
    private String function = "";
    private String functionId = "";
    private String docType = "";
    private String docClass = "";
    private String docSubClass = "";
    private String docDesc = "";
    private String docCreator = "";
    private String responsibleId = "";
    private String source = "";
    private String sourceFacility = "";
    private String docPublic = "";
    private String observationDate = "";
    private String reviewerId = "";
    private String reviewDateTime = "";
    private String contentDateTime = "";
    private boolean reviewDoc = false;
    private String html = "";
    private String appointmentNo = "0";
    private String curUser = "";
    private String parentAjaxId = "";
    private boolean restrictToProgram = false;
    private String receivedDate = "";
    private String abnormal = "";
    private String extraReviewerId = "";
    private boolean extraReviewDoc = false;

    /**
     * Gets the document number targeted by an update request.
     *
     * @return String the document number
     */
    public String getDocumentNo() {
        return documentNo;
    }

    /**
     * Sets the document number targeted by an update request.
     *
     * @param documentNo String the document number
     */
    public void setDocumentNo(String documentNo) {
        this.documentNo = documentNo;
    }

    /**
     * Gets the target module name ({@code demographic}, {@code provider}, or {@code providers}).
     *
     * @return String the target module
     */
    public String getFunction() {
        return function;
    }

    /**
     * Sets the target module name.
     *
     * @param function String the target module
     */
    public void setFunction(String function) {
        this.function = function;
    }

    /**
     * Gets the target module record identifier (patient or provider number).
     *
     * @return String the target module ID
     */
    public String getFunctionId() {
        return functionId;
    }

    /**
     * Sets the target module record identifier.
     *
     * @param functionId String the target module ID
     */
    public void setFunctionId(String functionId) {
        this.functionId = functionId;
    }

    /**
     * Lowercase spelling alias for {@code functionId}. Pages post both {@code functionId}
     * (empty on a new form) and {@code functionid} (the patient or provider ID).
     *
     * @param functionId String the target module ID
     */
    public void setFunctionid(String functionId) {
        setFunctionId(functionId);
    }

    /**
     * Gets the document type.
     *
     * @return String the document type
     */
    public String getDocType() {
        return docType;
    }

    /**
     * Sets the document type.
     *
     * @param docType String the document type
     */
    public void setDocType(String docType) {
        this.docType = docType;
    }

    /**
     * Gets the report class.
     *
     * @return String the report class
     */
    public String getDocClass() {
        return docClass;
    }

    /**
     * Sets the report class.
     *
     * @param docClass String the report class
     */
    public void setDocClass(String docClass) {
        this.docClass = docClass;
    }

    /**
     * Gets the report sub-class.
     *
     * @return String the report sub-class
     */
    public String getDocSubClass() {
        return docSubClass;
    }

    /**
     * Sets the report sub-class.
     *
     * @param docSubClass String the report sub-class
     */
    public void setDocSubClass(String docSubClass) {
        this.docSubClass = docSubClass;
    }

    /**
     * Gets the document description.
     *
     * @return String the description
     */
    public String getDocDesc() {
        return docDesc;
    }

    /**
     * Sets the document description.
     *
     * @param docDesc String the description
     */
    public void setDocDesc(String docDesc) {
        this.docDesc = docDesc;
    }

    /**
     * Gets the document creator provider number.
     *
     * @return String the creator provider number
     */
    public String getDocCreator() {
        return docCreator;
    }

    /**
     * Sets the document creator provider number.
     *
     * @param docCreator String the creator provider number
     */
    public void setDocCreator(String docCreator) {
        this.docCreator = docCreator;
    }

    /**
     * Gets the responsible provider number.
     *
     * @return String the responsible provider number
     */
    public String getResponsibleId() {
        return responsibleId;
    }

    /**
     * Sets the responsible provider number.
     *
     * @param responsibleId String the responsible provider number
     */
    public void setResponsibleId(String responsibleId) {
        this.responsibleId = responsibleId;
    }

    /**
     * Gets the source author.
     *
     * @return String the source author
     */
    public String getSource() {
        return source;
    }

    /**
     * Sets the source author.
     *
     * @param source String the source author
     */
    public void setSource(String source) {
        this.source = source;
    }

    /**
     * Gets the source facility.
     *
     * @return String the source facility
     */
    public String getSourceFacility() {
        return sourceFacility;
    }

    /**
     * Sets the source facility.
     *
     * @param sourceFacility String the source facility
     */
    public void setSourceFacility(String sourceFacility) {
        this.sourceFacility = sourceFacility;
    }

    /**
     * Gets the public visibility flag value.
     *
     * @return String the public flag value
     */
    public String getDocPublic() {
        return docPublic;
    }

    /**
     * Sets the public visibility flag value.
     *
     * @param docPublic String the public flag value
     */
    public void setDocPublic(String docPublic) {
        this.docPublic = docPublic;
    }

    /**
     * Gets the observation date string.
     *
     * @return String the observation date
     */
    public String getObservationDate() {
        return observationDate;
    }

    /**
     * Sets the observation date string.
     *
     * @param observationDate String the observation date
     */
    public void setObservationDate(String observationDate) {
        this.observationDate = observationDate;
    }

    /**
     * Gets the posted reviewer provider number (display baseline only).
     *
     * @return String the reviewer provider number
     */
    public String getReviewerId() {
        return reviewerId;
    }

    /**
     * Sets the posted reviewer provider number.
     *
     * @param reviewerId String the reviewer provider number
     */
    public void setReviewerId(String reviewerId) {
        this.reviewerId = reviewerId;
    }

    /**
     * Gets the posted review timestamp string (display baseline only).
     *
     * @return String the review timestamp
     */
    public String getReviewDateTime() {
        return reviewDateTime;
    }

    /**
     * Sets the posted review timestamp string.
     *
     * @param reviewDateTime String the review timestamp
     */
    public void setReviewDateTime(String reviewDateTime) {
        this.reviewDateTime = reviewDateTime;
    }

    /**
     * Gets the content date/time display value.
     *
     * @return String the content date/time
     */
    public String getContentDateTime() {
        return contentDateTime;
    }

    /**
     * Sets the content date/time display value.
     *
     * @param contentDateTime String the content date/time
     */
    public void setContentDateTime(String contentDateTime) {
        this.contentDateTime = contentDateTime;
    }

    /**
     * Gets whether the user requested a review attestation.
     *
     * @return boolean true when review attestation was requested
     */
    public boolean getReviewDoc() {
        return reviewDoc;
    }

    /**
     * Sets whether the user requested a review attestation.
     *
     * @param reviewDoc boolean true when review attestation was requested
     */
    public void setReviewDoc(boolean reviewDoc) {
        this.reviewDoc = reviewDoc;
    }

    /**
     * Gets the HTML field value.
     *
     * @return String the HTML text
     */
    public String getHtml() {
        return html;
    }

    /**
     * Sets the HTML field value.
     *
     * @param html String the HTML text
     */
    public void setHtml(String html) {
        this.html = html;
    }

    /**
     * Gets the associated appointment number.
     *
     * @return String the appointment number
     */
    public String getAppointmentNo() {
        return appointmentNo;
    }

    /**
     * Sets the associated appointment number.
     *
     * @param appointmentNo String the appointment number
     */
    public void setAppointmentNo(String appointmentNo) {
        this.appointmentNo = appointmentNo;
    }

    /**
     * Gets the current user identifier.
     *
     * @return String the current user identifier
     */
    public String getCurUser() {
        return curUser;
    }

    /**
     * Sets the current user identifier.
     *
     * @param curUser String the current user identifier
     */
    public void setCurUser(String curUser) {
        this.curUser = curUser;
    }

    /**
     * Gets the parent AJAX container identifier used to refresh the opener chart.
     *
     * @return String the parent AJAX ID
     */
    public String getParentAjaxId() {
        return parentAjaxId;
    }

    /**
     * Sets the parent AJAX container identifier.
     *
     * @param parentAjaxId String the parent AJAX ID
     */
    public void setParentAjaxId(String parentAjaxId) {
        this.parentAjaxId = parentAjaxId;
    }

    /**
     * Gets whether the document is restricted to the uploader's program.
     *
     * @return boolean true when restricted to program
     */
    public boolean isRestrictToProgram() {
        return restrictToProgram;
    }

    /**
     * Sets whether the document is restricted to the uploader's program.
     *
     * @param restrictToProgram boolean true when restricted to program
     */
    public void setRestrictToProgram(boolean restrictToProgram) {
        this.restrictToProgram = restrictToProgram;
    }

    /**
     * Gets the date received string.
     *
     * @return String the received date
     */
    public String getReceivedDate() {
        return receivedDate;
    }

    /**
     * Sets the date received string.
     *
     * @param receivedDate String the received date
     */
    public void setReceivedDate(String receivedDate) {
        this.receivedDate = receivedDate;
    }

    /**
     * Gets the abnormal result checkbox value.
     *
     * @return String the abnormal flag value
     */
    public String getAbnormal() {
        return abnormal;
    }

    /**
     * Sets the abnormal result checkbox value.
     *
     * @param abnormal String the abnormal flag value
     */
    public void setAbnormal(String abnormal) {
        this.abnormal = abnormal;
    }

    /**
     * Gets the posted extra reviewer provider number (display baseline only).
     *
     * @return String the extra reviewer provider number
     */
    public String getExtraReviewerId() {
        return extraReviewerId;
    }

    /**
     * Sets the posted extra reviewer provider number.
     *
     * @param extraReviewerId String the extra reviewer provider number
     */
    public void setExtraReviewerId(String extraReviewerId) {
        this.extraReviewerId = extraReviewerId;
    }

    /**
     * Gets whether the user requested an additional review attestation.
     *
     * @return boolean true when extra review was requested
     */
    public boolean isExtraReviewDoc() {
        return extraReviewDoc;
    }

    /**
     * Sets whether the user requested an additional review attestation.
     *
     * @param extraReviewDoc boolean true when extra review was requested
     */
    public void setExtraReviewDoc(boolean extraReviewDoc) {
        this.extraReviewDoc = extraReviewDoc;
    }
}
