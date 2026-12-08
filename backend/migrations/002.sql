CREATE TABLE IF NOT EXISTS schedule_runs(schedule TEXT NOT NULL REFERENCES schedules(id), due BIGINT NOT NULL, state TEXT NOT NULL, command_id TEXT, PRIMARY KEY(schedule,due));
CREATE TABLE IF NOT EXISTS push_delivery(event TEXT NOT NULL REFERENCES events(id), token TEXT NOT NULL, state TEXT NOT NULL, PRIMARY KEY(event,token));
CREATE INDEX IF NOT EXISTS schedules_due ON schedules(state,due);
