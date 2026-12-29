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
-- Rourke 2017, original form of CARLOS: stored ticks that disappeared from a saved record.
-- When a saved record was opened, the page did not show its stored ticks. It showed "Not Discussed" at each question instead.
-- The next save, also an automatic one, stored this as a new version. Two lists show where this may have happened.
-- More about it: rourke-2017-lost-ticks.md, and COR-166 in ../corrections-for-review.md.
--
-- THIS QUERY CANNOT TELL THE FAULT FROM A PERSON. A "Not Discussed" that somebody chose looks the same as one that the page
-- put there. A person who knows the visit has to decide. The older version still holds the answers as they were. Please do not
-- repair records with a script.
--
-- This query lists patients: handle its result like a chart.
--
-- It only reads. It works with the database of the original form, and the new forms are not needed. A version that was saved
-- before the clinic began to use CARLOS cannot come from this fault. To run it, with a database account that can only read:
--    mysql --table NAME_OF_THE_DATABASE < rourke-2017-lost-ticks.sql
-- It needs MariaDB 10.2 or later. With many records it can take some minutes.
--
-- Each save adds a row to formRourke2017, so the versions of one record have the same patient and the same formCreated. A tick
-- is a row in form_boolean_value with the value 1. Its field_name ends with the answer: Ok, OkConcerns, No or NotDiscussed. A
-- box that stands alone has no such ending. Two records of one patient that were started on the same day count as one.
-- An answer counts as lost when the next version has no answer at this question. An answer that somebody changed into another
-- one, for example Ok into OkConcerns, does not count.

-- List 1: one line for each version that still has answers which the next version has lost. The line with the most lost answers
-- comes first, and no line is left out because its number is small.
--    last_with_answers: the version to look at. later_versions: the versions that were saved after it.
--    answers_before, lost, answers_after: the answers of that version, how many of them the next version has lost, and all
--    answers of the next version. "Not Discussed" is not counted as an answer. answers_after = 0 is what the fault does when
--    nobody ticked anything before the save. A small number there means that some answers were ticked again, or new ones added.
--    now_not_discussed: so many of the lost answers read "Not Discussed" in the next version.
--    still_missing: so many of them have no answer in the newest version either. 0 means that all were answered again later.
WITH versions AS (
  SELECT ID AS newer_version, demographic_no, formCreated,
         LAG(ID) OVER (PARTITION BY demographic_no, formCreated ORDER BY ID) AS older_version,
         MAX(ID) OVER (PARTITION BY demographic_no, formCreated) AS newest_version
    FROM formRourke2017
), ticks AS (
  SELECT form_id, field_name,
         CASE WHEN field_name LIKE BINARY '%OkConcerns' THEN LEFT(field_name, CHAR_LENGTH(field_name) - 10)
              WHEN field_name LIKE BINARY '%Ok' OR field_name LIKE BINARY '%No' THEN LEFT(field_name, CHAR_LENGTH(field_name) - 2)
              ELSE field_name END AS question
    FROM form_boolean_value
   WHERE form_name = 'formRourke2017' AND value = 1 AND field_name NOT LIKE BINARY '%NotDiscussed'
), answers AS (
  SELECT v.demographic_no, v.formCreated, v.older_version, v.newer_version, v.newest_version, a.question, a.field_name,
         (EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newer_version AND b.field_name = a.field_name)
          OR EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newer_version AND b.field_name = CONCAT(a.question, 'Ok'))
          OR EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newer_version AND b.field_name = CONCAT(a.question, 'OkConcerns'))
          OR EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newer_version AND b.field_name = CONCAT(a.question, 'No'))) AS answered_next,
         (EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newest_version AND b.field_name = a.field_name)
          OR EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newest_version AND b.field_name = CONCAT(a.question, 'Ok'))
          OR EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newest_version AND b.field_name = CONCAT(a.question, 'OkConcerns'))
          OR EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newest_version AND b.field_name = CONCAT(a.question, 'No'))) AS answered_newest,
         EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newer_version AND b.field_name = CONCAT(a.question, 'NotDiscussed')) AS not_discussed_next,
         EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newest_version AND b.field_name = CONCAT(a.question, 'NotDiscussed')) AS not_discussed_newest
    FROM versions v JOIN ticks a ON a.form_id = v.older_version
)
SELECT r.demographic_no, r.formCreated, r.older_version AS last_with_answers, o.formEdited AS saved, r.newer_version AS next_version, n.formEdited AS next_saved, n.provider_no AS next_saved_by,
       r.answers_before, r.lost, (SELECT COUNT(*) FROM ticks t WHERE t.form_id = r.newer_version) AS answers_after, r.now_not_discussed, r.still_missing,
       (SELECT GROUP_CONCAT(x.ID ORDER BY x.ID SEPARATOR ', ') FROM formRourke2017 x
         WHERE x.demographic_no = r.demographic_no AND x.formCreated <=> r.formCreated AND x.ID >= r.newer_version) AS later_versions
  FROM (SELECT demographic_no, formCreated, older_version, newer_version, COUNT(*) AS answers_before, SUM(answered_next = 0) AS lost,
               SUM(answered_next = 0 AND not_discussed_next = 1) AS now_not_discussed, SUM(answered_next = 0 AND answered_newest = 0) AS still_missing
          FROM answers GROUP BY demographic_no, formCreated, older_version, newer_version) r
  JOIN formRourke2017 o ON o.ID = r.older_version
  JOIN formRourke2017 n ON n.ID = r.newer_version
 WHERE r.lost > 0
 ORDER BY r.lost DESC, r.demographic_no, r.older_version;

-- List 2: the single answers behind list 1 that have no answer in the newest version either. The names are those of the
-- database: the page (p1 to p4), the question, the age (1w, 2w, 1m to 48m) and the answer. This list can be long.
WITH versions AS (
  SELECT ID AS newer_version, demographic_no, formCreated,
         LAG(ID) OVER (PARTITION BY demographic_no, formCreated ORDER BY ID) AS older_version,
         MAX(ID) OVER (PARTITION BY demographic_no, formCreated) AS newest_version
    FROM formRourke2017
), ticks AS (
  SELECT form_id, field_name,
         CASE WHEN field_name LIKE BINARY '%OkConcerns' THEN LEFT(field_name, CHAR_LENGTH(field_name) - 10)
              WHEN field_name LIKE BINARY '%Ok' OR field_name LIKE BINARY '%No' THEN LEFT(field_name, CHAR_LENGTH(field_name) - 2)
              ELSE field_name END AS question
    FROM form_boolean_value
   WHERE form_name = 'formRourke2017' AND value = 1 AND field_name NOT LIKE BINARY '%NotDiscussed'
), answers AS (
  SELECT v.demographic_no, v.formCreated, v.older_version, v.newer_version, v.newest_version, a.question, a.field_name,
         (EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newer_version AND b.field_name = a.field_name)
          OR EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newer_version AND b.field_name = CONCAT(a.question, 'Ok'))
          OR EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newer_version AND b.field_name = CONCAT(a.question, 'OkConcerns'))
          OR EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newer_version AND b.field_name = CONCAT(a.question, 'No'))) AS answered_next,
         (EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newest_version AND b.field_name = a.field_name)
          OR EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newest_version AND b.field_name = CONCAT(a.question, 'Ok'))
          OR EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newest_version AND b.field_name = CONCAT(a.question, 'OkConcerns'))
          OR EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newest_version AND b.field_name = CONCAT(a.question, 'No'))) AS answered_newest,
         EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newer_version AND b.field_name = CONCAT(a.question, 'NotDiscussed')) AS not_discussed_next,
         EXISTS (SELECT 1 FROM form_boolean_value b WHERE b.form_name = 'formRourke2017' AND b.value = 1 AND b.form_id = v.newest_version AND b.field_name = CONCAT(a.question, 'NotDiscussed')) AS not_discussed_newest
    FROM versions v JOIN ticks a ON a.form_id = v.older_version
)
SELECT demographic_no, formCreated, older_version AS last_with_answers, field_name AS lost_answer, newest_version,
       CASE WHEN not_discussed_newest = 1 THEN 'Not Discussed' ELSE 'nothing is ticked' END AS in_newest_version
  FROM answers
 WHERE answered_next = 0 AND answered_newest = 0
 ORDER BY demographic_no, formCreated, older_version, field_name;

-- The answers of one version, for example to read a visit while the page does not show its ticks. Put the number of the version
-- (formRourke2017.ID) in place of 0. "Not Discussed" is left out, because the page puts it there by itself.
SELECT field_name AS stored_answer FROM form_boolean_value
 WHERE form_name = 'formRourke2017' AND form_id = 0 AND value = 1 AND field_name NOT LIKE BINARY '%NotDiscussed' ORDER BY field_name;
