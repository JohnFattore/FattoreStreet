--
-- Records where each quarterly figure came from: the XBRL concept it was reported under, whether it
-- was reported or derived (and how), and the filing's accession number. Keyed by field name, e.g.
--   {"revenues": {"tag": "RevenueFromContractWithCustomerExcludingAssessedTax",
--                 "method": "REPORTED", "accn": "0000320193-24-000123"}}
-- Null on rows loaded before this column existed, until a sync revisits them.
--

ALTER TABLE public.quarters
    ADD COLUMN field_sources jsonb;

ALTER TABLE public.quarters_aud
    ADD COLUMN field_sources jsonb;
