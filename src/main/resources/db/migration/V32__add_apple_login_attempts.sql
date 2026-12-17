CREATE TABLE apple_login_attempts (
    id         VARCHAR(43) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    platform   VARCHAR(3) NOT NULL,
    nonce      VARCHAR(43) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    INDEX ix_apple_login_attempts_expires_at (expires_at)
);
