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
 * Modifications by CARLOS Contributors, 2026: rewritten from AddReferralDoc2Action.java.
 */


package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;

/**
 * The doctors whom a bill of British Columbia can name as the referring one.
 *
 * @since 2026-12-31
 */
@Service
@Transactional
public class ReferralDoctorService {

    private final BillingreferralDao doctors;
    private final PhoneOriginalDao phoneOriginals;
    private final PlatformTransactionManager transactionManager;

    public ReferralDoctorService(BillingreferralDao doctors, PhoneOriginalDao phoneOriginals,
            PlatformTransactionManager transactionManager) {
        this.doctors = doctors;
        this.phoneOriginals = phoneOriginals;
        this.transactionManager = transactionManager;
    }

    /** @return the doctors whose last name contains the text, by last name */
    @Transactional(readOnly = true)
    public List<Billingreferral> named(String lastName) {
        List<Billingreferral> found = doctors.getBillingreferralByLastName(lastName);
        // The DAO answers a search that matches nobody with null.
        return found == null ? List.of() : found;
    }

    @Transactional(readOnly = true)
    public Optional<Billingreferral> find(int id) {
        return Optional.ofNullable(doctors.getById(id));
    }

    /**
     * Adds a doctor.
     *
     * @param billingNumber the number under which the doctor bills
     * @param details       puts the typed name and address into the doctor; the numbers follow rules of their own
     * @param request       holds {@code phone} and {@code fax}
     * @return {@code false} if another doctor has the billing number; nothing is stored then
     */
    public boolean add(String billingNumber, Consumer<Billingreferral> details, HttpServletRequest request) {
        if (doctors.getBillingreferral(billingNumber) != null) {
            return false;
        }
        Billingreferral doctor = new Billingreferral();
        doctor.setCountry("Canada");
        store(doctor, billingNumber, details, request);
        return true;
    }

    /**
     * Changes a stored doctor; for the other parameters and the answer see {@link #add}.
     *
     * @throws EmptyResultDataAccessException if there is no such doctor
     */
    public boolean change(int id, String billingNumber, Consumer<Billingreferral> details, HttpServletRequest request) {
        // The whole row is written back. Locked before it is read, it cannot undo what a colleague saves meanwhile.
        Billingreferral doctor = doctors.findForUpdate(id);
        if (doctor == null) {
            throw new EmptyResultDataAccessException(1);
        }
        List<Billingreferral> holders = doctors.getBillingreferral(billingNumber);
        if (holders != null && holders.stream().anyMatch(holder -> holder.getBillingreferralNo() != id)) {
            return false;
        }
        store(doctor, billingNumber, details, request);
        return true;
    }

    private void store(Billingreferral doctor, String billingNumber, Consumer<Billingreferral> details,
            HttpServletRequest request) {
        PhoneColumnForm phones = new PhoneColumnForm(request, "billingreferral", null);
        phones.add("phone", "phone", "admin.billingreferralAdmin.col.phone", doctor.getPhone(), doctor::setPhone,
                () -> doctor.phoneAsNumber().stored());
        phones.add("fax", "fax", "admin.billingreferralAdmin.col.fax", doctor.getFax(), doctor::setFax,
                () -> doctor.faxAsNumber().stored());
        phones.save(phones.requireValid(), () -> {
            doctor.setReferralNo(billingNumber);
            details.accept(doctor);
            doctors.updateBillingreferral(doctor);
        }, doctor::getBillingreferralNo, phoneOriginals, transactionManager);
    }
}
