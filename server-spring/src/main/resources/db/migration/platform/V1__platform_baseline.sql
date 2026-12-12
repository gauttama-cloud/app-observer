-- Control-plane baseline (tenants / devices заполнятся в следующих PR).
CREATE TABLE schema_meta (
    meta_key   VARCHAR(64) PRIMARY KEY,
    meta_value VARCHAR(255) NOT NULL
);

INSERT INTO schema_meta (meta_key, meta_value)
VALUES ('platform_version', '1');
