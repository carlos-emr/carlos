-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- SPDX-License-Identifier: AGPL-3.0-or-later

-- Preserve historical values and let an OSCAR import store A1C percentages.
-- DOUBLE(3,3) cannot represent 1.000. Values already clipped to 0.999 cannot
-- be reconstructed. Only change the nullable column shipped by V1.0.5.
DELIMITER $$
BEGIN NOT ATOMIC
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'form_hsfo2_visit'
          AND column_name = 'A1C' AND column_type = 'double(3,3)'
          AND is_nullable = 'YES' AND (column_default IS NULL OR column_default = 'NULL')
          AND extra = '' AND column_comment = ''
    ) THEN
        ALTER TABLE form_hsfo2_visit MODIFY COLUMN A1C DOUBLE NULL DEFAULT NULL;
    END IF;
END$$
DELIMITER ;
