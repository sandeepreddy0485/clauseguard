CREATE ROLE clauseguard_query
    LOGIN
    PASSWORD '${queryRolePassword}'
    NOSUPERUSER
    NOCREATEDB
    NOCREATEROLE
    NOINHERIT
    NOREPLICATION;

REVOKE ALL ON TABLE documents, transactions, clauses FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO clauseguard_query;
GRANT SELECT ON TABLE transactions TO clauseguard_query;
