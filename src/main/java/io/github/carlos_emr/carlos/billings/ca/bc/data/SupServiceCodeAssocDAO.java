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

package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingTrayFee;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import org.springframework.stereotype.Repository;

import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Performing CRUD operations on Billing Procedure/Tray Fee Associations. Some Procedures are automatically associated with certain tray fees
 */
@Repository
public class SupServiceCodeAssocDAO extends AbstractDaoImpl<BillingTrayFee> {

    public static final String KEY_ASSOCIATION_STATUS = "associationStatus";
    public static final String KEY_BILLING_SERVICE_TRAY_NO = "billingServiceTrayNo";
    public static final String KEY_BILLING_SERVICE_NO = "billingServiceNo";
    public static final String KEY_ID = "id";

    public static final int VALUE_BY_CODE = 1;
    public static final int VALUE_BY_ID = 2;

    public SupServiceCodeAssocDAO() {
        super(BillingTrayFee.class);
    }

    /**
     * Returns available procedure code/tray fee code associations. Map uses KEY_* contains available in this DAO for storing the values.
     *
     * @return List
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, String>> getServiceCodeAssociactions() {
        // TODO test me
        return mapAssociations(entityManager.createQuery(getBaseQuery()).getResultList());
    }

    /**
     * Reads fifty tray associations per page in ascending association-ID order, clamping past the last page.
     *
     * @param page int the nonnegative, zero-based page number
     * @return QueryPage of Map from String to String containing the mapped rows and exact association total
     * @throws IllegalArgumentException if page is negative
     * @throws ArithmeticException if the last page or row offset exceeds int capacity
     */
    public io.github.carlos_emr.carlos.commn.dao.QueryPage<Map<String, String>> getServiceCodeAssociationsPage(int page) {
        String query = "SELECT btf FROM BillingTrayFee btf";
        var rows = io.github.carlos_emr.carlos.commn.dao.QueryPage.load(entityManager,
                entityManager.createQuery(query), query, page, 50, "btf.id", false, BillingTrayFee.class);
        return new io.github.carlos_emr.carlos.commn.dao.QueryPage<>(mapAssociations(rows.getRows()),
                rows.total(), rows.page(), rows.size());
    }

    private List<Map<String, String>> mapAssociations(List<BillingTrayFee> btfs) {
        List<Map<String, String>> ret = new ArrayList<>();
        for (BillingTrayFee btf : btfs) {
            Map<String, String> map = new HashMap<String, String>();
            map.put(KEY_ID, btf.getId().toString());
            map.put(KEY_BILLING_SERVICE_NO, this.getBillingServiceValue(btf.getBillingServiceNo(), SupServiceCodeAssocDAO.VALUE_BY_ID));
            map.put(KEY_BILLING_SERVICE_TRAY_NO, this.getBillingServiceValue(btf.getBillingServiceTrayNo(), SupServiceCodeAssocDAO.VALUE_BY_ID));
            map.put(KEY_ASSOCIATION_STATUS, "");
            ret.add(map);
        }
        return ret;
    }

    /**
     * Returns a Map of ServiceCode associations
     * Key = Service Code
     * Value = Tray Fee
     *
     * @return Map
     */
    @SuppressWarnings("unchecked")
    public Map<String, String> getAssociationKeyValues() {
        // TODO test me
        // TODO replace with find all
        List<BillingTrayFee> btfs = entityManager.createQuery("SELECT x FROM BillingTrayFee x").getResultList();
        Map<String, String> ret = new HashMap<String, String>();
        for (BillingTrayFee btf : btfs) {
            String key = this.getBillingServiceValue(btf.getBillingServiceNo(), SupServiceCodeAssocDAO.VALUE_BY_ID);
            String value = this.getBillingServiceValue(btf.getBillingServiceTrayNo(), SupServiceCodeAssocDAO.VALUE_BY_ID);
            ret.put(key, value);
        }
        return ret;
    }

    /**
     * Saves or updates(if exists) a procedure/tray fee association
     *
     * @param primaryCode   String
     * @param secondaryCode String
     */
    public void saveOrUpdateServiceCodeAssociation(String primaryCode, String secondaryCode) {
        String primaryCodeId = getBillingServiceValue(primaryCode, SupServiceCodeAssocDAO.VALUE_BY_CODE);
        String secondaryCodeId = getBillingServiceValue(secondaryCode, SupServiceCodeAssocDAO.VALUE_BY_CODE);

        TypedQuery<BillingTrayFee> query = createQuery("btf", "btf.billingServiceNo = ?1");
        query.setParameter(1, primaryCodeId);

        BillingTrayFee btf = null;
        for (BillingTrayFee b : query.getResultList()) {
            btf = b;
            break;
        }

        if (btf == null) {
            btf = new BillingTrayFee();
            btf.setBillingServiceNo(primaryCodeId);
        }
        btf.setBillingServiceTrayNo(secondaryCodeId);
        saveEntity(btf);
    }

    /**
     * Returns the monetary value of the specified service code
     *
     * @param primaryCode String - The Service Code
     * @param type        int - The type of query to perform using either the billingservice_no or service_code fields
     *                    as criterion for searching the code value
     * @return String
     */
    @SuppressWarnings("unchecked")
    private String getBillingServiceValue(String code, int type) {
        String queryString = "";
        Object queryParam = null;

        if (type == SupServiceCodeAssocDAO.VALUE_BY_CODE) {
            queryString = "FROM BillingService bs WHERE bs.serviceCode = ?1";
            queryParam = code;
        } else if (type == SupServiceCodeAssocDAO.VALUE_BY_ID) {
            queryString = "FROM BillingService bs WHERE bs.billingserviceNo = ?1";
            queryParam = ConversionUtils.fromIntString(code);
        } else {
            throw new IllegalArgumentException("Unsupported type" + type);
        }

        Query query = entityManager.createQuery(queryString);
        query.setParameter(1, queryParam);

        List<BillingService> billingServices = query.getResultList();
        if (billingServices.isEmpty()) return "";

        BillingService firstAvailableBillingService = billingServices.get(0);
        if (type == SupServiceCodeAssocDAO.VALUE_BY_CODE) {
            return String.valueOf(firstAvailableBillingService.getBillingserviceNo());
        } else {
            return firstAvailableBillingService.getServiceCode();
        }
    }

    /**
     * Removes a service code association
     *
     * @param id String - The id of the service code
     */
    public void deleteServiceCodeAssociation(String id) {
        BillingTrayFee deletionCandidate = find(ConversionUtils.fromIntString(id));
        if (deletionCandidate != null) entityManager.remove(deletionCandidate);
    }
}
