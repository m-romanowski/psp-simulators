create table autra_banking_pix_reversal_event (
    test_run_id varchar(64) not null,
    control_id text not null,
    event_id varchar(36) not null,
    occurred_at timestamptz not null,
    body text not null,
    primary key (test_run_id, control_id),
    unique (test_run_id, event_id),
    foreign key (test_run_id, control_id)
        references autra_banking_pix_reversal (test_run_id, control_id) on delete cascade
);
