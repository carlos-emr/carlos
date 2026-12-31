/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.action;

import java.util.Map;

import io.github.carlos_emr.carlos.managers.EformDataManager.EformPdfRender;

/**
 * How the preparation of a fax ended.
 *
 * @since 2026-12-31
 */
public sealed interface FaxPreparation {

    /** The cover page can be shown. */
    record Ready(String file, int demographicNo) implements FaxPreparation {
    }

    /** Something of the eForm is missing in the PDF. The user decides whether it is faxed all the same. */
    record Incomplete(String approval, EformPdfRender packet) implements FaxPreparation {
    }

    /** Too many eForms are drawn at the moment. The page repeats the request with these fields. */
    record Busy(Map<String, String> fields) implements FaxPreparation {
    }

    /** Nothing is prepared, for a reason that the user is told. */
    record Failed(String message) implements FaxPreparation {
    }
}
