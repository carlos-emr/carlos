-- Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later.
-- scratch_pad previously had only its primary key (`id`), so listing a provider's
-- active scratchpad history scanned the whole table and touched off-page scratch_text
-- LOBs (issue #6805, consolidated in #6882).
-- Adding a composite covering index on (provider_no, status, date_time, id) lets
-- ScratchPadDaoImpl.findDateSummariesByProviderNo, findByProviderNo, and
-- isScratchFilled serve provider-scoped lookups and paginated history directly from
-- the secondary index without scanning unrelated providers or reading scratch_text.
-- Nonunique index only: no row is changed and nothing accepted before is refused.
-- A same-name index of another shape is an explicit upgrade blocker, never silently replaced.
DROP PROCEDURE IF EXISTS carlos_scratch_pad_index_1_0_59_63;
DELIMITER $$
CREATE PROCEDURE carlos_scratch_pad_index_1_0_59_63(
    IN expected_index VARCHAR(64), IN required_columns TEXT, IN expected_signature TEXT,
    IN index_definition TEXT, IN apply_change BOOLEAN)
SQL SECURITY INVOKER
body: BEGIN
    DECLARE actual_signature TEXT;
    DECLARE column_count INTEGER;
    DECLARE error_message VARCHAR(128);
    SELECT COUNT(*) INTO column_count FROM information_schema.columns
      WHERE table_schema=DATABASE() AND table_name='scratch_pad'
        AND FIND_IN_SET(column_name, required_columns)>0;
    IF column_count <> 1 + LENGTH(required_columns) - LENGTH(REPLACE(required_columns, ',', '')) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Resolve missing scratch_pad columns before upgrade';
    END IF;
    SELECT CONCAT(MIN(non_unique), ':', MIN(index_type), ':', MIN(ignored), ':',
        GROUP_CONCAT(CONCAT(HEX(column_name), ':', COALESCE(sub_part,0), ':', COALESCE(collation,'-'))
                     ORDER BY seq_in_index SEPARATOR ',')) INTO actual_signature
      FROM information_schema.statistics
      WHERE table_schema=DATABASE() AND table_name='scratch_pad' AND index_name=expected_index;
    IF actual_signature IS NOT NULL AND BINARY(actual_signature) <> BINARY(expected_signature) THEN
        SET error_message=CONCAT('Review existing scratch_pad index ',expected_index,' before upgrade');
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT=error_message;
    END IF;
    IF actual_signature IS NULL AND apply_change THEN
        SET @carlos_scratch_pad_index_ddl=CONCAT('ALTER TABLE `scratch_pad` ADD INDEX `',
            REPLACE(expected_index,'`','``'),'` ',index_definition);
        PREPARE carlos_scratch_pad_index_statement FROM @carlos_scratch_pad_index_ddl;
        EXECUTE carlos_scratch_pad_index_statement;
        DEALLOCATE PREPARE carlos_scratch_pad_index_statement;
    END IF;
END$$
DELIMITER ;

-- Check index signature before applying DDL.
CALL carlos_scratch_pad_index_1_0_59_63(
    'idx_scratch_pad_provider_status_date_id',
    'provider_no,status,date_time,id',
    '1:BTREE:NO:70726F76696465725F6E6F:0:A,737461747573:0:A,646174655F74696D65:0:A,6964:0:A',
    '(`provider_no`,`status`,`date_time`,`id`) USING BTREE',
    0);

-- Covering index for provider-scoped active scratchpad history (id and date_time without touching scratch_text).
CALL carlos_scratch_pad_index_1_0_59_63(
    'idx_scratch_pad_provider_status_date_id',
    'provider_no,status,date_time,id',
    '1:BTREE:NO:70726F76696465725F6E6F:0:A,737461747573:0:A,646174655F74696D65:0:A,6964:0:A',
    '(`provider_no`,`status`,`date_time`,`id`) USING BTREE',
    1);

DROP PROCEDURE carlos_scratch_pad_index_1_0_59_63;
SET @carlos_scratch_pad_index_ddl=NULL;
