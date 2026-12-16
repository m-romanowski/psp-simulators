alter table autra_keyed_exchange
    drop constraint autra_keyed_exchange_verdict,
    add constraint autra_keyed_exchange_verdict
        check (verdict in ('FIRST_REQUEST', 'DUPLICATE_KEY_REFUSAL', 'REPEAT_ADMITTED',
                           'CORRELATED_RETRY', 'REFUSED_WHILE_THE_KEY_WAS_HELD',
                           'TRUE_IDEMPOTENT_REPLAY', 'CONFLICTING_PAYLOAD',
                           'OBJECT_ANSWERED_AS_IT_STANDS'));
