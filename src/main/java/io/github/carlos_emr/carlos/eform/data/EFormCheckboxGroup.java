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
package io.github.carlos_emr.carlos.eform.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.jsoup.nodes.Element;

import io.github.carlos_emr.carlos.eform.EFormChoiceState;

/**
 * The checkboxes of one name in a template, and which of them a browser save left ticked.
 *
 * <p>A browser posts the value of each ticked box, so a box is found by its value. Boxes without a
 * {@code value} all post {@code "on"}; for those the page reports which positions are ticked
 * ({@link EFormChoiceState}). Its report also names the unticked boxes, which post nothing. Only a
 * reported box is unticked: without a report a missing value can also mean that the form's script
 * disabled or removed the box, and then the template's own state stays.</p>
 *
 * @since 2026-12-24
 */
final class EFormCheckboxGroup {

    private static final char TICKED = '1';
    private static final char DISABLED = '-';

    private final List<Element> boxes;
    /** The page's report, one character per box it had, or {@code null} when it made none. */
    private final String state;
    private final List<String> submitted;
    private final boolean nameIsShared;
    private final Set<Element> ticked;

    /**
     * @param boxes the template's boxes of one name, in page order
     * @param state what the page reported for the name, see {@link EFormChoiceState#boxes}, or {@code null}
     * @param submitted every value posted under the name, empty when none was
     * @param nameIsShared whether other controls of the template, such as a text box, have the name too
     */
    EFormCheckboxGroup(List<Element> boxes, String state, List<String> submitted, boolean nameIsShared) {
        this.boxes = boxes;
        this.state = state;
        this.submitted = submitted;
        this.nameIsShared = nameIsShared;
        this.ticked = tickedBoxes();
    }

    /** Whether the page had the same number of boxes as the template, so that positions agree. */
    private boolean positionsAgree() {
        return state != null && state.length() == boxes.size();
    }

    private Set<Element> tickedBoxes() {
        if (submitted.isEmpty() || (state != null && state.indexOf(TICKED) < 0)) return Set.of();
        Set<Element> reported = reportedBoxes();
        // One more value than checked boxes belongs to the shared text field. Its text may
        // itself match a box's value, while the form's script may have changed a box's value.
        if (nameIsShared && positionsAgree() && submitted.size() == reported.size() + 1) return reported;
        if (!reported.isEmpty() && reported.stream().map(EForm::checkableValue).allMatch(submitted::contains)) {
            return reported;
        }
        // No report, or the form's script added, removed or moved boxes: the values decide.
        Set<Element> matched = Collections.newSetFromMap(new IdentityHashMap<>());
        for (String value : submitted) {
            for (Element box : boxes) {
                if (!matched.contains(box) && value.equals(EForm.checkableValue(box))
                        && !EFormSelectMarkup.isDisabledControl(box)) {
                    matched.add(box);
                    break;
                }
            }
        }
        if (!matched.isEmpty()) return matched;
        // The form's script changed the value of a box. A lone box is still the one that was ticked.
        return reported.isEmpty() && boxes.size() == 1 && !nameIsShared ? Set.of(boxes.getFirst()) : reported;
    }

    private Set<Element> reportedBoxes() {
        if (!positionsAgree()) return Set.of();
        Set<Element> reported = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i = 0; i < boxes.size(); i++) {
            if (state.charAt(i) == TICKED) reported.add(boxes.get(i));
        }
        return reported;
    }

    /** Whether the page showed the box at {@code index} enabled and unticked. */
    private boolean isCleared(int index) {
        if (state == null || ticked.contains(boxes.get(index))) return false;
        return positionsAgree() ? state.charAt(index) != DISABLED : state.indexOf(DISABLED) < 0;
    }

    /**
     * Whether {@link #write} would change the template. A box that is ticked is always written, as
     * every submitted value is.
     */
    boolean changesTemplate() {
        if (!ticked.isEmpty()) return true;
        for (int i = 0; i < boxes.size(); i++) {
            if (isCleared(i) && boxes.get(i).hasAttr(EForm.CHECKED_ATTRIBUTE)) return true;
        }
        return false;
    }

    /** Shows the boxes as the page had them. */
    void write() {
        for (int i = 0; i < boxes.size(); i++) {
            Element box = boxes.get(i);
            if (ticked.contains(box)) {
                box.attr(EForm.CHECKED_ATTRIBUTE, EForm.CHECKED_ATTRIBUTE);
            } else if (isCleared(i)) {
                box.removeAttr(EForm.CHECKED_ATTRIBUTE);
            }
        }
    }

    /**
     * The submitted values that no ticked box accounts for: those of the other controls of the same
     * name, such as a text box beside the checkbox.
     */
    List<String> valuesOfOtherControls(Set<Element> boxesBeforeOtherField) {
        // Browsers submit successful controls in document order. A disabled or unticked box
        // contributes no value, so only the ticked boxes before the text count towards its index.
        if (positionsAgree() && submitted.size() == ticked.size()) return List.of();
        if (positionsAgree() && submitted.size() == ticked.size() + 1) {
            int index = 0;
            for (Element box : ticked) {
                if (boxesBeforeOtherField.contains(box)) index++;
            }
            return List.of(submitted.get(index));
        }
        List<String> others = new ArrayList<>(submitted);
        for (Element box : ticked) {
            others.remove(EForm.checkableValue(box));
        }
        return others;
    }
}
