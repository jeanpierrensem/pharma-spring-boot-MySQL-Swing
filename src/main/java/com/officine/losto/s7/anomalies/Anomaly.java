package com.officine.losto.s7.anomalies;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Une anomalie détectée. {@code value} est la valeur observée, {@code baseline} la valeur attendue
 * (médiane, moyenne globale, montant théorique...) et {@code score} l'écart normalisé quand il existe.
 */
public record Anomaly(
		Type type,
		Severity severity,
		LocalDate date,
		/** Point de vente, vendeur ou produit concerné. */
		String subject,
		/** Numéro de ticket, référence de mouvement ou identifiant du produit. */
		String reference,
		BigDecimal value,
		BigDecimal baseline,
		Double score) {

	public enum Severity {
		HIGH, MEDIUM, LOW
	}

	public enum Category {
		CASH, DISCOUNT, REFUND, INVENTORY
	}

	public enum Type {
		CASH_UNDERPAID(Category.CASH),
		CASH_CHANGE_MISMATCH(Category.CASH),
		TICKET_TOTAL_MISMATCH(Category.CASH),
		DAILY_REVENUE_OUTLIER(Category.CASH),
		HIGH_DISCOUNT(Category.DISCOUNT),
		SELLER_DISCOUNT_RATE(Category.DISCOUNT),
		LARGE_REFUND(Category.REFUND),
		MULTIPLE_REFUNDS_DAY(Category.REFUND),
		SELLER_REFUND_RATE(Category.REFUND),
		INVENTORY_LOSS(Category.INVENTORY),
		INVENTORY_GAIN(Category.INVENTORY),
		REPEATED_INVENTORY_LOSS(Category.INVENTORY);

		private final Category category;

		Type(Category category) {
			this.category = category;
		}

		public Category category() {
			return category;
		}
	}
}
