alter table autra_banking_pix_charge
    add constraint autra_banking_pix_charge_account_control
        unique (test_run_id, account_id, banking_account_uuid, control_id);

create table autra_banking_pix_reversal (
    test_run_id varchar(64) not null,
    account_id varchar(128) not null,
    banking_account_uuid varchar(36) not null,
    id varchar(36) not null,
    control_id text not null,
    original_control_id text not null,
    business_key varchar(255) not null check (btrim(business_key) <> ''),
    amount numeric not null check (amount > 0),
    reason varchar(16) not null check (reason in ('REFUND', 'WITHDRAW_ERROR', 'MED_OPERATIONAL', 'MED_FRAUD')),
    description text,
    created_at timestamptz not null,
    lands_at timestamptz not null,
    lands_as varchar(16) not null check (lands_as in ('COMPLETED', 'FAILED', 'REJECTED')),
    last_error text,
    fingerprint varchar(64) not null,
    original_response text not null,
    origin varchar(32) not null,
    arrival bigint not null default nextval('simulator_provider_object_arrival'),
    primary key (test_run_id, account_id, banking_account_uuid, id),
    unique (test_run_id, account_id, banking_account_uuid, business_key),
    unique (test_run_id, control_id),
    unique (test_run_id, arrival),
    check (lands_at >= created_at),
    check ((lands_as = 'COMPLETED') = (last_error is null)),
    foreign key (test_run_id, account_id, banking_account_uuid, original_control_id)
        references autra_banking_pix_charge (test_run_id, account_id, banking_account_uuid, control_id)
        on delete cascade,
    foreign key (test_run_id, original_control_id)
        references autra_banking_pix_receipt (test_run_id, control_id) on delete cascade
);

create index autra_banking_pix_reversal_by_original
    on autra_banking_pix_reversal (test_run_id, original_control_id);
