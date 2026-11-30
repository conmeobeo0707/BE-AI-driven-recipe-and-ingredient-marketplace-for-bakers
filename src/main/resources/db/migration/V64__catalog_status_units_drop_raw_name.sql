ALTER TABLE IF EXISTS ingredients ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED';
ALTER TABLE IF EXISTS tools ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED';

CREATE TABLE IF NOT EXISTS measurement_units (
    id UUID PRIMARY KEY,
    name VARCHAR(50) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED',
    created_at TIMESTAMP(6) WITH TIME ZONE DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_measurement_units_name_ci ON measurement_units (lower(btrim(name)));

CREATE TABLE IF NOT EXISTS measurement_unit_aliases (
    id UUID PRIMARY KEY,
    unit_id UUID NOT NULL REFERENCES measurement_units (id) ON DELETE CASCADE,
    alias VARCHAR(50) NOT NULL,
    normalized_alias VARCHAR(50) NOT NULL UNIQUE,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL DEFAULT now()
);

INSERT INTO measurement_units (id, name, status)
SELECT gen_random_uuid(), v.name, 'PUBLISHED'
FROM (VALUES ('g'), ('kg'), ('mg'), ('ml'), ('l'), ('muỗng canh'), ('muỗng cà phê'), ('cốc'), ('quả'),
             ('lát'), ('gói'), ('nhúm'), ('lá'), ('tép'), ('củ'), ('miếng'), ('cái'), ('hộp'), ('giọt')) AS v (name)
WHERE NOT EXISTS (SELECT 1 FROM measurement_units u WHERE lower(btrim(u.name)) = lower(v.name));

INSERT INTO measurement_unit_aliases (id, unit_id, alias, normalized_alias)
SELECT gen_random_uuid(), u.id, v.alias, v.normalized_alias
FROM (VALUES ('g', 'gram', 'gram'), ('g', 'grams', 'grams'), ('g', 'gr', 'gr'), ('g', 'gam', 'gam'),
             ('kg', 'kilogram', 'kilogram'), ('kg', 'kilo', 'kilo'), ('kg', 'ký', 'ky'),
             ('mg', 'miligram', 'miligram'), ('mg', 'milligram', 'milligram'),
             ('ml', 'mililit', 'mililit'), ('ml', 'milliliter', 'milliliter'), ('ml', 'millilitre', 'millilitre'),
             ('l', 'lít', 'lit'), ('l', 'liter', 'liter'), ('l', 'litre', 'litre'),
             ('muỗng canh', 'thìa canh', 'thia canh'), ('muỗng canh', 'tbsp', 'tbsp'),
             ('muỗng canh', 'tablespoon', 'tablespoon'),
             ('muỗng cà phê', 'thìa cà phê', 'thia ca phe'), ('muỗng cà phê', 'tsp', 'tsp'),
             ('muỗng cà phê', 'teaspoon', 'teaspoon'),
             ('cốc', 'cup', 'cup'), ('cốc', 'chén', 'chen'), ('cốc', 'ly', 'ly'),
             ('quả', 'trái', 'trai'), ('lát', 'slice', 'slice'), ('gói', 'túi', 'tui'), ('gói', 'pack', 'pack'),
             ('nhúm', 'pinch', 'pinch'), ('lá', 'leaf', 'leaf'), ('tép', 'clove', 'clove'),
             ('miếng', 'piece', 'piece'), ('hộp', 'box', 'box'), ('giọt', 'drop', 'drop'))
     AS v (unit_name, alias, normalized_alias)
JOIN measurement_units u ON lower(btrim(u.name)) = lower(v.unit_name)
ON CONFLICT (normalized_alias) DO NOTHING;

DO $$
DECLARE
    removed BIGINT;
    rec RECORD;
BEGIN
    IF to_regclass('recipe_ingredients') IS NULL THEN
        RETURN;
    END IF;

    ALTER TABLE recipe_ingredients ADD COLUMN IF NOT EXISTS unit_id UUID REFERENCES measurement_units (id);

    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = current_schema() AND table_name = 'recipe_ingredients' AND column_name = 'unit') THEN
        INSERT INTO measurement_units (id, name, status)
        SELECT gen_random_uuid(), min(left(btrim(ri.unit), 50)), 'AI_GENERATED'
        FROM recipe_ingredients ri
        WHERE NULLIF(btrim(ri.unit), '') IS NOT NULL
          AND NOT EXISTS (SELECT 1 FROM measurement_units u
                          WHERE lower(btrim(u.name)) = lower(left(btrim(ri.unit), 50)))
          AND NOT EXISTS (SELECT 1 FROM measurement_unit_aliases a
                          WHERE lower(a.alias) = lower(left(btrim(ri.unit), 50)))
        GROUP BY lower(left(btrim(ri.unit), 50))
        ON CONFLICT DO NOTHING;

        UPDATE recipe_ingredients ri
        SET unit_id = a.unit_id
        FROM measurement_unit_aliases a
        WHERE ri.unit_id IS NULL AND lower(a.alias) = lower(left(btrim(ri.unit), 50));

        UPDATE recipe_ingredients ri
        SET unit_id = u.id
        FROM measurement_units u
        WHERE ri.unit_id IS NULL AND lower(btrim(u.name)) = lower(left(btrim(ri.unit), 50));

        ALTER TABLE recipe_ingredients DROP COLUMN unit;
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = current_schema() AND table_name = 'recipe_ingredients' AND column_name = 'raw_name') THEN
        IF to_regclass('ingredient_aliases') IS NOT NULL THEN
            UPDATE recipe_ingredients ri
            SET ingredient_id = a.ingredient_id
            FROM ingredient_aliases a
            WHERE ri.ingredient_id IS NULL AND lower(btrim(a.alias)) = lower(btrim(ri.raw_name));
        END IF;

        INSERT INTO ingredients (id, name, status)
        SELECT gen_random_uuid(), min(btrim(ri.raw_name)), 'AI_GENERATED'
        FROM recipe_ingredients ri
        WHERE ri.ingredient_id IS NULL
          AND NULLIF(btrim(ri.raw_name), '') IS NOT NULL
          AND NOT EXISTS (SELECT 1 FROM ingredients i WHERE lower(btrim(i.name)) = lower(btrim(ri.raw_name)))
        GROUP BY lower(btrim(ri.raw_name))
        ON CONFLICT DO NOTHING;

        UPDATE recipe_ingredients ri
        SET ingredient_id = i.id
        FROM ingredients i
        WHERE ri.ingredient_id IS NULL AND lower(btrim(i.name)) = lower(btrim(ri.raw_name));

        DELETE FROM recipe_ingredients WHERE ingredient_id IS NULL;
        GET DIAGNOSTICS removed = ROW_COUNT;
        IF removed > 0 THEN
            RAISE NOTICE 'V64: removed % recipe_ingredients rows without ingredient or name', removed;
        END IF;

        ALTER TABLE recipe_ingredients DROP COLUMN raw_name;
    END IF;

    ALTER TABLE recipe_ingredients ALTER COLUMN ingredient_id SET NOT NULL;

    FOR rec IN
        SELECT c.conname
        FROM pg_constraint c
        WHERE c.conrelid = 'recipe_ingredients'::regclass AND c.contype = 'u'
          AND (SELECT array_agg(a.attname::text ORDER BY a.attname)
               FROM pg_attribute a
               WHERE a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)) = ARRAY ['ingredient_id', 'recipe_id']
    LOOP
        EXECUTE format('ALTER TABLE recipe_ingredients DROP CONSTRAINT %I', rec.conname);
    END LOOP;
END $$;

DO $$
DECLARE
    removed BIGINT;
    rec RECORD;
BEGIN
    IF to_regclass('recipe_tools') IS NULL THEN
        RETURN;
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = current_schema() AND table_name = 'recipe_tools' AND column_name = 'raw_name') THEN
        INSERT INTO tools (id, name, status)
        SELECT gen_random_uuid(), min(btrim(rt.raw_name)), 'AI_GENERATED'
        FROM recipe_tools rt
        WHERE rt.tool_id IS NULL
          AND NULLIF(btrim(rt.raw_name), '') IS NOT NULL
          AND NOT EXISTS (SELECT 1 FROM tools t WHERE lower(btrim(t.name)) = lower(btrim(rt.raw_name)))
        GROUP BY lower(btrim(rt.raw_name))
        ON CONFLICT DO NOTHING;

        UPDATE recipe_tools rt
        SET tool_id = t.id
        FROM tools t
        WHERE rt.tool_id IS NULL AND lower(btrim(t.name)) = lower(btrim(rt.raw_name));

        DELETE FROM recipe_tools WHERE tool_id IS NULL;
        GET DIAGNOSTICS removed = ROW_COUNT;
        IF removed > 0 THEN
            RAISE NOTICE 'V64: removed % recipe_tools rows without tool or name', removed;
        END IF;

        ALTER TABLE recipe_tools DROP COLUMN raw_name;
    END IF;

    ALTER TABLE recipe_tools ALTER COLUMN tool_id SET NOT NULL;

    FOR rec IN
        SELECT c.conname
        FROM pg_constraint c
        WHERE c.conrelid = 'recipe_tools'::regclass AND c.contype = 'u'
          AND (SELECT array_agg(a.attname::text ORDER BY a.attname)
               FROM pg_attribute a
               WHERE a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)) = ARRAY ['recipe_id', 'tool_id']
    LOOP
        EXECUTE format('ALTER TABLE recipe_tools DROP CONSTRAINT %I', rec.conname);
    END LOOP;
END $$;
