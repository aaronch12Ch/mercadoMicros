-- Solo para el PostgreSQL de compose.yml: contraseñas de mentira.

CREATE ROLE auth_app LOGIN PASSWORD 'local-only-password';
GRANT auth_app TO CURRENT_USER;
CREATE DATABASE auth OWNER auth_app;
REVOKE CONNECT ON DATABASE auth FROM PUBLIC;

CREATE ROLE market_app LOGIN PASSWORD 'local-only-password';
GRANT market_app TO CURRENT_USER;
CREATE DATABASE market OWNER market_app;
REVOKE CONNECT ON DATABASE market FROM PUBLIC;

CREATE ROLE catalog_app LOGIN PASSWORD 'local-only-password';
GRANT catalog_app TO CURRENT_USER;
CREATE DATABASE catalog OWNER catalog_app;
REVOKE CONNECT ON DATABASE catalog FROM PUBLIC;

CREATE ROLE orders_app LOGIN PASSWORD 'local-only-password';
GRANT orders_app TO CURRENT_USER;
CREATE DATABASE orders OWNER orders_app;
REVOKE CONNECT ON DATABASE orders FROM PUBLIC;

CREATE ROLE reward_app LOGIN PASSWORD 'local-only-password';
GRANT reward_app TO CURRENT_USER;
CREATE DATABASE reward OWNER reward_app;
REVOKE CONNECT ON DATABASE reward FROM PUBLIC;

CREATE ROLE media_app LOGIN PASSWORD 'local-only-password';
GRANT media_app TO CURRENT_USER;
CREATE DATABASE media OWNER media_app;
REVOKE CONNECT ON DATABASE media FROM PUBLIC;

CREATE ROLE audit_app LOGIN PASSWORD 'local-only-password';
GRANT audit_app TO CURRENT_USER;
CREATE DATABASE audit OWNER audit_app;
REVOKE CONNECT ON DATABASE audit FROM PUBLIC;
