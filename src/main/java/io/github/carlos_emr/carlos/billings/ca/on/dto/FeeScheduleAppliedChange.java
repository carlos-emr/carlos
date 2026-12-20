/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.dto;

import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * One fee-schedule change that was actually persisted during an import apply
 * step.
 *
 * <p>{@code terminationDate} is the ISO ({@code yyyy-MM-dd}) date the Ministry file ends the
 * code on, or {@code null} when the code stays open-ended, so the result page can say that an
 * applied change terminates a code (#7154 D3).</p>
 */
public record FeeScheduleAppliedChange(String code, BigDecimal value, String terminationDate) {

    public FeeScheduleAppliedChange {
        Objects.requireNonNull(code, "code must not be null");
        value = BillingMoney.amount(Objects.requireNonNull(value, "value must not be null").toPlainString());
    }

    /** An applied change that leaves the code open-ended. */
    public FeeScheduleAppliedChange(String code, BigDecimal value) {
        this(code, value, null);
    }

    /** Convert the applied row into the map shape expected by the legacy review JSP. */
    public Map<String, Object> toViewMap() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("code", code);
        view.put("value", BillingMoney.format(value));
        view.put("terminationDate", terminationDate);
        return view;
    }
}
