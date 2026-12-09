create table autra_banking_pix_receipt (
    test_run_id varchar(64) not null,
    control_id text not null,
    end_to_end varchar(32) not null,
    paid_at timestamptz not null,
    event_id varchar(36) not null,
    tenant_id varchar(36) not null,
    payer text not null,
    receipt_origin varchar(32) not null,
    primary key (test_run_id, control_id),
    unique (test_run_id, end_to_end),
    unique (test_run_id, event_id),
    foreign key (test_run_id, control_id) references autra_banking_pix_charge(test_run_id, control_id) on delete cascade
);

create table autra_banking_pix_received_event (
    test_run_id varchar(64) not null,
    control_id text not null,
    event_id varchar(36) not null,
    occurred_at timestamptz not null,
    body text not null,
    primary key (test_run_id, control_id),
    unique (test_run_id, event_id),
    foreign key (test_run_id, control_id) references autra_banking_pix_receipt(test_run_id, control_id) on delete cascade
);

create table autra_banking_balance (
    test_run_id varchar(64) not null,
    account_id varchar(128) not null,
    banking_account_uuid varchar(36) not null,
    balance numeric not null check (balance >= 0),
    primary key (test_run_id, account_id, banking_account_uuid)
);
