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
package io.github.carlos_emr.carlos.integration.dhdr.viewmodel;

import java.util.List;

/**
 * The DHDR links on the prescribing screen (plan section 11.2; DHDR12.01 and DHDR12.02): the
 * link to the DHDR page for the patient, and the Ontario Drug Benefit Formulary and Exceptional
 * Access Program links. Text is complete and in the page's language.
 *
 * @param showHistory   boolean whether the DHDR link is shown: DHDR is switched on, set up or not
 * @param historyLabel  String the DHDR link's text, the service label; empty when not shown
 * @param historyTitle  String the DHDR link's tooltip; empty when not shown
 * @param historyPath   String the DHDR page for this patient, below the context path; empty when not shown
 * @param coverageLinks List&lt;Link&gt; the coverage links, each an {@code https} address
 * @since 2026-12-08
 */
public record DhdrRxLinksViewModel(
        boolean showHistory,
        String historyLabel,
        String historyTitle,
        String historyPath,
        List<Link> coverageLinks) {

    /** No links: an install whose DHDR settings cannot be read. */
    public static final DhdrRxLinksViewModel EMPTY = new DhdrRxLinksViewModel(false, "", "", "", List.of());

    /**
     * Copies the list and turns missing text into empty text.
     */
    public DhdrRxLinksViewModel {
        historyLabel = historyLabel == null ? "" : historyLabel;
        historyTitle = historyTitle == null ? "" : historyTitle;
        historyPath = historyPath == null ? "" : historyPath;
        coverageLinks = coverageLinks == null ? List.of() : List.copyOf(coverageLinks);
    }

    /**
     * One coverage link, opened in a new window without a referrer.
     *
     * @param kind  String {@code formulary} or {@code eap}
     * @param label String the link's text
     * @param title String the link's tooltip
     * @param url   String the {@code https} address
     */
    public record Link(String kind, String label, String title, String url) {
    }
}
