create table autra_banking_pix_charge (
    test_run_id varchar(64) not null,
    account_id varchar(128) not null,
    banking_account_uuid varchar(36) not null,
    id varchar(36) not null,
    control_id text not null,
    tx_id varchar(35) not null,
    pix_key varchar(36) not null,
    amount text not null,
    expiration_seconds bigint not null check (expiration_seconds > 0),
    created_at timestamptz not null,
    expires_at timestamptz not null check (expires_at > created_at),
    qr_code text not null,
    fingerprint varchar(64) not null,
    original_response text not null,
    origin varchar(32) not null,
    arrival bigint not null default nextval('simulator_provider_object_arrival'),
    primary key (test_run_id, account_id, banking_account_uuid, id),
    unique (test_run_id, account_id, banking_account_uuid, tx_id),
    unique (test_run_id, control_id),
    unique (test_run_id, arrival)
);

alter table autra_keyed_exchange
    alter column provider_object_id type text,
    drop constraint autra_keyed_exchange_verdict,
    add constraint autra_keyed_exchange_verdict
        check (verdict in ('FIRST_REQUEST', 'DUPLICATE_KEY_REFUSAL', 'REPEAT_ADMITTED',
                           'CORRELATED_RETRY', 'REFUSED_WHILE_THE_KEY_WAS_HELD',
                           'TRUE_IDEMPOTENT_REPLAY', 'CONFLICTING_PAYLOAD'));
