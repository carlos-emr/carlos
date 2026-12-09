/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HexFormat;
import java.util.List;
import java.util.ListIterator;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.BillingBean;
import io.github.carlos_emr.BillingDataBean;
import io.github.carlos_emr.BillingItemBean;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.RecycleBin;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LogSafe;

/**
 * Transactional write side for BC billing corrections.
 *
 * <p>A correction is applied only over the invoice it was started from (issue #7114): the entry
 * page records the stored invoice's {@linkplain #rowState(int) state}, and {@link #submit} locks the
 * invoice row and refuses with {@link StaleCorrectionException} when that state has changed, for
 * example because a correction from another window was submitted first.</p>
 *
 * @since 2026-05-01
 */
@Service
@Transactional
public class BillingCorrectionSubmitService {

    private final BillingDetailDao billingDetailDao;
    private final RecycleBinDao recycleBinDao;
    private final BillingDao billingDao;

    public BillingCorrectionSubmitService(BillingDetailDao billingDetailDao,
                                          RecycleBinDao recycleBinDao,
                                          BillingDao billingDao) {
        this.billingDetailDao = billingDetailDao;
        this.recycleBinDao = recycleBinDao;
        this.billingDao = billingDao;
    }

    /**
     * Thrown, rolling the correction back, when the invoice is not in the state the correction was
     * started from. Carries no invoice content.
     */
    public static final class StaleCorrectionException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        StaleCorrectionException() {
            super("BC billing correction refused: the invoice changed after the correction was started");
        }
    }

    /**
     * The state of a stored invoice, for telling whether it changed between the start of a
     * correction and its submit.
     *
     * <p>A digest of the header fields a correction writes and of every detail row: its id, status
     * and every field a correction replaces, so an edit made to a row in place is seen too.
     * {@code update_date} alone cannot tell: it holds a day, so two corrections on one day leave it
     * unchanged. Every submit marks the existing detail rows deleted and inserts new ones, so the
     * detail rows change with every correction, even one that repeats the stored values.</p>
     *
     * @param billingNo the invoice number
     * @return the state, or null when there is no such invoice
     */
    @Transactional(readOnly = true)
    public String rowState(int billingNo) {
        Billing b = billingDao.find(billingNo);
        return b == null ? null : rowState(b, billingDetailDao.findAllIncludingDeletedByBillingNo(billingNo));
    }

    /**
     * Applies a reviewed correction to its invoice.
     *
     * @param providerNo the provider submitting the correction
     * @param billingDataBean the corrected header, naming the invoice
     * @param billingBean the corrected service lines
     * @param expectedRowState the invoice's {@link #rowState(int) state} when the correction was
     *        started; the correction is refused when the stored invoice no longer has it, or when
     *        it is null
     * @param claim the once-only submission claim to observe this transaction, or null
     * @throws StaleCorrectionException when the invoice changed since the correction was started
     */
    public void submit(String providerNo, BillingDataBean billingDataBean, BillingBean billingBean,
                       String expectedRowState, FormSubmissionGuard.Claim claim) {
        if (claim != null) {
            // First, so a rollback (a refused or failed correction) frees the form for a retry.
            claim.storageStarted();
        }
        String billingNoStr = billingDataBean.getBilling_no();
        int billingNo = Integer.parseInt(billingNoStr);
        String content = billingDataBean.getContent();
        String total = billingDataBean.getTotal();
        // Locked until commit, so two windows' corrections of one invoice cannot both pass the check.
        Billing b = billingDao.findForUpdate(billingNo);
        if (b == null) {
            throw new IllegalStateException("BC billing correction rejected: billing record not found [billingNo="
                    + LogSafe.sanitize(billingNoStr) + "]");
        }
        if (expectedRowState == null
                || !expectedRowState.equals(rowState(b, billingDetailDao.findAllIncludingDeletedByBillingNo(billingNo)))) {
            throw new StaleCorrectionException();
        }

        GregorianCalendar now = new GregorianCalendar();

        RecycleBin recycleBin = new RecycleBin();
        recycleBin.setProviderNo(providerNo);
        recycleBin.setTableName("billing");
        recycleBin.setTableContent(content);
        recycleBin.setUpdateDateTime(new java.util.Date());
        recycleBinDao.persist(recycleBin);

        for (BillingDetail bd : billingDetailDao.findAllIncludingDeletedByBillingNo(billingNo)) {
            bd.setStatus("D");
            billingDetailDao.merge(bd);
        }

        b.setHin(billingDataBean.getHin());
        b.setDob(billingDataBean.getDob());
        b.setVisitType(billingDataBean.getVisittype());
        b.setVisitDate(ConversionUtils.fromDateString(billingDataBean.getVisitdate()));
        b.setClinicRefCode(billingDataBean.getClinic_ref_code());
        b.setProviderNo(billingDataBean.getProviderNo());
        b.setStatus(billingDataBean.getStatus());
        b.setUpdateDate(ConversionUtils.fromDateString(
                now.get(Calendar.YEAR) + "-" + (now.get(Calendar.MONTH) + 1) + "-" + now.get(Calendar.DAY_OF_MONTH)));
        b.setTotal(total);
        b.setContent(content);
        billingDao.merge(b);

        ListIterator it = billingBean.getBillingItems().listIterator();
        while (it.hasNext()) {
            BillingItemBean billingItem = (BillingItemBean) it.next();

            BillingDetail bd = new BillingDetail();
            bd.setBillingNo(billingNo);
            bd.setServiceCode(billingItem.getService_code());
            bd.setServiceDesc(billingItem.getDesc());
            bd.setBillingAmount(billingItem.getService_value());
            bd.setDiagnosticCode(billingItem.getDiag_code());
            bd.setAppointmentDate(MyDateFormat.getSysDate(billingDataBean.getBilling_date()));
            bd.setStatus(billingDataBean.getStatus());
            bd.setBillingUnit(billingItem.getQuantity());
            billingDetailDao.persist(bd);
        }
    }

    static String rowState(Billing b, List<BillingDetail> details) {
        StringBuilder state = new StringBuilder();
        for (Object field : new Object[] {b.getStatus(), b.getTotal(), b.getContent(), b.getHin(), b.getDob(),
                b.getVisitType(), b.getVisitDate(), b.getClinicRefCode(), b.getProviderNo(), b.getUpdateDate()}) {
            appendField(state, field);
        }
        details.stream().sorted(Comparator.comparing(BillingDetail::getId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .forEach(detail -> {
                    for (Object field : new Object[] {detail.getId(), detail.getStatus(), detail.getServiceCode(),
                            detail.getServiceDesc(), detail.getBillingAmount(), detail.getDiagnosticCode(),
                            detail.getAppointmentDate(), detail.getBillingUnit()}) {
                        appendField(state, field);
                    }
                });
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(state.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    /** Length-prefixed, so no field's text can be read as a boundary between two fields. */
    private static void appendField(StringBuilder state, Object field) {
        String text = field instanceof Date date ? Long.toString(date.getTime()) : field == null ? null : field.toString();
        if (text == null) {
            state.append("-;");
        } else {
            state.append(text.length()).append(':').append(text).append(';');
        }
    }
}
