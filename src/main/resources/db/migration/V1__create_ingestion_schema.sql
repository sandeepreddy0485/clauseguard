CREATE TABLE documents (
    id UUID PRIMARY KEY,
    filename VARCHAR(255) NOT NULL,
    type VARCHAR(32) NOT NULL CHECK (type IN ('bank_statement', 'rental_agreement')),
    uploaded_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE transactions (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    date DATE NOT NULL,
    merchant TEXT NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    category TEXT
);

CREATE TABLE clauses (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    page_number INTEGER NOT NULL CHECK (page_number > 0),
    text TEXT NOT NULL,
    tsv TSVECTOR NOT NULL
);

CREATE INDEX clauses_tsv_gin_idx ON clauses USING GIN (tsv);

CREATE FUNCTION clauses_tsv_update() RETURNS trigger AS $$
BEGIN
    NEW.tsv := to_tsvector('english', coalesce(NEW.text, ''));
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER clauses_tsv_update_trigger
    BEFORE INSERT OR UPDATE OF text ON clauses
    FOR EACH ROW EXECUTE FUNCTION clauses_tsv_update();
