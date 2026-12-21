/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Formats what {@link RxUtil} answers for one set of directions and product fields as one text line.
 * The pinned-output test hashes these lines, so the field order and spelling are part of its contract.
 *
 * <p>Uses only {@link RxUtil}, {@link RxPrescriptionData.Prescription} and the JDK, so the same file
 * compiles against the earlier parser that has no {@code prescript.sig} package.
 *
 * @since 2026-12-20
 */
public final class SigOutputFormat {

    private SigOutputFormat() {
    }

    /**
     * One input: the directions and the product and prescription fields they are parsed against.
     * Blank {@code unitName} means none; blank {@code quantity} means {@code "0"}.
     */
    public record Case(String sig, String form, String dosage, String unit, String unitName,
                       String quantity, String route, boolean customNote) {
    }

    /**
     * Describes the parser's answers for a case on one line:
     * {@code min max ex exmin meth route freq dur durSpec prn qty unitName viol sites clar findDur whole},
     * each as {@code name=value}, separated by one space. A thrown exception is written as
     * {@code EX=<simple class name>} for that field.
     *
     * @param c the case to parse
     * @return the one-line description
     */
    public static String describe(Case c) {
        RxPrescriptionData.Prescription rx = prescription(c);
        Throwable parseFailure = null;
        try {
            RxUtil.instrucParser(rx);
        } catch (Throwable t) {
            parseFailure = t;
        }
        final Throwable failure = parseFailure;
        List<String> fields = new ArrayList<>();
        fields.add(field("min", failure, () -> rx.getTakeMin()));
        fields.add(field("max", failure, () -> rx.getTakeMax()));
        fields.add(field("ex", failure, () -> rx.getTakeMaxNumerator() + "/" + rx.getTakeMaxDenominator()));
        fields.add(field("exmin", failure, () -> rx.getExactTakeMin()));
        fields.add(field("meth", failure, () -> rx.getMethod()));
        fields.add(field("route", failure, () -> rx.getRoute()));
        fields.add(field("freq", failure, () -> rx.getFrequencyCode()));
        fields.add(field("dur", failure, () -> escape(rx.getDuration()) + escape(rx.getDurationUnit())));
        fields.add(field("durSpec", failure, () -> rx.isDurationSpecifiedByUser()));
        fields.add(field("prn", failure, () -> rx.getPrn()));
        fields.add(field("qty", failure, () -> rx.getQuantity()));
        fields.add(field("unitName", failure, () -> rx.getUnitName()));
        fields.add(field("viol", failure, () -> rx.getPolicyViolations()));
        fields.add(field("sites", null, () -> RxUtil.quantitySuggestionSites(rx)));
        fields.add(field("clar", null, () -> RxUtil.eyeDirectionClarification(c.sig(), nullToEmpty(c.form()))));
        fields.add(field("findDur", null, () -> {
            RxPrescriptionData.Prescription second = prescription(c);
            if ("0".equals(second.getQuantity())) {
                second.setQuantity("30");
            }
            return RxUtil.findDuration(second);
        }));
        fields.add(field("whole", null, () -> RxUtil.wholeDurationUnits("30", rx, "D")));
        return String.join(" ", fields);
    }

    private static RxPrescriptionData.Prescription prescription(Case c) {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, null, 0);
        rx.setSpecial(c.sig());
        rx.setDrugForm(nullToEmpty(c.form()));
        rx.setDosage(nullToEmpty(c.dosage()));
        rx.setUnit(nullToEmpty(c.unit()));
        rx.setUnitName(c.unitName() == null || c.unitName().isEmpty() ? null : c.unitName());
        rx.setQuantity(c.quantity() == null || c.quantity().isEmpty() ? "0" : c.quantity());
        rx.setRoute(nullToEmpty(c.route()));
        rx.setCustomNote(c.customNote());
        return rx;
    }

    private static String field(String name, Throwable earlier, Supplier<Object> value) {
        if (earlier != null) {
            return name + "=EX=" + earlier.getClass().getSimpleName();
        }
        try {
            return name + "=" + escape(value.get());
        } catch (Throwable t) {
            return name + "=EX=" + t.getClass().getSimpleName();
        }
    }

    private static String escape(Object o) {
        return o == null ? "<null>"
                : o.toString().replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r");
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
