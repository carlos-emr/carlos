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
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.Date;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billings.ca.on.web.FluBillForm;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Wraps the {@link Billing} + {@link BillingDetail} persist pair under a
 * single {@code @Transactional} boundary so detail-persist failure rolls back
 * the parent {@code Billing} insert (preventing orphan parent-only rows).
 *
 * @since 2026-04-30
 */
@Service
@Transactional
public class FluBillingPersistenceService {

    private final BillingDao billingDao;
    private final BillingDetailDao billingDetailDao;
    private final BillingServiceDao serviceCodes;

    public FluBillingPersistenceService(BillingDao billingDao, BillingDetailDao billingDetailDao,
                                        BillingServiceDao serviceCodes) {
        this.billingDao = billingDao;
        this.billingDetailDao = billingDetailDao;
        this.serviceCodes = serviceCodes;
    }

    /**
     * Saves the bill for a flu shot.
     *
     * @param creator the number of the provider who is signed in
     * @return whether the bill was saved; nothing is written without a provider, a patient, a clinic and an appointment
     *         number, or without exactly one fee with cents for the service code
     */
    public boolean save(FluBillForm form, String creator) {
        BillingService fee = fee(form.svcCode());
        if (fee == null) {
            return false;
        }
        // The two hashes have to follow the six characters: "AB##CDEFGH" names no OHIP number.
        if (form.providers() == null || !form.providers().matches("[A-Za-z0-9]{6}##.+")) {
            MiscUtils.getLogger().error("Flu bill refused: {} names no provider", () -> LogSafe.sanitize(form.providers()));
            return false;
        }
        if (form.functionid() == null || form.clinicNo() == null || form.appointment_no() == null) {
            MiscUtils.getLogger().error("Flu bill refused: the number of the patient, clinic or appointment is missing");
            return false;
        }
        persistFluBilling(bill(form, fee, creator), detail(form, fee));
        return true;
    }

    /** The fee of the code, or null if it has none with cents. With several rows it is open which one is right. */
    private BillingService fee(String serviceCode) {
        List<BillingService> fees = serviceCodes.findByServiceCode(serviceCode);
        if (fees != null && fees.size() == 1 && fees.getFirst().getValue() != null
                && fees.getFirst().getValue().contains(".")) {
            return fees.getFirst();
        }
        MiscUtils.getLogger().error("Flu bill refused: {} rows for service code {}, or its fee has no cents",
                () -> fees == null ? 0 : fees.size(), () -> LogSafe.sanitize(serviceCode));
        return null;
    }

    private static Billing bill(FluBillForm form, BillingService fee, String creator) {
        Billing b = new Billing();
        b.setClinicNo(form.clinicNo());
        b.setDemographicNo(form.functionid());
        b.setProviderNo(form.providers().substring(8));
        b.setAppointmentNo(form.appointment_no());
        b.setOrganizationSpecCode("V03G");
        b.setDemographicName(form.demo_name());
        b.setHin(form.demo_hin());
        b.setUpdateDate(MyDateFormat.getSysDate(form.docdate()));
        b.setUpdateTime(new Date());
        b.setBillingDate(MyDateFormat.getSysDate(form.apptDate()));
        b.setBillingTime(MyDateFormat.getSysTime(form.start_time()));
        b.setClinicRefCode(form.clinic_ref_code());
        b.setContent(content(form));
        b.setTotal(fee.getValue());
        b.setStatus(form.xml_billtype());
        b.setDob(form.demo_dob());
        b.setVisitDate(null);
        b.setVisitType(form.xml_visittype());
        b.setProviderOhipNo(form.providers().substring(0, 6));
        b.setProviderRmaNo("");
        b.setApptProviderNo(form.apptProvider());
        b.setAsstProviderNo("0");
        b.setCreator(creator);
        return b;
    }

    private static BillingDetail detail(FluBillForm form, BillingService fee) {
        BillingDetail bd = new BillingDetail();
        bd.setServiceCode(form.svcCode());
        bd.setServiceDesc(fee.getDescription());
        bd.setBillingAmount(fee.getValue().replaceFirst("\\.", ""));
        bd.setDiagnosticCode(form.dxCode());
        bd.setAppointmentDate(MyDateFormat.getSysDate(form.apptDate()));
        bd.setStatus(form.xml_billtype());
        bd.setBillingUnit("1");
        return bd;
    }

    /** What the bill keeps about the referral and the patient, as XML. */
    private static String content(FluBillForm form) {
        String referringDoctor = "null".equals(form.rd()) ? "" : form.rd();
        String referringNumber = "null".equals(form.rdohip()) ? "000000" : form.rdohip();
        String province = StringUtils.isEmpty(form.demo_hctype()) || "null".equals(form.demo_hctype())
                ? "ON" : form.demo_hctype();
        return "<rdohip>" + escapeXml(referringNumber) + "</rdohip>"
                + "<rd>" + escapeXml(referringDoctor) + "</rd>"
                + "<hctype>" + escapeXml(province) + "</hctype>"
                + "<demosex>" + escapeXml(form.demo_sex()) + "</demosex>"
                + "<specialty>flu</specialty>";
    }

    private static String escapeXml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    /**
     * Atomically persist the {@code Billing} + paired {@code BillingDetail}.
     * Throwing from either persist rolls both back.
     *
     * @return the persisted Billing id (its primary key) — guaranteed non-null
     *         non-zero if this method returns normally.
     */
    public Integer persistFluBilling(Billing billing, BillingDetail detail) {
        billingDao.persist(billing);
        // PK is generated on persist; reading getId() here is valid.
        detail.setBillingNo(billing.getId());
        billingDetailDao.persist(detail);
        return billing.getId();
    }
}
