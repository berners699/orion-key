BEGIN;

ALTER TABLE products ADD COLUMN IF NOT EXISTS card_license_type varchar(4);

ALTER TABLE card_keys
    ADD COLUMN IF NOT EXISTS license_digest varchar(64),
    ADD COLUMN IF NOT EXISTS license_type varchar(4),
    ADD COLUMN IF NOT EXISTS license_duration_minutes integer,
    ADD COLUMN IF NOT EXISTS license_max_activations integer,
    ADD COLUMN IF NOT EXISTS license_activation_count bigint,
    ADD COLUMN IF NOT EXISTS license_first_activated_at timestamptz,
    ADD COLUMN IF NOT EXISTS license_expires_at timestamptz;

CREATE UNIQUE INDEX IF NOT EXISTS ux_card_keys_license_digest ON card_keys (license_digest);

CREATE TABLE IF NOT EXISTS card_license_activations (
    card_key_id uuid NOT NULL,
    request_id uuid NOT NULL,
    PRIMARY KEY (card_key_id, request_id),
    CONSTRAINT fk_card_license_activation_card FOREIGN KEY (card_key_id) REFERENCES card_keys (id)
);

-- 挂机卡密分类属于基础数据，保留已有同名分类及其商品关联。
INSERT INTO product_categories (id, name, sort_order, is_deleted, created_at, updated_at)
SELECT '51cda04f-2af6-40f0-8ff4-0f5808444df2'::uuid, '挂机卡密', 4, 0, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM product_categories WHERE name = '挂机卡密' AND is_deleted = 0)
ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, is_deleted = 0, updated_at = NOW();

COMMIT;
