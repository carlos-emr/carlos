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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.model.Provider;

/**
 * The options of a care-team provider list on the Master Record edit form: MRP, nurse, midwife,
 * resident and "enrolled to" (issue #7003).
 *
 * <p>Each list offers the active providers of one role. The provider a patient is assigned to
 * may no longer be one of them: a physician who has left the clinic is inactive, and an MRP need
 * not hold the doctor role. The edit form posts every field and {@link DemographicUpdateController}
 * stores what was posted, so a list that did not carry the assigned provider showed its blank
 * option and the next save, made for any reason, cleared the assignment without telling the
 * user. A list built here always carries the assigned provider as an option of its own.</p>
 *
 * @since 2026-12-07
 */
public final class CareTeamProviderOptions {

    /** The {@code provider.status} value of a provider who can be chosen. */
    private static final String ACTIVE_STATUS = "1";

    private CareTeamProviderOptions() {
    }

    /**
     * One option of a care-team list.
     *
     * @param providerNo the value the option posts
     * @param name       the option text, "last name,first name"; the provider number itself
     *                   when no provider record holds it
     * @param selected   whether this is the provider the patient is assigned to
     * @param inactive   whether the provider can no longer be chosen for another patient; the
     *                   form marks such an option so the user can see why it stands apart
     */
    public record Option(String providerNo, String name, boolean selected, boolean inactive) {
    }

    /**
     * Builds the options of one list.
     *
     * @param selectable   the providers the list offers, in display order
     * @param assignedNo   the provider number stored for the patient; blank or null when none
     * @param providerByNo looks a provider record up by its number; returns null when there is none
     * @return the assigned provider first when {@code selectable} does not hold it, then one
     *         option per selectable provider; never null
     */
    public static List<Option> of(List<Provider> selectable, String assignedNo,
            Function<String, Provider> providerByNo) {
        List<Option> options = new ArrayList<>();
        boolean offered = false;
        for (Provider provider : selectable) {
            boolean selected = provider.getProviderNo().equals(assignedNo);
            offered |= selected;
            options.add(new Option(provider.getProviderNo(), nameOf(provider), selected, false));
        }
        if (!offered && StringUtils.isNotBlank(assignedNo)) {
            options.addFirst(assignedOption(assignedNo, providerByNo.apply(assignedNo)));
        }
        return List.copyOf(options);
    }

    /** The option that keeps an assignment the list does not offer. */
    private static Option assignedOption(String assignedNo, Provider assigned) {
        if (assigned == null) {
            // A number with no provider record, as an import can leave behind. It is kept as
            // it is stored: dropping it here would be the same silent loss.
            return new Option(assignedNo, assignedNo, true, false);
        }
        return new Option(assignedNo, nameOf(assigned), true, !ACTIVE_STATUS.equals(assigned.getStatus()));
    }

    private static String nameOf(Provider provider) {
        return provider.getLastName() + "," + provider.getFirstName();
    }
}
