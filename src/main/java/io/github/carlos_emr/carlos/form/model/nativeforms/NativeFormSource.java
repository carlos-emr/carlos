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
import jakarta.persistence.Table;

/** Stored source data. The database owns the audit timestamps. */
@Entity
@Table(name = "native_form_source")
public class NativeFormSource {
    @Id
    @Column(name = "source_key", nullable = false, length = 128)
    private String sourceKey;

    @Column(name = "label", nullable = false, length = 255)
    private String label;

    @Column(name = "form_names", nullable = false, columnDefinition = "TEXT")
    private String formNames;

    @Column(name = "origin", nullable = false, length = 16)
    private String origin;

    @Column(name = "relations", nullable = false, columnDefinition = "TEXT")
    private String relations;

    @Column(name = "access_policy", nullable = false, columnDefinition = "TEXT")
    private String accessPolicy;

    @Column(name = "counts", nullable = false, length = 16)
    private String counts;

    @Column(name = "listed", nullable = false, length = 16)
    private String listed;

    @Column(name = "write_mode", nullable = false, length = 16)
    private String writeMode;

    @Column(name = "high_water_id")
    private Integer highWaterId;

    @Column(name = "next_id")
    private Integer nextId;

    @Column(name = "lastUpdateUser", nullable = false, length = 100)
    private String lastUpdateUser;

    protected NativeFormSource() { }

    public NativeFormSource(String sourceKey) {
        this.sourceKey = sourceKey;
    }

    public void configure(String label, String formNames, String origin, String relations, String accessPolicy, String counts,
                          String listed, String writeMode, Integer highWaterId, Integer nextId) {
        this.label = label;
        this.formNames = formNames;
        this.origin = origin;
        this.relations = relations;
        this.accessPolicy = accessPolicy;
        this.counts = counts;
        this.listed = listed;
        this.writeMode = writeMode;
        this.highWaterId = highWaterId;
        this.nextId = nextId;
        claim();
    }

    public void claim() {
        lastUpdateUser = "inventory";
    }

    /** Whether the site explicitly approved this source, even when the default settings already matched. */
    public boolean claimed() {
        return "inventory".equals(lastUpdateUser);
    }

    /** Called while holding the write locks of every frozen source for the same table. */
    public int allocate(int tableNextId) {
        nextId = Math.max(nextId, tableNextId);
        return allocate();
    }

    /** Requires the table's write locks and a counter already advanced to the table-wide maximum. */
    public int allocate() {
        int allocated = nextId;
        nextId = Math.incrementExact(allocated);
        return allocated;
    }

    public String sourceKey() {
        return sourceKey;
    }

    public String label() {
        return label;
    }

    public String formNames() {
        return formNames;
    }

    public String origin() {
        return origin;
    }

    public String relations() {
        return relations;
    }

    public String accessPolicy() {
        return accessPolicy;
    }

    public String counts() {
        return counts;
    }

    public String listed() {
        return listed;
    }

    public String writeMode() {
        return writeMode;
    }

    public Integer highWaterId() {
        return highWaterId;
    }

    public Integer nextId() {
        return nextId;
    }
}
