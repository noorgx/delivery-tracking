create table drivers (
  id text primary key,
  name text not null,
  pin_hash text not null,                  -- sha256(salt || pin); demo auth, production uses the company's IdP
  salt text not null,
  last_lat double precision, last_lon double precision, last_seen timestamptz,
  fcm_token text
);

create table jobs (
  id text primary key,
  driver_id text references drivers,
  customer text not null,
  address text not null,
  lat double precision not null, lon double precision not null,
  window_start timestamptz, window_end timestamptz,
  status text not null default 'assigned' check (status in ('assigned', 'picked_up', 'delivered', 'failed')),
  status_at timestamptz,                   -- event time of the status (out-of-order events never move it backwards)
  pod_photo_key text, pod_note text,
  version bigint not null default 1,
  updated_at timestamptz not null default now()
);
create index jobs_driver_updated on jobs (driver_id, updated_at);

-- Every driver event once: the phone retries until acknowledged, the server keeps the first.
create table job_events (
  event_id uuid primary key,
  job_id text not null references jobs,
  driver_id text not null references drivers,
  type text not null check (type in ('picked_up', 'delivered', 'failed')),
  at timestamptz not null,
  lat double precision, lon double precision,
  note text, photo_key text,
  received_at timestamptz not null default now(),
  applied boolean not null
);

create table locations (
  driver_id text not null references drivers,
  at timestamptz not null,
  lat double precision not null, lon double precision not null,
  accuracy_m real, speed_mps real,
  primary key (driver_id, at)              -- a resent batch inserts nothing new
);

create table push_outbox (
  id bigserial primary key,
  driver_id text not null,
  title text not null, body text not null, data jsonb not null,
  status text not null default 'pending' check (status in ('pending', 'sent', 'dead')),
  attempts integer not null default 0, last_error text,
  created_at timestamptz not null default now()
);
