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
-- Edinburgh depression scale in the BC antenatal records 2007 and 2012 of OSCAR 19, OSCAR Pro and CARLOS.
-- A question that nobody had answered got the answer 0 at the next save of the record, from any page. At question 10, about
-- self-harm, the page then shows "Never". These three lists show the records in which this has happened or may have happened.
-- They cannot prove what a patient said. More about it: edinburgh-scale-zeros.md, and COR-134 in ../corrections-for-review.md.
--
-- This query lists patients: handle its result like a chart.
--
-- It only reads. It works with the database of the old program, and the new forms are not needed. The tables are in British
-- Columbia databases only. To run it, with a database account that can only read:
--    mysql --force --table NAME_OF_THE_DATABASE < edinburgh-scale-zeros.sql
--
-- Each of the three lists comes twice, for the edition 2012 and for the edition 2007. A new installation of OSCAR 19 deletes the
-- table of the edition 2012 while it is empty. Then the program says that the table does not exist, and --force makes it go on
-- with the other edition.
--
-- Each save adds a row, so the versions of one record have the same patient and the same formCreated. Two records of one
-- patient that were started on the same day count as one.

-- The scale is on page 2 only, and each version keeps the page that was saved (c_lastVisited). When a 0 came with a save of
-- page 1 or 3, the program stored it, and nobody chose it. When it came with a save of page 2, the program or a person did.
-- In both cases somebody may have looked at the 0 later and found it right. No list can show that. The rule about the page holds
-- for versions that an old program saved. The new forms can save an answer from page 2 while page 1 or 3 is open.

-- List 1: the newest version has ten answers of 0. The column hint sorts them:
--    A: the program stored the ten 0, and the boxes for score, date and follow-up (pages 2 and 3) are empty. Nobody seems to
--       have done the scale.
--    B: the ten 0 came with a save of page 2, after a version without answers. Otherwise as A.
--    C: there is a sign that somebody did the scale, at least in part.
--    D: the first version has the ten answers. The program stores nothing for an open question there, so somebody chose them.
SELECT '2012' AS edition, n.demographic_no AS demographic_no, n.formCreated, r.versions, n.ID AS newest_version, n.formEdited AS newest_saved, n.provider_no AS newest_saved_by,
       z.ID AS first_with_ten_0, z.c_lastVisited AS first_saved_on_page, z.formEdited AS first_saved, z.provider_no AS first_saved_by, r.last_without_answers,
       n.ar2_labEdinScore AS typed_score, n.ar2_labEdinDate AS typed_date, n.ar2_labEdinN AS follow_up_no, n.ar2_labEdinY AS follow_up_yes,
       CASE WHEN z.ID = r.oldest THEN 'D: the first version has the ten answers already'
            WHEN n.ar2_labEdinDate IS NOT NULL OR COALESCE(TRIM(n.ar2_labEdinScore), '') <> '' OR COALESCE(n.ar2_labEdinN, 0) <> 0 OR COALESCE(n.ar2_labEdinY, 0) <> 0
            THEN 'C: a score, a date or a follow-up tick was entered'
            WHEN r.last_without_answers IS NULL THEN 'C: an earlier version has some answers, see list 2'
            WHEN z.c_lastVisited IN ('pg1', 'pg3') THEN 'A: the program stored the ten 0'
            ELSE 'B: ten 0 after an empty scale' END AS hint
  FROM (SELECT demographic_no, formCreated, COUNT(*) AS versions, MIN(ID) AS oldest, MAX(ID) AS newest,
               MIN(CASE WHEN ar2_EPDS1 = 0 AND ar2_EPDS2 = 0 AND ar2_EPDS3 = 0 AND ar2_EPDS4 = 0 AND ar2_EPDS5 = 0 AND ar2_EPDS6 = 0 AND ar2_EPDS7 = 0 AND ar2_EPDS8 = 0 AND ar2_EPDS9 = 0 AND ar2_EPDS10 = 0
                        THEN ID END) AS first_zeros,
               MAX(CASE WHEN COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NULL
                        THEN ID END) AS last_without_answers
          FROM formBCAR2012 GROUP BY demographic_no, formCreated) r
  JOIN formBCAR2012 n ON n.ID = r.newest
  JOIN formBCAR2012 z ON z.ID = r.first_zeros
 WHERE n.ar2_EPDS1 = 0 AND n.ar2_EPDS2 = 0 AND n.ar2_EPDS3 = 0 AND n.ar2_EPDS4 = 0 AND n.ar2_EPDS5 = 0 AND n.ar2_EPDS6 = 0 AND n.ar2_EPDS7 = 0 AND n.ar2_EPDS8 = 0 AND n.ar2_EPDS9 = 0 AND n.ar2_EPDS10 = 0
 ORDER BY hint, demographic_no, newest_version;
SELECT '2007' AS edition, n.demographic_no AS demographic_no, n.formCreated, r.versions, n.ID AS newest_version, n.formEdited AS newest_saved, n.provider_no AS newest_saved_by,
       z.ID AS first_with_ten_0, z.c_lastVisited AS first_saved_on_page, z.formEdited AS first_saved, z.provider_no AS first_saved_by, r.last_without_answers,
       n.ar2_labEdinScore AS typed_score, n.ar2_labEdinDate AS typed_date, n.ar2_labEdinN AS follow_up_no, n.ar2_labEdinY AS follow_up_yes,
       CASE WHEN z.ID = r.oldest THEN 'D: the first version has the ten answers already'
            WHEN n.ar2_labEdinDate IS NOT NULL OR COALESCE(TRIM(n.ar2_labEdinScore), '') <> '' OR COALESCE(n.ar2_labEdinN, 0) <> 0 OR COALESCE(n.ar2_labEdinY, 0) <> 0
            THEN 'C: a score, a date or a follow-up tick was entered'
            WHEN r.last_without_answers IS NULL THEN 'C: an earlier version has some answers, see list 2'
            WHEN z.c_lastVisited IN ('pg1', 'pg3') THEN 'A: the program stored the ten 0'
            ELSE 'B: ten 0 after an empty scale' END AS hint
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

-- List 2: a part of the scale was answered and a question was left open. The next version has 0 there, and it was never anything
-- else. Records with question 10 come first.
SELECT '2012' AS edition, n.demographic_no AS demographic_no, n.formCreated,
       CASE WHEN (r.open10 = 1 AND r.top10 = 0 AND n.ar2_EPDS10 = 0) AND r.elsewhere10 = r.first10 THEN '1: the program stored the 0'
            WHEN (r.open10 = 1 AND r.top10 = 0 AND n.ar2_EPDS10 = 0) THEN '2: was open, then 0'
            ELSE '3: not concerned' END AS question_10,
       CONCAT(CASE WHEN (r.open1 = 1 AND r.top1 = 0 AND n.ar2_EPDS1 = 0) THEN ' 1' ELSE '' END,
              CASE WHEN (r.open2 = 1 AND r.top2 = 0 AND n.ar2_EPDS2 = 0) THEN ' 2' ELSE '' END,
              CASE WHEN (r.open3 = 1 AND r.top3 = 0 AND n.ar2_EPDS3 = 0) THEN ' 3' ELSE '' END,
              CASE WHEN (r.open4 = 1 AND r.top4 = 0 AND n.ar2_EPDS4 = 0) THEN ' 4' ELSE '' END,
              CASE WHEN (r.open5 = 1 AND r.top5 = 0 AND n.ar2_EPDS5 = 0) THEN ' 5' ELSE '' END,
              CASE WHEN (r.open6 = 1 AND r.top6 = 0 AND n.ar2_EPDS6 = 0) THEN ' 6' ELSE '' END,
              CASE WHEN (r.open7 = 1 AND r.top7 = 0 AND n.ar2_EPDS7 = 0) THEN ' 7' ELSE '' END,
              CASE WHEN (r.open8 = 1 AND r.top8 = 0 AND n.ar2_EPDS8 = 0) THEN ' 8' ELSE '' END,
              CASE WHEN (r.open9 = 1 AND r.top9 = 0 AND n.ar2_EPDS9 = 0) THEN ' 9' ELSE '' END) AS other_questions,
       r.last_open AS version_with_open_question, n.ID AS newest_version, n.formEdited AS newest_saved, n.provider_no AS newest_saved_by, n.ar2_EPDSscore AS score
  FROM (SELECT demographic_no, formCreated, MAX(ID) AS newest,
               MAX(CASE WHEN COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL AND (ar2_EPDS1 IS NULL OR ar2_EPDS2 IS NULL OR ar2_EPDS3 IS NULL OR ar2_EPDS4 IS NULL OR ar2_EPDS5 IS NULL OR ar2_EPDS6 IS NULL OR ar2_EPDS7 IS NULL OR ar2_EPDS8 IS NULL OR ar2_EPDS9 IS NULL OR ar2_EPDS10 IS NULL) THEN ID END) AS last_open,
               MAX(CASE WHEN ar2_EPDS1 IS NULL THEN 1 ELSE 0 END) AS empty1, MAX(ar2_EPDS1) AS top1, MIN(CASE WHEN ar2_EPDS1 = 0 THEN ID END) AS first1, MIN(CASE WHEN ar2_EPDS1 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere1, MAX(CASE WHEN ar2_EPDS1 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open1,
               MAX(CASE WHEN ar2_EPDS2 IS NULL THEN 1 ELSE 0 END) AS empty2, MAX(ar2_EPDS2) AS top2, MIN(CASE WHEN ar2_EPDS2 = 0 THEN ID END) AS first2, MIN(CASE WHEN ar2_EPDS2 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere2, MAX(CASE WHEN ar2_EPDS2 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open2,
               MAX(CASE WHEN ar2_EPDS3 IS NULL THEN 1 ELSE 0 END) AS empty3, MAX(ar2_EPDS3) AS top3, MIN(CASE WHEN ar2_EPDS3 = 0 THEN ID END) AS first3, MIN(CASE WHEN ar2_EPDS3 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere3, MAX(CASE WHEN ar2_EPDS3 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open3,
               MAX(CASE WHEN ar2_EPDS4 IS NULL THEN 1 ELSE 0 END) AS empty4, MAX(ar2_EPDS4) AS top4, MIN(CASE WHEN ar2_EPDS4 = 0 THEN ID END) AS first4, MIN(CASE WHEN ar2_EPDS4 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere4, MAX(CASE WHEN ar2_EPDS4 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open4,
               MAX(CASE WHEN ar2_EPDS5 IS NULL THEN 1 ELSE 0 END) AS empty5, MAX(ar2_EPDS5) AS top5, MIN(CASE WHEN ar2_EPDS5 = 0 THEN ID END) AS first5, MIN(CASE WHEN ar2_EPDS5 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere5, MAX(CASE WHEN ar2_EPDS5 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open5,
               MAX(CASE WHEN ar2_EPDS6 IS NULL THEN 1 ELSE 0 END) AS empty6, MAX(ar2_EPDS6) AS top6, MIN(CASE WHEN ar2_EPDS6 = 0 THEN ID END) AS first6, MIN(CASE WHEN ar2_EPDS6 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere6, MAX(CASE WHEN ar2_EPDS6 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open6,
               MAX(CASE WHEN ar2_EPDS7 IS NULL THEN 1 ELSE 0 END) AS empty7, MAX(ar2_EPDS7) AS top7, MIN(CASE WHEN ar2_EPDS7 = 0 THEN ID END) AS first7, MIN(CASE WHEN ar2_EPDS7 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere7, MAX(CASE WHEN ar2_EPDS7 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open7,
               MAX(CASE WHEN ar2_EPDS8 IS NULL THEN 1 ELSE 0 END) AS empty8, MAX(ar2_EPDS8) AS top8, MIN(CASE WHEN ar2_EPDS8 = 0 THEN ID END) AS first8, MIN(CASE WHEN ar2_EPDS8 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere8, MAX(CASE WHEN ar2_EPDS8 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open8,
               MAX(CASE WHEN ar2_EPDS9 IS NULL THEN 1 ELSE 0 END) AS empty9, MAX(ar2_EPDS9) AS top9, MIN(CASE WHEN ar2_EPDS9 = 0 THEN ID END) AS first9, MIN(CASE WHEN ar2_EPDS9 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere9, MAX(CASE WHEN ar2_EPDS9 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open9,
               MAX(CASE WHEN ar2_EPDS10 IS NULL THEN 1 ELSE 0 END) AS empty10, MAX(ar2_EPDS10) AS top10, MIN(CASE WHEN ar2_EPDS10 = 0 THEN ID END) AS first10, MIN(CASE WHEN ar2_EPDS10 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere10, MAX(CASE WHEN ar2_EPDS10 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open10
          FROM formBCAR2012 GROUP BY demographic_no, formCreated) r
  JOIN formBCAR2012 n ON n.ID = r.newest
 WHERE ((r.open1 = 1 AND r.top1 = 0 AND n.ar2_EPDS1 = 0)
    OR (r.open2 = 1 AND r.top2 = 0 AND n.ar2_EPDS2 = 0)
    OR (r.open3 = 1 AND r.top3 = 0 AND n.ar2_EPDS3 = 0)
    OR (r.open4 = 1 AND r.top4 = 0 AND n.ar2_EPDS4 = 0)
    OR (r.open5 = 1 AND r.top5 = 0 AND n.ar2_EPDS5 = 0)
    OR (r.open6 = 1 AND r.top6 = 0 AND n.ar2_EPDS6 = 0)
    OR (r.open7 = 1 AND r.top7 = 0 AND n.ar2_EPDS7 = 0)
    OR (r.open8 = 1 AND r.top8 = 0 AND n.ar2_EPDS8 = 0)
    OR (r.open9 = 1 AND r.top9 = 0 AND n.ar2_EPDS9 = 0)
    OR (r.open10 = 1 AND r.top10 = 0 AND n.ar2_EPDS10 = 0))
 ORDER BY question_10, demographic_no, newest_version;
SELECT '2007' AS edition, n.demographic_no AS demographic_no, n.formCreated,
       CASE WHEN (r.open10 = 1 AND r.top10 = 0 AND n.ar2_EPDS10 = 0) AND r.elsewhere10 = r.first10 THEN '1: the program stored the 0'
            WHEN (r.open10 = 1 AND r.top10 = 0 AND n.ar2_EPDS10 = 0) THEN '2: was open, then 0'
            ELSE '3: not concerned' END AS question_10,
       CONCAT(CASE WHEN (r.open1 = 1 AND r.top1 = 0 AND n.ar2_EPDS1 = 0) THEN ' 1' ELSE '' END,
              CASE WHEN (r.open2 = 1 AND r.top2 = 0 AND n.ar2_EPDS2 = 0) THEN ' 2' ELSE '' END,
              CASE WHEN (r.open3 = 1 AND r.top3 = 0 AND n.ar2_EPDS3 = 0) THEN ' 3' ELSE '' END,
              CASE WHEN (r.open4 = 1 AND r.top4 = 0 AND n.ar2_EPDS4 = 0) THEN ' 4' ELSE '' END,
              CASE WHEN (r.open5 = 1 AND r.top5 = 0 AND n.ar2_EPDS5 = 0) THEN ' 5' ELSE '' END,
              CASE WHEN (r.open6 = 1 AND r.top6 = 0 AND n.ar2_EPDS6 = 0) THEN ' 6' ELSE '' END,
              CASE WHEN (r.open7 = 1 AND r.top7 = 0 AND n.ar2_EPDS7 = 0) THEN ' 7' ELSE '' END,
              CASE WHEN (r.open8 = 1 AND r.top8 = 0 AND n.ar2_EPDS8 = 0) THEN ' 8' ELSE '' END,
              CASE WHEN (r.open9 = 1 AND r.top9 = 0 AND n.ar2_EPDS9 = 0) THEN ' 9' ELSE '' END) AS other_questions,
       r.last_open AS version_with_open_question, n.ID AS newest_version, n.formEdited AS newest_saved, n.provider_no AS newest_saved_by, n.ar2_EPDSscore AS score
  FROM (SELECT demographic_no, formCreated, MAX(ID) AS newest,
               MAX(CASE WHEN COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL AND (ar2_EPDS1 IS NULL OR ar2_EPDS2 IS NULL OR ar2_EPDS3 IS NULL OR ar2_EPDS4 IS NULL OR ar2_EPDS5 IS NULL OR ar2_EPDS6 IS NULL OR ar2_EPDS7 IS NULL OR ar2_EPDS8 IS NULL OR ar2_EPDS9 IS NULL OR ar2_EPDS10 IS NULL) THEN ID END) AS last_open,
               MAX(CASE WHEN ar2_EPDS1 IS NULL THEN 1 ELSE 0 END) AS empty1, MAX(ar2_EPDS1) AS top1, MIN(CASE WHEN ar2_EPDS1 = 0 THEN ID END) AS first1, MIN(CASE WHEN ar2_EPDS1 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere1, MAX(CASE WHEN ar2_EPDS1 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open1,
               MAX(CASE WHEN ar2_EPDS2 IS NULL THEN 1 ELSE 0 END) AS empty2, MAX(ar2_EPDS2) AS top2, MIN(CASE WHEN ar2_EPDS2 = 0 THEN ID END) AS first2, MIN(CASE WHEN ar2_EPDS2 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere2, MAX(CASE WHEN ar2_EPDS2 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open2,
               MAX(CASE WHEN ar2_EPDS3 IS NULL THEN 1 ELSE 0 END) AS empty3, MAX(ar2_EPDS3) AS top3, MIN(CASE WHEN ar2_EPDS3 = 0 THEN ID END) AS first3, MIN(CASE WHEN ar2_EPDS3 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere3, MAX(CASE WHEN ar2_EPDS3 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open3,
               MAX(CASE WHEN ar2_EPDS4 IS NULL THEN 1 ELSE 0 END) AS empty4, MAX(ar2_EPDS4) AS top4, MIN(CASE WHEN ar2_EPDS4 = 0 THEN ID END) AS first4, MIN(CASE WHEN ar2_EPDS4 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere4, MAX(CASE WHEN ar2_EPDS4 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open4,
               MAX(CASE WHEN ar2_EPDS5 IS NULL THEN 1 ELSE 0 END) AS empty5, MAX(ar2_EPDS5) AS top5, MIN(CASE WHEN ar2_EPDS5 = 0 THEN ID END) AS first5, MIN(CASE WHEN ar2_EPDS5 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere5, MAX(CASE WHEN ar2_EPDS5 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open5,
               MAX(CASE WHEN ar2_EPDS6 IS NULL THEN 1 ELSE 0 END) AS empty6, MAX(ar2_EPDS6) AS top6, MIN(CASE WHEN ar2_EPDS6 = 0 THEN ID END) AS first6, MIN(CASE WHEN ar2_EPDS6 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere6, MAX(CASE WHEN ar2_EPDS6 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open6,
               MAX(CASE WHEN ar2_EPDS7 IS NULL THEN 1 ELSE 0 END) AS empty7, MAX(ar2_EPDS7) AS top7, MIN(CASE WHEN ar2_EPDS7 = 0 THEN ID END) AS first7, MIN(CASE WHEN ar2_EPDS7 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere7, MAX(CASE WHEN ar2_EPDS7 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open7,
               MAX(CASE WHEN ar2_EPDS8 IS NULL THEN 1 ELSE 0 END) AS empty8, MAX(ar2_EPDS8) AS top8, MIN(CASE WHEN ar2_EPDS8 = 0 THEN ID END) AS first8, MIN(CASE WHEN ar2_EPDS8 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere8, MAX(CASE WHEN ar2_EPDS8 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open8,
               MAX(CASE WHEN ar2_EPDS9 IS NULL THEN 1 ELSE 0 END) AS empty9, MAX(ar2_EPDS9) AS top9, MIN(CASE WHEN ar2_EPDS9 = 0 THEN ID END) AS first9, MIN(CASE WHEN ar2_EPDS9 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere9, MAX(CASE WHEN ar2_EPDS9 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open9,
               MAX(CASE WHEN ar2_EPDS10 IS NULL THEN 1 ELSE 0 END) AS empty10, MAX(ar2_EPDS10) AS top10, MIN(CASE WHEN ar2_EPDS10 = 0 THEN ID END) AS first10, MIN(CASE WHEN ar2_EPDS10 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere10, MAX(CASE WHEN ar2_EPDS10 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open10
          FROM formBCAR2007 GROUP BY demographic_no, formCreated) r
  JOIN formBCAR2007 n ON n.ID = r.newest
 WHERE ((r.open1 = 1 AND r.top1 = 0 AND n.ar2_EPDS1 = 0)
    OR (r.open2 = 1 AND r.top2 = 0 AND n.ar2_EPDS2 = 0)
    OR (r.open3 = 1 AND r.top3 = 0 AND n.ar2_EPDS3 = 0)
    OR (r.open4 = 1 AND r.top4 = 0 AND n.ar2_EPDS4 = 0)
    OR (r.open5 = 1 AND r.top5 = 0 AND n.ar2_EPDS5 = 0)
    OR (r.open6 = 1 AND r.top6 = 0 AND n.ar2_EPDS6 = 0)
    OR (r.open7 = 1 AND r.top7 = 0 AND n.ar2_EPDS7 = 0)
    OR (r.open8 = 1 AND r.top8 = 0 AND n.ar2_EPDS8 = 0)
    OR (r.open9 = 1 AND r.top9 = 0 AND n.ar2_EPDS9 = 0)
    OR (r.open10 = 1 AND r.top10 = 0 AND n.ar2_EPDS10 = 0))
 ORDER BY question_10, demographic_no, newest_version;

-- List 3: the scale has points now, but an earlier version had no answer at all, and a question went from there to 0 and was
-- never anything else. Often the page showed this 0 as ticked before anybody asked the patient, so a forgotten question could
-- not be noticed. This list can be long. It is for a clinic that wants to be sure about question 10. Those records come first.
SELECT '2012' AS edition, n.demographic_no AS demographic_no, n.formCreated,
       CASE WHEN (r.empty10 = 1 AND r.top10 = 0 AND n.ar2_EPDS10 = 0) AND r.elsewhere10 = r.first10 THEN '1: the program stored the 0'
            WHEN (r.empty10 = 1 AND r.top10 = 0 AND n.ar2_EPDS10 = 0) THEN '2: was open, then 0'
            ELSE '3: not concerned' END AS question_10,
       CONCAT(CASE WHEN (r.empty1 = 1 AND r.top1 = 0 AND n.ar2_EPDS1 = 0) THEN ' 1' ELSE '' END,
              CASE WHEN (r.empty2 = 1 AND r.top2 = 0 AND n.ar2_EPDS2 = 0) THEN ' 2' ELSE '' END,
              CASE WHEN (r.empty3 = 1 AND r.top3 = 0 AND n.ar2_EPDS3 = 0) THEN ' 3' ELSE '' END,
              CASE WHEN (r.empty4 = 1 AND r.top4 = 0 AND n.ar2_EPDS4 = 0) THEN ' 4' ELSE '' END,
              CASE WHEN (r.empty5 = 1 AND r.top5 = 0 AND n.ar2_EPDS5 = 0) THEN ' 5' ELSE '' END,
              CASE WHEN (r.empty6 = 1 AND r.top6 = 0 AND n.ar2_EPDS6 = 0) THEN ' 6' ELSE '' END,
              CASE WHEN (r.empty7 = 1 AND r.top7 = 0 AND n.ar2_EPDS7 = 0) THEN ' 7' ELSE '' END,
              CASE WHEN (r.empty8 = 1 AND r.top8 = 0 AND n.ar2_EPDS8 = 0) THEN ' 8' ELSE '' END,
              CASE WHEN (r.empty9 = 1 AND r.top9 = 0 AND n.ar2_EPDS9 = 0) THEN ' 9' ELSE '' END) AS other_questions,
       r.last_open AS version_without_answers, n.ID AS newest_version, n.formEdited AS newest_saved, n.provider_no AS newest_saved_by, n.ar2_EPDSscore AS score
  FROM (SELECT demographic_no, formCreated, MAX(ID) AS newest,
               MAX(CASE WHEN COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NULL THEN ID END) AS last_open,
               MAX(CASE WHEN ar2_EPDS1 IS NULL THEN 1 ELSE 0 END) AS empty1, MAX(ar2_EPDS1) AS top1, MIN(CASE WHEN ar2_EPDS1 = 0 THEN ID END) AS first1, MIN(CASE WHEN ar2_EPDS1 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere1, MAX(CASE WHEN ar2_EPDS1 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open1,
               MAX(CASE WHEN ar2_EPDS2 IS NULL THEN 1 ELSE 0 END) AS empty2, MAX(ar2_EPDS2) AS top2, MIN(CASE WHEN ar2_EPDS2 = 0 THEN ID END) AS first2, MIN(CASE WHEN ar2_EPDS2 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere2, MAX(CASE WHEN ar2_EPDS2 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open2,
               MAX(CASE WHEN ar2_EPDS3 IS NULL THEN 1 ELSE 0 END) AS empty3, MAX(ar2_EPDS3) AS top3, MIN(CASE WHEN ar2_EPDS3 = 0 THEN ID END) AS first3, MIN(CASE WHEN ar2_EPDS3 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere3, MAX(CASE WHEN ar2_EPDS3 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open3,
               MAX(CASE WHEN ar2_EPDS4 IS NULL THEN 1 ELSE 0 END) AS empty4, MAX(ar2_EPDS4) AS top4, MIN(CASE WHEN ar2_EPDS4 = 0 THEN ID END) AS first4, MIN(CASE WHEN ar2_EPDS4 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere4, MAX(CASE WHEN ar2_EPDS4 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open4,
               MAX(CASE WHEN ar2_EPDS5 IS NULL THEN 1 ELSE 0 END) AS empty5, MAX(ar2_EPDS5) AS top5, MIN(CASE WHEN ar2_EPDS5 = 0 THEN ID END) AS first5, MIN(CASE WHEN ar2_EPDS5 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere5, MAX(CASE WHEN ar2_EPDS5 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open5,
               MAX(CASE WHEN ar2_EPDS6 IS NULL THEN 1 ELSE 0 END) AS empty6, MAX(ar2_EPDS6) AS top6, MIN(CASE WHEN ar2_EPDS6 = 0 THEN ID END) AS first6, MIN(CASE WHEN ar2_EPDS6 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere6, MAX(CASE WHEN ar2_EPDS6 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open6,
               MAX(CASE WHEN ar2_EPDS7 IS NULL THEN 1 ELSE 0 END) AS empty7, MAX(ar2_EPDS7) AS top7, MIN(CASE WHEN ar2_EPDS7 = 0 THEN ID END) AS first7, MIN(CASE WHEN ar2_EPDS7 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere7, MAX(CASE WHEN ar2_EPDS7 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open7,
               MAX(CASE WHEN ar2_EPDS8 IS NULL THEN 1 ELSE 0 END) AS empty8, MAX(ar2_EPDS8) AS top8, MIN(CASE WHEN ar2_EPDS8 = 0 THEN ID END) AS first8, MIN(CASE WHEN ar2_EPDS8 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere8, MAX(CASE WHEN ar2_EPDS8 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open8,
               MAX(CASE WHEN ar2_EPDS9 IS NULL THEN 1 ELSE 0 END) AS empty9, MAX(ar2_EPDS9) AS top9, MIN(CASE WHEN ar2_EPDS9 = 0 THEN ID END) AS first9, MIN(CASE WHEN ar2_EPDS9 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere9, MAX(CASE WHEN ar2_EPDS9 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open9,
               MAX(CASE WHEN ar2_EPDS10 IS NULL THEN 1 ELSE 0 END) AS empty10, MAX(ar2_EPDS10) AS top10, MIN(CASE WHEN ar2_EPDS10 = 0 THEN ID END) AS first10, MIN(CASE WHEN ar2_EPDS10 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere10, MAX(CASE WHEN ar2_EPDS10 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open10
          FROM formBCAR2012 GROUP BY demographic_no, formCreated) r
  JOIN formBCAR2012 n ON n.ID = r.newest
 WHERE ((r.empty1 = 1 AND r.top1 = 0 AND n.ar2_EPDS1 = 0)
    OR (r.empty2 = 1 AND r.top2 = 0 AND n.ar2_EPDS2 = 0)
    OR (r.empty3 = 1 AND r.top3 = 0 AND n.ar2_EPDS3 = 0)
    OR (r.empty4 = 1 AND r.top4 = 0 AND n.ar2_EPDS4 = 0)
    OR (r.empty5 = 1 AND r.top5 = 0 AND n.ar2_EPDS5 = 0)
    OR (r.empty6 = 1 AND r.top6 = 0 AND n.ar2_EPDS6 = 0)
    OR (r.empty7 = 1 AND r.top7 = 0 AND n.ar2_EPDS7 = 0)
    OR (r.empty8 = 1 AND r.top8 = 0 AND n.ar2_EPDS8 = 0)
    OR (r.empty9 = 1 AND r.top9 = 0 AND n.ar2_EPDS9 = 0)
    OR (r.empty10 = 1 AND r.top10 = 0 AND n.ar2_EPDS10 = 0))
   AND (n.ar2_EPDS1 > 0 OR n.ar2_EPDS2 > 0 OR n.ar2_EPDS3 > 0 OR n.ar2_EPDS4 > 0 OR n.ar2_EPDS5 > 0 OR n.ar2_EPDS6 > 0 OR n.ar2_EPDS7 > 0 OR n.ar2_EPDS8 > 0 OR n.ar2_EPDS9 > 0 OR n.ar2_EPDS10 > 0)
   AND r.open1 = 0 AND r.open2 = 0 AND r.open3 = 0 AND r.open4 = 0 AND r.open5 = 0 AND r.open6 = 0 AND r.open7 = 0 AND r.open8 = 0 AND r.open9 = 0 AND r.open10 = 0
 ORDER BY question_10, demographic_no, newest_version;
SELECT '2007' AS edition, n.demographic_no AS demographic_no, n.formCreated,
       CASE WHEN (r.empty10 = 1 AND r.top10 = 0 AND n.ar2_EPDS10 = 0) AND r.elsewhere10 = r.first10 THEN '1: the program stored the 0'
            WHEN (r.empty10 = 1 AND r.top10 = 0 AND n.ar2_EPDS10 = 0) THEN '2: was open, then 0'
            ELSE '3: not concerned' END AS question_10,
       CONCAT(CASE WHEN (r.empty1 = 1 AND r.top1 = 0 AND n.ar2_EPDS1 = 0) THEN ' 1' ELSE '' END,
              CASE WHEN (r.empty2 = 1 AND r.top2 = 0 AND n.ar2_EPDS2 = 0) THEN ' 2' ELSE '' END,
              CASE WHEN (r.empty3 = 1 AND r.top3 = 0 AND n.ar2_EPDS3 = 0) THEN ' 3' ELSE '' END,
              CASE WHEN (r.empty4 = 1 AND r.top4 = 0 AND n.ar2_EPDS4 = 0) THEN ' 4' ELSE '' END,
              CASE WHEN (r.empty5 = 1 AND r.top5 = 0 AND n.ar2_EPDS5 = 0) THEN ' 5' ELSE '' END,
              CASE WHEN (r.empty6 = 1 AND r.top6 = 0 AND n.ar2_EPDS6 = 0) THEN ' 6' ELSE '' END,
              CASE WHEN (r.empty7 = 1 AND r.top7 = 0 AND n.ar2_EPDS7 = 0) THEN ' 7' ELSE '' END,
              CASE WHEN (r.empty8 = 1 AND r.top8 = 0 AND n.ar2_EPDS8 = 0) THEN ' 8' ELSE '' END,
              CASE WHEN (r.empty9 = 1 AND r.top9 = 0 AND n.ar2_EPDS9 = 0) THEN ' 9' ELSE '' END) AS other_questions,
       r.last_open AS version_without_answers, n.ID AS newest_version, n.formEdited AS newest_saved, n.provider_no AS newest_saved_by, n.ar2_EPDSscore AS score
  FROM (SELECT demographic_no, formCreated, MAX(ID) AS newest,
               MAX(CASE WHEN COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NULL THEN ID END) AS last_open,
               MAX(CASE WHEN ar2_EPDS1 IS NULL THEN 1 ELSE 0 END) AS empty1, MAX(ar2_EPDS1) AS top1, MIN(CASE WHEN ar2_EPDS1 = 0 THEN ID END) AS first1, MIN(CASE WHEN ar2_EPDS1 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere1, MAX(CASE WHEN ar2_EPDS1 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open1,
               MAX(CASE WHEN ar2_EPDS2 IS NULL THEN 1 ELSE 0 END) AS empty2, MAX(ar2_EPDS2) AS top2, MIN(CASE WHEN ar2_EPDS2 = 0 THEN ID END) AS first2, MIN(CASE WHEN ar2_EPDS2 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere2, MAX(CASE WHEN ar2_EPDS2 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open2,
               MAX(CASE WHEN ar2_EPDS3 IS NULL THEN 1 ELSE 0 END) AS empty3, MAX(ar2_EPDS3) AS top3, MIN(CASE WHEN ar2_EPDS3 = 0 THEN ID END) AS first3, MIN(CASE WHEN ar2_EPDS3 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere3, MAX(CASE WHEN ar2_EPDS3 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open3,
               MAX(CASE WHEN ar2_EPDS4 IS NULL THEN 1 ELSE 0 END) AS empty4, MAX(ar2_EPDS4) AS top4, MIN(CASE WHEN ar2_EPDS4 = 0 THEN ID END) AS first4, MIN(CASE WHEN ar2_EPDS4 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere4, MAX(CASE WHEN ar2_EPDS4 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open4,
               MAX(CASE WHEN ar2_EPDS5 IS NULL THEN 1 ELSE 0 END) AS empty5, MAX(ar2_EPDS5) AS top5, MIN(CASE WHEN ar2_EPDS5 = 0 THEN ID END) AS first5, MIN(CASE WHEN ar2_EPDS5 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere5, MAX(CASE WHEN ar2_EPDS5 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open5,
               MAX(CASE WHEN ar2_EPDS6 IS NULL THEN 1 ELSE 0 END) AS empty6, MAX(ar2_EPDS6) AS top6, MIN(CASE WHEN ar2_EPDS6 = 0 THEN ID END) AS first6, MIN(CASE WHEN ar2_EPDS6 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere6, MAX(CASE WHEN ar2_EPDS6 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open6,
               MAX(CASE WHEN ar2_EPDS7 IS NULL THEN 1 ELSE 0 END) AS empty7, MAX(ar2_EPDS7) AS top7, MIN(CASE WHEN ar2_EPDS7 = 0 THEN ID END) AS first7, MIN(CASE WHEN ar2_EPDS7 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere7, MAX(CASE WHEN ar2_EPDS7 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open7,
               MAX(CASE WHEN ar2_EPDS8 IS NULL THEN 1 ELSE 0 END) AS empty8, MAX(ar2_EPDS8) AS top8, MIN(CASE WHEN ar2_EPDS8 = 0 THEN ID END) AS first8, MIN(CASE WHEN ar2_EPDS8 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere8, MAX(CASE WHEN ar2_EPDS8 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open8,
               MAX(CASE WHEN ar2_EPDS9 IS NULL THEN 1 ELSE 0 END) AS empty9, MAX(ar2_EPDS9) AS top9, MIN(CASE WHEN ar2_EPDS9 = 0 THEN ID END) AS first9, MIN(CASE WHEN ar2_EPDS9 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere9, MAX(CASE WHEN ar2_EPDS9 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open9,
               MAX(CASE WHEN ar2_EPDS10 IS NULL THEN 1 ELSE 0 END) AS empty10, MAX(ar2_EPDS10) AS top10, MIN(CASE WHEN ar2_EPDS10 = 0 THEN ID END) AS first10, MIN(CASE WHEN ar2_EPDS10 = 0 AND c_lastVisited IN ('pg1', 'pg3') THEN ID END) AS elsewhere10, MAX(CASE WHEN ar2_EPDS10 IS NULL AND COALESCE(ar2_EPDS1, ar2_EPDS2, ar2_EPDS3, ar2_EPDS4, ar2_EPDS5, ar2_EPDS6, ar2_EPDS7, ar2_EPDS8, ar2_EPDS9, ar2_EPDS10) IS NOT NULL THEN 1 ELSE 0 END) AS open10
          FROM formBCAR2007 GROUP BY demographic_no, formCreated) r
  JOIN formBCAR2007 n ON n.ID = r.newest
 WHERE ((r.empty1 = 1 AND r.top1 = 0 AND n.ar2_EPDS1 = 0)
    OR (r.empty2 = 1 AND r.top2 = 0 AND n.ar2_EPDS2 = 0)
    OR (r.empty3 = 1 AND r.top3 = 0 AND n.ar2_EPDS3 = 0)
    OR (r.empty4 = 1 AND r.top4 = 0 AND n.ar2_EPDS4 = 0)
    OR (r.empty5 = 1 AND r.top5 = 0 AND n.ar2_EPDS5 = 0)
    OR (r.empty6 = 1 AND r.top6 = 0 AND n.ar2_EPDS6 = 0)
    OR (r.empty7 = 1 AND r.top7 = 0 AND n.ar2_EPDS7 = 0)
    OR (r.empty8 = 1 AND r.top8 = 0 AND n.ar2_EPDS8 = 0)
    OR (r.empty9 = 1 AND r.top9 = 0 AND n.ar2_EPDS9 = 0)
    OR (r.empty10 = 1 AND r.top10 = 0 AND n.ar2_EPDS10 = 0))
   AND (n.ar2_EPDS1 > 0 OR n.ar2_EPDS2 > 0 OR n.ar2_EPDS3 > 0 OR n.ar2_EPDS4 > 0 OR n.ar2_EPDS5 > 0 OR n.ar2_EPDS6 > 0 OR n.ar2_EPDS7 > 0 OR n.ar2_EPDS8 > 0 OR n.ar2_EPDS9 > 0 OR n.ar2_EPDS10 > 0)
   AND r.open1 = 0 AND r.open2 = 0 AND r.open3 = 0 AND r.open4 = 0 AND r.open5 = 0 AND r.open6 = 0 AND r.open7 = 0 AND r.open8 = 0 AND r.open9 = 0 AND r.open10 = 0
 ORDER BY question_10, demographic_no, newest_version;
