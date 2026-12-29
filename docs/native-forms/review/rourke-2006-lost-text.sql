-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- SPDX-License-Identifier: AGPL-3.0-or-later
--
-- This program is free software: you can redistribute it and/or modify
-- it under the terms of the GNU Affero General Public License as
-- published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
--
-- This program is distributed in the hope that it will be useful,
-- but WITHOUT ANY WARRANTY; without even the implied warranty of
-- MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
-- GNU Affero General Public License for more details.
--
-- You should have received a copy of the GNU Affero General Public License
-- along with this program. If not, see <https://www.gnu.org/licenses/>.
--
-- CARLOS EMR Project
-- https://github.com/carlos-emr/carlos
--
-- Rourke 2006, original form: the end of a longer text that disappeared from a saved record.
-- Three text boxes are concerned: c_birthRemarks, c_riskFactors and p1_pConcern2w. The browser stored a line break wherever the
-- text went on to the next line on the screen. When the saved record was opened again, the page kept only the first lines (3, or
-- 5 for p1_pConcern2w) and cut off the rest without a message. The next save stored the short text as a new version.
-- The list shows where this may have happened, with the text before and after.
-- More about it: D47 in ../stable-2026-differences.md.
--
-- THIS QUERY CANNOT TELL THE FAULT FROM A PERSON who shortened a text on purpose. Somebody who knows the visit has to decide.
-- The older version still holds the whole text. Please do not repair records with a script.
--
-- This query lists patients and what was written about them: handle its result like a chart.
--
-- It only reads. It works with the database of the original form, and the new forms are not needed. OSCAR 19 has the fault too,
-- so old records can be concerned as well. To run it, with a database account that can only read:
--    mysql --table NAME_OF_THE_DATABASE < rourke-2006-lost-text.sql
-- It needs MariaDB 10.2 or later.
--
-- Each save adds a row to formRourke2006, so the versions of one record have the same patient and the same formCreated. Two
-- records of one patient that were started on the same day are compared as if they were one. Spaces and line breaks do not count
-- as a difference. A text that is completely empty in the next version is not listed, because the page never does that.

-- One line for each text that is shorter in the next version. The most probable ones come first.
--    older_version: the version with the whole text. next_version: the first one without its end.
--    what_happened: "only the end is missing" is what the fault does. "the end is missing, and more was changed" means that somebody
--    also typed in this box, before or after the loss.
--    too_long_for_the_page: "yes" means that the page cuts this text each time when it opens it. "perhaps" means that the text is
--    within the limits, so a person has probably shortened it. OSCAR 19 also cuts some of these, when a single line is long.
--    in_newest_version: "there again" means that the newest version of the record has the whole text.
WITH texts AS (
  SELECT ID, demographic_no, formCreated, formEdited, provider_no, 'c_birthRemarks' AS field, 84 AS max_letters, 3 AS max_lines,
         REPLACE(COALESCE(c_birthRemarks, ''), '\r', '') AS written FROM formRourke2006
  UNION ALL
  SELECT ID, demographic_no, formCreated, formEdited, provider_no, 'c_riskFactors', 90, 3,
         REPLACE(COALESCE(c_riskFactors, ''), '\r', '') FROM formRourke2006
  UNION ALL
  SELECT ID, demographic_no, formCreated, formEdited, provider_no, 'p1_pConcern2w', 220, 5,
         REPLACE(COALESCE(p1_pConcern2w, ''), '\r', '') FROM formRourke2006
), bare AS (
  SELECT t.*, REGEXP_REPLACE(written, '[[:space:]]+', '') AS letters FROM texts t
), pairs AS (
  SELECT demographic_no, formCreated, field, max_letters, max_lines,
         ID AS next_version, formEdited AS next_saved, provider_no AS next_saved_by, written AS text_after, letters AS letters_after,
         LAG(ID) OVER (PARTITION BY demographic_no, formCreated, field ORDER BY ID) AS older_version,
         LAG(formEdited) OVER (PARTITION BY demographic_no, formCreated, field ORDER BY ID) AS saved,
         LAG(written) OVER (PARTITION BY demographic_no, formCreated, field ORDER BY ID) AS text_before,
         LAG(letters) OVER (PARTITION BY demographic_no, formCreated, field ORDER BY ID) AS letters_before,
         FIRST_VALUE(letters) OVER (PARTITION BY demographic_no, formCreated, field ORDER BY ID DESC) AS letters_newest
    FROM bare
), judged AS (
  SELECT p.*, BINARY LEFT(letters_before, CHAR_LENGTH(letters_after)) = BINARY letters_after AS only_end,
         CHAR_LENGTH(text_before) > max_letters
           OR CHAR_LENGTH(text_before) - CHAR_LENGTH(REPLACE(text_before, '\n', '')) >= max_lines AS too_long
    FROM pairs p
   WHERE older_version IS NOT NULL AND letters_after <> '' AND INSTR(BINARY letters_after, BINARY letters_before) = 0
)
SELECT demographic_no, formCreated, field, older_version, saved, next_version, next_saved, next_saved_by,
       IF(only_end, 'only the end is missing', 'the end is missing, and more was changed') AS what_happened,
       IF(too_long, 'yes', 'perhaps') AS too_long_for_the_page,
       IF(INSTR(BINARY letters_newest, BINARY letters_before) > 0, 'there again', 'missing') AS in_newest_version,
       TRIM(REPLACE(text_before, '\n', ' ')) AS text_before, TRIM(REPLACE(text_after, '\n', ' ')) AS text_after
  FROM judged
 WHERE too_long OR only_end
 ORDER BY too_long DESC, only_end DESC, demographic_no, older_version, field;
