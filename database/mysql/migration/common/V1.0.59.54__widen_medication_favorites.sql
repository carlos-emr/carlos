-- Match medication favorite column capacities to the drugs table so prescriptions
-- carrying longer dispense units, quantities, routes, frequencies, methods, forms,
-- refill counts, or directions can be saved as favourites without truncation.
ALTER TABLE `favorites`
    MODIFY COLUMN `customName` VARCHAR(120) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL,
    MODIFY COLUMN `freqcode` VARCHAR(120) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL,
    MODIFY COLUMN `duration` VARCHAR(1024) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL,
    MODIFY COLUMN `quantity` VARCHAR(1024) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL,
    MODIFY COLUMN `repeat` INT NULL DEFAULT NULL,
    MODIFY COLUMN `special` MEDIUMTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '',
    MODIFY COLUMN `unit` VARCHAR(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT 'tab',
    MODIFY COLUMN `method` VARCHAR(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT 'Take',
    MODIFY COLUMN `route` VARCHAR(120) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT 'PO',
    MODIFY COLUMN `drug_form` VARCHAR(120) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL,
    MODIFY COLUMN `unitName` VARCHAR(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL;
