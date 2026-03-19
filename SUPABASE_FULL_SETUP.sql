-- SafePocket full Supabase SQL setup
-- Run this in Supabase SQL Editor.

begin;

create extension if not exists pgcrypto;

-- ==========================================
-- 1) User profiles (optional but recommended)
-- ==========================================
create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    email text,
    full_name text,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create or replace function public.handle_new_user_profile()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    insert into public.profiles (id, email)
    values (new.id, new.email)
    on conflict (id) do update
    set email = excluded.email,
        updated_at = now();
    return new;
end;
$$;

drop trigger if exists on_auth_user_created_profile on auth.users;
create trigger on_auth_user_created_profile
after insert on auth.users
for each row execute function public.handle_new_user_profile();

alter table public.profiles enable row level security;

drop policy if exists profiles_select_own on public.profiles;
create policy profiles_select_own
on public.profiles
for select
to authenticated
using (auth.uid() = id);

drop policy if exists profiles_update_own on public.profiles;
create policy profiles_update_own
on public.profiles
for update
to authenticated
using (auth.uid() = id)
with check (auth.uid() = id);

-- ==========================================
-- 2) Community incident broadcast table
-- ==========================================
create table if not exists public.community_incidents (
    id uuid primary key default gen_random_uuid(),
    latitude double precision not null,
    longitude double precision not null,
    risk_score double precision not null default 0.5,
    source text not null default 'safepocket',
    event_type text not null default 'snatch',
    created_at timestamptz not null default now(),
    metadata jsonb not null default '{}'::jsonb,
    constraint community_incidents_lat_chk check (latitude between -90 and 90),
    constraint community_incidents_lng_chk check (longitude between -180 and 180),
    constraint community_incidents_risk_chk check (risk_score between 0 and 1)
);

create index if not exists community_incidents_created_at_idx
    on public.community_incidents (created_at desc);

create index if not exists community_incidents_lat_lng_idx
    on public.community_incidents (latitude, longitude);

create index if not exists community_incidents_source_idx
    on public.community_incidents (source);

alter table public.community_incidents enable row level security;

-- Read nearby incidents from mobile clients (anon/authenticated)
drop policy if exists community_incidents_read_recent on public.community_incidents;
create policy community_incidents_read_recent
on public.community_incidents
for select
to anon, authenticated
using (created_at >= now() - interval '14 days');

-- Insert incidents from mobile clients (anon/authenticated)
drop policy if exists community_incidents_insert_client on public.community_incidents;
create policy community_incidents_insert_client
on public.community_incidents
for insert
to anon, authenticated
with check (
    source = 'safepocket'
    and event_type in ('snatch', 'robbery', 'suspicious')
    and risk_score between 0 and 1
);

-- No client update/delete policy by default (append-only safety log)

-- ==========================================
-- 3) Helper view for hotspot analytics
-- ==========================================
create or replace view public.community_hotspots as
select
    round(latitude::numeric, 3) as lat_bucket,
    round(longitude::numeric, 3) as lng_bucket,
    count(*) as incident_count,
    avg(risk_score) as avg_risk,
    max(created_at) as last_incident_at
from public.community_incidents
where created_at >= now() - interval '7 days'
group by 1, 2
having count(*) >= 3;

-- ==========================================
-- 4) Optional cleanup function
-- ==========================================
create or replace function public.cleanup_old_community_incidents()
returns void
language sql
security definer
set search_path = public
as $$
    delete from public.community_incidents
    where created_at < now() - interval '30 days';
$$;

-- ==========================================
-- 5) Explicit grants (safe defaults for REST)
-- ==========================================
grant usage on schema public to anon, authenticated;
grant select on public.community_incidents to anon, authenticated;
grant insert on public.community_incidents to anon, authenticated;
grant select on public.community_hotspots to anon, authenticated;

-- ==========================================
-- 6) Temporal motion signature dataset table
-- ==========================================
create table if not exists public.motion_signatures (
    id uuid primary key default gen_random_uuid(),
    event_time_ms bigint not null,
    window_ms double precision not null,
    accel_mean double precision not null,
    accel_std double precision not null,
    accel_peak double precision not null,
    gyro_mean double precision not null,
    gyro_std double precision not null,
    gyro_peak double precision not null,
    mean_jerk double precision not null,
    burst_ms double precision not null,
    coupled_spikes integer not null default 0,
    adaptive_accel_threshold double precision not null,
    adaptive_gyro_threshold double precision not null,
    risk_score double precision not null default 0.5,
    confidence double precision not null default 0,
    threat_score double precision not null default 0,
    threshold_gate boolean not null default false,
    temporal_gate boolean not null default false,
    novelty_gate boolean not null default false,
    triggered boolean not null default false,
    explanation text not null default '',
    source text not null default 'safepocket',
    metadata jsonb not null default '{}'::jsonb,
    created_at timestamptz not null default now(),
    constraint motion_signatures_risk_chk check (risk_score between 0 and 1),
    constraint motion_signatures_confidence_chk check (confidence between 0 and 1),
    constraint motion_signatures_threat_chk check (threat_score between 0 and 1)
);

create index if not exists motion_signatures_created_at_idx
    on public.motion_signatures (created_at desc);

create index if not exists motion_signatures_triggered_idx
    on public.motion_signatures (triggered, created_at desc);

create index if not exists motion_signatures_event_time_idx
    on public.motion_signatures (event_time_ms desc);

alter table public.motion_signatures enable row level security;

drop policy if exists motion_signatures_insert_client on public.motion_signatures;
create policy motion_signatures_insert_client
on public.motion_signatures
for insert
to anon, authenticated
with check (
    source = 'safepocket'
    and risk_score between 0 and 1
    and confidence between 0 and 1
    and threat_score between 0 and 1
);

drop policy if exists motion_signatures_read_recent on public.motion_signatures;
create policy motion_signatures_read_recent
on public.motion_signatures
for select
to anon, authenticated
using (created_at >= now() - interval '30 days');

grant select on public.motion_signatures to anon, authenticated;
grant insert on public.motion_signatures to anon, authenticated;

commit;
