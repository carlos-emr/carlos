/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.carlosrx;

import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import jakarta.servlet.http.HttpSession;

import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Refuses a change of saved drugs while a card in either editor prescribes one of them again. Hiding or moving a drug
 * does not advance its row version, so the save of that card would not notice the change.
 * The caller has already authorized the patient's record. No draft is opened or returned.
 */
public final class RxProfileUpdate {
    private RxProfileUpdate() {}

    /** Returns false without running the update if either workspace is editing a source row. */
    public static boolean applyUnlessStaged(HttpSession session, int patient, Set<Integer> drugIds, Runnable update) {
        HttpSession legacy = session instanceof CarlosRxSession workspace ? workspace.delegate() : session;
        // Resolve both maps before locking any draft. Always lock legacy first, regardless
        // of the initiating editor, and keep the checks and the write together.
        var original = RxSessionBeanResolver.find(legacy, patient);
        var modern = legacy == null ? null : RxSessionBeanResolver.find(new CarlosRxSession(legacy), patient);
        return unlessStaged(original, drugIds, () -> unlessStaged(modern, drugIds, () -> {
            update.run();
            return true;
        }));
    }

    private static boolean unlessStaged(RxSessionBean draft, Set<Integer> drugIds, BooleanSupplier next) {
        if (draft == null) return next.getAsBoolean();
        synchronized (draft) {
            for (var card : draft.getStash()) {
                if (card.getSourceRowVersion() != null && drugIds.contains(card.sourceDrugId())) return false;
            }
            return next.getAsBoolean();
        }
    }
}
