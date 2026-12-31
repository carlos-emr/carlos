-- Disposable local MariaDB only. Fail if the schema or account already exists.
CREATE DATABASE warming7882_v2;
USE warming7882_v2;
CREATE TABLE revisions (
    patient INT, id INT, observed DATETIME, provider INT, program INT,
    role_id INT, uuid CHAR(36), updated DATETIME, PRIMARY KEY(patient, id)
);
INSERT INTO revisions
SELECT p.seq, r.seq, TIMESTAMPADD(MINUTE,r.seq,'2026-01-01'), MOD(r.seq,4),
       MOD(r.seq,3), MOD(r.seq,2), LPAD(FLOOR(r.seq/3),36,'0'),
       TIMESTAMPADD(MINUTE,r.seq,'2026-01-02')
FROM seq_1_to_65 p JOIN seq_1_to_2048 r
ON r.seq <= ELT(1+MOD(p.seq,3),16,256,2048);
SET @credential = HEX(RANDOM_BYTES(32));
EXECUTE IMMEDIATE CONCAT('CREATE USER ''replay7882_v2''@''localhost'' IDENTIFIED BY ', QUOTE(@credential));
GRANT SELECT ON warming7882_v2.revisions TO 'replay7882_v2'@'localhost';
SELECT @credential;
