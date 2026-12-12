package com.officine.losto.s7.stocks.domain;

/**
 * Référence métier optionnelle pour la traçabilité ({@code REFERENCE_TYPE}).
 */
public enum ReferenceStockType {
	COMMANDE_FOURNISSEUR,
	VENTE,
	BON_INTERNE,
	RETOUR_FOURNISSEUR,
	INVENTAIRE,
	MANUEL,
	AUTRE
}
