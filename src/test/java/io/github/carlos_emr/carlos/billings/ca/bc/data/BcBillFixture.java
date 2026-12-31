/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Diagnosis;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Line;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Names;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Recipient;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;

/**
 * A stored bill for the tests of the pages that show it. It goes to the patient unless a test names somebody else.
 *
 * @since 2026-12-31
 */
public final class BcBillFixture {

    public final Billing invoice = new Billing();
    public final Billingmaster claim = new Billingmaster();
    private final int number;
    private final Demographic patient;
    private final List<Line> lines = new ArrayList<>();
    private Recipient recipient;
    private String note = "";
    private String payee = "";

    public BcBillFixture(int number, Demographic patient) {
        this.number = number;
        this.patient = patient;
        invoice.setBillingtype("Pri");
        invoice.setProviderNo("999998");
        claim.setBillingNo(number);
        claim.setBillingmasterNo(number);
        recipient = new Recipient(patient.getFirstName() + " " + patient.getLastName(), patient.getAddress(),
                patient.getCity(), patient.getProvince(), patient.getPostal());
    }

    /** Adds a line of one unit; the last one is the claim of the bill, as in the database. */
    public BcBillFixture line(int claimNumber, String serviceCode, double amount) {
        claim.setBillingmasterNo(claimNumber);
        lines.add(new Line(claimNumber, number, serviceCode, "FAKE service", 1, amount));
        return this;
    }

    public BcBillFixture to(Recipient somebodyElse) {
        recipient = somebodyElse;
        return this;
    }

    public BcBillFixture note(String ofTheClinic) {
        note = ofTheClinic;
        return this;
    }

    public BcBillFixture payee(String printed) {
        payee = printed;
        return this;
    }

    public BcBillViewModel stored() {
        List<Diagnosis> diagnoses = Stream.of(claim.getDxCode1(), claim.getDxCode2(), claim.getDxCode3())
                .map(code -> new Diagnosis(code, "")).toList();
        return new BcBillViewModel(invoice, claim, patient, "", new Names("", "", "", diagnoses), List.copyOf(lines),
                recipient, note, "", payee, List.of(number));
    }
}
