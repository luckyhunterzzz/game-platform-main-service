ALTER TABLE alliance.defenses
    DROP CONSTRAINT defenses_pkey,
    ADD COLUMN position_id BIGSERIAL PRIMARY KEY,
    ADD CONSTRAINT defense_revision_unique UNIQUE (war_id, team, revision);

CREATE INDEX defense_player ON alliance.defenses(war_id, team, nickname);
CREATE UNIQUE INDEX defense_shared_marker ON alliance.defenses(war_id, team, nickname)
    WHERE hero_ids IS NULL;
