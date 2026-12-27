-- 플레이어의 현재 상태. 하트의 유일한 원본이다.
CREATE TABLE players (
    uuid            TEXT    NOT NULL PRIMARY KEY,
    name            TEXT    NOT NULL,
    hearts          INTEGER NOT NULL CHECK (hearts >= 0),
    eliminated      INTEGER NOT NULL DEFAULT 0 CHECK (eliminated IN (0, 1)),
    revival_pending INTEGER NOT NULL DEFAULT 0 CHECK (revival_pending IN (0, 1)),
    kills           INTEGER NOT NULL DEFAULT 0 CHECK (kills >= 0),
    deaths          INTEGER NOT NULL DEFAULT 0 CHECK (deaths >= 0),
    hearts_gained   INTEGER NOT NULL DEFAULT 0 CHECK (hearts_gained >= 0),
    hearts_lost     INTEGER NOT NULL DEFAULT 0 CHECK (hearts_lost >= 0),
    withdrawals     INTEGER NOT NULL DEFAULT 0 CHECK (withdrawals >= 0),
    revivals        INTEGER NOT NULL DEFAULT 0 CHECK (revivals >= 0),
    eliminations    INTEGER NOT NULL DEFAULT 0 CHECK (eliminations >= 0),
    version         INTEGER NOT NULL CHECK (version >= 1),
    first_seen_at   INTEGER NOT NULL,
    last_seen_at    INTEGER NOT NULL,
    CHECK (eliminated = 0 OR (hearts = 0 AND revival_pending = 0))
) STRICT;

CREATE INDEX idx_players_name ON players (name COLLATE NOCASE, last_seen_at DESC);
CREATE INDEX idx_players_ranking ON players (hearts DESC, kills DESC, deaths, name COLLATE NOCASE, uuid);

-- 하나의 게임 행위. 기본 키가 같은 요청의 중복 처리를 막는다.
CREATE TABLE operations (
    id         TEXT    NOT NULL PRIMARY KEY,
    kind       TEXT    NOT NULL,
    created_at INTEGER NOT NULL
) STRICT;

-- 하트 변경 원장.
CREATE TABLE heart_transactions (
    id               INTEGER PRIMARY KEY,
    operation_id     TEXT    NOT NULL REFERENCES operations (id),
    player_uuid      TEXT    NOT NULL REFERENCES players (uuid),
    counterpart_uuid TEXT    REFERENCES players (uuid),
    reason           TEXT    NOT NULL,
    delta            INTEGER NOT NULL CHECK (delta <> 0),
    balance_after    INTEGER NOT NULL CHECK (balance_after >= 0),
    created_at       INTEGER NOT NULL,
    UNIQUE (operation_id, player_uuid)
) STRICT;

CREATE INDEX idx_heart_transactions_player ON heart_transactions (player_uuid, id);

-- 방향 없는 플레이어 쌍의 마지막 하트 이동 시각.
CREATE TABLE pair_cooldowns (
    low_uuid         TEXT    NOT NULL REFERENCES players (uuid),
    high_uuid        TEXT    NOT NULL REFERENCES players (uuid),
    last_transfer_at INTEGER NOT NULL,
    PRIMARY KEY (low_uuid, high_uuid),
    CHECK (low_uuid < high_uuid)
) STRICT, WITHOUT ROWID;

-- 물리 아이템 하나에 대응하는 일회용 토큰.
CREATE TABLE item_tokens (
    id                  TEXT    NOT NULL PRIMARY KEY,
    type                TEXT    NOT NULL CHECK (type IN ('HEART', 'REVIVE_BEACON')),
    origin              TEXT    NOT NULL CHECK (origin IN ('WITHDRAWAL', 'OVERFLOW', 'CRAFT', 'ADMIN')),
    status              TEXT    NOT NULL DEFAULT 'ISSUED' CHECK (status IN ('ISSUED', 'REDEEMED')),
    issued_operation_id TEXT    NOT NULL REFERENCES operations (id),
    issued_at           INTEGER NOT NULL,
    redeemed_by         TEXT    REFERENCES players (uuid),
    redeemed_operation_id TEXT  UNIQUE REFERENCES operations (id),
    redeemed_at         INTEGER,
    CHECK (
        (status = 'ISSUED' AND redeemed_by IS NULL AND redeemed_operation_id IS NULL AND redeemed_at IS NULL)
        OR (status = 'REDEEMED' AND redeemed_by IS NOT NULL AND redeemed_operation_id IS NOT NULL AND redeemed_at IS NOT NULL)
    )
) STRICT;

-- 아직 플레이어 인벤토리에 저장된 것이 확인되지 않은 토큰.
CREATE TABLE pending_deliveries (
    token_id       TEXT    NOT NULL PRIMARY KEY REFERENCES item_tokens (id),
    recipient_uuid TEXT    NOT NULL REFERENCES players (uuid),
    created_at     INTEGER NOT NULL,
    delivered_at   INTEGER
) STRICT;

CREATE INDEX idx_pending_deliveries_open ON pending_deliveries (recipient_uuid, created_at) WHERE delivered_at IS NULL;

CREATE TABLE eliminations (
    id           INTEGER PRIMARY KEY,
    operation_id TEXT    NOT NULL REFERENCES operations (id),
    player_uuid  TEXT    NOT NULL REFERENCES players (uuid),
    killer_uuid  TEXT    REFERENCES players (uuid),
    cause        TEXT    NOT NULL,
    created_at   INTEGER NOT NULL,
    UNIQUE (operation_id, player_uuid)
) STRICT;

CREATE TABLE revivals (
    id           INTEGER PRIMARY KEY,
    operation_id TEXT    NOT NULL UNIQUE REFERENCES operations (id),
    target_uuid  TEXT    NOT NULL REFERENCES players (uuid),
    actor_uuid   TEXT    REFERENCES players (uuid),
    token_id     TEXT    UNIQUE REFERENCES item_tokens (id),
    hearts       INTEGER NOT NULL CHECK (hearts >= 1),
    created_at   INTEGER NOT NULL,
    applied_at   INTEGER
) STRICT;

CREATE INDEX idx_revivals_unapplied ON revivals (target_uuid) WHERE applied_at IS NULL;
