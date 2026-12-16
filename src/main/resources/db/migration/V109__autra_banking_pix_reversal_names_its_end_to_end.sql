alter table autra_banking_pix_reversal
    add column end_to_end varchar(32);

update autra_banking_pix_reversal
set end_to_end = 'E00000000'
    || to_char(created_at at time zone 'UTC', 'YYYYMMDDHH24MI')
    || upper(substr(md5(test_run_id || ':' || control_id), 1, 11));

alter table autra_banking_pix_reversal
    alter column end_to_end set not null,
    add constraint autra_banking_pix_reversal_end_to_end unique (test_run_id, end_to_end);
