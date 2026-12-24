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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.util.Optional;

/**
 * The fixed codes a consent decision row ({@code dhdr_consent_override}) and a viewlet attempt row
 * ({@code dhdr_viewlet_attempt}) hold, and the ways a consent session can end (plan section 9).
 * Each is stored by its name and shown in words on the consent report; none is free text.
 *
 * @since 2026-12-08
 */
public final class DhdrConsentCodes {

    private DhdrConsentCodes() {
    }

    /** What the user chose at the consent prompt (DHDR09.04). */
    public enum Decision {
        CONTINUE,
        REFUSE,
        CANCEL;

        /**
         * @param code String a posted value
         * @return Optional&lt;Decision&gt; the decision it names exactly, or empty
         */
        public static Optional<Decision> fromCode(String code) {
            return DhdrConsentCodes.fromCode(Decision.class, code);
        }
    }

    /** Where a decision's consent step has reached. */
    public enum State {
        /** Written and nothing sent; final for Refuse and Cancel. */
        RECORDED,
        /** Context events are being sent, or one failed and can be tried again. */
        CONTEXT_PENDING,
        /** Every event was acknowledged and the launch address was issued. */
        VIEWLET_READY,
        /** The page reported that the frame loaded. */
        VIEWLET_OPEN,
        /** Finished. */
        CLOSED
    }

    /** How a decision ended; set when it is finished. */
    public enum FinalOutcome {
        REFUSED,
        CANCELLED,
        OVERRIDE_REPORTED,
        VIEWLET_ERROR,
        VIEWLET_CANCELLED,
        NO_RESULT_REPORTED,
        VIEWLET_NOT_LOADED,
        CONTEXT_ABANDONED,
        WINDOW_LEFT,
        SUPERSEDED,
        ORGANISATION_SWITCH,
        CONNECTION_CHANGED,
        NOT_STARTED,
        LAPSED;

        /**
         * @return boolean whether the viewlet returned this outcome itself, so a search follows
         */
        public boolean isViewletResult() {
            return this == OVERRIDE_REPORTED || this == VIEWLET_ERROR || this == VIEWLET_CANCELLED
                    || this == NO_RESULT_REPORTED;
        }
    }

    /** What became of the session's {@code Patient-close} (CM06.03). */
    public enum CloseStatus {
        /** No {@code Patient-open} was attempted. */
        NOT_NEEDED,
        /**
         * Sent and acknowledged, or no longer needed because CMS has since acknowledged another
         * patient on the topic, whom the close would have cleared.
         */
        ACKNOWLEDGED,
        /**
         * Sent and refused or not answered. A take-over records this before it sends the close
         * of the session it took over, and so does a claim to send a finished session's close
         * once more ({@code DhdrConsentOverridePersister.claimClose}); each replaces it with the
         * result, or a claim that sent nothing gives it back. The superseded window, which sends
         * a close only when none was sent, therefore does not send it too.
         */
        FAILED,
        /** Could not be sent: no usable grant, another grant, no report, or a lapse. */
        NOT_SENT
    }

    /** One attempt to open the viewlet (VF05.01, VF06.01). */
    public enum AttemptStatus {
        /** The frame loaded. */
        LOADED,
        /** The frame did not load within the gateway timeout period. */
        FAILED,
        /** The page's own frame policy refused the frame. */
        BLOCKED,
        /** The viewlet's result was reported on this attempt. */
        COMPLETED;

        /**
         * @param code String a posted value
         * @return Optional&lt;AttemptStatus&gt; one of the three statuses a page reports, or empty
         */
        public static Optional<AttemptStatus> reported(String code) {
            return DhdrConsentCodes.fromCode(AttemptStatus.class, code).filter(status -> status != COMPLETED);
        }
    }

    /** How the page says a consent session ended (plan section 6.3). */
    public enum Ending {
        /** The viewlet sent its message. */
        MESSAGE,
        /** The frame closed without one. */
        CLOSED_NO_MESSAGE,
        /** The window closed or left the page. */
        WINDOW_LEFT,
        /** The context sequence stopped and the user cancelled or searched again. */
        CONTEXT_ABANDONED,
        /** An organisation switch began in another window. */
        ORGANISATION_SWITCH,
        /** The step was taken over from another window. */
        SUPERSEDED,
        /** Three loads failed. */
        NOT_LOADED;

        /**
         * @param code String a posted value
         * @return Optional&lt;Ending&gt; the ending it names exactly, or empty
         */
        public static Optional<Ending> fromCode(String code) {
            return DhdrConsentCodes.fromCode(Ending.class, code);
        }
    }

    private static <E extends Enum<E>> Optional<E> fromCode(Class<E> type, String code) {
        if (code == null) {
            return Optional.empty();
        }
        for (E value : type.getEnumConstants()) {
            if (value.name().equals(code.trim())) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
