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
 * Original author: Dennis Warren, Company Colcamex Resources, Jun 4, 2012; revised Jun 6, 2012
 * <p>
 * Modifications by CARLOS Contributors, 2026: rewritten from QuickBillingBCController.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData.BillingVisit;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingSessionBean;
import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingQueue.Entry;
import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingQueue.Header;
import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingViewModel.Choice;
import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingViewModel.Row;
import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingViewModel.Service;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;

/**
 * Collects what the page of quick billing shows.
 *
 * @since 2026-12-31
 */
@Component
public class QuickBillingViewModelAssembler {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd-MM-uuuu");

    private final ProviderDataDao providers;
    private final BillingBCDao locations;

    public QuickBillingViewModelAssembler(ProviderDataDao providers, BillingBCDao locations) {
        this.providers = providers;
        this.locations = locations;
    }

    /**
     * @param saved    how many bills were just saved, or {@code null}
     * @param problems why a bill was not added or not saved
     * @param typed    the line that was not added, or {@code null}
     */
    public QuickBillingViewModel assemble(QuickBillingQueue queue, Integer saved, List<String> problems, QuickBillForm typed) {
        Header header = queue.header().orElse(null);
        List<Choice> physicians = providers.findAll(false).stream().filter(each -> StringUtils.isNotEmpty(each.getOhipNo()))
                .map(each -> new Choice(each.getId(), each.getFirstName() + " " + each.getLastName())).toList();
        List<Choice> places = locations.findBillingVisits(QuickBillComposer.REGION).stream().map(BillingVisit::new)
                .map(each -> new Choice(each.getVisitType(), each.getDisplayName())).toList();
        List<Row> bills = queue.entries().stream().map(QuickBillingViewModelAssembler::row).toList();
        if (header != null) {
            return new QuickBillingViewModel(physicians, places, header.provider(), header.location(),
                    DAY.format(header.day()), header.providerName(), true, bills, saved, problems, typed);
        }
        return typed == null
                ? new QuickBillingViewModel(physicians, places, "", "", "", "", false, bills, saved, problems, null)
                : new QuickBillingViewModel(physicians, places, typed.provider(), typed.visitLocation(), typed.visitDate(), "",
                        false, bills, saved, problems, typed);
    }

    private static Row row(Entry entry) {
        BillingSessionBean bill = entry.bill();
        return new Row(entry.number(), bill.getPatientPHN(), bill.getPatientName(),
                bill.getBillItem().stream().map(each -> new Service(each.getServiceCode(), each.getDescription())).toList(),
                bill.getGrandtotal(), new BigDecimal(bill.getGrandtotal()).signum() <= 0);
    }
}
