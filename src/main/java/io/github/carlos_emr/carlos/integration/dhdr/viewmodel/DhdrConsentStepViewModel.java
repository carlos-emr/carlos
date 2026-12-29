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
 * The reply to one request of a consent step (plan section 6), as the DHDR page's consent script
 * reads it. It is serialised to JSON by Jackson, with {@code <}, {@code >} and {@code &} escaped,
 * and every text in it is written into the page as text. Text is complete and in the page's
 * language, except the wording OntarioMD mandates, which is always English.
 *
 * <p>Times the page counts down to are given as seconds from the moment of the reply, so the
 * count does not depend on the browser's clock.</p>
 *
 * @param status           String what happened (a {@code DhdrConsentStep.Status} name)
 * @param overrideRef      String the decision the page names in its next request, or empty
 * @param decision         String CONTINUE, REFUSE or CANCEL, or empty
 * @param finalOutcome     String how the decision ended, when it is finished, or empty
 * @param level            String danger, warning, info or success
 * @param message          String what to tell the user, or empty when the page shows nothing
 * @param toast            boolean whether the message is shown briefly and closes by itself
 * @param items            List&lt;String&gt; what is missing or not set up, each already worded
 * @param actions          List&lt;String&gt; what the page offers: TRY_AGAIN, CONNECT, PICK_ORGANISATION,
 *                         TAKE_OVER, CANCEL, SEARCH_AGAIN
 * @param failedEvent      String the context event that was not acknowledged, or empty
 * @param eventCode        String the code Context Management returned with it, or empty
 * @param eventReason      String the reason Context Management returned with it, or empty
 * @param supportRef       String the reference an administrator can find the event by, or empty
 * @param launchUrl        String the address the viewlet frame loads, for VIEWLET_READY, or empty
 * @param viewletOrigin    String the viewlet's origin, whose messages alone are read, or empty
 * @param viewletEndpoint  String the viewlet's origin and path, which each attempt reports, or empty
 * @param usableSeconds    Long seconds the ONE ID connection can still be used, or {@code null}
 * @param idleSeconds      Integer the shortest inactivity limit of the CARLOS session, or {@code null}
 * @param loadSeconds      Integer how long the page waits for each load of the frame, or {@code null}
 * @param fixedEndSeconds  Long seconds until the CARLOS session ends whatever the activity, or {@code null}
 * @param otherStartedAt   String when the user's other consent session began, {@code yyyy-MM-dd HH:mm}, or empty
 * @param otherRef         String that other session's decision, which Take over sends back, or empty
 * @param closeNotice      String what the user should know of this session's {@code Patient-close}, or empty
 * @param supersededNotice String what the user should know of a taken-over session's close, or empty
 * @param search           DhdrSearchResultViewModel the search that followed the viewlet, or {@code null}
 * @since 2026-12-08
 */
public record DhdrConsentStepViewModel(
        String status,
        String overrideRef,
        String decision,
        String finalOutcome,
        String level,
        String message,
        boolean toast,
        List<String> items,
        List<String> actions,
        String failedEvent,
        String eventCode,
        String eventReason,
        String supportRef,
        String launchUrl,
        String viewletOrigin,
        String viewletEndpoint,
        Long usableSeconds,
        Integer idleSeconds,
        Integer loadSeconds,
        Long fixedEndSeconds,
        String otherStartedAt,
        String otherRef,
        String closeNotice,
        String supersededNotice,
        DhdrSearchResultViewModel search) {

    /** Offered: send the step's context again. */
    public static final String TRY_AGAIN = "TRY_AGAIN";
    /** Offered: connect ONE ID; the window returns to DHDR and searches again. */
    public static final String CONNECT = "CONNECT";
    /** Offered: open CARLOS's ONE ID organisation picker. */
    public static final String PICK_ORGANISATION = "PICK_ORGANISATION";
    /** Offered: close the user's other consent session and continue here. */
    public static final String TAKE_OVER = "TAKE_OVER";
    /** Offered: give up the consent step. */
    public static final String CANCEL = "CANCEL";
    /** Offered: search again, which starts over. */
    public static final String SEARCH_AGAIN = "SEARCH_AGAIN";

    /** Copies the lists. */
    public DhdrConsentStepViewModel {
        items = items == null ? List.of() : List.copyOf(items);
        actions = actions == null ? List.of() : List.copyOf(actions);
    }

    @Override
    public String toString() {
        // The launch address carries the hub topic and the authorisation identifier.
        return "DhdrConsentStepViewModel[status=" + status + ", overrideRef=" + overrideRef + ", finalOutcome="
                + finalOutcome + "]";
    }
}
