CREATE TABLE IF NOT EXISTS auth_user (
    email VARCHAR(254) PRIMARY KEY,
    password_hash VARCHAR(60) NOT NULL
);
