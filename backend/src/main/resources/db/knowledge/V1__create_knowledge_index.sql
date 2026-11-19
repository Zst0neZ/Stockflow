CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS hstore;
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

CREATE TABLE knowledge_vectors (
    id uuid PRIMARY KEY,
    content text NOT NULL,
    metadata json NOT NULL,
    embedding vector(1024) NOT NULL
);
CREATE INDEX knowledge_vectors_embedding_idx
    ON knowledge_vectors USING hnsw (embedding vector_cosine_ops);

CREATE TABLE knowledge_index_state (
    id integer PRIMARY KEY CHECK (id = 1),
    revision varchar(64) NOT NULL,
    chunk_count integer NOT NULL,
    indexed_at timestamptz NOT NULL DEFAULT now()
);
