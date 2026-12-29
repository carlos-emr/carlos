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
-- Best possible medication history (BPMH): stored lists that hold medicines or allergies of another patient.
-- OSCAR 19 and OSCAR Pro put the lists of all users into one shared list before they stored them. When two people saved or
-- printed a new list at the same moment, the list of one patient could get entries of the other one. This query finds such
-- lists by the number of the patient, which the program stored with each entry from the chart. More about it: COR-148 and Q-65
-- in ../corrections-for-review.md.
--
-- This query lists patients: handle its result like a chart.
--
-- It only reads. It works with the database of OSCAR 19 or OSCAR Pro and with a CARLOS database that has their lists, and the
-- new forms are not needed. In OSCAR 19 and OSCAR Pro only British Columbia databases have the table formBPMH. Where it is
-- missing, the query says that it does not exist, and there is nothing to look for. To run it, with a database account that
-- can only read:
--    mysql --table NAME_OF_THE_DATABASE < medication-lists-other-patient.sql
--
-- The result has one row for each stored list and each other patient in it. The column hint sorts them:
--    A: the entries come from the chart of another patient. Do not use this list. Check the chart and make a new list.
--    B: the two charts were merged once, and somebody has undone it. Look whether they belong to one person.
--    C: the two charts are merged, so they belong to one person. This is no mistake.
-- entries_of_this_patient 0 means that no entry has the number of the patient of the list. Then perhaps the whole list belongs
-- to somebody else.
--
-- With many lists the query can take some minutes, so run it when few people work.
--
-- No row is no proof that a list is right. An entry that was typed by hand has no number (see entries_without_number), and a list
-- that only lost some of its own entries looks like any other list. Up to 1000 entries of a list are read.
--
-- The big LIMITs leave nothing out. They only keep the server from working out the same text again for each entry.

SELECT CASE WHEN COALESCE(l4.merged_to, l3.merged_to, l2.merged_to, l1.merged_to, e.demographic_no)
               = COALESCE(o4.merged_to, o3.merged_to, o2.merged_to, o1.merged_to, e.other_patient) THEN 'C: merged charts of one person'
            WHEN EXISTS (SELECT 1 FROM demographic_merged u
                          WHERE u.deleted <> 0 AND (u.demographic_no = e.demographic_no AND u.merged_to = e.other_patient
                                                 OR u.demographic_no = e.other_patient AND u.merged_to = e.demographic_no))
            THEN 'B: charts were merged, and this was undone'
            ELSE 'A: another patient' END AS hint,
       e.id AS list_id, e.demographic_no, e.formCreated, e.formEdited, e.provider_no, e.entries_of_this_patient, e.entries_without_number,
       e.other_patient, e.entries_of_other_patient, e.names_of_these_entries
  FROM (
    -- One row for each list and each other patient in it.
    SELECT p.id, p.demographic_no, p.formCreated, p.formEdited, p.provider_no, p.entries_of_this_patient, p.entries_without_number,
           CAST(p.patient AS UNSIGNED) AS other_patient, COUNT(*) AS entries_of_other_patient,
           GROUP_CONCAT(p.entry_name ORDER BY p.n SEPARATOR '; ') AS names_of_these_entries
      FROM (
        -- One row for each entry: the number of its patient, and its name (a medicine has "what", an allergy "description").
        SELECT c.*, SUBSTRING_INDEX(SUBSTRING_INDEX(SUBSTRING_INDEX(c.entry, ',', 1), '}', 1), '"', 1) AS patient,
               LEFT(TRIM(CASE WHEN LOCATE('"what":"', c.entry) > 0 THEN SUBSTRING_INDEX(SUBSTRING(c.entry, LOCATE('"what":"', c.entry) + 8), '"', 1)
                              WHEN LOCATE('"description":"', c.entry) > 0 THEN SUBSTRING_INDEX(SUBSTRING(c.entry, LOCATE('"description":"', c.entry) + 15), '"', 1)
                              ELSE '(no name)' END), 80) AS entry_name
          FROM (
            SELECT s.id, s.demographic_no, s.formCreated, s.formEdited, s.provider_no, s.entries_of_this_patient, s.entries_without_number, k.n,
                   SUBSTRING_INDEX(SUBSTRING_INDEX(s.txt, '"demographicId":', k.n + 1), '"demographicId":', -1) AS entry
              FROM (
                -- Only the lists that have more numbers than those of the own patient.
                SELECT w.* FROM (
                  SELECT t.*, ROUND((CHAR_LENGTH(t.txt) - CHAR_LENGTH(REPLACE(t.txt, '"demographicId":', ''))) / 16) AS entries,
                         ROUND((3 * CHAR_LENGTH(t.txt) - CHAR_LENGTH(REPLACE(t.txt, CONCAT('"demographicId":', t.demographic_no, '"'), ''))
                                - CHAR_LENGTH(REPLACE(t.txt, CONCAT('"demographicId":', t.demographic_no, ','), ''))
                                - CHAR_LENGTH(REPLACE(t.txt, CONCAT('"demographicId":', t.demographic_no, '}'), '')))
                               / (17 + CHAR_LENGTH(t.demographic_no))) AS entries_of_this_patient,
                         ROUND((3 * CHAR_LENGTH(t.txt) - CHAR_LENGTH(REPLACE(t.txt, '"demographicId":"', ''))
                                - CHAR_LENGTH(REPLACE(t.txt, '"demographicId":n', '')) - CHAR_LENGTH(REPLACE(t.txt, '"demographicId":0', ''))) / 17) AS entries_without_number
                    FROM (
                      -- Medicines and allergies together, because the shared list could mix them too. A medicine has
                      -- "demographicId":"12", an allergy "demographicNo":12. Both are made to look alike. A quotation mark
                      -- inside a text, which is stored behind a backslash, becomes an apostrophe.
                      SELECT f.id, f.demographic_no, f.formCreated, f.formEdited, f.provider_no,
                             REPLACE(REPLACE(REPLACE(CONCAT(COALESCE(CONVERT(f.drugs USING utf8mb4), CONVERT(f.drugs USING latin1), ''),
                                                            COALESCE(CONVERT(f.allergies USING utf8mb4), CONVERT(f.allergies USING latin1), '')),
                                                     CONCAT(CHAR(92 USING utf8mb4), '"'), ''''),
                                             '"demographicNo":', '"demographicId":'), '"demographicId":"', '"demographicId":') AS txt
                        FROM formBPMH f LIMIT 1000000000) t LIMIT 1000000000) w
                 WHERE w.entries > w.entries_of_this_patient + w.entries_without_number LIMIT 1000000000) s
              JOIN (SELECT d1.d + 10 * d2.d + 100 * d3.d + 1 AS n
                      FROM (SELECT 0 AS d UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
                            UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) d1
                      JOIN (SELECT 0 AS d UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
                            UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) d2
                      JOIN (SELECT 0 AS d UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
                            UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) d3) k
                ON k.n <= s.entries LIMIT 1000000000) c LIMIT 1000000000) p
     WHERE p.patient NOT IN ('', 'null', '0') AND p.patient <> CONCAT(p.demographic_no, '')
     GROUP BY p.id, p.demographic_no, p.formCreated, p.formEdited, p.provider_no, p.entries_of_this_patient, p.entries_without_number, p.patient) e
  -- A chart can be merged into another one, and that one again. Up to four steps are followed from each side.
  LEFT JOIN (SELECT demographic_no, MAX(merged_to) AS merged_to FROM demographic_merged WHERE deleted = 0 GROUP BY demographic_no) l1 ON l1.demographic_no = e.demographic_no
  LEFT JOIN (SELECT demographic_no, MAX(merged_to) AS merged_to FROM demographic_merged WHERE deleted = 0 GROUP BY demographic_no) l2 ON l2.demographic_no = l1.merged_to
  LEFT JOIN (SELECT demographic_no, MAX(merged_to) AS merged_to FROM demographic_merged WHERE deleted = 0 GROUP BY demographic_no) l3 ON l3.demographic_no = l2.merged_to
  LEFT JOIN (SELECT demographic_no, MAX(merged_to) AS merged_to FROM demographic_merged WHERE deleted = 0 GROUP BY demographic_no) l4 ON l4.demographic_no = l3.merged_to
  LEFT JOIN (SELECT demographic_no, MAX(merged_to) AS merged_to FROM demographic_merged WHERE deleted = 0 GROUP BY demographic_no) o1 ON o1.demographic_no = e.other_patient
  LEFT JOIN (SELECT demographic_no, MAX(merged_to) AS merged_to FROM demographic_merged WHERE deleted = 0 GROUP BY demographic_no) o2 ON o2.demographic_no = o1.merged_to
  LEFT JOIN (SELECT demographic_no, MAX(merged_to) AS merged_to FROM demographic_merged WHERE deleted = 0 GROUP BY demographic_no) o3 ON o3.demographic_no = o2.merged_to
  LEFT JOIN (SELECT demographic_no, MAX(merged_to) AS merged_to FROM demographic_merged WHERE deleted = 0 GROUP BY demographic_no) o4 ON o4.demographic_no = o3.merged_to
 ORDER BY hint, demographic_no, list_id, other_patient;
