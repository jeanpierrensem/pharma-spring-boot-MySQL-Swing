package com.officine.losto.s7.stocks.expiry;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Conseils FEFO (« premier périmé, premier sorti ») pour les lots d'un même produit.
 * <p>
 * On simule l'écoulement : la demande attendue jusqu'à la date limite d'un lot
 * ({@code ventes/jour × jours restants}) est servie d'abord par les lots qui expirent plus tôt,
 * puis par ce lot. Ce qui reste est « à risque ».
 */
public final class ExpiryAdvisor {

	private ExpiryAdvisor() {
	}

	public enum Action {
		/** Lot périmé : à retirer de la vente et à détruire / déclarer. */
		WITHDRAW,
		/** Risque de perte, fournisseur connu et délai suffisant : proposer un retour fournisseur. */
		RETURN,
		/** Risque de perte, retour impossible : écouler (promotion, transfert vers un point de vente). */
		PROMOTE,
		/** Se vendra à temps au rythme actuel, à condition de sortir ce lot en premier (FEFO). */
		SELL_FIRST
	}

	public record Lot(long id, LocalDate expiry, int qty, boolean hasProvider) {
	}

	public record Advice(long id, int daysLeft, int expectedSold, int atRiskQty, Action action) {
	}

	/**
	 * @param lots           lots en stock d'UN produit (ordre quelconque)
	 * @param avgDailySales  ventes moyennes par jour du produit (≥ 0)
	 * @param returnMinDays  nombre minimal de jours restants pour qu'un retour fournisseur reste réaliste
	 */
	public static List<Advice> advise(List<Lot> lots, double avgDailySales, LocalDate today, int returnMinDays) {
		List<Lot> sorted = new ArrayList<>(lots);
		sorted.sort(Comparator.comparing(Lot::expiry).thenComparingLong(Lot::id));
		double rate = Math.max(0, avgDailySales);

		List<Advice> out = new ArrayList<>();
		long earlierQty = 0; // stock vendable (non périmé) qui sort avant ce lot
		for (Lot lot : sorted) {
			int daysLeft = (int) ChronoUnit.DAYS.between(today, lot.expiry());
			int qty = Math.max(0, lot.qty());
			if (daysLeft < 0) {
				out.add(new Advice(lot.id(), daysLeft, 0, qty, Action.WITHDRAW));
				continue;
			}
			long demand = (long) Math.floor(rate * daysLeft);
			int sold = (int) Math.max(0, Math.min(qty, demand - earlierQty));
			int atRisk = qty - sold;
			Action action;
			if (atRisk == 0) {
				action = Action.SELL_FIRST;
			} else if (lot.hasProvider() && daysLeft >= returnMinDays) {
				action = Action.RETURN;
			} else {
				action = Action.PROMOTE;
			}
			out.add(new Advice(lot.id(), daysLeft, sold, atRisk, action));
			earlierQty += qty;
		}
		return out;
	}
}
