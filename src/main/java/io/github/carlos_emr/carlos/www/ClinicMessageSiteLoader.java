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
package io.github.carlos_emr.carlos.www;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.ClinicMessageManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Reads the sites that the pages for clinic messages show. A clinic without sites gets null from both methods. */
@Component
public class ClinicMessageSiteLoader {

    private final ClinicMessageManager clinicMessages;
    private final SiteDao sites;

    public ClinicMessageSiteLoader(ClinicMessageManager clinicMessages, SiteDao sites) {
        this.clinicMessages = clinicMessages;
        this.sites = sites;
    }

    /**
     * What the form offers for the site of a message.
     *
     * @param restricted whether the user has to choose a site, because messages for all clinics are not allowed
     * @param sites      the active sites that the user may choose
     * @param inactive   the site that the message has already although it cannot be chosen any more, or null
     */
    public record SiteChoice(boolean restricted, List<Site> sites, Site inactive) {
    }

    /** The name of each site by its number, or null at a clinic without sites. */
    public Map<Integer, String> names() {
        if (!IsPropertiesOn.isMultisitesEnable()) {
            return null;
        }
        Map<Integer, String> names = new HashMap<>();
        for (Site site : sites.getAllSites()) {
            names.put(site.getSiteId(), site.getName());
        }
        return names;
    }

    /**
     * @param chosen the site of the message, or null for all clinics
     * @param stored whether that site comes from the stored message. A user who is restricted to some sites could
     *               otherwise send any number and read the name of a site that is not theirs
     * @return the choice, or null at a clinic without sites
     */
    public SiteChoice choiceFor(LoggedInInfo user, Integer chosen, boolean stored) {
        if (!IsPropertiesOn.isMultisitesEnable()) {
            return null;
        }
        boolean restricted = clinicMessages.isSiteRestricted(user);
        List<Site> selectable = clinicMessages.getSelectableSites(user);
        boolean unknown = chosen != null && (stored || !restricted)
                && selectable.stream().noneMatch(site -> Objects.equals(chosen, site.getSiteId()));
        return new SiteChoice(restricted, selectable, unknown ? sites.getById(chosen) : null);
    }
}
