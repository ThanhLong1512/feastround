-- Restaurant profiles: what a diner sees before booking. The first tenant-owned tables, so they set the pattern
-- of ADR-0004: tenant_id on every row, row-level security enabled and forced, a policy for the owner's staff, and a
-- read-only policy for what is public. The service connects as restaurant_app, which these policies bind.

CREATE TABLE restaurant (
    id           uuid PRIMARY KEY,
    tenant_id    uuid NOT NULL,
    slug         text NOT NULL UNIQUE
                 CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND length(slug) <= 80),
    name         text NOT NULL CHECK (length(btrim(name)) BETWEEN 1 AND 120),
    description  text CHECK (length(description) <= 2000),
    phone        text CHECK (phone ~ '^\+[1-9][0-9]{7,14}$'),
    -- A Vietnamese address after the 2025 reform, which removed districts.
    address_line text NOT NULL CHECK (length(address_line) <= 200),
    ward         text NOT NULL CHECK (length(ward) <= 100),
    province     text NOT NULL CHECK (length(province) <= 100),
    cuisines     text[] NOT NULL DEFAULT '{}'
                 CHECK (cuisines <@ ARRAY['HOTPOT', 'GRILL', 'SEAFOOD', 'SNAILS', 'GOAT', 'BEEF', 'CHICKEN',
                                          'VEGETARIAN', 'BEER_GARDEN', 'OTHER']),
    amenities    text[] NOT NULL DEFAULT '{}'
                 CHECK (amenities <@ ARRAY['MOTORBIKE_PARKING', 'CAR_PARKING', 'SPORTS_SCREEN', 'KARAOKE',
                                           'OWN_DRINKS_ALLOWED']),
    -- What one person usually spends, in whole dong; both or neither.
    price_min    bigint,
    price_max    bigint,
    CHECK ((price_min IS NULL) = (price_max IS NULL)),
    CHECK (price_min >= 0 AND price_max >= price_min),
    -- Drafts are visible to the owner's staff only.
    published    boolean NOT NULL DEFAULT false,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now()
);

-- One row per opening period, in the restaurant's local time. closes < opens means it ends after midnight.
CREATE TABLE opening_period (
    restaurant_id uuid NOT NULL REFERENCES restaurant (id) ON DELETE CASCADE,
    tenant_id     uuid NOT NULL,
    day_of_week   smallint NOT NULL CHECK (day_of_week BETWEEN 1 AND 7), -- ISO: 1 is Monday
    opens         time NOT NULL,
    closes        time NOT NULL CHECK (closes <> opens),
    PRIMARY KEY (restaurant_id, day_of_week, opens)
);

CREATE TABLE area (
    id            uuid PRIMARY KEY,
    restaurant_id uuid NOT NULL REFERENCES restaurant (id) ON DELETE CASCADE,
    tenant_id     uuid NOT NULL,
    type          text NOT NULL CHECK (type IN ('INDOOR', 'OUTDOOR', 'AIR_CONDITIONED', 'PRIVATE_ROOM')),
    name          text NOT NULL CHECK (length(btrim(name)) BETWEEN 1 AND 60),
    position      smallint NOT NULL DEFAULT 0
);

-- Every column a policy uses is indexed (ADR-0004). Public reads go through the primary key or restaurant_id.
CREATE INDEX restaurant_tenant_idx ON restaurant (tenant_id);
CREATE INDEX opening_period_tenant_idx ON opening_period (tenant_id);
CREATE INDEX area_tenant_idx ON area (tenant_id);
CREATE INDEX area_restaurant_idx ON area (restaurant_id);

ALTER TABLE restaurant ENABLE ROW LEVEL SECURITY;
ALTER TABLE restaurant FORCE ROW LEVEL SECURITY;
ALTER TABLE opening_period ENABLE ROW LEVEL SECURITY;
ALTER TABLE opening_period FORCE ROW LEVEL SECURITY;
ALTER TABLE area ENABLE ROW LEVEL SECURITY;
ALTER TABLE area FORCE ROW LEVEL SECURITY;

-- The owner's staff: everything of their tenant, and nothing else, for reads and writes.
-- NULLIF: after a transaction the setting reads back as '' on the same connection, which must mean "no tenant".
CREATE POLICY tenant_isolation ON restaurant
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
CREATE POLICY tenant_isolation ON opening_period
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
CREATE POLICY tenant_isolation ON area
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

-- Everyone, without a token: published restaurants, and their hours and areas. Reading only.
CREATE POLICY public_read ON restaurant FOR SELECT
    USING (published);
CREATE POLICY public_read ON opening_period FOR SELECT
    USING (EXISTS (SELECT 1 FROM restaurant r WHERE r.id = restaurant_id AND r.published));
CREATE POLICY public_read ON area FOR SELECT
    USING (EXISTS (SELECT 1 FROM restaurant r WHERE r.id = restaurant_id AND r.published));
