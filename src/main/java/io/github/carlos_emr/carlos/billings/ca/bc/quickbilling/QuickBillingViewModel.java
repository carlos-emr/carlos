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
 * Modifications by CARLOS Contributors, 2026: rewritten from QuickBillingBCFormBean.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import java.util.List;

/**
 * What the page of quick billing shows.
 *
 * @param provider     the chosen billing physician; like the next two empty if nothing was chosen
 * @param date         as {@code dd-mm-yyyy}
 * @param providerName above the list
 * @param locked       whether the first bill is on the list, which fixes these three
 * @param saved        how many bills were just saved, or {@code null}
 * @param problems     why a bill was not added or not saved
 * @param typed        a line that was not added, or {@code null}
 * @since 2026-12-31
 */
public record QuickBillingViewModel(List<Choice> providers, List<Choice> locations, String provider, String location,
        String date, String providerName, boolean locked, List<Row> bills, Integer saved, List<String> problems,
        QuickBillForm typed) {

    public QuickBillingViewModel {
        providers = List.copyOf(providers);
        locations = List.copyOf(locations);
        bills = List.copyOf(bills);
        problems = List.copyOf(problems);
    }

    public record Choice(String value, String name) { }

    /**
     * A bill of the list.
     *
     * @param healthNumber empty if the patient has none
     * @param total        an amount such as {@code 12.34}
     * @param worthless    whether the amount is zero or less
     */
    public record Row(long number, String healthNumber, String patient, List<Service> services, String total,
            boolean worthless) {

        public Row {
            services = List.copyOf(services);
        }
    }

    /** @param description {@code null} if the fee list does not have the code */
    public record Service(String code, String description) { }
}
