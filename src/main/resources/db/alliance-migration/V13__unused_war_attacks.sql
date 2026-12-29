ALTER TABLE alliance.wars
    ADD COLUMN team_unused integer CHECK (team_unused BETWEEN 0 AND team_size * 6),
    ADD COLUMN opponent_unused integer CHECK (opponent_unused BETWEEN 0 AND opponent_size * 6),
    ADD CONSTRAINT unused_counts_together CHECK ((team_unused IS NULL) = (opponent_unused IS NULL));
