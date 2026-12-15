-- What a client did with the day's words, as a log rather than as a state.
--
-- V24 kept one row per (client, quote) and overwrote it. But the day's line is chosen from "what this
-- person had said by this morning", and a row that is rewritten or deleted this afternoon changes this
-- morning: un-keeping a line kept last month moved the taste the pick is made from, so the line on the
-- screen changed under the finger that tapped it — and then offered «не моє» again, because the swap it
-- had already spent belonged to a line that was no longer today's. Every tap is a row now, "none" takes
-- a reaction back, and the state as of any moment is the last row before it.
alter table quote_reactions drop constraint quote_reactions_client_id_quote_code_key;
alter table quote_reactions drop constraint quote_reactions_reaction_check;
alter table quote_reactions add constraint quote_reactions_reaction_check check (reaction in ('like', 'dislike', 'none'));
create index idx_quote_reactions_client_at on quote_reactions (client_id, at);
