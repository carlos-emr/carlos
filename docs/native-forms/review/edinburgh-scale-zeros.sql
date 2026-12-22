-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- SPDX-License-Identifier: AGPL-3.0-only
--
-- This program is free software: you can redistribute it and/or modify
-- it under the terms of the GNU Affero General Public License as
-- published by the Free Software Foundation, version 3 of the License.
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
-- Lists saved BC antenatal records 2007 and 2012 for COR-134 in ../corrections-for-review.md. Reads only, changes nothing.
-- This query lists patients: handle its result like a chart.
-- The tables are in British Columbia databases only.
--
-- Each save adds a row, so the versions of one record have the same patient and the same formCreated. Two records of one
-- patient that were started on the same day count as one.

-- 1. Records whose newest version has ten answers of 0 in the Edinburgh scale. The query cannot tell a real 0 from one that the
--    program has stored. The column hint sorts them:
--    A: an earlier version has no answers, and page 2 has no score, date or follow-up tick. Look at these first.
--    B: the program may have stored a 0 here too, but there is a sign that the scale was done.
--    C: the first version has the ten answers. The program stores nothing for an open question there, so somebody chose them.
SELECT '2012' AS edition, n.demographic_no AS demographic_no, n.formCreated, r.versions, n.ID AS newest_version, n.formEdited AS newest_saved, n.provider_no AS newest_saved_by,
       z.ID AS first_with_ten_0, z.formEdited AS first_saved, z.provider_no AS first_saved_by, r.last_without_answers,
       n.ar2_labEdinScore AS score_on_page_2, n.ar2_labEdinDate AS date_on_page_2, n.ar2_labEdinN AS follow_up_no, n.ar2_labEdinY AS follow_up_yes,
       CASE WHEN z.ID = r.oldest THEN 'C: the first version has the ten answers already'
            WHEN r.last_without_answers IS NULL THEN 'B: an earlier version has only some of the answers, see list 2'
            WHEN n.ar2_labEdinDate IS NULL AND COALESCE(TRIM(n.ar2_labEdinScore), '') = '' AND COALESCE(n.ar2_labEdinN, 0) = 0 AND COALESCE(n.ar2_labEdinY, 0) = 0 THEN 'A: nothing on page 2 speaks for a scale that was done'
            ELSE 'B: page 2 has a score, a date or a follow-up tick, look at it' END AS hint
  FROM (SELECT demographic_no, formCreated, COUNT(*) AS versions, MIN(ID) AS oldest, MAX(ID) AS newest,
               MIN(CASE WHEN ar2_EPDS1 = 0 AND ar2_EPDS2 = 0 AND ar2_EPDS3 = 0 AND ar2_EPDS4 = 0 AND ar2_EPDS5 = 0 AND ar2_EPDS6 = 0 AND ar2_EPDS7 = 0 AND ar2_EPDS8 = 0 AND ar2_EPDS9 = 0 AND ar2_EPDS10 = 0
                        THEN ID END) AS first_zeros,
               MAX(CASE WHEN COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NULL
                        THEN ID END) AS last_without_answers
          FROM formBCAR2012 GROUP BY demographic_no, formCreated) r
  JOIN formBCAR2012 n ON n.ID = r.newest
  JOIN formBCAR2012 z ON z.ID = r.first_zeros
 WHERE n.ar2_EPDS1 = 0 AND n.ar2_EPDS2 = 0 AND n.ar2_EPDS3 = 0 AND n.ar2_EPDS4 = 0 AND n.ar2_EPDS5 = 0 AND n.ar2_EPDS6 = 0 AND n.ar2_EPDS7 = 0 AND n.ar2_EPDS8 = 0 AND n.ar2_EPDS9 = 0 AND n.ar2_EPDS10 = 0
UNION ALL
SELECT '2007' AS edition, n.demographic_no AS demographic_no, n.formCreated, r.versions, n.ID AS newest_version, n.formEdited AS newest_saved, n.provider_no AS newest_saved_by,
       z.ID AS first_with_ten_0, z.formEdited AS first_saved, z.provider_no AS first_saved_by, r.last_without_answers,
       n.ar2_labEdinScore AS score_on_page_2, n.ar2_labEdinDate AS date_on_page_2, n.ar2_labEdinN AS follow_up_no, n.ar2_labEdinY AS follow_up_yes,
       CASE WHEN z.ID = r.oldest THEN 'C: the first version has the ten answers already'
            WHEN r.last_without_answers IS NULL THEN 'B: an earlier version has only some of the answers, see list 2'
            WHEN n.ar2_labEdinDate IS NULL AND COALESCE(TRIM(n.ar2_labEdinScore), '') = '' AND COALESCE(n.ar2_labEdinN, 0) = 0 AND COALESCE(n.ar2_labEdinY, 0) = 0 THEN 'A: nothing on page 2 speaks for a scale that was done'
            ELSE 'B: page 2 has a score, a date or a follow-up tick, look at it' END AS hint
  FROM (SELECT demographic_no, formCreated, COUNT(*) AS versions, MIN(ID) AS oldest, MAX(ID) AS newest,
               MIN(CASE WHEN ar2_EPDS1 = 0 AND ar2_EPDS2 = 0 AND ar2_EPDS3 = 0 AND ar2_EPDS4 = 0 AND ar2_EPDS5 = 0 AND ar2_EPDS6 = 0 AND ar2_EPDS7 = 0 AND ar2_EPDS8 = 0 AND ar2_EPDS9 = 0 AND ar2_EPDS10 = 0
                        THEN ID END) AS first_zeros,
               MAX(CASE WHEN COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NULL
                        THEN ID END) AS last_without_answers
          FROM formBCAR2007 GROUP BY demographic_no, formCreated) r
  JOIN formBCAR2007 n ON n.ID = r.newest
  JOIN formBCAR2007 z ON z.ID = r.first_zeros
 WHERE n.ar2_EPDS1 = 0 AND n.ar2_EPDS2 = 0 AND n.ar2_EPDS3 = 0 AND n.ar2_EPDS4 = 0 AND n.ar2_EPDS5 = 0 AND n.ar2_EPDS6 = 0 AND n.ar2_EPDS7 = 0 AND n.ar2_EPDS8 = 0 AND n.ar2_EPDS9 = 0 AND n.ar2_EPDS10 = 0
 ORDER BY hint, demographic_no, newest_version;

-- 2. Records in which an earlier version has some answers, and a question without an answer there is 0 now. Question 10 asks
--    for thoughts of self-harm. A scale that was filled in at a later save leaves no such trace and is not in this list.
SELECT '2012' AS edition, n.demographic_no AS demographic_no, n.formCreated, n.ID AS newest_version, n.formEdited AS newest_saved, n.provider_no AS newest_saved_by, n.ar2_EPDSscore AS score,
       CONCAT(CASE WHEN r.open1 = 1 AND n.ar2_EPDS1 = 0 THEN ' 1' ELSE '' END,
              CASE WHEN r.open2 = 1 AND n.ar2_EPDS2 = 0 THEN ' 2' ELSE '' END,
              CASE WHEN r.open3 = 1 AND n.ar2_EPDS3 = 0 THEN ' 3' ELSE '' END,
              CASE WHEN r.open4 = 1 AND n.ar2_EPDS4 = 0 THEN ' 4' ELSE '' END,
              CASE WHEN r.open5 = 1 AND n.ar2_EPDS5 = 0 THEN ' 5' ELSE '' END,
              CASE WHEN r.open6 = 1 AND n.ar2_EPDS6 = 0 THEN ' 6' ELSE '' END,
              CASE WHEN r.open7 = 1 AND n.ar2_EPDS7 = 0 THEN ' 7' ELSE '' END,
              CASE WHEN r.open8 = 1 AND n.ar2_EPDS8 = 0 THEN ' 8' ELSE '' END,
              CASE WHEN r.open9 = 1 AND n.ar2_EPDS9 = 0 THEN ' 9' ELSE '' END,
              CASE WHEN r.open10 = 1 AND n.ar2_EPDS10 = 0 THEN ' 10' ELSE '' END) AS questions_without_answer
  FROM (SELECT demographic_no, formCreated, MAX(ID) AS newest,
               MAX(CASE WHEN ar2_EPDS1 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open1,
               MAX(CASE WHEN ar2_EPDS2 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open2,
               MAX(CASE WHEN ar2_EPDS3 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open3,
               MAX(CASE WHEN ar2_EPDS4 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open4,
               MAX(CASE WHEN ar2_EPDS5 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open5,
               MAX(CASE WHEN ar2_EPDS6 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open6,
               MAX(CASE WHEN ar2_EPDS7 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open7,
               MAX(CASE WHEN ar2_EPDS8 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open8,
               MAX(CASE WHEN ar2_EPDS9 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open9,
               MAX(CASE WHEN ar2_EPDS10 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open10
          FROM formBCAR2012 GROUP BY demographic_no, formCreated) r
  JOIN formBCAR2012 n ON n.ID = r.newest
 WHERE (r.open1 = 1 AND n.ar2_EPDS1 = 0)
    OR (r.open2 = 1 AND n.ar2_EPDS2 = 0)
    OR (r.open3 = 1 AND n.ar2_EPDS3 = 0)
    OR (r.open4 = 1 AND n.ar2_EPDS4 = 0)
    OR (r.open5 = 1 AND n.ar2_EPDS5 = 0)
    OR (r.open6 = 1 AND n.ar2_EPDS6 = 0)
    OR (r.open7 = 1 AND n.ar2_EPDS7 = 0)
    OR (r.open8 = 1 AND n.ar2_EPDS8 = 0)
    OR (r.open9 = 1 AND n.ar2_EPDS9 = 0)
    OR (r.open10 = 1 AND n.ar2_EPDS10 = 0)
UNION ALL
SELECT '2007' AS edition, n.demographic_no AS demographic_no, n.formCreated, n.ID AS newest_version, n.formEdited AS newest_saved, n.provider_no AS newest_saved_by, n.ar2_EPDSscore AS score,
       CONCAT(CASE WHEN r.open1 = 1 AND n.ar2_EPDS1 = 0 THEN ' 1' ELSE '' END,
              CASE WHEN r.open2 = 1 AND n.ar2_EPDS2 = 0 THEN ' 2' ELSE '' END,
              CASE WHEN r.open3 = 1 AND n.ar2_EPDS3 = 0 THEN ' 3' ELSE '' END,
              CASE WHEN r.open4 = 1 AND n.ar2_EPDS4 = 0 THEN ' 4' ELSE '' END,
              CASE WHEN r.open5 = 1 AND n.ar2_EPDS5 = 0 THEN ' 5' ELSE '' END,
              CASE WHEN r.open6 = 1 AND n.ar2_EPDS6 = 0 THEN ' 6' ELSE '' END,
              CASE WHEN r.open7 = 1 AND n.ar2_EPDS7 = 0 THEN ' 7' ELSE '' END,
              CASE WHEN r.open8 = 1 AND n.ar2_EPDS8 = 0 THEN ' 8' ELSE '' END,
              CASE WHEN r.open9 = 1 AND n.ar2_EPDS9 = 0 THEN ' 9' ELSE '' END,
              CASE WHEN r.open10 = 1 AND n.ar2_EPDS10 = 0 THEN ' 10' ELSE '' END) AS questions_without_answer
  FROM (SELECT demographic_no, formCreated, MAX(ID) AS newest,
               MAX(CASE WHEN ar2_EPDS1 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open1,
               MAX(CASE WHEN ar2_EPDS2 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open2,
               MAX(CASE WHEN ar2_EPDS3 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open3,
               MAX(CASE WHEN ar2_EPDS4 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open4,
               MAX(CASE WHEN ar2_EPDS5 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open5,
               MAX(CASE WHEN ar2_EPDS6 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open6,
               MAX(CASE WHEN ar2_EPDS7 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open7,
               MAX(CASE WHEN ar2_EPDS8 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open8,
               MAX(CASE WHEN ar2_EPDS9 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open9,
               MAX(CASE WHEN ar2_EPDS10 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open10
          FROM formBCAR2007 GROUP BY demographic_no, formCreated) r
  JOIN formBCAR2007 n ON n.ID = r.newest
 WHERE (r.open1 = 1 AND n.ar2_EPDS1 = 0)
    OR (r.open2 = 1 AND n.ar2_EPDS2 = 0)
    OR (r.open3 = 1 AND n.ar2_EPDS3 = 0)
    OR (r.open4 = 1 AND n.ar2_EPDS4 = 0)
    OR (r.open5 = 1 AND n.ar2_EPDS5 = 0)
    OR (r.open6 = 1 AND n.ar2_EPDS6 = 0)
    OR (r.open7 = 1 AND n.ar2_EPDS7 = 0)
    OR (r.open8 = 1 AND n.ar2_EPDS8 = 0)
    OR (r.open9 = 1 AND n.ar2_EPDS9 = 0)
    OR (r.open10 = 1 AND n.ar2_EPDS10 = 0)
 ORDER BY demographic_no, newest_version;
