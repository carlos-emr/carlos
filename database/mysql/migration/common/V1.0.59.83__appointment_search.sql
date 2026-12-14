-- The booking configuration was created by update-2018-11-09.sql on legacy
-- installations, but was absent from fresh Flyway databases. Keep any existing
-- provider configuration, including its UUID and serialized search filters.
CREATE TABLE IF NOT EXISTS AppointmentSearch (
  id INT(10) NOT NULL AUTO_INCREMENT,
  providerNo VARCHAR(6),
  searchType VARCHAR(100),
  searchName VARCHAR(100),
  fileContents MEDIUMBLOB,
  updateDate DATETIME,
  createDate DATETIME,
  active BOOLEAN,
  uuid CHAR(40),
  PRIMARY KEY (id),
  KEY providerNo (providerNo),
  KEY uuid (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
