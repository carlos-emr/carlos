/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.BillingService;

public interface BillingServiceDao extends AbstractDao<BillingService> {

    record TimeRule(String serviceCode, String timeRange) { }
    record ConditionRule(String serviceCode, String conditionCode) { }
    record CodeDescription(String code, String description) { }

    List<TimeRule> findTimeRules();
    List<ConditionRule> findAllConditionRules();
    List<ConditionRule> findConditionRules(String serviceCode);
    List<String> findVisitTypes();
    List<CodeDescription> findCodeDescriptions(String descriptionPrefix);
    String findFirstPrice(String serviceCode);
    static public final String BC = "BC";

    List<BillingService> getBillingCodeAttr(String serviceCode);

    boolean codeRequiresSLI(String code);

    List<BillingService> findBillingCodesByCode(String code, String region);

    List<BillingService> findByServiceCode(String code);

    /**
     * Adds a new private code only if none exists, serializing private-code additions in this database
     * until the caller's transaction completes. Existing fee-history rows are left unchanged.
     * @return false when the code is already present
     */
    boolean persistPrivateCodeIfAbsent(BillingService code);

    /** Serialize a manual dated fee write in the caller's read-committed transaction. */
    void lockForDatedFeeWrite();

    List<BillingService> findByServiceCodeAndDate(String code, Date date);

    List<BillingService> findByServiceCodes(List<String> codes);

    List<io.github.carlos_emr.carlos.billings.ca.on.dto.PrivateBillingCode> finAllPrivateCodes();

    List<BillingService> findBillingCodesByCode(String code, String region, int order);

    List<BillingService> findBillingCodesByCode(String code, String region, Date billingDate, int order);

    String searchDescBillingCode(String code, String region);

    List<BillingService> search(String str, String region, Date billingDate);

    BillingService searchBillingCode(String str, String region);

    BillingService searchBillingCode(String str, String region, Date billingDate);

    /**
     * Latest fee for one literal code and region at the service date, or null when none applies.
     * Ties use the last inserted row. The caller checks termination on this row so an earlier fee
     * cannot take its place after the code expires.
     */
    BillingService findLatestFee(String code, String region, Date serviceDate);

    BillingService searchPrivateBillingCode(String privateCode, Date billingDate);

    boolean editBillingCodeDesc(String desc, String val, Integer codeId);

    boolean editBillingCode(String val, Integer codeId);

    boolean insertBillingCode(String code, String date, String description, String termDate, String region);

    Date getLatestServiceDate(Date endDate, String serviceCode);

    Object[] getUnitPrice(String bcode, Date date);

    String getUnitPercentage(String bcode, Date date);

    List<BillingService> findBillingCodesByFontStyle(Integer styleId);

    List<BillingService> findByRegionGroupAndType(String billRegion, String serviceGroup, String serviceType);

    List<BillingService> findByServiceCodeOrDescription(String serviceCode);

    List<BillingService> findMostRecentByServiceCode(String serviceCode);

    List<BillingService> findAll();

    List<Object[]> findSomethingByBillingId(Integer billingNo);

    /** Loads only the form, avoiding nullable primitive invoice fields in the legacy tuple query. */
    List<io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb> findOpenWcbFormsByBillingId(Integer billingNo);

    List<BillingService> findGst(String code, Date date);

    List<BillingService> search_service_code(String code, String code1, String code2, String desc, String desc1, String desc2);

    List<BillingService> findByServiceCodeAndLatestDate(String serviceCode, Date date);

    List<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceCodeMagicRow> findBillingServiceAndCtlBillingServiceByMagic(String serviceType, String serviceGroup, Date billReferenceDate);

    /**
     * Returns the distinct service code when {@code serviceCode} is billable on
     * {@code serviceDate}: the row in effect on that date (the latest
     * {@code billingserviceDate} on or before it, the same rule the billing form's code
     * lookups apply) must terminate after it.
     *
     * <p>A code whose earliest row takes effect after {@code serviceDate} has no row in effect
     * and is therefore not returned, so a stale or crafted submission of a fee dated before its
     * effective date (e.g. the 2026 OMA uninsured fees) is rejected the same way as an unknown
     * code.</p>
     *
     * <p>This is an equality match, not {@code LIKE}: pass the code as stored. Do not escape
     * {@code _} or {@code %}; private codes start with {@code _} (e.g. {@code _OMA_A003}).</p>
     *
     * @param serviceCode the literal service code
     * @param serviceDate the bill's service date; the row in effect on it must terminate after it
     * @return the matching code, or an empty list
     */
    List<Object> findBillingCodesByCodeAndTerminationDate(String serviceCode, Date serviceDate);

    String getCodeDescription(String val, String billReferalDate);
}
