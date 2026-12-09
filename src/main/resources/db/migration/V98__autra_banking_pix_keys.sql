create table autra_banking_pix_key (
    test_run_id varchar(64) not null,
    account_id varchar(128) not null,
    value varchar(36) not null,
    banking_account_uuid varchar(36) not null,
    created_at timestamptz not null,
    primary key (test_run_id, value),
    constraint autra_banking_pix_key_is_a_canonical_uuid
        check (value ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$')
);

create index autra_banking_pix_keys_by_account
    on autra_banking_pix_key (test_run_id, account_id, created_at, value);
