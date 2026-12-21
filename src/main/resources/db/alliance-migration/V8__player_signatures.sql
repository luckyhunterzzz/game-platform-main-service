CREATE TABLE alliance.player_signatures (
    alliance_id UUID NOT NULL REFERENCES alliance.alliances(id) ON DELETE CASCADE,
    signature VARCHAR(128) NOT NULL,
    nickname VARCHAR(128) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (alliance_id, signature)
);
