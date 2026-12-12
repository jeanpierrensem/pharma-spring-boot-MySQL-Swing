-- Délai de livraison par fournisseur (réapprovisionnement suggéré).
-- À exécuter AVANT de déployer avec le profil prod (ddl-auto=validate) ; en dev Hibernate crée la colonne.
ALTER TABLE PROVIDER ADD COLUMN LEAD_TIME_DAYS INT NULL;
