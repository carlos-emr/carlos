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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingHistory;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.entities.BillHistory;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * BillingHistoryDAO is responsible for providing database CRUD operations
 * on the BillHistory Object
 *
 * @author not attributable
 * @version 1.0
 */
public class BillingHistoryDAO {

    /** Width of {@code billing_history.amount_received}: a nine-character claim amount and a minus sign. */
    private static final int AMOUNT_RECEIVED_WIDTH = 10;

    private BillingHistoryDao dao = SpringUtils.getBean(BillingHistoryDao.class);

    public BillingHistoryDAO() {
    }

    /**
     * Retrieves a List of BillHistory instances according to the specified billingMaster number
     *
     * @param billingMasterNo - The String billingMaster Number
     * @return List - The List of BillHistory instances
     */
    public List<BillHistory> getBillHistory(String billingMasterNo) {
        List<BillHistory> result = new ArrayList<BillHistory>();
        for (Object[] b : dao.findByBillingMasterNo(ConversionUtils.fromIntString(billingMasterNo))) {
            result.add(toBillHistory((BillingHistory) b[0], (BillingPaymentType) b[1]));
        }
        return result;
    }

    private BillHistory toBillHistory(BillingHistory bh, BillingPaymentType bpt) {
        BillHistory result = new BillHistory();
        result.setId(bh.getId());
        result.setBillingMasterNo(bh.getBillingMasterNo());
        result.setBillingStatus(bh.getStatus());
        result.setArchiveDate(bh.getCreationDate());
        result.setPractitioner_no(bh.getPractitionerNo());
        result.setBillingtype(bh.getBillingType());
        result.setSeqNum(bh.getSeqNum());
        result.setAmountText(bh.getAmount());
        result.setAmountReceived(ConversionUtils.fromDoubleString(bh.getAmountReceived()));
        result.setPaymentTypeId(bpt == null ? java.util.Objects.toString(bh.getPaymentTypeId(), "") : bpt.getId().toString());
        result.setPaymentTypeDesc(bpt == null ? "" : bpt.getPaymentType());
        return result;
    }

    /**
     * Returns a List of BillHistory instances according to the specified billing number
     *
     * @param billingNo - The String billingNo Number
     * @return List - The List of BillHistory instances
     */
    public List<BillHistory> getBillHistoryByBillNo(String billingNo) {
        List<BillHistory> result = new ArrayList<BillHistory>();
        for (Object[] i : dao.findBillingHistoryByBillingNo(ConversionUtils.fromIntString(billingNo))) {
            BillingHistory bh = (BillingHistory) i[1];
            BillingPaymentType bpt = (BillingPaymentType) i[2];

            result.add(toBillHistory(bh, bpt));
        }
        return result;
    }

    /**
     * @param history
     */
    public void createBillingHistoryArchive(BillHistory history) {

        BillingHistory b = new BillingHistory();
        b.setBillingMasterNo(history.getBillingMasterNo());
        b.setStatus(history.getBillingStatus());
        b.setCreationDate(new Date());
        b.setPractitionerNo(history.getPractitioner_no());
        b.setBillingType(history.getBillingtype());
        b.setSeqNum(history.getSeqNum());
        b.setAmount(history.getAmountText());
        b.setAmountReceived(amountReceivedText(history.getAmountReceived()));
        b.setPaymentTypeId(Integer.parseInt(history.getPaymentTypeId()));

        dao.persist(b);
    }

    /**
     * Formats a payment or adjustment amount for {@code billing_history.amount_received} without scientific notation.
     * The packaged server cuts text that is too long for its column without an error, and the balance is then wrong.
     *
     * @param amount double the payment or adjustment amount
     * @return String plain decimal representation fitting {@code billing_history.amount_received}
     * @throws IllegalArgumentException if {@code amount} is non-finite or its decimal text exceeds column width
     */
    public static String amountReceivedText(double amount) {
        if (!Double.isFinite(amount)) {
            throw new IllegalArgumentException("Invalid BC billing adjustment");
        }
        BigDecimal normalized = BigDecimal.valueOf(amount == 0.0 ? 0.0 : amount);
        if (normalized.scale() < 1) {
            normalized = normalized.setScale(1);
        }
        String text = normalized.toPlainString();
        if (text.length() > AMOUNT_RECEIVED_WIDTH) {
            throw new IllegalArgumentException("Invalid BC billing adjustment");
        }
        return text;
    }

    /**
     * Saves a new new billing history instance, associated with the specified billingMaster Number
     *
     * @param billMasterNo String - The BillingMaster record that the archive is associated with
     */
    public void createBillingHistoryArchive(String billMasterNo) {
        createBillingHistoryArchive(billMasterNo, null);
    }

    /** Record the incoming Teleplan sequence verbatim, including leading zeros and rollover. */
    public void createBillingHistoryArchive(String billMasterNo, String remittanceSequence) {
        withCurrentBillState(billMasterNo, remittanceSequence, item -> {
            if (item == null) {
                throw new IllegalStateException("Archive Not Created for Billing Master Number - " + billMasterNo);
            }
            createBillingHistoryArchive(item);
        });
    }

    private void withCurrentBillState(String billMasterNo, String remittanceSequence, Consumer<BillHistory> archive) {
        final int masterNo;
        try {
            masterNo = Integer.parseInt(billMasterNo);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Invalid billing master number", invalid);
        }
        if (remittanceSequence != null) {
            // C12 and S01–S04 imports already hold the claim lock in their transaction.
            archive.accept(getCurrentBillItemState(masterNo, remittanceSequence));
            return;
        }
        // Hold the same row lock from before the state and sequence reads through the history write.
        new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class)).executeWithoutResult(status -> {
            var claim = SpringUtils.getBean(BillingmasterDAO.class).lockForRemittance(masterNo);
            archive.accept(claim == null ? null : getCurrentBillItemState(masterNo, null));
        });
    }

    /**
     * Returns a BillHistoryItem representing the current state of a BillingMaster record.
     * Returns null if no record exists for the supplied billingMaster number
     *
     * @param masterNo billing master number
     * @param remittanceSequence sequence from the current record, or null outside a remittance import
     * @return BillHistoryItem
     */
    private BillHistory getCurrentBillItemState(int masterNo, String remittanceSequence) {
        String billMasterNo = Integer.toString(masterNo);
        BillHistory history = null;
        BillingmasterDAO.BillStateRow values = SpringUtils.getBean(BillingmasterDAO.class).findCurrentBillState(billMasterNo);
        if (values != null) {
            history = new BillHistory();
            history.setBillingMasterNo(masterNo);
            history.setPractitioner_no(values.practitionerNo());
            history.setBillingtype(values.billingType());
            history.setBillingStatus(values.status());
            history.setAmountText(values.amount());
            history.setPaymentTypeId(values.paymentMethod());
            if (remittanceSequence != null) {
                history.setSeqNum(remittanceSequence);
            } else if (!MSPReconcile.BILLTYPE_PRI.equals(history.getBillingtype())) {
                String sequence = new MSPReconcile().getMaxSeqNum(billMasterNo);
                // Legacy C12 recovery treats a matching rejected archive as proof the import completed.
                if (!MSPReconcile.REJECTED.equals(values.status())
                        || !SpringUtils.getBean(TeleplanC12Dao.class).hasUnconfirmedRefusal(masterNo, sequence)) {
                    history.setSeqNum(sequence);
                }
            }
        }
        return history;
    }

    /**
     * Saves a new new billing history instance, associated with the specified billing number
     *
     * @param billingNo String - The billing number which will be used to determine the underlying billingMaster numbers
     */
    public void createBillingHistoryArchiveByBillNo(String billingNo) {
        BillingmasterDAO dao = SpringUtils.getBean(BillingmasterDAO.class);
        Billingmaster b = dao.getBillingmaster(billingNo);

        if (b != null) {
            String billMasterNo = "" + b.getBillingmasterNo();
            this.createBillingHistoryArchive(billMasterNo);
        } else {
            MiscUtils.getLogger().warn("Unable to find billingmaster for " + billingNo);
        }
    }

    /** A line or its invoice disappeared before we could take the payment snapshot. */
    public static final class MissingBillingLineException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        public MissingBillingLineException() {
            super("Archive Not Created for missing billing line");
        }
    }

    /**
     * Archives a payment or adjustment against the current billing line.
     *
     * @throws IllegalStateException if the line disappeared before the archive write
     * @throws IllegalArgumentException if the amount is too long for the history
     */
    public void createBillingHistoryArchive(String billingMasterNo, double amount, String paymentType) {
        withCurrentBillState(billingMasterNo, null, item -> {
            if (item == null) {
                // A normal return allows settlement and confirms the payment to the caller.
                throw new MissingBillingLineException();
            }
            item.setAmountReceived(amount);
            item.setPaymentTypeId(paymentType);
            createBillingHistoryArchive(item);
        });
    }
}
