ALTER TABLE alliance.alliance_members ADD COLUMN username VARCHAR(255);
CREATE INDEX ix_members_alliance ON alliance.alliance_members (alliance_id, joined_at);

CREATE TABLE alliance.join_requests (
    id UUID PRIMARY KEY,
    alliance_id UUID NOT NULL REFERENCES alliance.alliances(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    username VARCHAR(255),
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (alliance_id, user_id)
);
