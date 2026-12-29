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
package io.github.carlos_emr.carlos.form.model.nativeforms;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** Stored note data. The database owns the audit timestamps. */
@Entity
@Table(name = "native_form_note")
@IdClass(NativeFormNote.Key.class)
public class NativeFormNote {
    @Id
    @Column(name = "form_class", nullable = false, length = 64)
    private String formClass;

    @Id
    @Column(name = "demographic_no", nullable = false)
    private int demographicNo;

    @Id
    @Column(name = "form_id", nullable = false)
    private int formId;

    @Id
    @Column(name = "note_key", nullable = false, length = 64)
    private String noteKey;

    @Column(name = "note_text", nullable = false, columnDefinition = "MEDIUMTEXT")
    private String noteText;

    @Column(name = "lastUpdateUser", nullable = false, length = 100)
    private String lastUpdateUser;

    public record Key(String formClass, int demographicNo, int formId, String noteKey) { }

    protected NativeFormNote() { }

    public NativeFormNote(String formClass, int demographicNo, int formId, String noteKey, String noteText, String lastUpdateUser) {
        this.formClass = formClass;
        this.demographicNo = demographicNo;
        this.formId = formId;
        this.noteKey = noteKey;
        this.noteText = noteText;
        this.lastUpdateUser = lastUpdateUser;
    }
}
