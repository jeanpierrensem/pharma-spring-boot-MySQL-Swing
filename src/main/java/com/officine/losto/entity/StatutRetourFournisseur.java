package com.officine.losto.entity;

/** Cycle de vie d'un retour fournisseur : le stock ne sort qu'à la validation. */
public enum StatutRetourFournisseur {
	BROUILLON,
	VALIDE,
	ANNULE
}
