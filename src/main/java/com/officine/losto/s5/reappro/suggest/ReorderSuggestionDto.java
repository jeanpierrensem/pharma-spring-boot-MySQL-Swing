package com.officine.losto.s5.reappro.suggest;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Une ligne de réapprovisionnement suggéré pour un produit. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReorderSuggestionDto {
	private Long productId;
	private String productLabel;
	/** Stock total (magasin central + points de vente). */
	private Integer stockTotal;
	/** Quantité déjà commandée et non reçue (commandes NON / PARTIELLE). */
	private Integer pendingQty;
	/** Fournisseur habituel (dernière commande du produit), s'il existe. */
	private Long providerId;
	private String providerLabel;
	/** Délai utilisé pour le calcul : celui du fournisseur, sinon le délai par défaut. */
	private Integer leadTimeDays;
	private Integer soldInPeriod;
	private Double avgDailySales;
	private Double stdDailySales;
	private Integer safetyStock;
	private Integer reorderPoint;
	/** Jours de couverture au rythme actuel ; null si aucune vente. */
	private Double daysOfCover;
	/** Coefficient saisonnier appliqué (ex. 1,4 = +40 % attendu) ; null si aucune donnée de l'an dernier. */
	private Double seasonalFactor;
	private Integer suggestedQty;
	/** CRITICAL, HIGH, NORMAL ou OK. */
	private String urgency;
}
