CREATE TABLE alliance.alliances (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL CHECK (btrim(name) <> ''),
    slug VARCHAR(50) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_alliance_slug UNIQUE (slug),
    CONSTRAINT valid_alliance_slug CHECK (length(slug) >= 3 AND slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$')
);

CREATE TABLE alliance.alliance_members (
    id UUID PRIMARY KEY,
    alliance_id UUID NOT NULL REFERENCES alliance.alliances(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    role VARCHAR(16) NOT NULL CHECK (role IN ('OWNER', 'MANAGER', 'OBSERVER')),
    joined_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, alliance_id)
);

CREATE UNIQUE INDEX uq_alliance_owner ON alliance.alliance_members (alliance_id) WHERE role = 'OWNER';
