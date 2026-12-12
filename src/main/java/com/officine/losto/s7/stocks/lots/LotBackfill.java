package com.officine.losto.s7.stocks.lots;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Reconstitution des lots d'un point de vente à partir de l'historique des mouvements.
 * <p>
 * Le solde des mouvements par lot ne peut pas dépasser le stock agrégé réellement disponible
 * (des sorties ont pu se faire sans lot). Quand il le dépasse, on retire l'excédent aux lots qui
 * expirent le plus tôt : ce sont ceux que la règle FEFO a fait sortir en premier.
 */
public final class LotBackfill {

	private LotBackfill() {
	}

	public record Net(long batchId, LocalDate expiry, int net) {
	}

	public record Alloc(long batchId, int quantity) {
	}

	public static List<Alloc> compute(List<Net> nets, int aggregate) {
		List<Net> positives = new ArrayList<>();
		long total = 0;
		for (Net n : nets) {
			if (n.net() > 0) {
				positives.add(n);
				total += n.net();
			}
		}
		// Plus tôt expiré d'abord ; les lots sans date en dernier (ils sont réduits en dernier).
		positives.sort(Comparator
				.comparing(Net::expiry, Comparator.nullsLast(Comparator.naturalOrder()))
				.thenComparingLong(Net::batchId));
		long excess = Math.max(0, total - Math.max(0, aggregate));
		List<Alloc> out = new ArrayList<>();
		for (Net n : positives) {
			long cut = Math.min(excess, n.net());
			excess -= cut;
			int qty = (int) (n.net() - cut);
			if (qty > 0) {
				out.add(new Alloc(n.batchId(), qty));
			}
		}
		return out;
	}
}
