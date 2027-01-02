/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.math.BigDecimal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Properties;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.billing.CA.ON.model.Billing3rdPartyAddress;
import io.github.carlos_emr.carlos.commn.dao.Billing3rdPartyAddressDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

// NOTE: this service is read+write — multiple methods call DAO persist/merge
// (lines ~131, 148, 167, 183, 196). Class-level annotation MUST NOT be
// readOnly=true; Hibernate would skip the flush on those writes (or throw on
// commit, depending on the dialect). Same fix as BillingOnRaService.
/**
 * Side-effect service for the third-party invoice / payee workflow.
 * Wraps the {@code billing_3rdparty_address} CRUD plus the
 * {@code billing_on_ext} key/value rows that store per-invoice third-party
 * billing details (Bill To, payment type, payment date, etc.). Reads
 * sit alongside the writes because the correction page typically loads
 * the existing third-party state, mutates one or two keys, and persists —
 * splitting them would create artificial coupling.
 *
 * <p>Replaces the legacy {@code JdbcBilling3rdPartImpl} shim that lived
 * in {@code data/}.</p>
 *
 * @since 2026-04-26
 */
@org.springframework.stereotype.Service
@org.springframework.transaction.annotation.Transactional
public class BillingThirdPartyService {

    private final ClinicDAO clinicDao;
    private final Billing3rdPartyAddressDao dao;
    private final BillingONExtDao extDao;
    private final BillingPaymentTypeDao typeDao;
    private final PhoneOriginalDao phoneOriginals;
    private final PlatformTransactionManager transactionManager;

    /** Test-friendly constructor — package-private, takes DAO mocks directly. */
    BillingThirdPartyService(ClinicDAO clinicDao, Billing3rdPartyAddressDao dao, BillingONExtDao extDao,
            BillingPaymentTypeDao typeDao, PhoneOriginalDao phoneOriginals,
            PlatformTransactionManager transactionManager) {
        this.clinicDao = clinicDao;
        this.dao = dao;
        this.extDao = extDao;
        this.typeDao = typeDao;
        this.phoneOriginals = phoneOriginals;
        this.transactionManager = transactionManager;
    }

    public static final String ACTIVE = "1";
    public static final String INACTIVE = "0";

    public Properties get3rdPartBillProp(String invNo) {
        Properties retval = new Properties();
        for (BillingONExt b : extDao.getBillingExtItems(invNo)) {
            retval.setProperty(StringUtils.trimToEmpty(b.getKeyVal()), StringUtils.trimToEmpty(b.getValue()));
        }
        return retval;
    }

    /**
     * Inactive-status counterpart of {@link #get3rdPartBillProp(String)}, read by
     * the bill-correction screen.
     *
     * <p>{@code billing_on_ext.key_val} and {@code value} are both nullable, and
     * {@link Properties} is a {@code Hashtable} that rejects a null key or value —
     * so a single null column here took the correction screen down with an
     * unhandled NPE ("CARLOS Error: 500"). Coalesced the same way the active
     * variant above already does.</p>
     */
    public Properties get3rdPartBillPropInactive(String invNo) {
        Properties retval = new Properties();
        for (BillingONExt b : extDao.getInactiveBillingExtItems(invNo)) {
            retval.setProperty(StringUtils.trimToEmpty(b.getKeyVal()), StringUtils.trimToEmpty(b.getValue()));
        }
        return retval;
    }

    /**
     * Clinic letterhead fields for the third-party invoice.
     *
     * <p>Every {@code clinic} column read here is nullable — {@code clinic_name},
     * {@code clinic_phone} and {@code clinic_province} are {@code DEFAULT NULL},
     * so an install that never filled in the clinic details stores nulls. Passing
     * one to {@code Properties.setProperty} throws, and this method runs
     * unconditionally when the invoice view model is assembled, so a single blank
     * clinic field made the whole "Settle &amp; Print" invoice answer
     * "CARLOS Error: 500". Coalesce to empty; the consumer already substitutes ""
     * via {@code getProperty(key, "")}, so a blank field simply renders blank.</p>
     */
    public Properties getLocalClinicAddr() {
        Properties retval = new Properties();

        Clinic clinic = clinicDao.getClinic();
        if (clinic != null) {
            retval.setProperty("clinic_name", StringUtils.trimToEmpty(clinic.getClinicName()));
            retval.setProperty("clinic_address", StringUtils.trimToEmpty(clinic.getClinicAddress()));
            retval.setProperty("clinic_city", StringUtils.trimToEmpty(clinic.getClinicCity()));
            retval.setProperty("clinic_province", StringUtils.trimToEmpty(clinic.getClinicProvince()));
            retval.setProperty("clinic_postal", StringUtils.trimToEmpty(clinic.getClinicPostal()));
            retval.setProperty("clinic_phone", StringUtils.trimToEmpty(clinic.getClinicPhone()));
            retval.setProperty("clinic_fax", StringUtils.trimToEmpty(clinic.getClinicFax()));
        }

        return retval;
    }

    public Properties get3rdPayMethod() {
        Properties retval = new Properties();
        List<BillingPaymentType> types = typeDao.findAll();
        for (BillingPaymentType t : types) {
            retval.setProperty(String.valueOf(t.getId()), t.getPaymentType());
        }
        return retval;
    }

    public enum AddressSaveResult {
        SAVED,
        /** No company name was searched. */
        NOTHING_SEARCHED,
        /** The name was changed after the search, so it is not known whether the address book has it. */
        OTHER_NAME_SEARCHED,
        /** A phone number was refused, or the address does not exist any more. */
        NOT_SAVED
    }

    /**
     * Saves the form of the address editor, if its name is still the one that was searched.
     *
     * @param id           the address to change, or {@code null} for a new one
     * @param searchedName the name of the last search, or {@code null} if there was none
     */
    public AddressSaveResult saveSearchedAddress(HttpServletRequest request, HttpServletResponse response, Integer id,
                                                 String searchedName) {
        if (searchedName == null) {
            return AddressSaveResult.NOTHING_SEARCHED;
        }
        if (!searchedName.equals(request.getParameter("company_name"))) {
            return AddressSaveResult.OTHER_NAME_SEARCHED;
        }
        return saveAddressForm(request, response, id, addressValues(request)) == null ? AddressSaveResult.NOT_SAVED : AddressSaveResult.SAVED;
    }

    /** The address in the form of the address editor. A field that was not sent is empty. */
    public static Properties addressValues(HttpServletRequest request) {
        Properties val = new Properties();
        for (String field : List.of("attention", "company_name", "address", "city", "province", "postcode", "telephone", "fax")) {
            val.setProperty(field, Objects.toString(request.getParameter(field), ""));
        }
        return val;
    }

    private static void copyAddress(Billing3rdPartyAddress b, Properties val) {
        b.setAttention(val.getProperty("attention", ""));
        b.setCompanyName(val.getProperty("company_name", ""));
        b.setAddress(val.getProperty("address", ""));
        b.setCity(val.getProperty("city", ""));
        b.setProvince(val.getProperty("province", ""));
        b.setPostalCode(val.getProperty("postcode", ""));
    }

    /** Validate the two visible controls before changing any part of an address. */
    public Integer saveAddressForm(HttpServletRequest request, HttpServletResponse response, Integer id, Properties val) {
        var row = id == null ? new Billing3rdPartyAddress() : dao.find(id.intValue());
        if (row == null) return null;
        var phones = new PhoneColumnForm(request, "billing_on_3rdPartyAddress", null);
        phones.add("telephone", "telephone", "admin.billingreferralAdmin.col.phone", row.getTelephone(),
                row::setTelephone, () -> row.telephoneAsNumber().stored());
        phones.add("fax", "fax", "admin.billingreferralAdmin.col.fax", row.getFax(),
                row::setFax, () -> row.faxAsNumber().stored());
        var checked = phones.check();
        if (checked.refused()) {
            phones.refuse(checked, response);
            return null;
        }
        phones.save(checked, () -> {
            copyAddress(row, val);
            if (id == null) {
                // Both physical columns require an empty string when the new form has no number.
                if (row.getTelephone() == null) row.setTelephone("");
                if (row.getFax() == null) row.setFax("");
                dao.persist(row);
            } else {
                dao.merge(row);
            }
        }, row::getId, phoneOriginals, transactionManager);
        return row.getId();
    }

    // 3rd bill ins. address
    public int addOne3rdAddrRecord(Properties val) {
        Billing3rdPartyAddress b = new Billing3rdPartyAddress();
        copyAddress(b, val);
        b.setTelephone(val.getProperty("telephone", ""));
        b.setFax(val.getProperty("fax", ""));

        dao.persist(b);

        return b.getId();
    }

    public boolean update3rdAddr(String id, Properties val) {
        Billing3rdPartyAddress b = dao.find(Integer.parseInt(id));
        if (b != null) {
            copyAddress(b, val);
            b.setTelephone(val.getProperty("telephone", ""));
            b.setFax(val.getProperty("fax", ""));
            dao.merge(b);
            return true;
        }
        MiscUtils.getLogger().warn("BillingThirdPartyService.update3rdAddr: address id {} not found", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                LogSafe.sanitize(id));
        return false;
    }

    public boolean add3rdBillExt(String billingNo, String demoNo, String key, String value) {
        BillingONExt b = new BillingONExt();
        b.setBillingNo(Integer.parseInt(billingNo));
        b.setDemographicNo(Integer.parseInt(demoNo));
        b.setKeyVal(key);
        b.setDateTime(new Date());
        b.setStatus(ACTIVE.toCharArray()[0]);

        if (value == null && extDao.isNumberKey(key)) {
            value = "0.00";
        }
        b.setValue(value);

        extDao.persist(b);

        return true;
    }

    public boolean keyExists(String billingNo, String key) {
        List<BillingONExt> results = extDao.findByBillingNoAndKey(Integer.parseInt(billingNo), key);
        if (results.isEmpty())
            return false;
        return true;
    }

    public boolean updateKeyStatus(String billingNo, String key, String status) {
        List<BillingONExt> results = extDao.findByBillingNoAndKey(Integer.parseInt(billingNo), key);
        for (BillingONExt result : results) {
            result.setStatus(status.toCharArray()[0]);
            extDao.merge(result);
        }
        return true;
    }

    /**
     * Sets an invoice value and marks it active.
     *
     * <p>For an {@linkplain BillingONExtDao#ACCOUNT_KEYS account key} only the invoice-level rows
     * (no {@code payment_id}) are updated: a row linked to a payment is that payment's record,
     * and OSCAR 19 kept each correction-page payment's amount there (see
     * {@code BillingPaymentLedger}). When the invoice has only such linked rows, an
     * invoice-level row is added beside them. Other keys update every row, as before.</p>
     */
    public boolean updateKeyValue(String billingNo, String key, String value) {
        int billNo = Integer.parseInt(billingNo);
        List<BillingONExt> results = extDao.findByBillingNoAndKey(billNo, key);
        if (BillingONExtDao.isAccountKey(key)) {
            List<BillingONExt> invoiceRows = extDao.findInvoiceRows(billNo, key);
            if (invoiceRows.isEmpty() && !results.isEmpty()) {
                return add3rdBillExt(billingNo, String.valueOf(results.get(0).getDemographicNo()), key, value);
            }
            results = invoiceRows;
        }
        for (BillingONExt result : results) {
            result.setValue(value);
            result.setStatus('1');
            extDao.merge(result);
        }
        return true;
    }

    public List<Properties> get3rdAddrNameList() {
        List<Properties> ret = new ArrayList<Properties>();

        List<Billing3rdPartyAddress> results = dao.findAll();
        Collections.sort(results, Billing3rdPartyAddress.COMPANY_NAME_COMPARATOR);
        for (Billing3rdPartyAddress result : results) {
            Properties prop = new Properties();
            prop.setProperty("id", result.getId().toString());
            prop.setProperty("company_name", result.getCompanyName());
            ret.add(prop);
        }
        return ret;
    }

    /*
     * seems this method not used by any one.
     * public List get3rdAddrList(String keyword, String field) {
     * Properties prop = new Properties();
     * List<Properties> ret = new ArrayList<Properties>();
     * List<Billing3rdPartyAddress> addressList = daos.findAddressesByOneField(field,
     * keyword);
     * if(addressList != null) {
     * for(Billing3rdPartyAddress b : addressList) {
     * prop.setProperty("id", b.getId().toString());
     * prop.setProperty("attention", b.getAttention());
     * prop.setProperty("company_name", b.getCompanyName());
     * prop.setProperty("address", b.getAddress());
     * prop.setProperty("city", b.getCity());
     * prop.setProperty("province", b.getProvince());
     * prop.setProperty("postcode", b.getPostalCode());
     * prop.setProperty("telephone", b.getTelephone());
     * prop.setProperty("fax", b.getFax());
     *
     * ret.add(prop);
     * }
     * }
     *
     * return ret;
     * }
     */

    public Properties get3rdAddr(String id) {
        Properties prop = new Properties();
        Billing3rdPartyAddress b = dao.find(Integer.parseInt(id));
        if (b != null) {
            prop.setProperty("id", id);
            prop.setProperty("attention", b.getAttention());
            prop.setProperty("company_name", b.getCompanyName());
            prop.setProperty("address", b.getAddress());
            prop.setProperty("city", b.getCity());
            prop.setProperty("province", b.getProvince());
            prop.setProperty("postcode", b.getPostalCode());
            prop.setProperty("telephone", java.util.Objects.toString(b.getTelephone(), ""));
            prop.setProperty("fax", java.util.Objects.toString(b.getFax(), ""));
        }

        return prop;
    }

    public Properties get3rdAddrProp(String name) {
        Properties prop = new Properties();
        List<Billing3rdPartyAddress> results = dao.findByCompanyName(name);
        for (Billing3rdPartyAddress b : results) {
            prop.setProperty("id", b.getId().toString());
            prop.setProperty("attention", b.getAttention());
            prop.setProperty("company_name", b.getCompanyName());
            prop.setProperty("address", b.getAddress());
            prop.setProperty("city", b.getCity());
            prop.setProperty("province", b.getProvince());
            prop.setProperty("postcode", b.getPostalCode());
            prop.setProperty("telephone", java.util.Objects.toString(b.getTelephone(), ""));
            prop.setProperty("fax", java.util.Objects.toString(b.getFax(), ""));
        }
        return prop;
    }

    public Properties getGstTotal(String invNo) {
        Properties retval = new Properties();
        BigDecimal gst = extDao.getAccountVal(Integer.parseInt(invNo), "gst");
        retval.setProperty("gst", String.valueOf(gst));

        return retval;
    }

}
