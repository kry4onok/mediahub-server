-- Run after restoring library data into a freshly migrated target database.
-- Keep the library service stopped for the duration of this operation.
BEGIN;
WITH snapshots AS MATERIALIZED (
    SELECT gen_random_uuid() AS event_id, item.* FROM library.library_items item
)
INSERT INTO library.outbox (id, aggregate_id, aggregate_version, payload)
SELECT event_id, id, version,
    jsonb_build_object(
        'schemaVersion', 1, 'eventId', event_id::text, 'entryId', id::text,
        'mediaId', media_id::text, 'aggregateVersion', version, 'rating', rating,
        'deleted', false, 'occurredAt', to_char(clock_timestamp() AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"')
    )
FROM snapshots
ON CONFLICT (aggregate_id, aggregate_version) DO NOTHING;
COMMIT;
