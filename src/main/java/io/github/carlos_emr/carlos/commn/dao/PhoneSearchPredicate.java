/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.commn.dao;

/** HQL fragments for comparing phone text. Callers supply only known model attributes. */
final class PhoneSearchPredicate {
    private PhoneSearchPredicate() {}

    static String digits(String column) {
        return "cast(function('regexp_replace', " + column + ", '[^0-9]', '') as String)";
    }

    static String withoutNanpPrefix(String column) {
        String digits = digits(column);
        return "(case when " + digits + " like '1%' and (length(" + digits + ") = 11 or "
                + digits + " like '1310____' or " + column + " like '+1%') then substring(" + digits + ", 2) else " + digits + " end)";
    }

    static boolean isDirectoryPhone(String field) {
        return switch (field) {
            case "residencePhone", "cellPhone", "workPhone", "fax" -> true;
            default -> false;
        };
    }
}
