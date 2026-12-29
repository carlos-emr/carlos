-- SPDX-License-Identifier: AGPL-3.0-or-later
-- Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
--
-- Relations of the FAKE sample source "fakeShapes" as an earlier release would have made them. FAKE data only.
CREATE TABLE IF NOT EXISTS formFakeShapes (
  ID int(10) NOT NULL AUTO_INCREMENT,
  demographic_no int(10) NOT NULL DEFAULT 0,
  provider_no varchar(6) DEFAULT NULL,
  formCreated date DEFAULT NULL,
  formEdited timestamp NOT NULL DEFAULT current_timestamp() ON UPDATE current_timestamp(),
  measured_on date DEFAULT NULL,
  shape_size char(1) DEFAULT NULL,
  outline tinyint(1) NOT NULL DEFAULT 0,
  edge_sum varchar(20) NOT NULL DEFAULT '',
  area varchar(12) DEFAULT NULL,
  remark varchar(255) NOT NULL DEFAULT '',
  layout_version varchar(5) DEFAULT NULL,
  old_label varchar(40) DEFAULT NULL,
  PRIMARY KEY (ID),
  KEY formFakeShapes_patient (demographic_no)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;

CREATE TABLE IF NOT EXISTS formFakeShapeMarks (
  id int(10) NOT NULL AUTO_INCREMENT,
  shape_id int(10) NOT NULL,
  form_class varchar(30) NOT NULL,
  field_name varchar(40) NOT NULL,
  val tinyint(4) DEFAULT NULL,
  PRIMARY KEY (id),
  KEY formFakeShapeMarks_owner (shape_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3;

CREATE TABLE IF NOT EXISTS formFakeShapeCells (
  id int(10) NOT NULL AUTO_INCREMENT,
  shape_id int(10) NOT NULL,
  page_no int(4) NOT NULL,
  row_no int(4) NOT NULL,
  col_no int(4) NOT NULL,
  content varchar(60) DEFAULT NULL,
  PRIMARY KEY (id),
  KEY formFakeShapeCells_owner (shape_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
