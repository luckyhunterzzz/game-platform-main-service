CREATE TABLE alliance.war_shares (
    token UUID PRIMARY KEY,
    war_id UUID NOT NULL REFERENCES alliance.wars(id) ON DELETE CASCADE,
    created_by UUID NOT NULL,
    label VARCHAR(80) NOT NULL,
    sections TEXT NOT NULL CHECK (sections <> ''),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ
);

CREATE INDEX idx_war_shares_war ON alliance.war_shares(war_id, created_at DESC);
