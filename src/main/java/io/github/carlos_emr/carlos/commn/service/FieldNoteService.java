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
 */

package io.github.carlos_emr.carlos.commn.service;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.Property;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The eForms that a teaching clinic uses for its field notes, and the report about the notes.
 *
 * @since 2001-01-01
 */
@Service
public class FieldNoteService {

    /** The property with the numbers of the chosen forms, separated by commas. */
    static final String SELECTION = "fieldNoteEform";

    private final PropertyDao properties;
    private final EFormDao forms;
    private final EFormDataDao storedForms;
    private final EFormValueDao values;
    private final ProviderDataDao providers;

    public FieldNoteService(PropertyDao properties, EFormDao forms, EFormDataDao storedForms, EFormValueDao values,
            ProviderDataDao providers) {
        this.properties = properties;
        this.forms = forms;
        this.storedForms = storedForms;
        this.values = values;
        this.providers = providers;
    }

    /** A report for one request. */
    public FieldNoteManager report() {
        return new FieldNoteManager(properties, forms, storedForms, values, providers);
    }

    public List<EForm> selected() {
        return forms(report().getFieldNoteEforms());
    }

    /** The forms that can be chosen: those with "field note" or the given text in their names. */
    public List<EForm> offered(String name) {
        return forms(report().getFieldNoteNameEforms(name));
    }

    @Transactional
    public void select(Collection<Integer> fids) {
        if (fids == null) {
            return;
        }
        List<Integer> clean = fids.stream().filter(Objects::nonNull).toList();
        if (clean.isEmpty()) {
            return;
        }
        change(selection -> selection.addAll(clean));
    }

    @Transactional
    public void unselect(int fid) {
        change(selection -> selection.remove(fid));
    }

    private void change(Consumer<SortedSet<Integer>> change) {
        List<Property> rows = properties.findByNameForUpdate(SELECTION);
        Property row = rows.isEmpty() ? new Property(SELECTION) : rows.getFirst();
        SortedSet<Integer> selection = selected(row);
        change.accept(selection);
        row.setValue(selection.stream().map(String::valueOf).collect(Collectors.joining(",")));
        properties.merge(row);
    }

    /** The numbers in the property; a part that is no number is left out. */
    static SortedSet<Integer> selected(Property row) {
        SortedSet<Integer> selection = new TreeSet<>();
        String stored = row == null ? null : row.getValue();
        for (String fid : StringUtils.split(StringUtils.defaultString(stored), ',')) {
            if (io.github.carlos_emr.carlos.util.StringUtils.isInteger(fid)) {
                selection.add(Integer.valueOf(fid));
            }
        }
        return selection;
    }

    private List<EForm> forms(Collection<Integer> fids) {
        return fids.stream().map(forms::find).filter(Objects::nonNull).toList();
    }
}
