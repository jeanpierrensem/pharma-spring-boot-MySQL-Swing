-- Verrouillage de compte après échecs de connexion répétés.
-- À exécuter AVANT de déployer cette version avec le profil prod (spring.jpa.hibernate.ddl-auto=validate).
-- En dev (ddl-auto=update) Hibernate crée les colonnes tout seul ; ce script reste idempotent côté valeurs.

ALTER TABLE APP_USER ADD COLUMN FAILED_LOGIN_ATTEMPTS INT NOT NULL DEFAULT 0;
ALTER TABLE APP_USER ADD COLUMN LOCKED_UNTIL DATETIME(6) NULL;
ALTER TABLE APP_USER ADD COLUMN LOCK_COUNT INT NOT NULL DEFAULT 0;

-- Si les colonnes existent déjà (créées par ddl-auto=update), remplacer les NULL éventuels :
-- UPDATE APP_USER SET FAILED_LOGIN_ATTEMPTS = 0 WHERE FAILED_LOGIN_ATTEMPTS IS NULL;
-- UPDATE APP_USER SET LOCK_COUNT = 0 WHERE LOCK_COUNT IS NULL;
