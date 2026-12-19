-- How each dish looks in the AI clip library, so all clips showing it (baked, cooled, cut...) show the same one.
-- Also created by Hibernate (ddl-auto=update), so the guard keeps this safe on any database state.

CREATE TABLE IF NOT EXISTS video_dish_looks (
    code       VARCHAR(64) PRIMARY KEY,
    raw        VARCHAR(500) NOT NULL,
    finished   VARCHAR(500) NOT NULL,
    vessel     VARCHAR(500) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL
);
