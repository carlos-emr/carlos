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


package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDaoImpl;

/**
 * The fields of a request to {@link EctViewConsultationRequestsController}.
 *
 * @since 2026-12-29
 */
public class EctViewConsultationRequestsForm {

    private String sendTo;
    private String currentTeam;
    private String startDate;
    private String endDate;
    private String includeCompleted;
    private String orderby;
    private String desc;
    private String searchDate = null;
    private Integer offset;
    private Integer limit = ConsultationRequestDaoImpl.DEFAULT_CONSULT_REQUEST_RESULTS_LIMIT;

    // Bound as text and parsed here: an Integer property would turn "abc" into a Struts
    // conversion error and an unmapped "input" result instead of simply ignoring the filter.
    private String consultantId;

    private String filterProviderNo;

    public String getSendTo() {
        return sendTo;
    }

    public void setSendTo(String str) {
        sendTo = str;
    }

    public String getCurrentTeam() {
        return currentTeam;
    }

    public void setCurrentTeam(String str) {
        currentTeam = str;
    }

    /**
     * Getter for property startDate.
     *
     * @return Value of property startDate.
     */
    public String getStartDate() {
        return startDate;
    }

    /**
     * Setter for property startDate.
     *
     * @param startDate New value of property startDate.
     */
    public void setStartDate(String startDate) {
        this.startDate = startDate;
    }

    /**
     * Getter for property endDate.
     *
     * @return Value of property endDate.
     */
    public String getEndDate() {
        return endDate;
    }

    /**
     * Setter for property endDate.
     *
     * @param endDate New value of property endDate.
     */
    public void setEndDate(String endDate) {
        this.endDate = endDate;
    }

    /**
     * Getter for property includeCompleted.
     *
     * @return Value of property includeCompleted.
     */
    public String getIncludeCompleted() {
        return includeCompleted;
    }

    /**
     * Setter for property includeCompleted.
     *
     * @param includeCompleted New value of property includeCompleted.
     */
    public void setIncludeCompleted(String includeCompleted) {
        this.includeCompleted = includeCompleted;
    }

    /**
     * Getter for property orderby.
     *
     * @return Value of property orderby.
     */
    public String getOrderby() {
        return orderby;
    }

    /**
     * Setter for property orderby.
     *
     * @param orderby New value of property orderby.
     */
    public void setOrderby(String orderby) {
        this.orderby = orderby;
    }

    /**
     * Getter for property desc.
     *
     * @return Value of property desc.
     */
    public String getDesc() {
        return desc;
    }

    /**
     * Setter for property desc.
     *
     * @param desc New value of property desc.
     */
    public void setDesc(String desc) {
        this.desc = desc;
    }

    /**
     * Getter for property searchDate.
     *
     * @return Value of property searchDate.
     */
    public String getSearchDate() {
        return searchDate;
    }

    /**
     * Setter for property searchDate.
     *
     * @param searchDate New value of property searchDate.
     */
    public void setSearchDate(String searchDate) {
        this.searchDate = searchDate;
    }

    public Integer getOffset() {
        return offset;
    }

    public void setOffset(Integer offset) {
        this.offset = offset;
    }

    public Integer getLimit() {
        return limit;
    }

    public void setLimit(Integer limit) {
        this.limit = limit;
    }

    // No getters for consultantId / filterProviderNo on purpose: the JSP must only ever see the
    // values ConsultationListFilterResolver validated, never the raw parameters via the value stack.
    public void setConsultantId(String consultantId) {
        this.consultantId = consultantId;
    }

    public void setFilterProviderNo(String filterProviderNo) {
        this.filterProviderNo = filterProviderNo;
    }

    public String getConsultantId() {
        return consultantId;
    }

    public String getFilterProviderNo() {
        return filterProviderNo;
    }
}
