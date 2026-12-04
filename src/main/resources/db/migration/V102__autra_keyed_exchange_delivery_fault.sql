alter table autra_keyed_exchange
    add column fault_kind varchar(32),
    add column fault_placement varchar(32),
    add constraint autra_keyed_exchange_fault check (
        (fault_kind is null and fault_placement is null)
        or (fault_kind is not null and fault_placement is not null
            and fault_kind in ('SERVER_ERROR', 'TRUNCATED_BODY', 'CORRUPTED_BODY',
                               'DROPPED_CONNECTION', 'DELAYED_RESPONSE')
            and fault_placement in ('INSTEAD_OF_THE_OPERATION', 'AFTER_THE_OPERATION'))
    );
