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
package io.github.carlos_emr.carlos.fax.core;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * Looks for somebody to send a fax to: specialists first, one entry for each of their services, then providers of the clinic, then
 * pharmacies. Everybody it returns has a fax number.
 */
@Service
public class FaxRecipientLoader {

    /** All three directories together; one is only asked for the places that are left. */
    static final int AT_MOST = 20;

    /** One line of the choice. The page submits the name with the cover page, where it is printed. */
    public record Entry(String name, String fax, String badge, String type) {
    }

    private final ServiceSpecialistsDao specialists;
    private final ProviderDao providers;
    private final PharmacyInfoDao pharmacies;

    public FaxRecipientLoader(ServiceSpecialistsDao specialists, ProviderDao providers, PharmacyInfoDao pharmacies) {
        this.specialists = specialists;
        this.providers = providers;
        this.pharmacies = pharmacies;
    }

    public List<Entry> search(String term) {
        List<Entry> found = new ArrayList<>();
        specialists.searchSpecialistsWithService(term, AT_MOST).stream()
                .map(row -> specialist((ProfessionalSpecialist) row[0], (String) row[1]))
                .filter(entry -> StringUtils.isNotBlank(entry.fax())).forEach(found::add);
        if (found.size() < AT_MOST) {
            providers.searchFaxRecipients(term, AT_MOST - found.size()).forEach(row -> found.add(provider((Provider) row[0], (String) row[1])));
        }
        if (found.size() < AT_MOST) {
            // The second argument is the city; an empty one stands for all.
            pharmacies.searchFaxablePharmacies(term, "", AT_MOST - found.size()).forEach(row -> found.add(pharmacy(row)));
        }
        return found;
    }

    private static Entry specialist(ProfessionalSpecialist specialist, String service) {
        return new Entry(name(specialist.getLastName(), specialist.getFirstName()), specialist.getFaxNumber(),
                StringUtils.defaultIfBlank(service, "Specialist"), "SPECIALIST");
    }

    private static Entry provider(Provider provider, String fax) {
        return new Entry(name(provider.getLastName(), provider.getFirstName()), StringUtils.trimToEmpty(fax), "Provider", "PROVIDER");
    }

    private static Entry pharmacy(PharmacyInfo pharmacy) {
        String name = StringUtils.defaultIfBlank(pharmacy.getName(), "Unknown Pharmacy");
        String city = StringUtils.trimToEmpty(pharmacy.getCity());
        return new Entry(city.isEmpty() ? name : name + " (" + city + ")", pharmacy.getFax(), "pharmacy", "PHARMACY");
    }

    /** An organisation in the directory often has only one of the two names, and the other one is {@code null}. */
    private static String name(String last, String first) {
        return Stream.of(last, first).filter(StringUtils::isNotBlank).map(String::trim)
                .collect(Collectors.joining(", "));
    }
}
