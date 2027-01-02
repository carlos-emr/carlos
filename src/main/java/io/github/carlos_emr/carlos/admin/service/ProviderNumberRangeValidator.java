/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;

/**
 * An installation with several offices can give each group of providers its own numbers ({@code multioffice.formalize.provider.id}).
 * The numbers of the doctors are in the settings, those of the others belong to the one site where they work.
 *
 * @since 2026-12-31
 */
@Service
public class ProviderNumberRangeValidator {

    private static final String DOCTOR = "doctor";
    private static final String DOCTOR_RANGE = "multioffice.formalize.doctor.%s.provider.id";

    private final SiteDao sites;

    public ProviderNumberRangeValidator(SiteDao sites) {
        this.sites = sites;
    }

    /**
     * @param type    the type of the provider
     * @param working every site where the provider will work
     * @return why this provider may not have this number, or nothing
     */
    // The type of a provider is compared with the constant "doctor"; it chooses a range of numbers, no right.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "comparison of the type of a provider with an ASCII constant")
    public Optional<ProviderNumberRefusal> check(String number, String type, Collection<Integer> working) {
        if (!IsPropertiesOn.isProviderFormalizeEnable()) {
            return Optional.empty();
        }
        ProviderNumberRefusal.Range range = null;
        if (DOCTOR.equalsIgnoreCase(type)) {
            range = new ProviderNumberRefusal.Range(doctorLimit("minimum"), doctorLimit("maximum"));
        } else {
            Set<Integer> distinct = new LinkedHashSet<>(working);
            if (distinct.size() > 1) {
                return Optional.of(ProviderNumberRefusal.severalSites());
            }
            if (distinct.size() == 1) {
                range = rangeOf(sites.getById(distinct.iterator().next()));
            }
        }
        return isAllowed(number, range) ? Optional.empty()
                : Optional.of(ProviderNumberRefusal.outside(range == null ? ProviderNumberRefusal.Range.NONE : range));
    }

    private static boolean isAllowed(String number, ProviderNumberRefusal.Range range) {
        try {
            int value = Integer.parseInt(number);
            return range == null || value >= range.from() && value <= range.to();
        } catch (NumberFormatException notNumeric) {
            return false;
        }
    }

    private static int doctorLimit(String end) {
        return Integer.parseInt(CarlosProperties.getInstance().getProperty(DOCTOR_RANGE.formatted(end), ""));
    }

    /** A site without numbers has none to give. */
    private static ProviderNumberRefusal.Range rangeOf(Site site) {
        return site == null || site.getProviderIdFrom() == null || site.getProviderIdTo() == null
                ? ProviderNumberRefusal.Range.NONE
                : new ProviderNumberRefusal.Range(site.getProviderIdFrom(), site.getProviderIdTo());
    }
}
