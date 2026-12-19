-- SPDX-License-Identifier: AGPL-3.0-only
-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- Galaxy installations can contain completed BC antenatal records in Ontario.
-- Provide the same parent and both ordered child tables as the BC target.
-- Preserve any site tables and leave the site's menu and chart entries alone.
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
