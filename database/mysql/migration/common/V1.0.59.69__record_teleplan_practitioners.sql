-- A batch may contain claims for multiple practitioners, regardless of its invoice header.
-- Leave historical rows unverified so that only clinic-wide billing access can download them.
ALTER TABLE billactivity
    ADD COLUMN IF NOT EXISTS teleplan_msp_practitioners MEDIUMTEXT NULL,
    ADD COLUMN IF NOT EXISTS teleplan_html_practitioners MEDIUMTEXT NULL;
