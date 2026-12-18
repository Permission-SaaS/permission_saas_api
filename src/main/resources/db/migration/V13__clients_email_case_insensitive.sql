-- E-mails are compared without case (finding A06): "Maria@x.com" and "maria@x.com" are the same account.
-- The application stores them in lower case; this index is the safety net if some path forgets to.
-- If two existing clients differ only by case, the UPDATE fails and the duplicate must be resolved by hand.
UPDATE clients SET email = lower(trim(email)) WHERE email <> lower(trim(email));

ALTER TABLE clients DROP CONSTRAINT uq_clients_email;

CREATE UNIQUE INDEX uq_clients_email_lower ON clients (lower(email));
