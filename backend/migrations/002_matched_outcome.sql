ALTER TABLE ride_evaluations MODIFY outcome ENUM('MATCHED','ACCEPT_SIM','REJECTED','SKIPPED') NOT NULL;
UPDATE ride_evaluations SET outcome='MATCHED' WHERE outcome='ACCEPT_SIM';
