-- ChartSpace layouts (#4349): the clinic default (scope 'clinic', provider_no '') and the layout
-- of each provider who has customised their own (scope 'provider'). layout_json is a ChartSpace
-- layout document; the application validates every value before it stores one and again when it
-- reads one (ChartSpaceLayoutValidator), so a row is never trusted as written. It holds box ids
-- and display settings only, never patient data.
CREATE TABLE IF NOT EXISTS chartspace_layout (
  id INT NOT NULL AUTO_INCREMENT,
  scope VARCHAR(10) NOT NULL,
  provider_no VARCHAR(6) NOT NULL DEFAULT '',
  layout_json TEXT NOT NULL,
  lastUpdateUser VARCHAR(100) NOT NULL,
  lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uq_chartspace_layout_owner (scope, provider_no),
  CONSTRAINT chk_chartspace_layout_owner CHECK ((scope = 'clinic' AND provider_no = '')
    OR (scope = 'provider' AND provider_no <> ''))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
