/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.store;

import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PATIENT;

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import java.util.ArrayList;
import java.util.List;

/**
 * The real relations of a form in which the earlier programs stored every answer as a row, with FAKE records of one patient.
 */
final class RealCells implements AutoCloseable {
    static final String KEY = "formBCAR2020";
    static final String SHORT = "formBCAR2020Data";
    static final String LONG = "formBCAR2020Text";
    private final StoreDatabase database;
    private final RealSource source;

    RealCells(StoreDatabase database) {
        this.database = database;
        remove();
        source = new RealSource(database, KEY, SamplePackage.parse("""
                {'format':1,'sources':[{'key':'formBCAR2020','label':'BC-AR 2020','names':['BC-AR 2020'],'write':'append','relations':{
                 'record':{'table':'formBCAR2020','id':'id','patient':'demographic_no','created':'formCreated','edited':'formEdited','author':'provider_no'},
                 'short':{'table':'formBCAR2020Data','owner':'form_id'},'long':{'table':'formBCAR2020Text','owner':'form_id'}}}]}"""));
    }

    private void remove() {
        for (String child : List.of(SHORT, LONG)) database.sql("DELETE FROM " + child + " WHERE form_id IN (SELECT id FROM formBCAR2020 WHERE demographic_no = ?)", PATIENT);
        database.sql("DELETE FROM formBCAR2020 WHERE demographic_no = ?", PATIENT);
    }

    /** Every cell of a record with all columns, except the number of the record. The last part is the time as an instant, 0 for the zero date. */
    List<String> of(int id) {
        var cells = new ArrayList<String>();
        for (String child : List.of(SHORT, LONG)) {
            database.rows("SELECT CONCAT_WS('|', '" + child + "', page_no, field, HEX(val), provider_no, UNIX_TIMESTAMP(field_edited)) AS cell FROM " + child + " WHERE form_id = ? ORDER BY page_no, BINARY field", id)
                    .forEach(row -> cells.add(row.get("cell")));
        }
        return cells;
    }

    @Override
    public void close() {
        remove();
        source.close();
    }
}
