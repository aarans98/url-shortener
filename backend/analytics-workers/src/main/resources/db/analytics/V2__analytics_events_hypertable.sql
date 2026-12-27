SELECT create_hypertable(
    'analytics_events',
    'event_date',
    chunk_time_interval => INTERVAL '1 day'
);
