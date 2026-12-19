ALTER TABLE alliance.wars ADD COLUMN attack_revision BIGINT NOT NULL DEFAULT 0;

CREATE TABLE alliance.war_attacks (
    war_id UUID NOT NULL REFERENCES alliance.wars(id) ON DELETE CASCADE,
    position_index INTEGER NOT NULL CHECK (position_index >= 0),
    attacking_team VARCHAR(4) NOT NULL CHECK (attacking_team IN ('BLUE', 'RED')),
    attacker VARCHAR(128) NOT NULL CHECK (btrim(attacker) <> ''),
    score INTEGER NOT NULL CHECK (score BETWEEN 0 AND 999),
    defender VARCHAR(128) NOT NULL CHECK (btrim(defender) <> ''),
    attacker_ocr VARCHAR(128),
    defender_ocr VARCHAR(128),
    attacker_pattern VARCHAR(128),
    defender_pattern VARCHAR(128),
    PRIMARY KEY (war_id, position_index)
);
