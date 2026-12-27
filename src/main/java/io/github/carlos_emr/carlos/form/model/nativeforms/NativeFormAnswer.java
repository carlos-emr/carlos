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
import java.math.BigDecimal;
import java.time.LocalDate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Stored answer data. The database owns the audit timestamps. */
@Entity
@Table(name = "native_form_answer")
@IdClass(NativeFormAnswer.Key.class)
public class NativeFormAnswer {
    @Id
    @Column(name = "revision_id", nullable = false)
    private int revisionId;

    @Column(name = "demographic_no", nullable = false)
    private int demographicNo;

    @Id
    @Column(name = "link_id", nullable = false, length = 191)
    private String linkId;

    @Id
    @Column(name = "row_key", nullable = false, length = 64)
    private String rowKey;

    @Column(name = "ordinal", nullable = false)
    private int ordinal;

    @Column(name = "answer_state", nullable = false, length = 16)
    private String answerState;

    @Column(name = "value_text", columnDefinition = "LONGTEXT")
    private String valueText;

    @Column(name = "value_decimal", precision = 38, scale = 12)
    private BigDecimal valueDecimal;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE)
    @Column(name = "value_date")
    private LocalDate valueDate;

    @Column(name = "value_code", length = 255)
    private String valueCode;

    @Column(name = "lastUpdateUser", nullable = false, length = 100)
    private String lastUpdateUser;

    public record Key(int revisionId, String linkId, String rowKey) { }

    protected NativeFormAnswer() { }

    public NativeFormAnswer(int revisionId, int demographicNo, String linkId, String rowKey, int ordinal, String answerState,
            String valueText, BigDecimal valueDecimal, LocalDate valueDate, String valueCode, String lastUpdateUser) {
        this.revisionId = revisionId;
        this.demographicNo = demographicNo;
        this.linkId = linkId;
        this.rowKey = rowKey;
        this.ordinal = ordinal;
        this.answerState = answerState;
        this.valueText = valueText;
        this.valueDecimal = valueDecimal;
        this.valueDate = valueDate;
        this.valueCode = valueCode;
        this.lastUpdateUser = lastUpdateUser;
    }
}
