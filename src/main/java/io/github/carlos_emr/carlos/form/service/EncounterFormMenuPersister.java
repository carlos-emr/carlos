/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: from FrmSelectController.
 */
package io.github.carlos_emr.carlos.form.service;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.pageUtil.ShownEncounterForms;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Changes which forms the menu of the chart offers, and their order. The forms are named as the menu names them. A name
 * that is not there, or no longer, changes nothing.
 *
 * <p>Every change gives the shown forms the places 1 to n and all others the place 0. So a form has a place of its own,
 * also where two of them had the same one before. All forms are locked first, so two administrators who press a button
 * at the same time change the menu one after the other.</p>
 */
@Service
@Transactional
public class EncounterFormMenuPersister {

    private final EncounterFormDao forms;

    public EncounterFormMenuPersister(EncounterFormDao forms) {
        this.forms = forms;
    }

    /** Puts hidden forms at the end of the menu. */
    public void show(List<String> names) {
        change(names, (shown, form) -> {
            if (!EctFormData.isRemovedCaisiForm(form.getFormName())) {
                shown.remove(form);
                shown.add(form);
            }
        });
    }

    /** Takes forms out of the menu. */
    public void hide(List<String> names) {
        change(names, List::remove);
    }

    /** Moves each form one place up, beginning with the first name. */
    public void moveUp(List<String> names) {
        change(names, (shown, form) -> {
            int place = shown.indexOf(form);
            if (place > 0) {
                Collections.swap(shown, place, place - 1);
            }
        });
    }

    /** Moves each form one place down, beginning with the last name. */
    public void moveDown(List<String> names) {
        change(names.reversed(), (shown, form) -> {
            int place = shown.indexOf(form);
            if (place >= 0 && place < shown.size() - 1) {
                Collections.swap(shown, place, place + 1);
            }
        });
    }

    private void change(List<String> names, BiConsumer<List<EncounterForm>, EncounterForm> change) {
        List<EncounterForm> all = forms.findAllForUpdate();
        List<EncounterForm> shown = new ArrayList<>(ShownEncounterForms.inDisplayOrder(all));
        for (String name : names) {
            all.stream().filter(form -> name.equals(form.getFormName())).forEach(form -> change.accept(shown, form));
        }
        for (EncounterForm form : all) {
            int place = shown.indexOf(form) + 1;
            if (form.getDisplayOrder() != place) {
                form.setDisplayOrder(place);
                forms.merge(form);
            }
        }
    }
}
