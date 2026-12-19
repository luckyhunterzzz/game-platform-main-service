-- NULL means the screenshot did not establish this fact.
ALTER TABLE alliance.war_attacks
    ADD COLUMN target_defeated BOOLEAN,
    ADD COLUMN cleanup BOOLEAN;

CREATE TABLE alliance.player_aliases (
    alliance_id UUID NOT NULL REFERENCES alliance.alliances(id) ON DELETE CASCADE,
    alias VARCHAR(128) NOT NULL,
    canonical_name VARCHAR(128) NOT NULL,
    PRIMARY KEY (alliance_id, alias),
    CHECK (alias <> canonical_name)
);

CREATE VIEW alliance.player_activity AS
SELECT w.alliance_id, w.id AS war_id, w.war_date, a.position_index,
       p.team, coalesce(n.canonical_name, p.nickname) AS nickname,
       p.attacking, a.score, a.target_defeated, a.cleanup
FROM alliance.wars w
JOIN alliance.war_attacks a ON a.war_id = w.id
CROSS JOIN LATERAL (VALUES
    (a.attacking_team, a.attacker, TRUE),
    (CASE a.attacking_team WHEN 'BLUE' THEN 'RED' ELSE 'BLUE' END, a.defender, FALSE)
) AS p(team, nickname, attacking)
LEFT JOIN alliance.player_aliases n
    ON p.team = 'BLUE' AND n.alliance_id = w.alliance_id AND n.alias = p.nickname;
