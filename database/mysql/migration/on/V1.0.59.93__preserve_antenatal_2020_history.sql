-- SPDX-License-Identifier: AGPL-3.0-only
-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- Galaxy installations can contain completed BC antenatal records in Ontario.
-- Provide the same parent and both ordered child tables as the BC target.
-- Preserve any site tables and leave the site's menu and chart entries alone.
-- A partially restored family can have valid-looking headers without their
-- answers. Refuse to synthesize missing tables beside any saved records.
-- An interrupted creation with only empty tables can safely resume.
DROP PROCEDURE IF EXISTS carlos_check_antenatal_89;
DELIMITER $$
CREATE PROCEDURE carlos_check_antenatal_89()
SQL SECURITY INVOKER
BEGIN
    DECLARE headers, answers, notes, conflicts INT DEFAULT 0;
    DECLARE populated BOOLEAN DEFAULT FALSE;

    SELECT COUNT(IF(LOWER(TABLE_NAME) = 'formbcar2020', 1, NULL)),
           COUNT(IF(LOWER(TABLE_NAME) = 'formbcar2020data', 1, NULL)),
           COUNT(IF(LOWER(TABLE_NAME) = 'formbcar2020text', 1, NULL)),
           COUNT(IF(TABLE_TYPE <> 'BASE TABLE' OR
                    (@@lower_case_table_names = 0 AND BINARY TABLE_NAME NOT IN
                     ('formBCAR2020','formBCAR2020Data','formBCAR2020Text')), 1, NULL))
      INTO headers, answers, notes, conflicts
      FROM information_schema.TABLES
     WHERE TABLE_SCHEMA = DATABASE()
       AND LOWER(TABLE_NAME) IN ('formbcar2020','formbcar2020data','formbcar2020text');

    IF conflicts > 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review conflicting formBCAR2020 names or views before migration';
    END IF;
    IF headers + answers + notes BETWEEN 1 AND 2 THEN
        IF headers = 1 THEN
            SET populated = EXISTS(SELECT 1 FROM formBCAR2020);
        END IF;
        IF answers = 1 THEN
            SET populated = populated OR EXISTS(SELECT 1 FROM formBCAR2020Data);
        END IF;
        IF notes = 1 THEN
            SET populated = populated OR EXISTS(SELECT 1 FROM formBCAR2020Text);
        END IF;
        IF populated THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Incomplete formBCAR2020 history. Restore and verify all three tables before migration';
        END IF;
    END IF;
END$$
DELIMITER ;
CALL carlos_check_antenatal_89();
DROP PROCEDURE carlos_check_antenatal_89;

CREATE TABLE IF NOT EXISTS `formBCAR2020` (
    `id` int(10) NOT NULL AUTO_INCREMENT,
    `demographic_no` int(10) NOT NULL,
    `provider_no` varchar(6) NOT NULL,
    `formCreated` date DEFAULT NULL,
    `formEdited` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `id` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- formBCAR2020Data
CREATE TABLE IF NOT EXISTS `formBCAR2020Data` (
    `form_id` int(10) NOT NULL,
    `provider_no` varchar(6) NOT NULL,
    `page_no` int(1) NOT NULL,
    `field` varchar(255) NOT NULL,
    `val` varchar(255) NOT NULL DEFAULT '',
    `field_edited` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `form_data` (`form_id`,`page_no`,`field`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- formBCAR2020Text
CREATE TABLE IF NOT EXISTS `formBCAR2020Text` (
    `form_id` int(10) NOT NULL,
    `provider_no` varchar(6) NOT NULL,
    `page_no` int(1) NOT NULL,
    `field` varchar(255) NOT NULL,
    `val` text NOT NULL,
    `field_edited` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `form_data` (`form_id`,`page_no`,`field`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
