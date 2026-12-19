-- Leave historical test wars with invalid sizes readable. New wars must have 1..30 players.
ALTER TABLE alliance.wars
    ADD COLUMN newest_first BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT war_player_limit CHECK (team_size <= 30 AND opponent_size <= 30) NOT VALID;

ALTER TABLE alliance.war_attacks DROP CONSTRAINT war_attacks_score_check;
ALTER TABLE alliance.war_attacks ADD CONSTRAINT war_attacks_score_check CHECK (score BETWEEN 0 AND 1500);

-- Evaluate at read time so imports, edits, aliases and old wars all use the same rules.
-- Process each defense separately, preserving the original row indexes in the response.
CREATE FUNCTION alliance.evaluate_attacks(p_war UUID)
RETURNS TABLE (
    row_index INTEGER, defeated BOOLEAN, is_cleanup BOOLEAN, average_points NUMERIC,
    cycle_points INTEGER, threshold_points INTEGER, needs_review BOOLEAN
)
LANGUAGE plpgsql STABLE AS $$
DECLARE
    hit RECORD;
    last_team TEXT;
    last_name TEXT;
    running INTEGER := 0;
    pending BOOLEAN := FALSE;
    anonymous_target BOOLEAN;
    tolerance CONSTANT NUMERIC := 0.05;
    budget CONSTANT INTEGER := 1500;
BEGIN
    FOR hit IN
        SELECT a.position_index, a.attacking_team, a.score, a.target_defeated, a.cleanup,
               coalesce(n.canonical_name, a.defender) AS target,
               CASE WHEN a.attacking_team = 'BLUE' THEN w.opponent_size ELSE w.team_size END AS defenders
        FROM alliance.wars w JOIN alliance.war_attacks a ON a.war_id = w.id
        LEFT JOIN alliance.player_aliases n ON n.alliance_id = w.alliance_id
            AND a.attacking_team = 'RED' AND n.alias = a.defender
        WHERE w.id = p_war
        ORDER BY a.attacking_team, coalesce(n.canonical_name, a.defender),
                 CASE WHEN w.newest_first THEN -a.position_index ELSE a.position_index END
    LOOP
        row_index := hit.position_index;
        anonymous_target := lower(btrim(hit.target)) IN ('unknown', 'неизвестный', 'неизвестно', '?', '???');
        IF last_team IS DISTINCT FROM hit.attacking_team OR last_name IS DISTINCT FROM hit.target
           OR anonymous_target OR hit.cleanup IS FALSE THEN
            running := 0;
            pending := FALSE;
        END IF;
        last_team := hit.attacking_team;
        last_name := hit.target;
        average_points := CASE WHEN hit.defenders BETWEEN 1 AND 30 THEN budget::numeric / hit.defenders END;
        threshold_points := ceil(average_points * (1 - tolerance));
        average_points := round(average_points, 2);
        cycle_points := running + hit.score;
        is_cleanup := coalesce(hit.cleanup, pending);
        defeated := hit.target_defeated;
        IF defeated IS NULL AND threshold_points IS NOT NULL THEN
            IF hit.score >= threshold_points AND pending AND hit.cleanup IS NULL
               AND cycle_points > ceil(average_points * (1 + tolerance)) + 2 THEN
                -- A full value hit after an incomplete chain may follow an omitted kill or respawn.
                is_cleanup := FALSE;
                cycle_points := hit.score;
            END IF;
            IF cycle_points >= threshold_points THEN
                defeated := TRUE;
            ELSIF NOT anonymous_target AND (pending OR NOT is_cleanup) THEN
                defeated := FALSE;
            END IF;
        END IF;
        IF anonymous_target AND hit.cleanup IS NULL AND hit.score < threshold_points THEN
            is_cleanup := NULL;
        END IF;
        needs_review := (hit.target_defeated IS NULL OR hit.cleanup IS NULL) AND (
            anonymous_target OR defeated IS NULL OR threshold_points IS NULL
            OR cycle_points > ceil(average_points * (1 + tolerance)) + CASE WHEN is_cleanup THEN 2 ELSE 0 END
            OR (cycle_points < threshold_points AND cycle_points >= threshold_points - 2)
            OR (pending AND NOT is_cleanup)
            OR (hit.cleanup IS TRUE AND NOT pending)
        );
        pending := defeated IS FALSE AND NOT anonymous_target;
        running := CASE WHEN pending THEN cycle_points ELSE 0 END;
        RETURN NEXT;
    END LOOP;
END;
$$;
