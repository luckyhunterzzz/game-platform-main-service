CREATE TABLE alliance.wars (
    id UUID PRIMARY KEY,
    alliance_id UUID NOT NULL REFERENCES alliance.alliances(id) ON DELETE CASCADE,
    war_date DATE NOT NULL,
    opponent_name VARCHAR(100) NOT NULL CHECK (btrim(opponent_name) <> ''),
    team_size INTEGER NOT NULL CHECK (team_size > 0),
    opponent_size INTEGER NOT NULL CHECK (opponent_size > 0),
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_alliance_wars_history ON alliance.wars (alliance_id, war_date DESC, created_at DESC, id DESC);
