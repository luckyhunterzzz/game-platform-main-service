ALTER TABLE alliance.wars ADD COLUMN mode VARCHAR(32);

CREATE TABLE alliance.defenses (
    war_id UUID NOT NULL REFERENCES alliance.wars(id) ON DELETE CASCADE,
    team VARCHAR(4) NOT NULL CHECK (team IN ('BLUE', 'RED')),
    nickname VARCHAR(128) NOT NULL,
    hero_ids BIGINT[],
    signature VARCHAR(128),
    revision UUID NOT NULL,
    PRIMARY KEY (war_id, team, nickname),
    CHECK (hero_ids IS NULL OR cardinality(hero_ids) = 5)
);
-- A null lineup marks an ambiguous opponent, never an inferred defense.
CREATE INDEX defense_signature_lookup ON alliance.defenses(signature) WHERE team='BLUE';
