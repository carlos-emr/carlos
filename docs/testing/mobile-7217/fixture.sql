-- Disposable mobile test database only. Run after the common and provincial migrations.
-- Supply @clinic_today when the database and the Toronto clinic have different dates.
DELIMITER //
BEGIN NOT ATOMIC
    IF EXISTS (SELECT 1 FROM demographic) OR EXISTS (SELECT 1 FROM appointment)
       OR EXISTS (SELECT 1 FROM Facility WHERE id=2)
       OR NOT EXISTS (SELECT 1 FROM Facility WHERE id=1 AND disabled=0)
       OR NOT EXISTS (SELECT 1 FROM provider_facility WHERE provider_no='999998' AND facility_id=1)
       OR EXISTS (SELECT 1 FROM provider_facility WHERE provider_no='999998' AND facility_id=2)
       OR NOT EXISTS (SELECT 1 FROM program WHERE id=10032)
       OR NOT EXISTS (SELECT 1 FROM security WHERE security_no=128 AND provider_no='999998') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Expected a fresh isolated mobile fixture';
    END IF;
SET @clinic_today=COALESCE(@clinic_today,CURRENT_DATE);
UPDATE Facility SET name='Mobile pilot clinic' WHERE id=1;
INSERT INTO Facility(id,name,hic,disabled,orgId,sectorId,enableHealthNumberRegistry,enableDigitalSignatures,enableOcanForms,enableCbiForm,enableAnonymous,enablePhoneEncounter,lastUpdated,enableEncounterTime,enableEncounterTransportationTime,rxInteractionWarningLevel,displayAllVacancies)
VALUES(2,'Other synthetic clinic',0,0,0,0,0,0,0,0,0,0,now(),0,0,0,0);
UPDATE program SET facilityId=2 WHERE id=10032;
INSERT INTO demographic(demographic_no,last_name,first_name,year_of_birth,month_of_birth,date_of_birth,patient_status,chart_no,hin,provider_no,lastUpdateDate)
VALUES (7217,'Example','Test','1984','02','','AC','CH7217','SYNTHETIC','999998',now()),(7218,'Other','Example','1991','','','AC','EXCLUDED','SYNTHETIC','999998',now());
INSERT INTO appointment_status (status,description,active) SELECT lpad(seq,2,'0'),'unmapped synthetic',0 FROM seq_1_to_99;
-- Keep one required active code beyond the legacy first hundred rows.
SET @last_status_id=(SELECT MAX(id)+1 FROM appointment_status);
UPDATE appointment_status SET id=@last_status_id WHERE BINARY status='B';
INSERT INTO appointment(provider_no,appointment_date,start_time,end_time,demographic_no,program_id,status,notes,reason,billing)
SELECT '999998',@clinic_today-INTERVAL 1 DAY,
       IF(seq%2=0,'14:00:00',ADDTIME('08:00:00',SEC_TO_TIME(((GREATEST(seq,3)-3) DIV 2)*900))),
       IF(seq%2=0,'14:14:00',ADDTIME('08:14:00',SEC_TO_TIME(((GREATEST(seq,3)-3) DIV 2)*900))),
       7217,IF(seq%2=0,10032,10001),IF(seq=1,'H','t'),'excluded','excluded','excluded' FROM seq_1_to_50 ORDER BY seq;
INSERT INTO appointment(provider_no,appointment_date,start_time,end_time,demographic_no,program_id,status) VALUES
('999998',@clinic_today,'09:30:00','09:44:00',7217,10001,'t'),
('999998',@clinic_today,'09:30:00','09:44:00',7218,10032,'H'),
('999998',@clinic_today,'09:30:00','09:44:00',0,0,'E'),
('999998',@clinic_today,'09:30:00','09:44:00',7217,10001,'C'),
('999998',@clinic_today,'09:30:00','09:44:00',7217,NULL,'CS'),
('999998',@clinic_today,'09:30:00','09:44:00',7217,10001,'D'),
('999998',@clinic_today,'09:30:00','09:44:00',7217,10001,'N'),
('999999',@clinic_today,'09:30:00','09:44:00',7217,10001,'B'),
('999998',@clinic_today+INTERVAL 2 DAY,'09:30:00','09:44:00',7217,0,'t'),
('999998',@clinic_today+INTERVAL 3 DAY,'09:30:00','09:44:00',7217,10001,'z'),
('999998',@clinic_today+INTERVAL 5 DAY,'09:30:00','09:44:00',7217,10001,NULL),
('999998',@clinic_today+INTERVAL 6 DAY,'09:30:00','09:30:00',7217,10001,'t');
INSERT INTO appointment(provider_no,appointment_date,start_time,end_time,demographic_no,program_id,status,imported_status)
-- A new CDS import keeps sender text separately until the clinic assigns a local code.
VALUES ('999998',@clinic_today-INTERVAL 3 DAY,'09:30:00','09:45:00',7218,10001,'','synthetic'),
       ('999998',@clinic_today+INTERVAL 7 DAY,'09:30:00','09:45:00',7217,10001,'t','synthetic');
INSERT INTO appointment(provider_no,appointment_date,start_time,end_time,demographic_no,program_id,status)
SELECT '999998',@clinic_today+INTERVAL 1 DAY,
       ADDTIME('08:00:00',SEC_TO_TIME((seq-1)*900)),ADDTIME('08:14:00',SEC_TO_TIME((seq-1)*900)),
       7217,10001,IF(seq=26,'H','t') FROM seq_1_to_26 ORDER BY seq;

-- The legacy appointment page expects these display fields to be initialized.
UPDATE appointment SET name=IF(demographic_no=0,'','Synthetic visit'), notes=IFNULL(notes,''),
       reason=IFNULL(reason,''),location='',type='',style='',billing=IFNULL(billing,''),
       resources='',createdatetime=now(),updatedatetime=now()
WHERE provider_no IN ('999998','999999') AND demographic_no IN (7217,7218,0);
END //
DELIMITER ;
