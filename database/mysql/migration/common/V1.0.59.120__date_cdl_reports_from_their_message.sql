-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
--
-- This software is published under the GNU Affero General Public License.
-- This program is free software; you can redistribute it and/or
-- modify it under the terms of the GNU Affero General Public License
-- as published by the Free Software Foundation; version 3
-- of the License, or (at your option) any later version.
--
-- This program is distributed in the hope that it will be useful,
-- but WITHOUT ANY WARRANTY; without even the implied warranty of
-- MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
-- GNU Affero General Public License for more details.
--
-- You should have received a copy of the GNU Affero General Public License
-- along with this program; if not, see <https://www.gnu.org/licenses/>.
--
-- SPDX-License-Identifier: AGPL-3.0-or-later
--
-- CARLOS EMR Project
-- https://github.com/carlos-emr/carlos
--
--
-- CDL reports with an admission time were stored without a date, so the lists show none and a corrected report is not
-- linked to the first one. The date is in the stored message: the first collection time (OBR-7) that can be read, else
-- the admission time (PV1-44), as the reader of CDL reports takes it. A year or a month alone becomes its first day,
-- and an offset is left out, as for a new report. A time that cannot be, such as an hour 99, or text after a date is
-- passed over as a whole, as the reader does.
--
-- Only CDL reports without a date are read, through the index on obr_date. A message that cannot be decoded, or holds
-- no readable date, stays as it is. The empty SQL mode makes such a message a warning instead of an error, and lets
-- \\ in the patterns stand for one backslash. Decoding as latin1 cannot fail, and the dates are plain digits.

SET @cdl_date_saved_mode = @@SESSION.sql_mode;
SET SESSION sql_mode = '';

UPDATE `hl7TextInfo` i
JOIN (
    SELECT id, DATE_FORMAT(ADDTIME(CAST(LEFT(digits, 8) AS DATE), SUBSTR(digits, 9)), '%Y-%m-%d %H:%i:%s') AS sent_date
    FROM (
        -- Every part after the year has two digits, so a single last digit is left out.
        SELECT id, CONCAT(LEFT(sent, CHAR_LENGTH(sent) DIV 2 * 2),
            SUBSTR('00000101000000', CHAR_LENGTH(sent) DIV 2 * 2 + 1)) AS digits
        FROM (
            SELECT id, COALESCE(
                NULLIF(REGEXP_SUBSTR(report, CONCAT('(*ANYCRLF)(?m)^ *OBR[|](?:[^|\\r\\n]*[|]){6} *\\K', hl7_time)), ''),
                NULLIF(REGEXP_SUBSTR(report, CONCAT('(*ANYCRLF)(?m)^ *PV1[|](?:[^|\\r\\n]*[|]){43} *\\K', hl7_time)), '')
            ) AS sent
            FROM (
                SELECT undated.id, CONVERT(FROM_BASE64(m.message) USING latin1) AS report,
                    -- YYYYMMDD[HH[MM[SS]]][.fraction] or YYYY[MM], then an offset at most. Month 00 means unknown.
                    -- Reject February 29 before selecting the first match, so a later OBR or PV1 can supply the date.
                    -- A leap year ends in a nonzero multiple of four, or 00 following a multiple of four.
                    CONCAT('(?!0000|[0-9]{15}|[0-9]{4}(?:0230|(?:0[2469]|11)31))',
                        '(?:[0-9]{4}(?!0229)|[0-9]{2}(?:0[48]|[2468][048]|[13579][26])|(?:0[48]|[2468][048]|[13579][26])00)(?:',
                        '(?:0[1-9]|1[0-2])(?:0[1-9]|[12][0-9]|3[01])',
                        '(?:(?:(?:[01][0-9]|2[0-3])(?:[0-5][0-9]){0,2}|24(?:00){0,2})[0-9]?)?',
                        '(?=(?:[.][0-9]{1,4})?(?:[-+][0-9]{4})? *(?:[&^~|]|$))',
                        '|(?:0[1-9]|1[0-2])?(?=(?:[-+][0-9]{4})? *(?:[&^~|]|$))',
                        '|(?=00(?:[-+][0-9]{4})? *(?:[&^~|]|$)))') AS hl7_time
                FROM `hl7TextInfo` undated
                STRAIGHT_JOIN `hl7TextMessage` m ON m.lab_id = undated.lab_no
                WHERE (undated.obr_date IS NULL OR undated.obr_date = '') AND m.type = 'CDL'
            ) stored
        ) found
    ) padded
) dated ON dated.id = i.id
SET i.obr_date = dated.sent_date
WHERE dated.sent_date IS NOT NULL AND (i.obr_date IS NULL OR i.obr_date = '');

SET SESSION sql_mode = @cdl_date_saved_mode;
