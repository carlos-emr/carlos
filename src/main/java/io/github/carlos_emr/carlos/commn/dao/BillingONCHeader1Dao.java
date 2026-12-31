/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.carlos_emr.carlos.billings.dto.BillingONCListItemDTO;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.DateRange;

/**
 * @author Eugene Katyukhin
 */

public interface BillingONCHeader1Dao extends AbstractDao<BillingONCHeader1> {

    public List<BillingONCHeader1> getBillCheader1ByDemographicNo(int demographic_no);

    public int getNumberOfDemographicsWithInvoicesForProvider(String providerNo, Date startDate, Date endDate,
                                                              boolean distinct);

    public void createBills(List<BillingONCHeader1> lBills);

    /**
     * Returns the bill items for the given invoice that are still active
     * (status != 'D'). Returns an empty list when the invoice doesn't resolve.
     */
    public List<BillingONItem> findActiveItems(Integer invoiceNo);

    public List<BillingONItem> findActiveItemsByInvoiceNos(List<Integer> invoiceNos);

    public List<BillingONItem> findItemsByInvoiceNos(List<Integer> invoiceNos);

    /**
     * Loads a {@link BillingONCHeader1} together with its {@code billingItems}
     * collection in a single {@code LEFT JOIN FETCH} query. Use this in code
     * paths that touch {@link BillingONCHeader1#getBillingItems()} <em>outside</em>
     * an open Hibernate session (e.g., REST converters, non-{@code @Transactional}
     * assemblers) — the plain {@link AbstractDao#find} returns a header whose
     * collection is uninitialised under {@code FetchType.LAZY}.
     *
     * @return the header (with items) or {@code null} if no row matches.
     */
    public BillingONCHeader1 findWithItems(Integer id);

    /**
     * Loads a claim header with a pessimistic write lock for short critical
     * sections that update aggregate billing totals.
     *
     * @return the locked header, or {@code null} if the row no longer exists.
     */
    public BillingONCHeader1 findForUpdate(Integer id);

    /**
     * Loads every claim header recorded against one appointment, deleted ones included, with a
     * pessimistic write lock on each row ({@code SELECT ... FOR UPDATE}), in ascending id order.
     *
     * <p>Callers decide from the locked rows whether the appointment's claims may still change,
     * so a claim submitted or settled concurrently is either seen here or makes the caller wait
     * until that change commits. Call it before anything else in the transaction loads these
     * headers: a header the persistence context already holds is returned as held.</p>
     *
     * @param appointmentNo {@code appointment.appointment_no}; {@code null} returns no rows
     * @return the locked headers, or an empty list
     */
    public List<BillingONCHeader1> findForUpdateByAppointmentNo(Integer appointmentNo);

    /**
     * Variant of {@link #findByDemoNo} that also fetches each row's
     * {@code billingItems} collection in one query — for callers that
     * post-process the items (e.g., REST {@code BillingDetailConverter})
     * outside a Hibernate session.
     */
    public List<BillingONCHeader1> findByDemoNoWithItems(Integer demoNo, int iOffSet, int pageSize);

    public boolean billedBetweenTheseDays(String serviceCode, Integer demographicNo, Date startDate, Date endDate);

    public int getDaysSinceBilled(String serviceCode, Integer demographicNo);

    public int getDaysSincePaid(String serviceCode, Integer demographic_no);

    public List<BillingONCHeader1> getInvoices(Integer demographicNo, Integer limit);

    public List<BillingONCHeader1> getInvoices(Integer demographicNo);

    public List<BillingONCHeader1> getInvoicesByIds(List<Integer> ids);

    record TimelineInvoice(BillingONCHeader1 header, Provider biller, Provider creator) { }

    /** Loads the selected chart's headers and both optional provider roles in one batch. */
    List<TimelineInvoice> getTimelineInvoices(int demographicNo, List<Integer> ids);

    record ClaimDiskLink(int claimId, boolean destinationExists) { }

    /** Reports which original-file claims link to other disks and whether the disk rows exist. */
    List<ClaimDiskLink> findClaimLinksOutsideDisk(List<Integer> originalClaimIds, int originalDiskId);

    public List<Map<String, Object>> getInvoicesMeta(Integer demographicNo);

    // public GstControlDao getGstControlDao();

    // public void setGstControlDao(GstControlDao gstControlDao);

    public BillingONItem findBillingONItemByServiceCode(BillingONCHeader1 ch1, String serviceCode);

    /** Invoices with payments from start through the whole calendar end date for one provider. */
    public List<BillingONCHeader1> get3rdPartyInvoiceByProvider(Provider p, Date start, Date end, Locale locale);

    /** Invoices with payments from start through the whole calendar end date for all providers. */
    public List<BillingONCHeader1> get3rdPartyInvoiceByDate(Date start, Date end, Locale locale);

    public BillingONCHeader1 getLastOHIPBillingDateForServiceCode(Integer demographicNo, String serviceCode);

    public List<BillingONCHeader1> findByAppointmentNo(Integer appointmentNo);

    public List<Object[]> countBillingVisitsByProvider(String providerNo, Date dateBegin, Date dateEnd);

    public List<Object[]> countBillingVisitsByCreator(String providerNo, Date dateBegin, Date dateEnd);

    public List<Long> count_larrykain_clinic(String facilityNum, Date startDate, Date endDate);

    public List<Long> count_larrykain_hospital(String facilityNum1, String facilityNum2, String facilityNum3,
                                               String facilityNum4, Date startDate, Date endDate);

    public List<Long> count_larrykain_other(String facilityNum1, String facilityNum2, String facilityNum3,
                                            String facilityNum4, String facilityNum5, Date startDate, Date endDate);

    public List<BillingONCHeader1> findBillingsByManyThings(String status, String providerNo, Date startDate,
                                                            Date endDate, Integer demoNo);

    public List<BillingONCHeader1> findByProviderStatusAndDateRange(String providerNo, List<String> statuses,
                                                                    DateRange dateRange);

    public List<Object[]> findBillingsAndDemographicsById(Integer id);

    public List<BillingONCHeader1> findByMagic(List<String> payPrograms, String statusType, String providerNo,
                                               Date startDate, Date endDate, Integer demoNo, String visitLocation, Date paymentStartDate,
                                               Date paymentEndDate);

    public List<BillingONCHeader1> getBillingItemByDxCode(Integer demographicNo, String dxCode);

    public List<Object[]> findByMagic2(List<String> payPrograms, String statusType, String providerNo, Date startDate,
                                       Date endDate, Integer demoNo, List<String> serviceCodes, String dx, String visitType, String visitLocation,
                                       Date paymentStartDate, Date paymentEndDate);

    public List<Object[]> findByMagic2(List<String> payPrograms, String statusType, String providerNo, Date startDate,
                                       Date endDate, Integer demoNo, List<String> serviceCodes, String dx, String visitType, String visitLocation,
                                       Date paymentStartDate, Date paymentEndDate, String claimNo);

    public List<BillingONCHeader1> findByDemoNo(Integer demoNo, int iOffSet, int pageSize);

    public List<BillingONCHeader1> findByDemoNoAndDates(Integer demoNo, DateRange dateRange, int iOffSet, int pageSize);

    public List<Object[]> findDemographicsAndBillingsByDxAndServiceDates(List<String> dxCodes, Date from, Date to);

    public List<BillingONCHeader1> findBillingsByDemoNoCh1HeaderServiceCodeAndDate(Integer demoNo,
                                                                                   List<String> serviceCodes, Date from, Date to);

    public List<io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimReportRow>
    findBillingData(io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimReportFilter filter);

    public List<io.github.carlos_emr.carlos.billings.ca.on.dto.BillingOnNewReportBilledRow>
    findBillingOnNewReportBilledRows(String providerNo, String startDate, String endDate);

    /**
     * The Billing Report Center's "Billed" list: the provider's open claims (not deleted, settled or
     * submitted) billed in the date range, with a patient, newest first (#5061).
     *
     * @param providerNo the billing provider's number
     * @param from first billing date, inclusive
     * @param to last billing date, inclusive
     * @return the claim headers; their items are not loaded
     */
    List<BillingONCHeader1> findReportCenterOpenClaims(String providerNo, Date from, Date to);

    /**
     * The Billing Report Center's "Unsettled" list: the provider's claims submitted to OHIP and not yet
     * settled (status {@code B}) billed in the date range, with a patient, newest first (#5061).
     *
     * @param providerNo the billing provider's number
     * @param from first billing date, inclusive
     * @param to last billing date, inclusive
     * @return the claim headers; their items are not loaded
     */
    List<BillingONCHeader1> findReportCenterSubmittedClaims(String providerNo, Date from, Date to);

    /**
     * The provider's claims (not deleted) billed in the date range that hold a live item with one of the
     * service codes, newest first: the Billing Report Center's "OB" list (#5061).
     *
     * @param providerNo the billing provider's number
     * @param from first billing date, inclusive
     * @param to last billing date, inclusive
     * @param serviceCodes the service codes; empty finds nothing
     * @return the claim headers, each once; their items are not loaded
     */
    List<BillingONCHeader1> findReportCenterClaimsWithServiceCodes(String providerNo, Date from, Date to,
                                                                   List<String> serviceCodes);

    public List<BillingONCHeader1> findAllByPayProgram(String payProgram, int startIndex, int limit);

    /**
     * Returns lightweight billing DTOs for a demographic, bypassing the EAGER
     * BillingONItem collection (CascadeType.ALL). 16 fields vs 113.
     *
     * @param demographicNo Integer the patient demographic number
     * @return List of BillingONCListItemDTO
     * @since 2026-04-11
     */
    public List<BillingONCListItemDTO> findBillingDTOsByDemographicNo(Integer demographicNo);
}
