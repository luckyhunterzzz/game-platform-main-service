CREATE TABLE alliance.war_account_counts (
    war_id UUID NOT NULL REFERENCES alliance.wars(id) ON DELETE CASCADE,
    nickname VARCHAR(128) NOT NULL,
    accounts INTEGER NOT NULL CHECK (accounts BETWEEN 1 AND 30),
    PRIMARY KEY (war_id, nickname)
);
