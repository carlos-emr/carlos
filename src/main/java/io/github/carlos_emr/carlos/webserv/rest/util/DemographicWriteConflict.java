/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest.util;

import io.github.carlos_emr.carlos.utility.DatabaseWriteConflict;

import org.hibernate.exception.ConstraintViolationException;

/** Classifies demographic write conflicts using exception types and database metadata. */
public final class DemographicWriteConflict {
    private DemographicWriteConflict() {}

    public static boolean isConflict(Throwable failure) {
        return DatabaseWriteConflict.isConflict(failure);
    }

    public static boolean isDuplicateExtensionKey(Throwable failure) {
        return DatabaseWriteConflict.hasCause(failure, cause -> {
            if (!(cause instanceof ConstraintViolationException violation) || violation.getErrorCode() != 1062) {
                return false;
            }
            String constraint = violation.getConstraintName();
            return "uk_demo_ext_single_value".equals(constraint)
                    || "demographicExt.uk_demo_ext_single_value".equals(constraint);
        });
    }

}
