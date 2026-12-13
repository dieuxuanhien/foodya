-- Allergen constraints persist on the chat session for the remainder of the conversation.
-- Stored as TEXT (comma-separated canonical labels) so the same migration runs on H2 (tests)
-- and PostgreSQL, matching V38's approach.
ALTER TABLE ai_chat_histories ADD COLUMN IF NOT EXISTS excluded_allergens TEXT;
