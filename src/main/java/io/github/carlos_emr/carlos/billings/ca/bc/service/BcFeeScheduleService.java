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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingCodeData.java, BillingAddCode2Action.java and
 * BillingEditCode2Action.java.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * The fee schedule of British Columbia as the clinic keeps it: the codes of MSP and the private codes, which begin with
 * an A. A code has a row for each fee that it had, with the days from which and until which the fee counts.
 *
 * @since 2026-12-31
 */
@Service
@Transactional
public class BcFeeScheduleService {

    /** The last day of a fee that has no planned end. */
    private static final String NO_END = "9999-12-31";
    private static final int DESCENDING = 1;
    private static final int ASCENDING = 0;

    /** A code as MSP publishes it. */
    public record PublishedFee(String code, String description, String price) {
    }

    private final BillingServiceDao fees;

    public BcFeeScheduleService(BillingServiceDao fees) {
        this.fees = fees;
    }

    /**
     * Whether a typed price can be stored for a code: an amount of zero or more with at most two decimals, no longer than
     * the column. Bills are worked out from the stored text, so anything else would stop each bill that uses the code.
     * The Add pages check the same rule before they post.
     */
    public static boolean isPrice(String value) {
        return value != null && value.length() <= 8 && value.matches("\\d+(\\.\\d{1,2})?|\\.\\d{1,2}");
    }

    /** @return each code that begins so, with the fee that counts today */
    @Transactional(readOnly = true)
    public List<BillingService> codesBeginningWith(String beginning, boolean descending) {
        return fees.findBillingCodesByCode(beginning, BillingServiceDao.BC, descending ? DESCENDING : ASCENDING);
    }

    /** @return the fee with this number, if there is one */
    @Transactional(readOnly = true)
    public Optional<BillingService> find(int id) {
        return Optional.ofNullable(fees.find(id));
    }

    /** @return the fees that exactly this code had, has and will have, by their first day */
    @Transactional(readOnly = true)
    public List<BillingService> feesOf(String code) {
        return fees.findByServiceCode(code).stream().filter(BcFeeScheduleService::isOfThisProvince).toList().reversed();
    }

    private static boolean isOfThisProvince(BillingService fee) {
        return BillingServiceDao.BC.equals(fee.getRegion());
    }

    /**
     * Adds a code, whose fee counts from today on.
     *
     * @return {@code false} if the code is in use; nothing is stored then
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean add(String code, String description, String price) {
        fees.lockForDatedFeeWrite();
        if (!feesOf(code).isEmpty() || beginningOn(Date.from(Instant.now()), code).isPresent()) {
            return false;
        }
        store(code, description, price);
        return true;
    }

    /**
     * Takes over fees that MSP has published, all of them or none. A code that the clinic does not have is added, and any
     * other code gets one more fee, which counts from today on. Its text stays as the clinic has it. A fee that begins
     * today already is changed, so that a list which is taken over twice leaves one fee for each code and day.
     *
     * @return how many of the codes are new
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public int takeOver(List<PublishedFee> published) {
        // Whoever takes over a list at the same time waits here and then finds the fees of the first one.
        fees.lockForDatedFeeWrite();
        Date now = Date.from(Instant.now());
        LocalDate today = BcFeeResolver.dayOf(now);
        int added = 0;
        for (PublishedFee fee : published) {
            Optional<BillingService> beginsToday = beginningOn(now, fee.code());
            Optional<BillingService> current = beginsToday.or(() -> BcFeeResolver.onDay(feesOf(fee.code()), today));
            if (beginsToday.isPresent()) {
                beginsToday.get().setValue(fee.price());
                fees.merge(beginsToday.get());
            } else if (current.isPresent()) {
                fees.persist(current.get().nextFee(fee.price(), now));
            } else {
                store(fee.code(), fee.description(), fee.price());
                added++;
            }
        }
        return added;
    }

    /** Reads the table itself: a fee that somebody else has just stored may not be in the lists that are kept yet. */
    private Optional<BillingService> beginningOn(Date day, String code) {
        return fees.findByServiceCodeAndDate(code, day).stream().filter(BcFeeScheduleService::isOfThisProvince).findFirst();
    }

    private void store(String code, String description, String price) {
        BillingService fee = new BillingService();
        fee.setServiceCompositecode("");
        fee.setServiceCode(code);
        fee.setDescription(description);
        fee.setValue(price);
        fee.setPercentage("");
        fee.setBillingserviceDate(Date.from(Instant.now()));
        fee.setTerminationDate(ConversionUtils.fromDateString(NO_END));
        fee.setRegion(BillingServiceDao.BC);
        fee.setAnaesthesia("00");
        fee.setGstFlag(false);
        fee.setSliFlag(false);
        fees.persist(fee);
    }

    /**
     * Changes a fee and the days for which it counts.
     *
     * @param from  the first day, or {@code null}
     * @param until the last day, or {@code null}
     * @return the fee as it is stored now, or nothing if there is none with this number
     */
    public Optional<BillingService> change(int id, String price, Date from, Date until) {
        BillingService fee = fees.find(id);
        if (fee == null) {
            return Optional.empty();
        }
        fee.setValue(price);
        fee.setBillingserviceDate(from);
        fee.setTerminationDate(until);
        fees.merge(fee);
        return Optional.of(fee);
    }

    /** Takes a fee out of the schedule. A fee that is gone already is no failure. */
    public void remove(int id) {
        fees.remove(id);
    }
}
