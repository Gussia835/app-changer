--liquibase formatted sql

--changeset DmitriyFedotov:data-004-fill-config runOnChange:true
INSERT INTO acc_app_changer.app_changer_config (
    system_id, event_type, entity_type, protocol_type, protocol_in, protocol_out, status_in, status_out
)
SELECT
    'GRU',
    CASE WHEN i % 2 = 0 THEN 'BALANCE' ELSE 'FOOD' END,
    CASE WHEN i % 2 = 0 THEN 'ACCOUNT' ELSE 'CARD' END,
    'KAFKA',
    'gru.' || LOWER(CASE WHEN i % 2 = 0 THEN 'BALANCE' ELSE 'FOOD' END) || '.out',
    'gru.' || LOWER(CASE WHEN i % 2 = 0 THEN 'BALANCE' ELSE 'FOOD' END) || '.in',
    CASE WHEN i % 7 = 0 THEN 0 ELSE 1 END,
    CASE WHEN i % 7 = 0 THEN 0 ELSE 1 END
FROM generate_series(1, 50) AS i
ON CONFLICT (system_id, event_type, entity_type) DO NOTHING;
