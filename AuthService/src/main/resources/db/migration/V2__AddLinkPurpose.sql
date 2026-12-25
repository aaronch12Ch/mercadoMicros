ALTER TABLE users ADD COLUMN link_purpose VARCHAR(12)
    CHECK (link_purpose IN ('CONFIRMATION', 'INVITATION', 'RECOVERY'));
UPDATE users SET link_purpose = 'CONFIRMATION' WHERE link_hash IS NOT NULL;
