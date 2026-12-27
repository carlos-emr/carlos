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
-- Lists saved lab requisitions for COR-01 in ../corrections-for-review.md. Reads only, changes nothing.
-- Ontario has all three tables. British Columbia has only formLabReq: run only the first query there.

-- formLabReq
SELECT o.ID, o.demographic_no, o.formCreated, o.formEdited, o.provider_no AS saved_by, o.reqProvName AS named_clinician, o.practitionerNo AS printed_number,
       (SELECT GROUP_CONCAT(p.provider_no, ' ', p.last_name, ', ', p.first_name ORDER BY p.provider_no SEPARATOR '; ')
          FROM provider p WHERE CONVERT(TRIM(p.ohip_no) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.number) AS number_belongs_to,
       (SELECT GROUP_CONCAT(p.provider_no, ' ', COALESCE(NULLIF(TRIM(p.ohip_no), ''), 'no number') ORDER BY p.provider_no SEPARATOR '; ')
          FROM provider p WHERE CONVERT(LEFT(CONCAT(TRIM(p.last_name), ', ', TRIM(p.first_name)), 60) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.name) AS number_of_named_clinician_now,
       EXISTS (SELECT 1 FROM demographic d JOIN provider p ON p.provider_no = d.provider_no
                WHERE d.demographic_no = o.demographic_no AND CONVERT(TRIM(p.ohip_no) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.number) AS number_is_patients_current_doctor
  FROM (SELECT f.*, CONVERT(TRIM(f.reqProvName) USING utf8mb4) COLLATE utf8mb4_unicode_ci AS name,
               CONVERT(TRIM(IF(TRIM(f.practitionerNo) REGEXP '^[0-9]{4}-', SUBSTRING_INDEX(SUBSTRING_INDEX(TRIM(f.practitionerNo), '-', 2), '-', -1),
                               f.practitionerNo)) USING utf8mb4) COLLATE utf8mb4_unicode_ci AS number
          FROM formLabReq f) o
 WHERE o.name <> '' AND o.number <> ''
   AND NOT EXISTS (SELECT 1 FROM provider p WHERE CONVERT(TRIM(p.ohip_no) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.number
                      AND CONVERT(LEFT(CONCAT(TRIM(p.last_name), ', ', TRIM(p.first_name)), 60) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.name)
 ORDER BY number_is_patients_current_doctor DESC, o.ID;

-- formLabReq07
SELECT o.ID, o.demographic_no, o.formCreated, o.formEdited, o.provider_no AS saved_by, o.reqProvName AS named_clinician, o.practitionerNo AS printed_number,
       (SELECT GROUP_CONCAT(p.provider_no, ' ', p.last_name, ', ', p.first_name ORDER BY p.provider_no SEPARATOR '; ')
          FROM provider p WHERE CONVERT(TRIM(p.ohip_no) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.number) AS number_belongs_to,
       (SELECT GROUP_CONCAT(p.provider_no, ' ', COALESCE(NULLIF(TRIM(p.ohip_no), ''), 'no number') ORDER BY p.provider_no SEPARATOR '; ')
          FROM provider p WHERE CONVERT(LEFT(CONCAT(TRIM(p.last_name), ', ', TRIM(p.first_name)), 60) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.name) AS number_of_named_clinician_now,
       EXISTS (SELECT 1 FROM demographic d JOIN provider p ON p.provider_no = d.provider_no
                WHERE d.demographic_no = o.demographic_no AND CONVERT(TRIM(p.ohip_no) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.number) AS number_is_patients_current_doctor
  FROM (SELECT f.*, CONVERT(TRIM(f.reqProvName) USING utf8mb4) COLLATE utf8mb4_unicode_ci AS name,
               CONVERT(TRIM(IF(TRIM(f.practitionerNo) REGEXP '^[0-9]{4}-', SUBSTRING_INDEX(SUBSTRING_INDEX(TRIM(f.practitionerNo), '-', 2), '-', -1),
                               f.practitionerNo)) USING utf8mb4) COLLATE utf8mb4_unicode_ci AS number
          FROM formLabReq07 f) o
 WHERE o.name <> '' AND o.number <> ''
   AND NOT EXISTS (SELECT 1 FROM provider p WHERE CONVERT(TRIM(p.ohip_no) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.number
                      AND CONVERT(LEFT(CONCAT(TRIM(p.last_name), ', ', TRIM(p.first_name)), 60) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.name)
 ORDER BY number_is_patients_current_doctor DESC, o.ID;

-- formLabReq10
SELECT o.ID, o.demographic_no, o.formCreated, o.formEdited, o.provider_no AS saved_by, o.reqProvName AS named_clinician, o.practitionerNo AS printed_number,
       (SELECT GROUP_CONCAT(p.provider_no, ' ', p.last_name, ', ', p.first_name ORDER BY p.provider_no SEPARATOR '; ')
          FROM provider p WHERE CONVERT(TRIM(p.ohip_no) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.number) AS number_belongs_to,
       (SELECT GROUP_CONCAT(p.provider_no, ' ', COALESCE(NULLIF(TRIM(p.ohip_no), ''), 'no number') ORDER BY p.provider_no SEPARATOR '; ')
          FROM provider p WHERE CONVERT(LEFT(CONCAT(TRIM(p.last_name), ', ', TRIM(p.first_name)), 60) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.name) AS number_of_named_clinician_now,
       EXISTS (SELECT 1 FROM demographic d JOIN provider p ON p.provider_no = d.provider_no
                WHERE d.demographic_no = o.demographic_no AND CONVERT(TRIM(p.ohip_no) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.number) AS number_is_patients_current_doctor
  FROM (SELECT f.*, CONVERT(TRIM(f.reqProvName) USING utf8mb4) COLLATE utf8mb4_unicode_ci AS name,
               CONVERT(TRIM(IF(TRIM(f.practitionerNo) REGEXP '^[0-9]{4}-', SUBSTRING_INDEX(SUBSTRING_INDEX(TRIM(f.practitionerNo), '-', 2), '-', -1),
                               f.practitionerNo)) USING utf8mb4) COLLATE utf8mb4_unicode_ci AS number
          FROM formLabReq10 f) o
 WHERE o.name <> '' AND o.number <> ''
   AND NOT EXISTS (SELECT 1 FROM provider p WHERE CONVERT(TRIM(p.ohip_no) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.number
                      AND CONVERT(LEFT(CONCAT(TRIM(p.last_name), ', ', TRIM(p.first_name)), 60) USING utf8mb4) COLLATE utf8mb4_unicode_ci = o.name)
 ORDER BY number_is_patients_current_doctor DESC, o.ID;
