-- SPDX-License-Identifier: AGPL-3.0-or-later
-- Copyright (c) 2026 CARLOS Contributors
-- Synthetic #7277 controls for a fresh disposable OSCAR 19 Ontario database.
-- Use only with an empty demographic table. A second run leaves the existing rows alone.
START TRANSACTION;
INSERT INTO demographic (demographic_no,last_name,first_name,year_of_birth,month_of_birth,date_of_birth,
 sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate,hin,ver)
 SELECT 727719,'FAKE-PW7277','Control','1980','01','02','F','AC','999998','ON','ON','NR',NOW(),'9876543217','ZZ'
 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM demographic);
SET @fixture=IF(ROW_COUNT()=1,727719,NULL);
-- UTF-8 bytes for Bokmål, Norwegian, independent of the mysql client charset.
UPDATE demographic SET spoken_lang=CONVERT(0x426F6B6DC3A56C2C204E6F7277656769616E USING utf8),middleNames='',pref_name='',lastUpdateUser='999998',address='FAKE-ROAD',city='Ottawa',
 postal='K1A0B1',phone='',phone2='',email='',chart_no='FAKE7277',family_doctor='',patient_status_date=CURDATE(),
 date_joined=CURDATE() WHERE demographic_no=@fixture AND last_name='FAKE-PW7277';
UPDATE provider SET ohip_no='960727',billing_no='960727'
 WHERE @fixture IS NOT NULL AND provider_no='999998' AND ohip_no='' AND billing_no='';

INSERT INTO measurements(type,demographicNo,providerNo,dataField,measuringInstruction,comments,dateObserved,dateEntered)
SELECT kind,@fixture,'999998',reading,instruction,tag,observed,NOW() FROM (
 SELECT 'AACP' kind,'Provided' reading,'Provided/Revised/Reviewed' instruction,'plan-midnight' tag,'2024-02-29 00:00:00' observed
 UNION ALL SELECT 'AACP','Reviewed','Provided/Revised/Reviewed','plan-late','2024-02-29 23:59:00'
 UNION ALL SELECT 'AACP','Revised','Provided/Revised/Reviewed','plan-noon','2024-02-29 12:34:00'
 UNION ALL SELECT 'BP','152/95','sitting position','pressure-both','2024-02-26 12:00:00'
 UNION ALL SELECT 'BP','152/81','sitting position','pressure-one','2024-02-27 12:00:00'
 UNION ALL SELECT 'BP','135/80','sitting position','pressure-normal1','2024-02-28 12:00:00'
 UNION ALL SELECT 'BP','120/79','sitting position','pressure-normal2','2024-02-29 12:00:00'
 UNION ALL SELECT 'BP','139/80','sitting position','pressure-normal3','2024-03-01 12:00:00'
 UNION ALL SELECT 'BP','115/77','sitting position','pressure-normal4','2024-03-02 12:00:00'
 UNION ALL SELECT 'FBS','4.6','','glucose-unselected','2024-03-02 12:00:00'
 UNION ALL SELECT 'FTLS','Yes','Normal','foot-latest','2024-03-02 12:00:00'
 UNION ALL SELECT 'FTLS','No','Normal','foot-older','2024-03-01 12:00:00'
) AS examples WHERE @fixture IS NOT NULL;
SELECT @fixture AS synthetic_patient, ROW_COUNT() AS synthetic_readings;
-- Distinct days leave room for OSCAR's exclusive From date.
INSERT INTO billingservice(service_code,description,value,billingservice_date,region,anaesthesia)
SELECT code,'FAKE-PW7277',amount,starts,'ON','00' FROM (
 SELECT 'X729A' code,'12.34' amount,'2026-11-01' starts
 UNION ALL SELECT 'X729A','23.45','2026-11-07'
 UNION ALL SELECT 'X730A','5.67','2026-11-07'
) AS prices WHERE @fixture IS NOT NULL
AND NOT EXISTS (SELECT 1 FROM billingservice WHERE service_code IN ('X729A','X730A'));

INSERT INTO billing_on_cheader1(header_id,hin,ver,dob,pay_program,payee,ref_num,facilty_num,admission_date,location,
 demographic_no,provider_no,appointment_no,demographic_name,sex,billing_date,billing_time,total,paid,status,
 comment1,visittype,provider_ohip_no,creator,ref_lab_num,man_review,provider_rma_no,apptProvider_no,asstProvider_no)
SELECT 0,'9876543217','ZZ','19800102','HCP','P',IF(d=4,'','123456'),IF(d IN (6,8),'','3866'),
 '2026-10-01',IF(d=8,'HIP','OFF'),@fixture,'999998',0,'FAKE-PW7277,Control','2',
 DATE_ADD('2026-10-01',INTERVAL (d-1) DAY),'09:00:00',IF(d=14,5000.01,34.70),0,'O',
 'FAKE-PW7277-OCT',IF(d=8,'02','00'),'960727','999998','','','','none',''
FROM (SELECT 2 d UNION ALL SELECT 4 UNION ALL SELECT 6 UNION ALL SELECT 8 UNION ALL SELECT 10
 UNION ALL SELECT 12 UNION ALL SELECT 14 UNION ALL SELECT 16) AS cases WHERE @fixture IS NOT NULL;

INSERT INTO billing_on_item(ch1_id,service_code,fee,ser_num,service_date,dx,status,dx1,dx2)
SELECT id,CASE DAY(billing_date) WHEN 4 THEN 'A005A' WHEN 6 THEN 'C002A' WHEN 8 THEN 'C002A' ELSE 'A007A' END,
 total,CASE DAY(billing_date) WHEN 12 THEN '3' WHEN 16 THEN '0' ELSE '1' END,
 billing_date,IF(DAY(billing_date)=10,'','250'),'O','',''
FROM billing_on_cheader1 WHERE demographic_no=@fixture AND comment1='FAKE-PW7277-OCT';
COMMIT;
