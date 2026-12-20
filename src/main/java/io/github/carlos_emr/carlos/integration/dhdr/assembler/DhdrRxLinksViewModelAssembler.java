/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.assembler;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrRxLinksViewModel;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.ResourceBundle;

/**
 * Builds the DHDR links shown on the prescribing screen (plan section 11.2). Presentation only;
 * it reads nothing and writes nothing.
 *
 * <p>The coverage links show on every Ontario install whose DHDR settings can be read, whether
 * or not DHDR is switched on (DHDR12.01, DHDR12.02). The DHDR link shows whenever DHDR is
 * switched on, set up or not, since the page it opens explains what is missing. A coverage
 * address is an administrator's setting: it is shown only when it is an {@code https} address
 * the settings page would accept, so a value written to the database by other means cannot
 * become a {@code javascript:} or plain {@code http} link.</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class DhdrRxLinksViewModelAssembler {

    static final String DEFAULT_LABEL = "DHDR";
    static final String KEY_PREFIX = "dhdr.rxLinks.";
    static final String FORMULARY = "formulary";
    static final String EAP = "eap";

    /**
     * @param availability  DhdrAvailability DHDR's state and settings
     * @param demographicNo int the patient on the prescribing screen
     * @param bundle        ResourceBundle the page's language
     * @return DhdrRxLinksViewModel the links; {@link DhdrRxLinksViewModel#EMPTY} when the settings
     *         cannot be read
     */
    public DhdrRxLinksViewModel assemble(DhdrAvailability availability, int demographicNo, ResourceBundle bundle) {
        Objects.requireNonNull(availability, "availability");
        Objects.requireNonNull(bundle, "bundle");
        DhdrSettings settings = availability.settings();
        if (settings == null) {
            return DhdrRxLinksViewModel.EMPTY;
        }
        List<DhdrRxLinksViewModel.Link> links = new ArrayList<>(2);
        addLink(links, FORMULARY, settings.odbFormularyUrl(), bundle);
        addLink(links, EAP, settings.eapUrl(), bundle);
        if (!availability.isEnabled() || demographicNo <= 0) {
            return new DhdrRxLinksViewModel(false, "", "", "", links);
        }
        String label = settings.serviceLabel() == null || settings.serviceLabel().isBlank()
                ? DEFAULT_LABEL : settings.serviceLabel().trim();
        return new DhdrRxLinksViewModel(true, label,
                DhdrText.get(bundle, KEY_PREFIX + "history.title", label),
                "/dhdr/history?demographicNo=" + demographicNo, links);
    }

    private static void addLink(List<DhdrRxLinksViewModel.Link> links, String kind, String url, ResourceBundle bundle) {
        if (!DhdrSettingsValidator.isLinkAddress(url)) {
            return;
        }
        links.add(new DhdrRxLinksViewModel.Link(kind, DhdrText.get(bundle, KEY_PREFIX + kind),
                DhdrText.get(bundle, KEY_PREFIX + kind + ".title"), url));
    }
}
