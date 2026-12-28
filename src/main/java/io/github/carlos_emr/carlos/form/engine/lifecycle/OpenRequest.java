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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import java.util.Map;

/**
 * @param record {@code null}: by the capture mode of the form; {@code new}; {@code latest}: the newest record, which has to
 *        exist; {@code latestOrNew}: a new one when the patient has none; or an identifier
 * @param source source key of the identifier when it is not the form's own numbering, usually null
 */
public record OpenRequest(String formId, int demographicNo, String record, String source, String entry, String page, Integer appointmentNo,
                          Map<String, String> parameters, boolean readOnly) { }
