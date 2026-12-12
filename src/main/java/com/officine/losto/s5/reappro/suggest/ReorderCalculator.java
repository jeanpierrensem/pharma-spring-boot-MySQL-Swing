package com.officine.losto.s5.reappro.suggest;

/**
 * Calcul pur (sans accès base) du réapprovisionnement suggéré.
 * <p>
 * Modèle « point de commande » : {@code ROP = μ × L + z × σ × √L}, avec μ la demande moyenne
 * journalière, σ son écart-type, L le délai fournisseur (jours) et z le facteur de service.
 * La quantité suggérée remonte le stock jusqu'au niveau cible {@code μ × (L + R) + sécurité}
 * (R = période de couverture souhaitée entre deux commandes).
 */
public final class ReorderCalculator {

	/** Fenêtre « récente » pondérée plus fortement pour suivre la tendance. */
	static final int RECENT_DAYS = 28;

	private ReorderCalculator() {
	}

	public enum Urgency {
		CRITICAL, HIGH, NORMAL, OK
	}

	public record Params(int leadTimeDays, int coverDays, double serviceFactor) {
		public Params {
			if (leadTimeDays < 0 || coverDays < 0 || serviceFactor < 0) {
				throw new IllegalArgumentException("Paramètres négatifs interdits");
			}
		}
	}

	public record Result(
			double avgDailySales,
			double stdDailySales,
			int safetyStock,
			int reorderPoint,
			Double daysOfCover,
			int suggestedQty,
			Urgency urgency,
			/** Coefficient saisonnier appliqué à la demande (1 = aucun) ; null si non évalué. */
			Double seasonalFactor) {
	}

	/**
	 * @param dailySales ventes unitaires par jour, du plus ancien au plus récent (zéros inclus)
	 * @param stock      stock disponible total (≥ 0)
	 */
	public static Result compute(int[] dailySales, int stock, Params p) {
		return compute(dailySales, stock, 0, p);
	}

	/**
	 * @param pending quantité déjà commandée aux fournisseurs et pas encore reçue : elle compte dans la
	 *                position de stock (stock + attendu) pour décider et dimensionner la commande
	 */
	public static Result compute(int[] dailySales, int stock, int pending, Params p) {
		return compute(dailySales, stock, pending, p, null);
	}

	/**
	 * @param seasonalFactor coefficient saisonnier (demande attendue / demande récente, d'après l'an dernier) ;
	 *                       multiplie la demande moyenne et sa variabilité. null ou 1 = pas d'ajustement.
	 */
	public static Result compute(int[] dailySales, int stock, int pending, Params p, Double seasonalFactor) {
		int n = dailySales == null ? 0 : dailySales.length;
		int stockQty = Math.max(0, stock);
		int position = stockQty + Math.max(0, pending);
		if (n == 0) {
			return new Result(0, 0, 0, 0, null, 0, Urgency.OK, seasonalFactor);
		}
		double mean = mean(dailySales, 0, n);
		int recentLen = Math.min(RECENT_DAYS, n);
		double recent = mean(dailySales, n - recentLen, n);
		// Moyenne pondérée : la tendance récente compte pour moitié.
		double mu = n > RECENT_DAYS ? 0.5 * mean + 0.5 * recent : mean;
		double sigma = std(dailySales, mean);
		double f = seasonalFactor == null || seasonalFactor <= 0 ? 1.0 : seasonalFactor;
		mu *= f;
		sigma *= f;

		double lead = p.leadTimeDays();
		int safety = (int) Math.ceil(p.serviceFactor() * sigma * Math.sqrt(lead));
		int rop = (int) Math.ceil(mu * lead) + safety;
		int target = (int) Math.ceil(mu * (lead + p.coverDays())) + safety;

		Double cover = mu > 0 ? stockQty / mu : null;
		int qty = 0;
		Urgency urgency = Urgency.OK;
		if (mu > 0) {
			if (position <= rop) {
				qty = Math.max(1, target - position);
				if (stockQty == 0) {
					urgency = Urgency.CRITICAL;
				} else if (cover < lead) {
					urgency = Urgency.HIGH;
				} else {
					urgency = Urgency.NORMAL;
				}
			}
		}
		return new Result(round2(mu), round2(sigma), safety, rop, cover == null ? null : round1(cover), qty, urgency,
				seasonalFactor);
	}

	private static double mean(int[] a, int from, int to) {
		long sum = 0;
		for (int i = from; i < to; i++) {
			sum += a[i];
		}
		return (double) sum / (to - from);
	}

	private static double std(int[] a, double mean) {
		if (a.length < 2) {
			return 0;
		}
		double acc = 0;
		for (int v : a) {
			acc += (v - mean) * (v - mean);
		}
		return Math.sqrt(acc / (a.length - 1));
	}

	private static double round1(double v) {
		return Math.round(v * 10.0) / 10.0;
	}

	private static double round2(double v) {
		return Math.round(v * 100.0) / 100.0;
	}
}
